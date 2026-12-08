package com.example.chatapp.service;

import com.example.chatapp.model.Message;
import com.example.chatapp.model.MessageSavedEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * STAND-IN (temporary, in memory only) - the real MessageService is Member 3's (with the database).
 * It has the SAME method signatures, so MessageController compiles and runs against it.
 * DO NOT COMMIT this file if Member 3 already pushed service/MessageService.java.
 *
 *   save(m)            -> if m.id was seen before: return the OLD message (no duplicate, no event)
 *                         else: give it the next seq, store it, publish MessageSavedEvent, return it
 *   findAfter(user, s) -> messages with seq > s that were sent to or by this user (groups: later)
 */
@Service
public class MessageService {

    private final ApplicationEventPublisher publisher;
    private final List<Message> all = new ArrayList<>();      // index 0 has seq 1
    private final java.util.Map<String, Message> byId = new java.util.HashMap<>();

    public MessageService(ApplicationEventPublisher publisher) {
        this.publisher = publisher;
    }

    public synchronized Message save(Message m) {
        Message existing = byId.get(m.getId());
        if (existing != null) return existing;                 // duplicate id: nothing new happens
        m.setSeq(all.size() + 1L);
        all.add(m);
        byId.put(m.getId(), m);
        publisher.publishEvent(new MessageSavedEvent(m));     // NEW message only
        return m;
    }

    public synchronized List<Message> findAfter(String user, long seq) {
        List<Message> out = new ArrayList<>();
        for (Message m : all) {
            if (m.getSeq() > seq && (user.equals(m.getTo()) || user.equals(m.getFrom()))) out.add(m);
        }
        return out;
    }
}
