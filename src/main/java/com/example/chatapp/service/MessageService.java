package com.example.chatapp.service;

import com.example.chatapp.model.Message;
import com.example.chatapp.model.MessageSavedEvent;
import com.example.chatapp.repository.MessageRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;

/** Durable message storage, idempotent retries, persistent sequence numbers, and history sync. */
@Service
public class MessageService {
    private final ApplicationEventPublisher publisher;
    private final MessageRepository messages;

    public MessageService(ApplicationEventPublisher publisher, MessageRepository messages) {
        this.publisher = publisher;
        this.messages = messages;
    }

    @Transactional
    public synchronized Message save(Message message) {
        Message previous = messages.findById(message.getId()).orElse(null);
        if (previous != null) return previous;

        Message saved = messages.saveAndFlush(message);
        // Deliver only after the database commit, and never deliver an idempotent retry twice.
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                publisher.publishEvent(new MessageSavedEvent(saved));
            }
        });
        return saved;
    }

    @Transactional(readOnly = true)
    public List<Message> findAfter(String user, long seq) {
        return messages.findConversationMessagesAfter(user, seq);
    }
}
