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

        // Clients cannot choose the initial state or mark their own messages read.
        message.setDeliveryStatus("sent");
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

    /** Records a recipient's delivered/read receipt for a direct message, never moving status backwards. */
    @Transactional
    public synchronized Message recordReceipt(String id, String recipient, String requestedStatus) {
        Message message = messages.findById(id).orElse(null);
        if (message == null || message.getTo() == null || message.getTo().startsWith("group:")
                || !message.getTo().equals(recipient)) {
            return null;
        }

        int currentRank = receiptRank(message.getDeliveryStatus());
        int requestedRank = receiptRank(requestedStatus);
        if (requestedRank < 1 || requestedRank <= currentRank) {
            return message;
        }
        message.setDeliveryStatus(requestedStatus);
        return messages.saveAndFlush(message);
    }

    private int receiptRank(String status) {
        if ("read".equals(status)) return 2;
        if ("delivered".equals(status)) return 1;
        return 0;
    }

    @Transactional(readOnly = true)
    public List<Message> findAfter(String user, long seq) {
        return messages.findConversationMessagesAfter(user, seq);
    }
}
