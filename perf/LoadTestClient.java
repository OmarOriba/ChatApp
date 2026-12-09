import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * LoadTestClient - opens N fake clients, makes them chat in a ring (client i -> client i+1) and measures.
 * Owner: Member 4.   Needs only Java 21 (no Maven, not compiled with the app):
 *
 *     java perf/LoadTestClient.java ws   5  40            (WebSocket, 5 clients, 40 messages each)
 *     java perf/LoadTestClient.java http 5  40
 *     java perf/LoadTestClient.java ws  50  10  localhost:8080  50      (host:port, delay ms between sends)
 *
 * BEFORE THE TEST the tool registers the fake users load0, load1, ... (POST /api/users) and, in ws mode,
 * logs each one in with a password. If a login is rejected the tool stops and prints the server's reason.
 *
 * WHAT IT MEASURES (all clients run in THIS program, so they share ONE clock -> no clock-sync problem):
 *   ack  latency  = send  -> ack back to the sender   (WebSocket: ack frame;  HTTP: the POST response)
 *   delivery lat. = send  -> message arrives at the receiver (WebSocket push / SSE push)
 *   lost          = messages that never arrived within 10 s after the last send
 *   dup           = messages that arrived twice
 *
 * IF YOUR TEAM'S PROTOCOL CHANGES, change ONLY the CONFIG block below.
 */
public class LoadTestClient {

    // ===================================== CONFIG =====================================
    static String HOST = "localhost:8080";
    static final String WS_PATH = "/chat";
    static final String SEND_PATH = "/api/messages";
    static final String STREAM_PATH = "/api/stream";          // + ?user=NAME
    static final String REGISTER_PATH = "/api/users";         // POST {"username":..,"password":..}
    /** Password of the fake users. Override without editing: set the environment variable LOAD_PASSWORD. */
    static final String PASSWORD = System.getenv().getOrDefault("LOAD_PASSWORD", "LoadTest123!");

    /** First message on a WebSocket (ChatHandler reads "from" as the username and "password"). */
    static String loginJson(String user) {
        return "{\"type\":\"login\",\"from\":\"" + user + "\",\"password\":\"" + PASSWORD + "\"}";
    }
    /** Users are load0, load1, ... */
    static String userName(int i) { return "load" + i; }
    // ==================================================================================

    static final Map<String, Long> sentAt = new ConcurrentHashMap<>();
    static final Set<String> delivered = ConcurrentHashMap.newKeySet();
    static final List<Long> ackNanos = Collections.synchronizedList(new ArrayList<>());
    static final List<Long> deliveryNanos = Collections.synchronizedList(new ArrayList<>());
    static final AtomicInteger dups = new AtomicInteger(), errors = new AtomicInteger();

    interface Conn { void send(String to, String id, String text) throws Exception; void close(); }

    public static void main(String[] args) throws Exception {
        if (args.length < 3) {
            System.out.println("usage: java perf/LoadTestClient.java <ws|http> <clients> <msgsPerClient> [host:port] [delayMs]");
            return;
        }
        String mode = args[0];
        int clients = Integer.parseInt(args[1]);
        int msgs = Integer.parseInt(args[2]);
        if (args.length > 3) HOST = args[3];
        int delayMs = args.length > 4 ? Integer.parseInt(args[4]) : 50;

        HttpClient hc = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(5)).build();

        // ---- 0) make sure the fake users exist ----
        registerUsers(hc, clients);

        // ---- 1) connect everybody (ws mode: log in and wait for "login ok") ----
        List<Conn> conns = new ArrayList<>();
        try {
            for (int i = 0; i < clients; i++) {
                conns.add(mode.equals("ws") ? connectWs(hc, userName(i)) : connectHttp(hc, userName(i)));
            }
        } catch (Exception e) {
            System.err.println("\nSTOPPED: " + e.getMessage());
            System.exit(1);
        }
        Thread.sleep(300);   // let the server finish processing
        System.out.printf("connected %d %s clients, sending %d messages each (%d total)...%n",
                clients, mode, msgs, clients * msgs);

        // ---- 2) everybody sends to the next client in the ring ----
        long t0 = System.nanoTime();
        List<Thread> senders = new ArrayList<>();
        for (int i = 0; i < clients; i++) {
            final int me = i;
            senders.add(Thread.ofVirtual().start(() -> {
                String to = userName((me + 1) % clients);
                for (int k = 0; k < msgs; k++) {
                    try {
                        conns.get(me).send(to, UUID.randomUUID().toString(), "load test message " + k);
                        Thread.sleep(delayMs);
                    } catch (Exception e) { errors.incrementAndGet(); }
                }
            }));
        }
        for (Thread t : senders) t.join();
        double sendSecs = (System.nanoTime() - t0) / 1e9;

        // ---- 3) wait (max 10 s) for the stragglers ----
        int expected = clients * msgs;
        long deadline = System.currentTimeMillis() + 10_000;
        while (deliveryNanos.size() < expected && System.currentTimeMillis() < deadline) Thread.sleep(50);
        int lost = expected - deliveryNanos.size();
        conns.forEach(Conn::close);

        // ---- 4) report ----
        double[] ack = toMs(ackNanos), del = toMs(deliveryNanos);
        System.out.println();
        System.out.println("| protocol | clients | messages | ack avg ms | ack p95 | delivery avg ms | delivery p50 | delivery p95 | delivery max | lost | dup | errors | msg/s sent |");
        System.out.println("|---|---|---|---|---|---|---|---|---|---|---|---|---|");
        System.out.printf("| %s | %d | %d | %.2f | %.2f | %.2f | %.2f | %.2f | %.2f | %d | %d | %d | %.1f |%n",
                mode, clients, expected, avg(ack), pct(ack, 0.95), avg(del), pct(del, 0.50), pct(del, 0.95),
                pct(del, 1.0), lost, dups.get(), errors.get(), expected / sendSecs);
        System.out.println("(copy this row into perf/results.md and write the setup next to it: laptop, network, date)");
        System.exit(0);
    }

    // ------------------------------------------------------------ registration
    /** Register load0..load(n-1). Users that already exist are fine (a second run finds them registered). */
    static void registerUsers(HttpClient hc, int n) throws Exception {
        int created = 0, notCreated = 0;
        String firstOther = null;
        for (int i = 0; i < n; i++) {
            HttpRequest req = HttpRequest.newBuilder(URI.create("http://" + HOST + REGISTER_PATH))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(
                            "{\"username\":\"" + userName(i) + "\",\"password\":\"" + PASSWORD + "\"}")).build();
            HttpResponse<String> r;
            try {
                r = hc.send(req, HttpResponse.BodyHandlers.ofString());
            } catch (Exception e) {
                System.err.println("STOPPED: cannot reach http://" + HOST + " - is the server running? (" + e.getMessage() + ")");
                System.exit(1);
                return;
            }
            if (r.statusCode() / 100 == 2) created++;
            else { notCreated++; if (firstOther == null) firstOther = r.statusCode() + " " + r.body(); }
        }
        System.out.printf("users: %d newly registered, %d not newly registered%s%n", created, notCreated,
                firstOther == null ? "" : " (first server answer: " + firstOther + ")");
    }

    // ------------------------------------------------------------ WebSocket (protocol 1)
    static Conn connectWs(HttpClient hc, String user) throws Exception {
        StringBuilder buf = new StringBuilder();     // a text frame may arrive in pieces
        CompletableFuture<String> login = new CompletableFuture<>();
        WebSocket.Listener listener = new WebSocket.Listener() {
            @Override public void onOpen(WebSocket w) { w.request(1); }
            @Override public CompletionStage<?> onText(WebSocket w, CharSequence data, boolean last) {
                buf.append(data);
                if (last) {
                    String s = buf.toString(); buf.setLength(0);
                    if (!(!login.isDone() && handleLogin(s, login))) handleIncoming(s, user);
                }
                w.request(1);                         // ask for the next frame
                return null;
            }
            @Override public void onError(WebSocket w, Throwable t) {
                errors.incrementAndGet(); System.err.println(user + ": " + t);
            }
        };
        WebSocket ws = hc.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(5))
                .buildAsync(URI.create("ws://" + HOST + WS_PATH), listener).join();
        ws.sendText(loginJson(user), true).join();
        String result;
        try {
            result = login.get(5, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            ws.abort();
            throw new IllegalStateException("login for " + user + " got no answer within 5 s");
        }
        if (!result.equals("OK")) {
            ws.abort();
            throw new IllegalStateException("login failed for " + user + ": " + result
                    + "\n  -> if the password is the problem, set it with:  $env:LOAD_PASSWORD='...'");
        }
        return new Conn() {
            public void send(String to, String id, String text) {
                sentAt.put(id, System.nanoTime());
                ws.sendText(chatJson(id, user, to, text), true).join();   // one send at a time per socket
            }
            public void close() { ws.sendClose(WebSocket.NORMAL_CLOSURE, "done"); }
        };
    }

    /** Is this frame the answer to our login? ("ack" with text "login ok", or an "error"). */
    static boolean handleLogin(String json, CompletableFuture<String> login) {
        String type = field(json, "type"), text = field(json, "text");
        if ("error".equals(type)) { login.complete("server said: " + text); return true; }
        if ("ack".equals(type) && "login ok".equals(text)) { login.complete("OK"); return true; }
        return false;
    }

    // ------------------------------------------------------------ HTTP + SSE (protocol 2)
    static Conn connectHttp(HttpClient hc, String user) {
        HttpRequest stream = HttpRequest.newBuilder(URI.create("http://" + HOST + STREAM_PATH + "?user=" + user))
                .header("Accept", "text/event-stream").GET().build();
        HttpResponse<Stream<String>> resp = hc.sendAsync(stream, HttpResponse.BodyHandlers.ofLines()).join();
        Thread.ofVirtual().start(() -> {              // read the never-ending SSE stream line by line
            try (Stream<String> lines = resp.body()) {
                lines.forEach(line -> { if (line.startsWith("data:")) handleIncoming(line.substring(5).trim(), user); });
            } catch (Exception e) { /* connection closed at the end of the test */ }
        });
        return new Conn() {
            public void send(String to, String id, String text) throws Exception {
                long t = System.nanoTime();
                sentAt.put(id, t);
                HttpRequest post = HttpRequest.newBuilder(URI.create("http://" + HOST + SEND_PATH))
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(chatJson(id, user, to, text))).build();
                HttpResponse<String> r = hc.send(post, HttpResponse.BodyHandlers.ofString());
                if (r.statusCode() / 100 == 2) ackNanos.add(System.nanoTime() - t); else errors.incrementAndGet();
            }
            public void close() { resp.body().close(); }
        };
    }

    // ------------------------------------------------------------ shared helpers
    static String chatJson(String id, String from, String to, String text) {
        return "{\"type\":\"chat\",\"id\":\"" + id + "\",\"from\":\"" + from + "\",\"to\":\"" + to
                + "\",\"text\":\"" + text + "\",\"time\":" + System.currentTimeMillis() + "}";
    }

    /** A JSON message arrived for client "me": count an ack or a delivery (or report a server error). */
    static void handleIncoming(String json, String me) {
        String type = field(json, "type");
        if ("error".equals(type)) {                   // e.g. "Login first", "Chat needs id, to and text"
            if (errors.incrementAndGet() <= 3) System.err.println("server error: " + field(json, "text"));
            return;
        }
        String id = field(json, "id");
        if (type == null || id == null) return;
        Long t0 = sentAt.get(id);
        if (t0 == null) return;
        long dt = System.nanoTime() - t0;
        if (type.equals("ack")) {
            ackNanos.add(dt);
        } else if (type.equals("chat") && !me.equals(field(json, "from"))) {
            if (delivered.add(id)) deliveryNanos.add(dt); else dups.incrementAndGet();   // same id twice = duplicate
        }
    }

    static String field(String json, String name) {
        Matcher m = Pattern.compile("\"" + name + "\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(json);
        return m.find() ? m.group(1) : null;
    }
    static double[] toMs(List<Long> nanos) {
        synchronized (nanos) { return nanos.stream().mapToDouble(n -> n / 1e6).sorted().toArray(); }
    }
    static double avg(double[] a) { return a.length == 0 ? Double.NaN : Arrays.stream(a).average().orElse(Double.NaN); }
    static double pct(double[] a, double p) {
        if (a.length == 0) return Double.NaN;
        return a[Math.max(0, (int) Math.ceil(p * a.length) - 1)];
    }
}
