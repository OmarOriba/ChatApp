package com.example.chatapp.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A chat message stored durably; seq is assigned once by the database. */
@Entity
@Table(name = "chat_messages")
public class Message {
    private String type = "chat";

    @Column(nullable = false, unique = true, updatable = false)
    private String id;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private long seq;

    @Column(name = "sender", nullable = false)
    private String from;

    @Column(name = "recipient", nullable = false)
    private String to;

    @Column(nullable = false, length = 10000)
    private String text;

    @Column(nullable = false)
    private long time;

    public Message() { }

    public String getType() { return type; }
    public void setType(String type) { this.type = type; }
    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public long getSeq() { return seq; }
    public void setSeq(long seq) { this.seq = seq; }
    public String getFrom() { return from; }
    public void setFrom(String from) { this.from = from; }
    public String getTo() { return to; }
    public void setTo(String to) { this.to = to; }
    public String getText() { return text; }
    public void setText(String text) { this.text = text; }
    public long getTime() { return time; }
    public void setTime(long time) { this.time = time; }
}
