# WhatUp! — CSEN 503 Real-Time Client-Server Messaging

**Term:** Winter 2026
**Team:** Abdelhamid Hesham (Member 1), Laila Elyamanay (Member 2), Ahmad Abdelmonem (Member 3), Omar Oriba (Member 4)
**TA:** Abdulrahman Abutur
**Evaluation:** 14 December 2026, 12:45 PM
**Repository:** [OmarOriba/ChatApp](https://github.com/OmarOriba/ChatApp)

WhatUp! is a mobile-friendly real-time messaging application. A Spring Boot server runs on one laptop; team members use browsers on phones or computers as clients. The project demonstrates TCP-based application protocols, reliable delivery, persistence, offline synchronization, and live monitoring.

## Architecture

```mermaid
flowchart LR
    A[Phone or desktop browser\nWhatUp! UI] -->|HTTP: page, REST, SSE| B[Spring Boot server]
    A <-->|WebSocket /chat| B
    B --> C[MessageService\nvalidation, IDs, sequence, receipts]
    C --> D[(File-backed H2 database)]
    B --> E[RegistrationService\nBCrypt accounts]
    E --> D
    B --> F[GroupService\nactive group membership]
    B --> G[/stats and stats.html/]
```

The server binds to `0.0.0.0:8080`, so other devices on the same Wi-Fi network can reach it. On a phone, open `http://<server-laptop-IPv4>:8080`. The database file is stored under `./data/chatapp`.

![Architecture](docs/architecture.png)

## Network and transport

- Wi-Fi connects the laptop and client devices on the local network; use the laptop’s IPv4 address from `ipconfig` on phones.
- Both protocols use TCP. WebSocket starts as HTTP and upgrades to one persistent, bidirectional connection at `/chat`. HTTP uses individual REST requests and a separate Server-Sent Events stream for server-to-client delivery.
- WebSocket clients authenticate on login. The server uses the authenticated socket identity as the sender, handles each session independently, and removes closed sessions without stopping other clients.
- Client message IDs make retries idempotent. The database assigns monotonically increasing sequence numbers for history and reconnect sync.

## Application protocol 1: JSON over WebSocket

Connect to `ws://<host>:8080/chat`. The browser client sends JSON messages with a `type` and, as needed, `id`, `from`, `to`, `text`, and `seq`.

| Type | Purpose |
|---|---|
| `login` | Authenticate the account with username and password. |
| `chat` | Send a direct or group message; the server sets the sender from the authenticated session. |
| `sync` | Request messages after the last received sequence number. |
| `receipt` | Advance a direct message to `delivered` or `read`; the server prevents status from moving backwards. |
| `join`, `invite`, `leave` | Join a group, add an existing account, or leave a group. |
| `ack`, `history`, `groupList`, `error` | Server responses for login, accepted message IDs, sync completion, membership and failures. |

New chat messages are saved before a delivery event is published. Repeating an ID returns its original sequence number without delivering a duplicate. On reconnect, clients sync history automatically. The WhatUp! interface also displays one faded tick for sent, two faded ticks for delivered, and two bold ticks for read; each message retains its own highest receipt state.

## Application protocol 2: HTTP REST and Server-Sent Events

The HTTP endpoints use the same `Message` model and `MessageService` as WebSocket. REST handles sending and history; SSE provides the live push path.

| Endpoint | Purpose |
|---|---|
| `POST /api/users` | Register an account; passwords are stored as BCrypt hashes. |
| `POST /api/messages` | Save a message and return its `{type, id, seq}` acknowledgement. Retrying the same ID is safe. |
| `GET /api/messages?user=NAME&after=SEQ` | Fetch messages with a sequence greater than `SEQ`. |
| `GET /api/stream?user=NAME&after=SEQ` | Receive live `chat` events; browser reconnects use `Last-Event-ID` to replay missed messages. |
| `GET /stats` | Read live monitoring counters. |

WebSocket combines send and receive on one connection. HTTP separates message submission and history requests from the open SSE receive stream. The load tool exercises both paths. In the WhatUp! sidebar, the **Protocol** switch moves the browser between WebSocket and HTTP + SSE: login is checked on the WebSocket door, then HTTP mode sends with `POST /api/messages` and receives on one `EventSource` stream. Group chat and read receipts stay on WebSocket.

## Additional features

1. **Accounts, persistent storage, and offline history.** Usernames are case-normalized and unique; registration requires a 3–32 character username and an 8–72 byte password. Account passwords are BCrypt hashes. H2 stores accounts and messages, including their sequence numbers and direct-message receipt states, across server restarts. The design choice to reuse `MessageService` means the two protocols share de-duplication, persistence, and sequence assignment.
2. **Group chat.** The browser can create/join groups, invite existing accounts, send group messages, and leave. The server routes each group message to active members, and clients include group messages in sync. Group membership currently lives in server memory; a server restart clears it. Rejoin groups after restart, and re-send invitations to invitees who have not yet connected. Group fan-out is implemented on WebSocket; the HTTP/SSE path is intended for direct-message delivery.

## Monitoring and performance

Open `/stats.html` for a live dashboard. It displays active WebSocket and SSE connections, peak and total connections, accepted messages, and messages per second. Counters use atomic types; message rate is computed over a rolling 10-second window.

`perf/LoadTestClient.java` runs clients in a ring over either WebSocket or HTTP. `perf/results.md` records the setup, repeated runs, latency percentiles, loss/duplicate counts, and protocol comparison. The measured tests ran on localhost on an Intel Core i5-7200U laptop with H2 file storage; they do not measure Wi-Fi delay. Across the recorded 24 runs, the report records zero lost messages, duplicates, or errors.

## React frontend

The React/Vite frontend source is in [`react/`](react/). The React component mounts the WhatUp chat UI, and its existing chat client remains bundled with the React build to preserve the working WebSocket, account, group, and receipt behavior. To edit the frontend, edit `react/src/App.jsx`, `react/src/chat-shell.html`, and `react/src/styles.css`; chat interactions are in `react/src/legacy-client.js`.

For the React development server and build commands, see [`react/README.md`](react/README.md). The production build writes the React page and bundles into Spring Boot’s static resources, so the usual application URL continues to work.
## Build, test, and run (Windows PowerShell)

Requirements: JDK 21. From the repository folder:

```powershell
.\mvnw.cmd test
.\mvnw.cmd spring-boot:run
```

Open `http://localhost:8080` on the laptop. For phone testing, connect the phones to the same Wi-Fi or hotspot, allow Java through Windows Firewall on a private network if prompted, find the laptop’s IPv4 address with `ipconfig`, and open `http://<IPv4>:8080` on each phone. The app serves the mobile-friendly WhatUp! interface.

The committed test suite covers registration/password hashing, message retry de-duplication, delivery-receipt progression, and persistence across server restarts. The latest run: **5 tests passed, 0 failures, 0 errors**.

## Submission and demo prep

- The three-page design description is [`docs/Design-Document.pdf`](docs/Design-Document.pdf); its editable source is [`docs/Design-Document.html`](docs/Design-Document.html).
- Use [`docs/Demo-Run-Sheet.md`](docs/Demo-Run-Sheet.md) to rehearse the five-minute live demonstration and the phone/network checks.
- Member 1: Abdelhamid Hesham — WebSocket server, group-chat routing, receipts, and the committed WhatUp! client.
- Member 2: Laila Elyamanay — browser reliability (outbox with ack timeout and same-id resend, offline queue), the WebSocket / HTTP + SSE protocol switch, the in-browser round-trip latency readout, day/night mode and solid-colour chat wallpapers in the team palette (white, teal #8dadb3, grey #6a6a6a, black), the architecture diagram (`docs/architecture.svg`/`.png`) added to the design PDF, and the demo.
- Member 3: Ahmad Abdelmonem — account registration, BCrypt, H2 persistence, message sequencing, and offline history.
- Member 4: Omar Oriba — REST/SSE protocol, monitoring dashboard, load-test tool, and performance report.

Check the repository’s GitHub history before submission so the contribution record matches the work each person actually completed. The project brief requires each member to contribute meaningfully and be prepared to explain their part in the oral defense.
