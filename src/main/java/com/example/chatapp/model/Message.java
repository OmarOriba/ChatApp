package com.example.chatapp.model;

/**
 * STAND-IN (temporary) - the real Message class is Member 1's (and Member 3 adds the database annotations).
 * Same fields as docs/PROTOCOL.md: type, id, seq, from, to, text, time.
 * Plain getters/setters: Spring turns JSON into this object and back automatically.
 * DO NOT COMMIT this file if Member 1 already pushed model/Message.java.
 */
public class Message {
    private String type = "chat";
    private String id;
    private long seq;
    private String from;
    private String to;
    private String text;
    private long time;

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
