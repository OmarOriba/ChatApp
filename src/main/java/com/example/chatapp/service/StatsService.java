package com.example.chatapp.service;

import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * StatsService - live numbers for monitoring (owner: Member 4).
 *
 * WHY thread-safe types? Spring creates ONE StatsService (a "singleton") and many client threads
 * call it at the same time. A plain "int count++" can lose updates when two threads hit it together.
 * AtomicInteger / AtomicLong make "+1" safe without locks.
 *
 * Who calls what:
 *   ChatHandler (Member 1)      -> connectionOpened(), connectionClosed(), messageHandled()
 *   MessageController (Member 4)-> sseOpened(), sseClosed(), messageHandled()
 *   StatsController (Member 4)  -> snapshot()
 */
@Service
public class StatsService {

    private final long startedAt = System.currentTimeMillis();

    private final AtomicInteger activeWebSockets = new AtomicInteger();
    private final AtomicInteger activeSse = new AtomicInteger();
    private final AtomicInteger peakConnections = new AtomicInteger();
    private final AtomicLong totalConnections = new AtomicLong();
    private final AtomicLong totalMessages = new AtomicLong();

    /** Timestamps (ms) of recently handled messages -> used for "messages per second". */
    private final ConcurrentLinkedQueue<Long> recent = new ConcurrentLinkedQueue<>();
    private static final long WINDOW_MS = 10_000;

    // ---- called by the WebSocket side (Member 1) ----
    public void connectionOpened() { activeWebSockets.incrementAndGet(); totalConnections.incrementAndGet(); updatePeak(); }
    public void connectionClosed() { activeWebSockets.decrementAndGet(); }

    // ---- called by the HTTP/SSE side (Member 4) ----
    public void sseOpened() { activeSse.incrementAndGet(); totalConnections.incrementAndGet(); updatePeak(); }
    public void sseClosed() { activeSse.decrementAndGet(); }

    /** Call once for every chat message the server accepts (either protocol). */
    public void messageHandled() {
        totalMessages.incrementAndGet();
        recent.add(System.currentTimeMillis());
    }

    private void updatePeak() {
        int now = activeWebSockets.get() + activeSse.get();
        peakConnections.accumulateAndGet(now, Math::max);
    }

    /** Everything the /stats page shows. */
    public Map<String, Object> snapshot() {
        long now = System.currentTimeMillis();
        // throw away timestamps older than the 10-second window
        Long head;
        while ((head = recent.peek()) != null && now - head > WINDOW_MS) {
            recent.poll();
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("uptimeSeconds", (now - startedAt) / 1000);
        m.put("activeWebSocketConnections", activeWebSockets.get());
        m.put("activeSseConnections", activeSse.get());
        m.put("peakConnections", peakConnections.get());
        m.put("totalConnectionsEver", totalConnections.get());
        m.put("totalMessages", totalMessages.get());
        m.put("messagesPerSecond", Math.round(recent.size() * 100.0 / (WINDOW_MS / 1000.0)) / 100.0);
        return m;
    }
}
