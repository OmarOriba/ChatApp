# WhatUp! demo run sheet

**Evaluation:** 14 December 2026 at 12:45 PM
**TA:** Abdulrahman Abutur
**Live demonstration window:** Keep the main demo within five minutes; the appointment is ten minutes.

## Before the appointment

- [ ] Pull the latest `main` on the demo laptop.
- [ ] Use JDK 21. Run `.\mvnw.cmd test` and confirm all tests pass.
- [ ] Start the server with `.\mvnw.cmd spring-boot:run` and wait for the Spring Boot “Started” line.
- [ ] Keep the server running throughout the demo. Group membership is memory-only and is cleared by a server restart.
- [ ] Connect all team phones and the demo laptop to the same Wi-Fi/hotspot. Open `http://<laptop-IPv4>:8080` on each phone.
- [ ] Set each phone screen timeout/auto-lock to at least 10 minutes. Keep the screens awake during the demo.
- [ ] Have each member sign in to a WhatUp! account. Confirm all phones connect before the TA starts timing.
- [ ] Keep `/stats.html` open on the laptop so the TA can see live connection and message metrics.
- [ ] Prepare two accounts for direct chat, and one group with at least three members. Keep accounts and passwords ready for the team.
- [ ] Confirm the three-page `docs/Design-Document.pdf` opens on the demo laptop and keep the README available. No printed copy is required by the newer evaluation rubric.

## Five-minute flow

1. **Connect and show metrics (about 30 seconds):** Open the dashboard; show active WebSocket connections increasing as each phone signs in.
2. **Direct chat and separate histories (about 60 seconds):** Send messages in both directions. Switch chats on one phone and show each conversation in its own log.
3. **Message encoding and speed (about 45 seconds):** Send a line containing Arabic text, quotes, braces, backslash, literal `\n`, literal `\t`, and a real line break. Send two messages quickly; confirm they arrive separately and unchanged.
4. **Offline sync (about 60 seconds):** Put Phone B in airplane mode. From Phone A, send B two or three messages. Restore B’s network without refreshing the page; wait for the missed messages to appear once.
5. **Multiple clients and disconnect handling (about 45 seconds):** Keep A/B/C chatting, then close one phone’s browser tab. Show the server still delivers between the others and the connection count decreases.
6. **Group chat and receipts (about 45 seconds):** Create/open a group, invite an existing account, send a group message, and leave from one member. For a direct message, show sent, delivered, then read ticks; send another message and show the older one keeps its bold read ticks.
   *Appearance (10 seconds, optional):* tap ☾ in the sidebar for night mode, then **Appearance** to change the chat wallpaper colour. Both are saved per phone.
7. **Protocol comparison if time allows (about 30 seconds):** On Phone A, tap **HTTP + SSE** in the Protocol card. Show `/stats.html`: one WebSocket connection drops and one SSE connection appears. Send a direct message A → B and reply B → A; both arrive. Point at the RTT readout under the switch, which keeps separate round-trip averages for WebSocket and HTTP. Switch back to WebSocket before group chat.

## If the TA asks for the HTTP/SSE protocol

- Show `docs/PROTOCOL-http.md` and the endpoint list in the README.
- Point out that `POST /api/messages` acknowledges with ID and sequence, `GET /api/messages` provides history, and `GET /api/stream` pushes live events and replays after `Last-Event-ID`.
- Run the client in a second PowerShell window while the app server stays running:

```powershell
java perf/LoadTestClient.java http 5 40 localhost:8080
```

- For WebSocket comparison, run:

```powershell
java perf/LoadTestClient.java ws 5 40 localhost:8080
```

- The browser itself can also switch protocols (step 7). In HTTP mode, typing `whatupLatency()` in the browser console prints the measured round-trip averages for both protocols.

## Must-know design limits

- Group membership is kept in server memory, not H2. Restarting the server clears it; create/join groups and invite members again for the demo.
- Group message fan-out is implemented through WebSocket. HTTP/SSE currently demonstrates direct messaging, not group fan-out.
- HTTP message endpoints identify senders using request fields and are not authenticated like WebSocket login. Keep the server on the trusted demo network.
- The published performance results were measured on localhost; they do not include phone Wi-Fi latency.

## Team explanation prep

Each member should locate their classes and explain one design decision plus one known limitation in under one minute. The TA may choose any member and any file. Review `README.md`, [`Design-Document.html`](Design-Document.html), [`Design-Document.pdf`](Design-Document.pdf), and the relevant source files before the slot.
