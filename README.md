# GUC Chat - CSEN 503 Project (Winter 2026)
Team: Omar, Abdelhamid, ____, ____  |  TA: ____  |  Repo: ____

> Each member writes THEIR OWN section (bullets, not paragraphs). Whole file must print to <= 3 pages, 11-12 pt.

## 1. Architecture overview  (Member 2: add diagram)
- ...

## 2. Network / link layer  (Member 1)
- Wi-Fi LAN, IPv4 from DHCP, server binds 0.0.0.0:8080, phones open http://<laptop-ip>:8080

## 3. Transport layer and reliability  (Member 1)
- TCP, WebSocket, ack, ids, closed sockets

## 4. Application layer  (Member 1 + 4)
### Protocol 1 - JSON over WebSocket  (Member 1)
- message types table
### Protocol 2 - HTTP REST + SSE  (Member 4)
- endpoint table (see docs/PROTOCOL.md), SSE push, Last-Event-ID reconnect, same MessageService

## 5. Extra features
- Registration + persistent database + offline sync (Member 3)
- Group chat (Member 1)

## 6. Monitoring  (Member 4)
- GET /stats: active WebSocket/SSE connections, peak, total messages, messages per second (10 s window)

## 7. Performance  (Member 4, with everyone)
- 3 tables from perf/results.md + one-line conclusion each; say HOW measured (device, network, runs)

## 8. How to run + who did what  (everyone)
- JDK 21, `./mvnw spring-boot:run`, open http://<ip>:8080
