# Performance results (HTTP protocol, measured by Member 4)

**Setup:** laptop = OMAR-LENOVO (Intel Core i5-7200U CPU @ 2.50GHz, 2.71GHz), network = home Wi-Fi, date = 2026-12-04.
Command: `java perf/LoadTestClient.java <ws|http> <clients> <msgs> <host:port> <delayMs>`
Method: each configuration was run 3 times; the middle run (by delivery average) is reported. All fake clients run in one program, so they share one clock.
Limitation: because everything ran on one laptop over localhost, these numbers do not include Wi-Fi delay.

## Metric 1 - Latency (WebSocket, 5 clients)
Waiting for Member 1's WebSocket code. Paste the row here.

## Metric 2 - Protocol comparison (same test, 5 clients)
| protocol | ack avg ms | delivery avg ms | delivery p95 | lost | dup |
|---|---|---|---|---|---|
| ws | | | | | |
| http | 14.98 | 12.46 | 24.61 | 0 | 0 |

Conclusion (1 line): to be written after the WebSocket run.

## Metric 3 - Scalability
HTTP results (middle of 3 runs each):
| clients | msg/s sent | delivery avg ms | delivery p95 | lost |
|---|---|---|---|---|
| 5 | 64.9 | 12.46 | 24.61 | 0 |
| 20 | 175.7 | 45.70 | 260.30 | 0 |

WebSocket results (waiting for Member 1):
| clients | msg/s sent | delivery avg ms | delivery p95 | lost |
|---|---|---|---|---|
| 2 | | | | |
| 5 | | | | |
| 20 | | | | |
| 50 | | | | |

Conclusion (1 line): to be written after the WebSocket run.

## Extra-feature comparison (Member 3 + 4): with vs without database
Same test run with `chat.persist=true` and `chat.persist=false` (waiting for Member 3).
| persistence | delivery avg ms | delivery p95 |
|---|---|---|
| on | | |
| off | | |

## Reported HTTP results (middle of 3 runs each)
| protocol | clients | messages | ack avg ms | delivery avg ms | delivery p50 | delivery p95 | lost | dup |
|---|---|---|---|---|---|---|---|---|
| http | 5 | 200 | 14.98 | 12.46 | 6.40 | 24.61 | 0 | 0 |
| http | 20 | 400 | 47.05 | 45.70 | 5.01 | 260.30 | 0 | 0 |

Observations:
- The median delivery time stays about 5-6 ms for both 5 and 20 clients, so a typical message is fast.
- The average and p95 grow with 20 clients (45.70 ms average, 260 ms p95): some messages wait longer when more HTTP requests arrive at once.
- No message was lost or duplicated in any of the 6 runs.
- The same test varied between runs (20 clients: 29 to 85 ms average), likely because of background load on the laptop and Java start-up, which is why the middle of 3 runs is reported.

## Raw load-test runs

### Run 1 - HTTP, 5 clients
Command: java perf/LoadTestClient.java http 5 40

| protocol | clients | messages | ack avg ms | ack p95 | delivery avg ms | delivery p50 | delivery p95 | delivery max | lost | dup | errors | msg/s sent |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| http | 5 | 200 | 21.99 | 92.47 | 17.90 | 6.21 | 79.55 | 376.28 | 0 | 0 | 0 | 58.5 |

### Run 2 - HTTP, 20 clients
Command: java perf/LoadTestClient.java http 20 20

| protocol | clients | messages | ack avg ms | ack p95 | delivery avg ms | delivery p50 | delivery p95 | delivery max | lost | dup | errors | msg/s sent |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| http | 20 | 400 | 31.68 | 157.94 | 28.97 | 6.40 | 149.81 | 304.84 | 0 | 0 | 0 | 203.5 |

### Run 3 - HTTP, 20 clients
Command: java perf/LoadTestClient.java http 20 20

| protocol | clients | messages | ack avg ms | ack p95 | delivery avg ms | delivery p50 | delivery p95 | delivery max | lost | dup | errors | msg/s sent |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| http | 20 | 400 | 94.58 | 547.06 | 85.12 | 7.89 | 499.38 | 881.53 | 0 | 0 | 0 | 96.7 |

### Run 4 - HTTP, 5 clients
Command: java perf/LoadTestClient.java http 5 40

| protocol | clients | messages | ack avg ms | ack p95 | delivery avg ms | delivery p50 | delivery p95 | delivery max | lost | dup | errors | msg/s sent |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| http | 5 | 200 | 9.27 | 14.22 | 7.97 | 4.79 | 12.85 | 112.60 | 0 | 0 | 0 | 69.7 |

### Run 5 - HTTP, 20 clients
Command: java perf/LoadTestClient.java http 20 20

| protocol | clients | messages | ack avg ms | ack p95 | delivery avg ms | delivery p50 | delivery p95 | delivery max | lost | dup | errors | msg/s sent |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| http | 20 | 400 | 47.05 | 267.12 | 45.70 | 5.01 | 260.30 | 639.72 | 0 | 0 | 0 | 175.7 |

### Run 6 - HTTP, 5 clients
Command: java perf/LoadTestClient.java http 5 40

| protocol | clients | messages | ack avg ms | ack p95 | delivery avg ms | delivery p50 | delivery p95 | delivery max | lost | dup | errors | msg/s sent |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| http | 5 | 200 | 14.98 | 29.34 | 12.46 | 6.40 | 24.61 | 217.47 | 0 | 0 | 0 | 64.9 |

### Run 7 - HTTP, 5 clients

Command: `java perf/LoadTestClient.java http 5 40`

| protocol | clients | messages | ack avg ms | ack p95 | delivery avg ms | delivery p50 | delivery p95 | delivery max | lost | dup | errors | msg/s sent |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| http | 5 | 200 | 146.43 | 398.62 | 135.22 | 18.52 | 389.89 | 4367.21 | 0 | 0 | 0 | 22.2 |

### Run 8 - HTTP, 5 clients (real MessageService)
Command: java perf/LoadTestClient.java http 5 40

| protocol | clients | messages | ack avg ms | ack p95 | delivery avg ms | delivery p50 | delivery p95 | delivery max | lost | dup | errors | msg/s sent |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| http | 5 | 200 | 27.58 | 115.80 | 24.91 | 6.32 | 110.98 | 492.26 | 0 | 0 | 0 | 57.0 |

### Run 9 - HTTP, 5 clients (real MessageService)
Command: java perf/LoadTestClient.java http 5 40

| protocol | clients | messages | ack avg ms | ack p95 | delivery avg ms | delivery p50 | delivery p95 | delivery max | lost | dup | errors | msg/s sent |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| http | 5 | 200 | 22.14 | 94.38 | 20.19 | 6.65 | 90.55 | 424.17 | 0 | 0 | 0 | 57.4 |

Note on Run 7: delivery avg 135.22 ms and max 4367 ms. Runs 8 and 9, on the same setup right after, gave 24.91 and 20.19 ms, so Run 7 looks like a one-off (the laptop was probably busy or had just woken from sleep; the cause was not confirmed).

