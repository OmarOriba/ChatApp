package com.example.chatapp.model;

/**
 * Published by MessageService (Member 3) AFTER a NEW message has been stored.
 * Both doors listen for it:  ChatHandler (WebSocket users)  and  MessageController (SSE users).
 * -> one message, delivered to every protocol, and MessageService knows nothing about WebSocket/HTTP.
 *
 * In MessageService:   publisher.publishEvent(new MessageSavedEvent(saved));
 *                      (inject:  private final ApplicationEventPublisher publisher;)
 * In a listener:       @EventListener public void onSaved(MessageSavedEvent e) { ... e.message() ... }
 *
 * Do NOT publish it for a duplicate id (already stored) - that is how we avoid duplicate delivery.
 */
public record MessageSavedEvent(Message message) { }
