package com.example.chatapp.controller;

import com.example.chatapp.model.Message;
import com.example.chatapp.model.MessageSavedEvent;
import com.example.chatapp.service.MessageService;
import com.example.chatapp.service.StatsService;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * PROTOCOL 2 - HTTP (owner: Member 4).
 *
 *   POST /api/messages            send a message          -> {"type":"ack","id":...,"seq":...}
 *   GET  /api/messages?user=U&after=N   fetch what U missed (seq > N)  -> JSON list   (sync / history)
 *   GET  /api/stream?user=U       Server-Sent Events: server PUSHES new messages to U
 *
 * Same brain as the WebSocket door: everything goes through MessageService
 * (save + de-duplicate + seq numbers + sync), so the logic is written only once.
 *
 * ASSUMED signatures (agree with Member 3 on Day 1, adapt if they differ):
 *     Message save(Message m)                       // returns the stored message (the OLD one if id repeated)
 *     List<Message> findAfter(String user, long seq)
 */
@RestController
@RequestMapping("/api")
public class MessageController {

    private final MessageService messageService;
    private final StatsService stats;

    /** username -> that user's open SSE connections (one user can have several devices). */
    private final Map<String, List<SseEmitter>> emitters = new ConcurrentHashMap<>();

    public MessageController(MessageService messageService, StatsService stats) {
        this.messageService = messageService;
        this.stats = stats;
    }

    // ------------------------------------------------------------------ send
    @PostMapping("/messages")
    public Map<String, Object> send(@RequestBody Message m) {
        if (isBlank(m.getId()) || isBlank(m.getFrom()) || isBlank(m.getTo()) || isBlank(m.getText())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "id, from, to and text are required");
        }
        Message saved = messageService.save(m);   // dedup + seq happen inside; delivery happens via the event below
        stats.messageHandled();
        // The HTTP response IS the ack. A client that did not get it simply re-sends the same id: safe.
        return Map.of("type", "ack", "id", saved.getId(), "seq", saved.getSeq());
    }

    // ------------------------------------------------------------------ fetch (sync / history)
    @GetMapping("/messages")
    public List<Message> after(@RequestParam String user, @RequestParam(defaultValue = "0") long after) {
        return messageService.findAfter(user, after);
    }

    // ------------------------------------------------------------------ live push (SSE)
    /**
     * The browser's EventSource keeps this request open. When the connection drops it reconnects BY ITSELF
     * and sends the header "Last-Event-ID" = the seq of the last event it got -> we replay what it missed.
     * That is offline sync for the HTTP protocol, for free.
     */
    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@RequestParam String user,
                             @RequestParam(required = false) Long after,
                             @RequestHeader(value = "Last-Event-ID", required = false) Long lastEventId) {
        SseEmitter emitter = new SseEmitter(0L);              // 0 = never time out
        emitters.computeIfAbsent(user, k -> new CopyOnWriteArrayList<>()).add(emitter);
        stats.sseOpened();

        // completion / timeout / error can ALL fire for one emitter -> make sure we clean up only once
        AtomicBoolean cleaned = new AtomicBoolean(false);
        Runnable cleanup = () -> {
            if (cleaned.compareAndSet(false, true)) {
                List<SseEmitter> list = emitters.get(user);
                if (list != null) list.remove(emitter);
                stats.sseClosed();
            }
        };
        emitter.onCompletion(cleanup);
        emitter.onTimeout(cleanup);
        emitter.onError(t -> cleanup.run());

        try {
            emitter.send(SseEmitter.event().comment("connected"));   // flushes the headers right away
        } catch (IOException e) {
            emitter.completeWithError(e);
            return emitter;
        }

        // catch-up: header (automatic reconnect) wins over the ?after= parameter; neither -> no replay
        Long since = lastEventId != null ? lastEventId : after;
        if (since != null) {
            for (Message missed : messageService.findAfter(user, since)) push(emitter, missed);
        }
        return emitter;
    }

    // ------------------------------------------------------------------ delivery (called by Spring)
    /** MessageService published "a NEW message was stored" -> push it to every SSE connection of the recipients. */
    @EventListener
    public void onSaved(MessageSavedEvent event) {
        Message m = event.message();
        for (String user : recipientsOf(m)) {
            for (SseEmitter emitter : emitters.getOrDefault(user, List.of())) {
                push(emitter, m);
            }
        }
    }

    /** Who should receive this message? The recipient AND the sender (so the sender's other devices see it too). */
    private List<String> recipientsOf(Message m) {
        // TODO (after GroupService exists): if m.getTo().startsWith("group:") return groupService.membersOf(...)
        return List.of(m.getTo(), m.getFrom());
    }

    private void push(SseEmitter emitter, Message m) {
        try {
            // one thread at a time per emitter: SseEmitter is not safe for concurrent send()
            synchronized (emitter) {
                emitter.send(SseEmitter.event()
                        .id(String.valueOf(m.getSeq()))     // becomes Last-Event-ID on reconnect
                        .name("chat")                       // browser: es.addEventListener('chat', ...)
                        .data(m, MediaType.APPLICATION_JSON));
            }
        } catch (Exception ex) {
            emitter.completeWithError(ex);                  // broken connection: drop only THIS one
        }
    }

    private static boolean isBlank(String s) { return s == null || s.isBlank(); }
}
