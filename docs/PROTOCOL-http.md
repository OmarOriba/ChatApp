## Protocol 2 - HTTP (REST + Server-Sent Events)   (owner: Member 4)

Same `Message` JSON as protocol 1: `{type,id,seq,from,to,text,time}`. Everything goes through `MessageService`.

| What | Request | Response |
|---|---|---|
| Send | `POST /api/messages`  body = Message JSON | `{"type":"ack","id":"...","seq":42}`  (400 if id/from/to/text missing) |
| Fetch missed / history | `GET /api/messages?user=NAME&after=SEQ` | JSON array of Messages with seq > SEQ |
| Live push | `GET /api/stream?user=NAME[&after=SEQ]` (SSE) | stream of events `id: <seq>`, `event: chat`, `data: <Message JSON>` |
| Monitoring | `GET /stats` | JSON counters |

Rules
- **No duplicates:** re-sending the same `id` returns the same `seq` and is NOT delivered again.
- **No loss:** if the POST response never arrives, the client re-sends the same `id`.
- **Offline sync:** the browser's `EventSource` reconnects by itself and sends `Last-Event-ID` (= last seq); the server replays everything after it. First connect: pass `?after=SEQ` (or fetch history with GET first).
- The sender's own message also arrives on its stream (so its other devices see it): the page ignores ids it already shows.

WebSocket vs HTTP (for the report): WebSocket = one long TCP connection, small frames, server pushes. HTTP = a request/response per message (headers every time) + one extra long-lived SSE connection for receiving.
