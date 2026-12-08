package com.example.chatapp.controller;

import java.io.IOException;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import com.example.chatapp.model.Message;
import com.example.chatapp.model.MessageSavedEvent;
import com.example.chatapp.service.MessageService;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

@Component
public class ChatHandler extends TextWebSocketHandler {

    private final JsonMapper mapper;                 // turns JSON text into objects and back
    private final MessageService messageService;     // saves messages, gives them a seq

    // username -> all open connections of that user (one user can have several devices)
    private final Map<String, Set<WebSocketSession>> userSessions = new ConcurrentHashMap<>();

    public ChatHandler(JsonMapper mapper, MessageService messageService) {
        this.mapper = mapper;
        this.messageService = messageService;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        System.out.println("Client connected: " + session.getId());
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage textMessage) {
        Message msg;
        try {
            msg = mapper.readValue(textMessage.getPayload(), Message.class);
        } catch (JacksonException e) {
            sendError(session, "Bad JSON");
            return;
        }
        if (msg.getType() == null) {
            sendError(session, "Missing type");
            return;
        }
        switch (msg.getType()) {
            case "login" -> handleLogin(session, msg);
            case "chat" -> handleChat(session, msg);
            default -> sendError(session, "Unknown type: " + msg.getType());
        }
    }

    private void handleLogin(WebSocketSession session, Message msg) {
        String user = msg.getFrom();
        if (user == null || user.isBlank()) {
            sendError(session, "Login needs a username");
            return;
        }
        session.getAttributes().put("user", user);
        userSessions.computeIfAbsent(user, k -> ConcurrentHashMap.newKeySet()).add(session);
        System.out.println(user + " logged in. Users online: " + userSessions.size());

        Message ok = new Message();
        ok.setType("ack");
        ok.setText("login ok");
        send(session, ok);
    }

    private void handleChat(WebSocketSession session, Message msg) {
        Object user = session.getAttributes().get("user");
        if (user == null) {
            sendError(session, "Login first");
            return;
        }
        if (msg.getId() == null || msg.getTo() == null || msg.getText() == null) {
            sendError(session, "Chat needs id, to and text");
            return;
        }
        msg.setFrom((String) user);          // never trust the sender name sent by the client
        if (msg.getTime() == null) {
            msg.setTime(System.currentTimeMillis());
        }

        // New message: gets a seq and the service announces a MessageSavedEvent.
        // Duplicate id: the service returns the OLD message and announces nothing.
        Message saved = messageService.save(msg);
        sendAck(session, saved.getId(), saved.getSeq());
    }

    // Runs whenever the service announces a NEW saved message (from any protocol)
    @EventListener
    public void onSaved(MessageSavedEvent event) {
        Message msg = event.message();
        sendToUser(msg.getTo(), msg);
    }

    private void sendToUser(String user, Message msg) {
        Set<WebSocketSession> sessions = userSessions.get(user);
        if (sessions == null) {
            return;   // offline: the message is stored and will be sent when they sync
        }
        for (WebSocketSession s : sessions) {
            if (s.isOpen()) {
                send(s, msg);
            }
        }
    }

    private void sendAck(WebSocketSession session, String id, long seq) {
        Message ack = new Message();
        ack.setType("ack");
        ack.setId(id);
        ack.setSeq(seq);
        send(session, ack);
    }

    private void sendError(WebSocketSession session, String text) {
        Message err = new Message();
        err.setType("error");
        err.setText(text);
        send(session, err);
    }

    // The ONE place that sends. It never throws, so one broken client cannot hurt the others.
    private void send(WebSocketSession session, Message msg) {
        try {
            String json = mapper.writeValueAsString(msg);
            synchronized (session) {                    // one send at a time per connection
                session.sendMessage(new TextMessage(json));
            }
        } catch (IOException | JacksonException e) {
            System.out.println("Send failed: " + e.getMessage());
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        removeSession(session);
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        removeSession(session);
    }

    private void removeSession(WebSocketSession session) {
        Object user = session.getAttributes().get("user");
        if (user != null) {
            userSessions.computeIfPresent((String) user, (k, set) -> {
                set.remove(session);
                return set.isEmpty() ? null : set;   // returning null removes the user entry
            });
        }
        System.out.println("Client left: " + session.getId());
    }
}