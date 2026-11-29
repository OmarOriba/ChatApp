# Performance results  (YOUR numbers - measured on the real setup)

**Setup (fill in):** laptop = ____ , Wi-Fi/hotspot = ____ , date = ____ , load tool run on: laptop / other device.
Command used: `java perf/LoadTestClient.java <ws|http> <clients> <msgs> <host:port> <delayMs>`
Run each configuration 3 times and report the middle one (or the average of the runs).

## Metric 1 - Latency (WebSocket, 5 clients)
paste row here

## Metric 2 - Protocol comparison (same test, 5 clients)
| protocol | ack avg ms | delivery avg ms | delivery p95 | lost | dup |
|---|---|---|---|---|---|
| ws | | | | | |
| http | | | | | |
Conclusion (1 line): ____

## Metric 3 - Scalability (WebSocket)
| clients | msg/s sent | delivery avg ms | delivery p95 | lost |
|---|---|---|---|---|
| 2 | | | | |
| 5 | | | | |
| 20 | | | | |
| 50 | | | | |
Conclusion (1 line): ____

## Extra-feature comparison (Member 3 + 4): with vs without database
Run the same test with `chat.persist=true` and `chat.persist=false`.
| persistence | delivery avg ms | delivery p95 |
|---|---|---|
| on | | |
| off | | |

## Optional: near vs far from the Wi-Fi router (phones; use ack RTT)
