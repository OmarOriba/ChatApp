package com.example.chatapp.model;

import com.fasterxml.jackson.annotation.JsonInclude;

// Fields that are null are left out of the JSON (an ack only needs type, id, seq)
@JsonInclude(JsonInclude.Include.NON_NULL)
public class Message {

    private String type;   // login, join, chat, ack, sync, history, ping, pong, error
    private String id;     // unique id made by the sender (UUID), used to remove duplicates
    private Long seq;      // increasing number assigned by the server
    private String from;   // sender username
    private String to;     // a username, or group:NAME
    private String text;   // the message text
    private Long time;     // send time in milliseconds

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
}