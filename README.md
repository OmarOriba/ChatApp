# GUC Chat - CSEN 503 Project (Winter 2026)
Team: Omar, Abdelhamid, ____, ____  |  TA: ____  |  Repo: ____

> Each member writes THEIR OWN section (bullets, not paragraphs). Whole file must print to <= 3 pages, 11-12 pt.

## 1. Architecture overview  (Member 2: add diagram)
- ...

## 2. Network / link layer  (Member 1)
- Wi-Fi LAN, IPv4 from DHCP, server binds 0.0.0.0:8080, phones open http://<laptop-ip>:8080

## 3. Transport layer and reliability  (Member 1)
- TCP, WebSocket, ack, ids, closed sockets

## 4. Application layer  (Member 1 + 4)
### Protocol 1 - JSON over WebSocket  (Member 1)
- message types table
### Protocol 2 - HTTP REST + SSE  (Member 4)
- Second application-layer protocol: HTTP, as REST endpoints plus Server-Sent Events (SSE). It uses the same JSON message as the WebSocket protocol.
- Both protocols call the same MessageService, so saving, de-duplication, sequence numbers and sync are written once.

| Endpoint | What it does |
|---|---|
| `POST /api/messages` | Send a message. The response is the ack: `{type, id, seq}` |
| `GET /api/messages?user=U&after=N` | Fetch everything user U missed (seq greater than N) |
| `GET /api/stream?user=U` | SSE: the server keeps one connection open and pushes new messages |

- No duplicates: sending the same message `id` again returns the same `seq` and nothing is delivered twice.
- No loss: if the ack never arrives, the client re-sends the same `id`, which is safe because of the duplicate check.
- Offline sync: when the page uses `EventSource`, the browser reconnects by itself and sends `Last-Event-ID` (the last `seq` it got). The server replays everything after it.
- Difference from WebSocket: HTTP sends a request and waits for a response (with headers each time) and needs an extra open connection for receiving. WebSocket keeps one connection for both directions.
- Full endpoint description: see docs/PROTOCOL-http.md.

## 4a. Accounts, storage and offline sync  (Member 3)
- `POST /api/users` registers a username. Passwords are stored as BCrypt hashes; usernames are normalized to lowercase and must be unique.
- H2 stores users and chat messages in `./data/chatapp`, so both survive server restarts. Hibernate creates or updates the schema on startup.
- Each message gets a database-generated, persistent `seq`. Re-sending a client `id` returns the existing message and does not publish another delivery event.
- `GET /api/messages?user=U&after=N` reads missed messages from the database. SSE reconnects replay messages after `Last-Event-ID`, so offline clients can catch up after reconnect or restart.
- Registration request: `{"username":"omar","password":"at-least-8-chars"}`. Success returns `201 {"username":"omar"}`; invalid input returns 400 and an existing username returns 409.

## 5. Extra features
- Registration + persistent database + offline sync (Member 3)
- Group chat (Member 1)

## 6. Monitoring  (Member 4)
- `GET /stats` returns live numbers as JSON, and `stats.html` shows them as cards that refresh every second.
- Numbers shown: active WebSocket connections, active SSE connections, peak connections, total connections ever, total messages, and messages per second.
- Counters use `AtomicInteger` and `AtomicLong`, because many client threads update the same object at the same time and a normal `count++` can lose updates.
- Messages per second is calculated over a sliding 10-second window of message timestamps.

## 7. Performance  (Member 4, with everyone)
- Tool: `perf/LoadTestClient.java` opens N fake clients that send messages in a ring and measures ack latency, delivery latency, lost messages and duplicates. All clients run in one program, so they share one clock.
- Setup: Lenovo laptop (Intel Core i5-7200U), home Wi-Fi. The server and the tool ran on the same laptop (localhost), so the numbers do not include Wi-Fi delay.
- Storage during these runs: in-memory (no database), so the numbers do not include database cost.
- Method: each test was run 3 times and the middle run (by delivery average) is reported.
- HTTP results (middle of 3 runs):

| Clients | Messages | Delivery avg ms | Delivery p95 ms | Lost | Dup |
|---|---|---|---|---|---|
| 5 | 200 | 24.91 | 110.98 | 0 | 0 |
| 20 | 400 | 28.67 | 53.53 | 0 | 0 |

- A typical message is fast (median about 6-7 ms). The averages are similar for 5 and 20 clients, so there is no clear slowdown with more clients in these runs.
- The slow tail (p95, max) changes a lot between runs of the same test, so we report the middle of 3 runs.
- The reported performance runs used the earlier in-memory implementation; database-backed comparisons have not been measured yet. Full data is in `perf/results.md`.

## 8. How to run + who did what  (everyone)
- JDK 21, `./mvnw spring-boot:run`, open http://<ip>:8080
- Member 4: HTTP protocol (REST + SSE), /stats monitoring, load-test tool and performance measurements, repo setup (.gitignore, folders, README skeleton).
- Member 3: user registration, BCrypt password hashing, file-backed H2 persistence for users/messages, database-assigned message sequence numbers, duplicate-safe message save, and database-backed history/offline sync.
