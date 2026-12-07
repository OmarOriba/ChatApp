# Performance results (HTTP protocol, measured by Member 4)

**Setup:** laptop = OMAR-LENOVO (Intel Core i5-7200U CPU @ 2.50GHz), network = home Wi-Fi, dates = 2026-12-04 to 2026-12-07. Server and load tool ran on the same laptop (localhost).
Command: `java perf/LoadTestClient.java <ws|http> <clients> <msgs> <host:port> <delayMs>`
Method: each configuration was run 3 times; the middle run (by delivery average) is reported. All fake clients run in one program, so they share one clock.
MessageService used: in-memory storage (no database) for all runs, so these numbers do not include database cost.
Limitation: because everything ran on one laptop over localhost, these numbers do not include Wi-Fi delay.

## Metric 1 - Latency (WebSocket, 5 clients)
Waiting for Member 1's WebSocket code. Paste the row here.

## Metric 2 - Protocol comparison (same test, 5 clients)
| protocol | ack avg ms | delivery avg ms | delivery p95 | lost | dup |
|---|---|---|---|---|---|
| ws | | | | | |
| http | 27.58 | 24.91 | 110.98 | 0 | 0 |

Conclusion (1 line): to be written after the WebSocket run.

## Metric 3 - Scalability
HTTP results (middle of 3 runs each):
| clients | msg/s sent | delivery avg ms | delivery p95 | lost |
|---|---|---|---|---|
| 5 | 57.0 | 24.91 | 110.98 | 0 |
| 20 | 185.6 | 28.67 | 53.53 | 0 |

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
| http | 5 | 200 | 27.58 | 24.91 | 6.32 | 110.98 | 0 | 0 |
| http | 20 | 400 | 32.75 | 28.67 | 7.25 | 53.53 | 0 | 0 |

Which runs: 5 clients = Run 8 (middle of Runs 7, 8, 9); 20 clients = Run 10 (middle of Runs 10, 11, 12).

Observations:
- The median delivery time is about 6-7 ms in both tests, so a typical message is fast.
- The averages are similar for 5 and 20 clients (24.91 ms and 28.67 ms). In these runs there is no clear increase with the number of clients.
- The slow tail (p95 and max) changes a lot from run to run, even with the same settings. For example Run 7 had a 4367 ms maximum while Runs 8 and 9 had about 450 ms.
- No message was lost or duplicated in any run.
- The cause of the run-to-run variation was not measured. Likely candidates are background load on the laptop and Java start-up.

## Raw load-test runs

### Earlier runs (Runs 1 to 6, kept for the record)
Same setup as Runs 7 to 12. Kept as extra evidence; the reported numbers use the last 3 runs of each test (Runs 7-9 and 10-12).

| run | clients | delivery avg ms | delivery p50 | delivery p95 | delivery max | lost | dup |
|---|---|---|---|---|---|---|---|
| 1 | 5 | 17.90 | 6.21 | 79.55 | 376.28 | 0 | 0 |
| 2 | 20 | 28.97 | 6.40 | 149.81 | 304.84 | 0 | 0 |
| 3 | 20 | 85.12 | 7.89 | 499.38 | 881.53 | 0 | 0 |
| 4 | 5 | 7.97 | 4.79 | 12.85 | 112.60 | 0 | 0 |
| 5 | 20 | 45.70 | 5.01 | 260.30 | 639.72 | 0 | 0 |
| 6 | 5 | 12.46 | 6.40 | 24.61 | 217.47 | 0 | 0 |

### Runs used for the reported numbers (full rows)
Command for 5 clients: java perf/LoadTestClient.java http 5 40
Command for 20 clients: java perf/LoadTestClient.java http 20 20

| run | protocol | clients | messages | ack avg ms | ack p95 | delivery avg ms | delivery p50 | delivery p95 | delivery max | lost | dup | errors | msg/s sent |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| 7 | http | 5 | 200 | 146.43 | 398.62 | 135.22 | 18.52 | 389.89 | 4367.21 | 0 | 0 | 0 | 22.2 |
| 8 | http | 5 | 200 | 27.58 | 115.80 | 24.91 | 6.32 | 110.98 | 492.26 | 0 | 0 | 0 | 57.0 |
| 9 | http | 5 | 200 | 22.14 | 94.38 | 20.19 | 6.65 | 90.55 | 424.17 | 0 | 0 | 0 | 57.4 |
| 10 | http | 20 | 400 | 32.75 | 53.26 | 28.67 | 7.25 | 53.53 | 493.15 | 0 | 0 | 0 | 185.6 |
| 11 | http | 20 | 400 | 33.93 | 204.01 | 32.74 | 5.49 | 202.59 | 362.98 | 0 | 0 | 0 | 175.2 |
| 12 | http | 20 | 400 | 16.44 | 66.18 | 16.58 | 4.24 | 66.03 | 351.30 | 0 | 0 | 0 | 223.1 |

Note on Run 7: it was much slower than Runs 8 and 9 on the same setup right after (cause not confirmed). Using the middle of the 3 runs means it does not affect the reported number.