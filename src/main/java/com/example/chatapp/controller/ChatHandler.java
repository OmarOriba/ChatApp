package com.example.chatapp.controller;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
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
import com.example.chatapp.service.GroupService;
import com.example.chatapp.service.MessageService;
import com.example.chatapp.service.RegistrationService;
import com.example.chatapp.service.StatsService;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/** WebSocket endpoint for the JSON real-time chat protocol. */
@Component
public class ChatHandler extends TextWebSocketHandler {

    private static final String USER_ATTRIBUTE = "user";

    private final JsonMapper mapper;
    private final MessageService messageService;
    private final GroupService groupService;
    private final RegistrationService registrationService;
    private final StatsService stats;

    // username -> all open connections belonging to that user
    private final Map<String, Set<WebSocketSession>> userSessions = new ConcurrentHashMap<>();

    // Makes connectionClosed() idempotent if both an error and close callback arrive.
    private final Set<String> countedSessions = ConcurrentHashMap.newKeySet();

    public ChatHandler(JsonMapper mapper, MessageService messageService,
                       GroupService groupService, RegistrationService registrationService,
                       StatsService stats) {
        this.mapper = mapper;
        this.messageService = messageService;
        this.groupService = groupService;
        this.registrationService = registrationService;
        this.stats = stats;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        if (countedSessions.add(session.getId())) {
            stats.connectionOpened();
        }
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage textMessage) {
        final Message message;
        try {
            message = mapper.readValue(textMessage.getPayload(), Message.class);
        } catch (JacksonException exception) {
            sendError(session, "Bad JSON");
            return;
        }

        if (message == null || message.getType() == null || message.getType().isBlank()) {
            sendError(session, "Missing message type");
            return;
        }

        switch (message.getType().trim().toLowerCase(Locale.ROOT)) {
            case "login" -> handleLogin(session, textMessage.getPayload());
            case "join" -> handleJoin(session, message);
            case "invite" -> handleInvite(session, message);
            case "leave" -> handleLeave(session, message);
            case "chat" -> handleChat(session, message);
            case "receipt" -> handleReceipt(session, message);
            case "sync" -> handleSync(session, message);
            case "ping" -> sendControl(session, "pong", null, null, null);
            default -> sendError(session, "Unknown type: " + message.getType());
        }
    }

    private void handleLogin(WebSocketSession session, String payload) {
        final LoginCredentials credentials;
        try {
            credentials = mapper.readValue(payload, LoginCredentials.class);
        } catch (JacksonException exception) {
            sendError(session, "Invalid login request");
            return;
        }

        String requestedUsername = credentials.from() == null ? "" : credentials.from().trim();
        String username = registrationService.authenticate(requestedUsername, credentials.password())
                .map(account -> account.getUsername())
                .orElse(null);
        if (username == null) {
            sendError(session, "Invalid username or password");
            return;
        }

        Object previous = session.getAttributes().put(USER_ATTRIBUTE, username);
        if (previous instanceof String oldUsername && !oldUsername.equals(username)) {
            removeFromUser(oldUsername, session);
        }
        userSessions.computeIfAbsent(username, ignored -> ConcurrentHashMap.newKeySet()).add(session);
        sendControl(session, "ack", null, null, "login ok");
        try {
            sendControl(session, "groupList", null, null,
                    mapper.writeValueAsString(groupService.groupsFor(username)));
        } catch (JacksonException exception) {
            sendError(session, "Could not load your groups");
        }
    }

    private record LoginCredentials(String from, String password) { }

    private void handleJoin(WebSocketSession session, Message message) {
        String username = loggedInUser(session);
        if (username == null) {
            sendError(session, "Login first");
            return;
        }

        String group = GroupService.normalizeGroupName(message.getTo());
        if (group == null) {
            sendError(session, "Join needs a group name in the to field");
            return;
        }

        groupService.join(group, username);
        sendControl(session, "ack", null, "group:" + group, "joined");
    }

    private void handleInvite(WebSocketSession session, Message message) {
        String inviter = loggedInUser(session);
        String group = GroupService.normalizeGroupName(message.getTo());
        String invitee = message.getText() == null ? "" : message.getText().trim().toLowerCase(Locale.ROOT);
        if (inviter == null) { sendError(session, "Login first"); return; }
        if (group == null || !groupService.isMember(group, inviter)) { sendError(session, "You must be in the group to invite people"); return; }
        if (!registrationService.isRegistered(invitee)) { sendError(session, "No WhatUp! account found for " + invitee); return; }
        groupService.join(group, invitee);
        Message invitation = new Message();
        invitation.setType("groupInvite");
        invitation.setTo("group:" + group);
        invitation.setText(group);
        for (WebSocketSession target : userSessions.getOrDefault(invitee, Set.of())) send(target, invitation);
        sendControl(session, "ack", null, "group:" + group, "invited " + invitee);
    }

    private void handleLeave(WebSocketSession session, Message message) {
        String username = loggedInUser(session);
        String group = GroupService.normalizeGroupName(message.getTo());
        if (username == null) { sendError(session, "Login first"); return; }
        if (group == null || !groupService.leave(group, username)) { sendError(session, "You are not a member of that group"); return; }
        Message removed = new Message();
        removed.setType("groupRemoved");
        removed.setTo("group:" + group);
        for (WebSocketSession memberSession : userSessions.getOrDefault(username, Set.of())) send(memberSession, removed);
    }

    private void handleChat(WebSocketSession session, Message message) {
        String username = loggedInUser(session);
        if (username == null) {
            sendError(session, "Login first");
            return;
        }
        if (message.getId() == null || message.getId().isBlank()
                || message.getTo() == null || message.getTo().isBlank()
                || message.getText() == null) {
            sendError(session, "Chat needs id, to and text");
            return;
        }

        String recipient = message.getTo().trim();
        if (recipient.startsWith("group:")) {
            String group = GroupService.normalizeGroupName(recipient);
            if (group == null || !groupService.isMember(group, username)) {
                sendError(session, "Join the group before sending messages to it");
                return;
            }
            message.setTo("group:" + group);
        } else {
            message.setTo(recipient);
        }

        // The logged-in socket identity is authoritative; do not trust the client's from field.
        message.setFrom(username);
        if (message.getTime() == null) {
            message.setTime(System.currentTimeMillis());
        }

        // MessageService assigns seq, stores only new ids, and publishes an event only for new messages.
        Message saved = messageService.save(message);
        // This counts accepted WebSocket chat requests, including idempotent retries.
        stats.messageHandled();
        sendAck(session, saved.getId(), saved.getSeq());
    }

    private void handleReceipt(WebSocketSession session, Message receipt) {
        String recipient = loggedInUser(session);
        if (recipient == null) {
            sendError(session, "Login first");
            return;
        }
        String status = receipt.getText() == null ? "" : receipt.getText().trim().toLowerCase(Locale.ROOT);
        if (receipt.getId() == null || receipt.getId().isBlank()
                || (!status.equals("delivered") && !status.equals("read"))) {
            sendError(session, "Receipt needs a message id and delivered/read status");
            return;
        }

        Message saved = messageService.recordReceipt(receipt.getId(), recipient, status);
        if (saved == null) {
            sendError(session, "Receipt does not match a direct message for this account");
            return;
        }

        Message update = new Message();
        update.setType("receipt");
        update.setId(saved.getId());
        update.setFrom(recipient);
        update.setTo(saved.getFrom());
        update.setText(saved.getDeliveryStatus() == null ? "sent" : saved.getDeliveryStatus());
        for (WebSocketSession senderSession : userSessions.getOrDefault(saved.getFrom(), Set.of())) {
            send(senderSession, update);
        }
    }

    private void handleSync(WebSocketSession session, Message request) {
        String username = loggedInUser(session);
        if (username == null) {
            sendError(session, "Login before requesting sync");
            return;
        }

        long after = request.getSeq() == null ? 0L : Math.max(0L, request.getSeq());
        Map<String, Message> uniqueMissed = new LinkedHashMap<>();

        // Direct messages and messages sent by this user's other devices.
        for (Message message : messageService.findAfter(username, after)) {
            uniqueMissed.put(message.getId(), message);
        }

        // The current MessageService API can also query messages addressed to each joined group.
        for (String group : groupService.groupsFor(username)) {
            for (Message message : messageService.findAfter("group:" + group, after)) {
                uniqueMissed.put(message.getId(), message);
            }
        }

        List<Message> missed = new ArrayList<>(uniqueMissed.values());
        missed.sort(Comparator.comparing(Message::getSeq));
        long lastSequence = after;
        for (Message message : missed) {
            send(session, message);
            if (message.getSeq() != null) {
                lastSequence = Math.max(lastSequence, message.getSeq());
            }
        }
        sendControl(session, "history", null, null, null, lastSequence);
    }

    /** Called for a newly saved message from either WebSocket or HTTP/SSE. */
    @EventListener
    public void onSaved(MessageSavedEvent event) {
        Message message = event.message();
        Set<WebSocketSession> recipients = ConcurrentHashMap.newKeySet();
        String address = message.getTo();

        if (address != null && address.startsWith("group:")) {
            for (String member : groupService.membersOf(address)) {
                addUserSessions(recipients, member);
            }
        } else if (address != null) {
            addUserSessions(recipients, address);
        }

        // Deliver to the sender's other devices as well; the sending socket can deduplicate by id.
        if (message.getFrom() != null) {
            addUserSessions(recipients, message.getFrom());
        }
        for (WebSocketSession recipient : recipients) {
            send(recipient, message);
        }
    }

    private void addUserSessions(Set<WebSocketSession> recipients, String username) {
        Set<WebSocketSession> sessions = userSessions.get(username);
        if (sessions != null) {
            recipients.addAll(sessions);
        }
    }

    private String loggedInUser(WebSocketSession session) {
        Object username = session.getAttributes().get(USER_ATTRIBUTE);
        return username instanceof String value ? value : null;
    }

    private void sendAck(WebSocketSession session, String id, Long sequence) {
        sendControl(session, "ack", id, null, null, sequence);
    }

    private void sendError(WebSocketSession session, String text) {
        sendControl(session, "error", null, null, text);
    }

    private void sendControl(WebSocketSession session, String type, String id, String to, String text) {
        sendControl(session, type, id, to, text, null);
    }

    private void sendControl(WebSocketSession session, String type, String id,
                             String to, String text, Long sequence) {
        Message response = new Message();
        response.setType(type);
        response.setId(id);
        response.setTo(to);
        response.setText(text);
        response.setSeq(sequence);
        response.setDeliveryStatus(null);
        send(session, response);
    }

    /** The only socket-send path; isolates a broken connection from every other client. */
    private void send(WebSocketSession session, Message message) {
        if (session == null || !session.isOpen()) {
            return;
        }
        try {
            String json = mapper.writeValueAsString(message);
            synchronized (session) {
                if (session.isOpen()) {
                    session.sendMessage(new TextMessage(json));
                }
            }
        } catch (Exception exception) {
            removeSession(session);
            closeQuietly(session);
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        removeSession(session);
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        removeSession(session);
        closeQuietly(session);
    }

    private void removeSession(WebSocketSession session) {
        Object username = session.getAttributes().get(USER_ATTRIBUTE);
        if (username instanceof String value) {
            removeFromUser(value, session);
        }
        if (countedSessions.remove(session.getId())) {
            stats.connectionClosed();
        }
    }

    private void removeFromUser(String username, WebSocketSession session) {
        userSessions.computeIfPresent(username, (ignored, sessions) -> {
            sessions.remove(session);
            return sessions.isEmpty() ? null : sessions;
        });
    }

    private void closeQuietly(WebSocketSession session) {
        try {
            if (session.isOpen()) {
                session.close();
            }
        } catch (Exception ignored) {
            // A failed close is harmless; the session has already been removed from routing.
        }
    }
}
