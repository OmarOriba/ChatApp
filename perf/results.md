# Performance results (final application, measured by Member 4)

**Setup:** laptop = OMAR-LENOVO (Intel Core i5-7200U CPU @ 2.50GHz), home Wi-Fi, date = 2026-12-09. The server (the real application: Spring Boot 4.1.2, H2 2.4.240) and the load tool ran on the same laptop (localhost).
Tool: `java perf/LoadTestClient.java <ws|http> <clients> <msgs> <host:port> <delayMs>` (registers the fake users load0..loadN, logs in, sends messages in a ring; all clients share one clock).
Method: each configuration was run 3 times; the middle run (by delivery average) is reported. Default database = H2 file on disk; the comparison uses H2 in memory.
Limitation: localhost means no Wi-Fi delay is included. Earlier runs on a temporary in-memory stand-in service were discarded, because the final application stores messages in the database.

## Metric 1 - Latency (WebSocket, 5 clients, database on disk)
Middle run (Run 11): ack average 5.88 ms, delivery average 5.74 ms, median 4.42 ms, p95 12.73 ms, max 41.09 ms, 0 lost, 0 duplicates.

## Metric 2 - Protocol comparison (5 clients, database on disk)
| protocol | delivery avg ms (3 runs) | middle run | median ms (middle run) | p95 ms (middle run) | lost | dup |
|---|---|---|---|---|---|---|
| ws | 4.84, 5.74, 6.30 | 5.74 | 4.42 | 12.73 | 0 | 0 |
| http | 85.49, 9.64, 45.47 | 45.47 | 6.31 | 202.32 | 0 | 0 |

Conclusion: WebSocket was faster in every run (its slowest run, 6.30 ms, was faster than HTTP's fastest, 9.64 ms) and much more consistent. The same was seen with the in-memory database (ws 4.72-7.08 ms vs http 9.23-18.10 ms).

## Metric 3 - Scalability (database on disk, middle run of 3)
| protocol | clients | messages | delivery avg ms | median ms | p95 ms | lost | dup |
|---|---|---|---|---|---|---|---|
| ws | 2 | 80 | 4.50 | 3.44 | 9.23 | 0 | 0 |
| ws | 5 | 200 | 5.74 | 4.42 | 12.73 | 0 | 0 |
| ws | 20 | 400 | 6.62 | 4.43 | 18.40 | 0 | 0 |
| ws | 50 | 500 | 202.75 | 162.89 | 608.54 | 0 | 0 |
| http | 5 | 200 | 45.47 | 6.31 | 202.32 | 0 | 0 |
| http | 20 | 400 | 17.91 | 8.12 | 72.00 | 0 | 0 |

Conclusion: with WebSocket, delivery stays under about 7 ms up to 20 clients and rises to about 160-410 ms at 50 clients (middle run 202.75 ms), still with no lost or duplicated message. The load tool and the server share one laptop, so part of the slowdown at 50 clients may come from the laptop itself (not measured).

## Extra-feature comparison (Member 3's database): H2 on disk vs H2 in memory, 5 clients
| database | protocol | delivery avg ms (3 runs) | middle run |
|---|---|---|---|
| disk | ws | 4.84, 5.74, 6.30 | 5.74 |
| memory | ws | 7.08, 5.24, 4.72 | 5.24 |
| disk | http | 85.49, 9.64, 45.47 | 45.47 |
| memory | http | 18.10, 9.47, 9.23 | 9.47 |

Conclusion: no clear difference between disk and memory. The WebSocket runs overlap, and for HTTP the disk runs include two slow runs but also one fast one (9.64 ms) inside the memory range. This compares H2 file against H2 memory only; it does not measure the whole cost of the database layer.

## Observations
- The same test varies a lot between runs (HTTP 5 clients: 9.64 to 85.49 ms average), so the middle of 3 runs is reported. The cause was not measured; the first HTTP run right after starting the application was the slowest, so start-up warm-up is possible.
- In all 24 runs: 0 lost, 0 duplicated messages and 0 errors.

## Raw runs (all 24)
Middle runs are marked with *.

| run | db | protocol | clients | messages | ack avg ms | ack p95 | delivery avg ms | median | p95 | max | lost | dup | errors | msg/s sent |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| 1 | disk | http | 5 | 200 | 93.74 | 438.90 | 85.49 | 19.87 | 426.45 | 1003.58 | 0 | 0 | 0 | 30.2 |
| 2 | disk | http | 5 | 200 | 11.47 | 24.65 | 9.64 | 6.76 | 21.38 | 85.45 | 0 | 0 | 0 | 69.7 |
| 3* | disk | http | 5 | 200 | 62.15 | 263.57 | 45.47 | 6.31 | 202.32 | 1485.32 | 0 | 0 | 0 | 41.0 |
| 4* | disk | http | 20 | 400 | 19.39 | 78.64 | 17.91 | 8.12 | 72.00 | 216.12 | 0 | 0 | 0 | 225.0 |
| 5 | disk | http | 20 | 400 | 15.38 | 48.16 | 14.77 | 6.88 | 42.15 | 157.36 | 0 | 0 | 0 | 246.4 |
| 6 | disk | http | 20 | 400 | 30.83 | 280.20 | 29.84 | 7.68 | 267.41 | 341.77 | 0 | 0 | 0 | 172.3 |
| 7* | disk | ws | 2 | 80 | 4.88 | 10.02 | 4.50 | 3.44 | 9.23 | 15.59 | 0 | 0 | 0 | 31.6 |
| 8 | disk | ws | 2 | 80 | 4.62 | 8.59 | 4.40 | 3.26 | 8.96 | 21.67 | 0 | 0 | 0 | 31.5 |
| 9 | disk | ws | 2 | 80 | 6.02 | 10.44 | 5.93 | 4.86 | 9.95 | 22.32 | 0 | 0 | 0 | 31.3 |
| 10 | disk | ws | 5 | 200 | 5.17 | 12.06 | 4.84 | 4.33 | 11.29 | 18.76 | 0 | 0 | 0 | 76.3 |
| 11* | disk | ws | 5 | 200 | 5.88 | 12.24 | 5.74 | 4.42 | 12.73 | 41.09 | 0 | 0 | 0 | 78.7 |
| 12 | disk | ws | 5 | 200 | 6.41 | 14.41 | 6.30 | 4.75 | 13.83 | 34.43 | 0 | 0 | 0 | 77.9 |
| 13 | disk | ws | 20 | 400 | 26.44 | 207.21 | 27.10 | 4.14 | 213.95 | 472.68 | 0 | 0 | 0 | 281.3 |
| 14* | disk | ws | 20 | 400 | 6.71 | 17.53 | 6.62 | 4.43 | 18.40 | 46.29 | 0 | 0 | 0 | 298.9 |
| 15 | disk | ws | 20 | 400 | 6.11 | 16.64 | 5.99 | 4.24 | 16.53 | 72.74 | 0 | 0 | 0 | 302.3 |
| 16* | disk | ws | 50 | 500 | 202.45 | 607.88 | 202.75 | 162.89 | 608.54 | 853.01 | 0 | 0 | 0 | 581.9 |
| 17 | disk | ws | 50 | 500 | 411.04 | 952.93 | 407.88 | 422.41 | 953.42 | 1063.56 | 0 | 0 | 0 | 386.7 |
| 18 | disk | ws | 50 | 500 | 160.86 | 741.55 | 161.21 | 28.86 | 739.00 | 830.03 | 0 | 0 | 0 | 398.9 |
| 19 | memory | http | 5 | 200 | 21.22 | 59.57 | 18.10 | 13.49 | 40.33 | 99.23 | 0 | 0 | 0 | 54.8 |
| 20* | memory | http | 5 | 200 | 10.59 | 23.57 | 9.47 | 7.74 | 20.17 | 40.06 | 0 | 0 | 0 | 68.1 |
| 21 | memory | http | 5 | 200 | 10.14 | 23.49 | 9.23 | 7.33 | 21.30 | 54.16 | 0 | 0 | 0 | 71.8 |
| 22 | memory | ws | 5 | 200 | 7.93 | 19.56 | 7.08 | 5.72 | 17.28 | 43.13 | 0 | 0 | 0 | 81.2 |
| 23* | memory | ws | 5 | 200 | 5.59 | 11.85 | 5.24 | 4.10 | 10.35 | 32.40 | 0 | 0 | 0 | 79.1 |
| 24 | memory | ws | 5 | 200 | 5.01 | 9.18 | 4.72 | 3.99 | 8.78 | 39.22 | 0 | 0 | 0 | 82.3 |