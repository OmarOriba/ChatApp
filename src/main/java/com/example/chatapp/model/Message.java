package com.example.chatapp.model;

import com.fasterxml.jackson.annotation.JsonInclude;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Message protocol object and durable chat-message entity. */
@JsonInclude(JsonInclude.Include.NON_NULL)
@Entity
@Table(name = "chat_messages")
public class Message {

    private String type = "chat";

    @Column(nullable = false, unique = true, updatable = false)
    private String id;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long seq;

    @Column(name = "sender", nullable = false)
    private String from;

    @Column(name = "recipient", nullable = false)
    private String to;

    @Column(nullable = false, length = 10000)
    private String text;

    @Column(nullable = false)
    private Long time;

    // Sent is the initial state; direct-message recipients can advance it to delivered/read.
    private String deliveryStatus = "sent";

    public Message() { }

    public String getType() { return type; }
    public void setType(String type) { this.type = type; }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public Long getSeq() { return seq; }
    public void setSeq(Long seq) { this.seq = seq; }

    public String getFrom() { return from; }
    public void setFrom(String from) { this.from = from; }

    public String getTo() { return to; }
    public void setTo(String to) { this.to = to; }

    public String getText() { return text; }
    public void setText(String text) { this.text = text; }

    public Long getTime() { return time; }
    public void setTime(Long time) { this.time = time; }

    public String getDeliveryStatus() { return deliveryStatus; }
    public void setDeliveryStatus(String deliveryStatus) { this.deliveryStatus = deliveryStatus; }
}
