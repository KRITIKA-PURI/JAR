# Java API Rate Limiter

UCS553 Enterprise Web Application course project.

A Java application that simulates API traffic and shows how four rate-limiting
algorithms handle it. Concurrent clients send requests to a simulated server. A rate
limiter in front of the server accepts each request (HTTP 200) or rejects it (HTTP 429).
Every outcome is counted, shown live on a JavaFX dashboard, and saved to SQLite.

> First time? See **[SETUP.md](SETUP.md)** for step-by-step installation and running.

---

## Features

- **Four interchangeable algorithms** behind one `RateLimiter` interface: fixed window,
  sliding window, token bucket and leaky bucket. All are thread-safe and use an
  injectable `java.time.Clock`, so tests are exact and repeatable.
- **Traffic simulation:** many concurrent clients (one thread each) with four load
  profiles: steady, burst, ramp-up and ramp-down.
- **HTTP-style responses:** `200 OK` for accepted requests, `429 Too Many Requests` for
  rejected ones. Rejected requests never reach the server.
- **Server recovery:** when load drops, blocked users are accepted again. You can see
  this on the chart.
- **Runtime algorithm switching** from the dashboard, while a run is in progress. The new
  algorithm starts with fresh state.
- **JavaFX dashboard:**
  - Live chart of accepted vs rejected requests
  - Per-user statistics table
  - Summary labels
  - Validated input fields with error alerts
  - History tab for past runs
- **SQLite persistence (JDBC + DAO pattern):**
  - Every request outcome is stored.
  - Batched inserts are wrapped in transactions.
  - If the database is unavailable, the simulation keeps running and reports the problem.
- **Logging** with `java.util.logging`: INFO and above go to the console; the log file
  also gets FINE (per-user limit breaches and recoveries).
- **Configuration** from `config.properties`, with validation and sensible defaults.
- **Custom exceptions:** `InvalidConfigException`, `RateLimitExceededException` and
  `PersistenceException`.
- **Comparison demo:** runs all four algorithms under the same load and prints the
  results side by side.

---

## Quick start

Requirements: **JDK 17 or newer** and **Maven 3.8+**. JavaFX and SQLite are downloaded
by Maven automatically. Full details are in [SETUP.md](SETUP.md).

```bash
mvn test                                         # build and run all 119 tests
mvn javafx:run                                   # open the dashboard
mvn compile exec:java "-Dexec.args=demo burst 10" # compare all four algorithms
```

Or use the scripts in the project folder:

| What | Windows | macOS / Linux |
|------|---------|---------------|
| Dashboard | `run-dashboard.bat` | `./run-dashboard.sh` |
| Comparison demo | `run-demo.bat` | `./run-demo.sh` |

---

## Using the dashboard

**Live tab**
1. Pick an **algorithm** and a **load profile**.
2. Set the **limit**, **window**, **clients**, **requests per second per client** and
   **duration**. Invalid values open an error dialog listing every problem.
3. Press **Start**. Each second the chart adds a point for accepted (green) and rejected
   (red) requests, and the table and summary labels update.
4. Change the **algorithm** while a run is in progress to switch live. The per-user
   counts restart for the new algorithm, and a new run is saved.
5. The run stops by itself when the duration is up, or press **Stop**.

"Limit" is requests per user per window, applied to every algorithm so they are
comparable:
- **Fixed and sliding window:** `limit` requests per window.
- **Token and leaky bucket:** capacity = `limit`, and rate = `limit / window` per second.

**History tab**
- Lists all saved runs, newest first.
- Click a run to see its traffic second by second.
- **Delete selected** removes a run and its request log.
- **Export CSV...** saves the run list as a spreadsheet file.

---

## The comparison demo

```bash
mvn compile exec:java "-Dexec.args=demo [profile] [seconds]"
# examples
mvn compile exec:java "-Dexec.args=demo burst 10"
mvn compile exec:java "-Dexec.args=demo ramp-down 15"
```

The demo runs fixed window, sliding window, token bucket and leaky bucket one after
another under exactly the same load. It then:
- prints a table of total, accepted, rejected and acceptance % for each algorithm
- writes `demo-results.csv`
- saves every run to the database, so they also appear in the dashboard's History tab

With the default settings (5 clients, 15 req/s each, limit 10 per second per user),
look for these patterns:
- **Fixed window** lets the most requests through in bursts. A user can use a full
  window at the end of one window and again at the start of the next.
- **Sliding window** is the strictest. It never allows more than the limit in any
  1-second period.
- **Token bucket** absorbs the start of each burst, because the bucket starts full, and
  then holds users to the refill rate.
- **Leaky bucket** behaves like token bucket on acceptance, with requests leaving the
  queue at a constant rate.

Results vary a little between runs because real threads and real time are involved.

---

## The four algorithms

| Algorithm | How it works | Strength | Weakness |
|-----------|--------------|----------|----------|
| **Fixed window** | Counts each user's requests in fixed time slots (e.g. every second). The count resets at each boundary. | Simplest and cheapest: one counter per user. | Up to 2x the limit can pass around a boundary. |
| **Sliding window** | Keeps the timestamps of each user's accepted requests in a `Deque`, and allows a request only if fewer than `limit` fall in the last `window`. | Exact: no boundary bursts. | Stores up to `limit` timestamps per user. |
| **Token bucket** | Each user has a bucket of `capacity` tokens, refilled at a steady rate. Each request spends one token; an empty bucket means 429. | Allows controlled bursts (up to `capacity`) while enforcing an average rate. | A full bucket lets a burst through at once. |
| **Leaky bucket** | Accepted requests join a bounded queue that drains at a constant rate. A request arriving when the queue is full is rejected. | Smooths traffic to a steady output rate. | Bursts are queued or rejected, never served faster. |

All four are lazy: refills, window resets and leaks are worked out from the clock on
each request, so no background timer threads are needed.

**Thread-safety:**
- Per-user state lives in a `ConcurrentHashMap` (`InMemoryRateLimitStore`). State for a
  new user is created atomically.
- Each check-and-update runs under a lock on *that user's* state object, so two threads
  can never take the same last slot.
- Different users never block each other.
- `ConcurrencyTest` fires 50 threads at every algorithm and checks that exactly the
  limit gets through.

---

## Configuration

Settings are read from `config.properties`:
- A copy in the **working directory** (the folder you run from) wins.
- Otherwise the bundled copy in `src/main/resources` is used.
- Missing keys use defaults.
- Invalid values give a clear error: the dashboard shows it, and the defaults are used
  instead.

| Key | Default | Meaning |
|-----|---------|---------|
| `limiter.algorithm` | `token` | Starting algorithm: `fixed`, `sliding`, `token`, `leaky` |
| `limiter.maxRequests` | `10` | Fixed/sliding window: requests per window |
| `limiter.windowSeconds` | `1` | Fixed/sliding window: window length in seconds |
| `limiter.tokenBucket.capacity` | `10` | Token bucket size (largest burst) |
| `limiter.tokenBucket.refillPerSecond` | `10` | Tokens added per second |
| `limiter.leakyBucket.capacity` | `10` | Leaky bucket queue size |
| `limiter.leakyBucket.leakPerSecond` | `10` | Requests drained per second |
| `simulation.clientCount` | `5` | Concurrent clients (users `user-1` ... `user-N`) |
| `simulation.profile` | `burst` | `steady`, `burst`, `ramp-up`, `ramp-down` |
| `simulation.requestsPerSecond` | `15` | Base rate per client (the profile scales it) |
| `simulation.durationSeconds` | `30` | Length of one run |
| `db.url` | `jdbc:sqlite:ratelimiter.db` | SQLite database file |
| `logging.file` | `ratelimiter.log` | Log file |

**Load profiles:**
- **steady:** a constant rate.
- **burst:** 5 cycles per run. Each cycle is 30% of the time at 3x the base rate, then
  70% at 0.3x.
- **ramp-up:** climbs from 0.2x to 2x the base rate.
- **ramp-down:** falls from 2x to 0.2x, which is good for showing recovery.

---

## Architecture

```
LoadGenerator (N client threads) ──► FakeApiServer ──► RateLimiter.allowRequest(userId)
                                          │                 ├─ true  → 200 OK
                                          │                 └─ false → 429 Too Many Requests
                                          ▼
                                   MetricsCollector  ──► JavaFX dashboard (polls every second)
                                          │
                                          ▼  every 500 ms, batched in one transaction
                                   RequestLogDao / RunSummaryDao ──► SQLite
```

`SimulationSession` wires these together for one run. Both the dashboard and the demo
use it.

### Package structure

| Package | Contents |
|---------|----------|
| `com.ratelimiter` | `Main`: entry point (dashboard, or `demo`) |
| `com.ratelimiter.core` | `RateLimiter`, `AbstractRateLimiter`, the four limiters, `RateLimiterFactory`, `AlgorithmType`, `RateLimiterSettings` |
| `com.ratelimiter.store` | `RateLimitStore<K, V>`, `InMemoryRateLimitStore` |
| `com.ratelimiter.server` | `FakeApiServer`, `ApiRequest`, `ApiResponse`, `ResponseListener` |
| `com.ratelimiter.simulation` | `LoadGenerator`, `ClientTask`, `LoadProfile`, `LoadSettings`, `SimulationSession`, `DemoRunner` |
| `com.ratelimiter.metrics` | `MetricsCollector`, `MetricsSnapshot`, `UserStats`, `IntervalCounts` |
| `com.ratelimiter.dao` | `DatabaseManager`, `RunSummaryDao`, `RequestLogDao`, `CsvExporter` |
| `com.ratelimiter.model` | `RunSummary`, `RequestLogEntry`, `TimeBucket` |
| `com.ratelimiter.config` | `ConfigLoader`, `AppConfig`, `LoggingConfig` |
| `com.ratelimiter.exception` | `RateLimiterException` and its three subclasses |
| `com.ratelimiter.ui` | `DashboardApp`, `LivePane`, `HistoryPane`, `InputValidator`, `UserStatsRow` |

### Database schema

```sql
simulation_run (id, algorithm, started_at, ended_at, total_requests, accepted, rejected)
request_log    (id, run_id → simulation_run.id ON DELETE CASCADE, user_id, timestamp, status_code)
```

- Times are stored as epoch milliseconds.
- `status_code` is constrained to 200 or 429.
- Each algorithm used in a session gets its own `simulation_run` row.

---

## Tests

`mvn test` runs 119 JUnit 5 tests:

- **Algorithms:**
  - Each algorithm: within limit, over limit, recovery after the window or refill.
  - Token bucket burst behaviour.
  - Edge cases such as exact window boundaries and partial tokens.
- **Concurrency:** 50 threads × 40 requests against every algorithm, for one shared user
  and for many users.
- **Configuration:** all keys, missing keys and 16 invalid-value cases.
- **Simulation:**
  - Client timing, tested deterministically with a fake clock.
  - The thread pool, including stopping it quickly.
  - Metrics counting under contention.
- **Persistence:**
  - CRUD against a real SQLite file.
  - A failed batch is fully rolled back.
  - Deleting a run cascades to its request log.
  - An unreachable database is handled.
- **End to end:** every request is stored and the run totals match; algorithm switching;
  the simulation continuing when the database is unavailable.
- **UI input validation:** kept free of JavaFX so it can be tested.

---

## Syllabus mapping (UCS553)

| Unit | Where it appears |
|------|------------------|
| 1. Java foundations | Interface + abstract base class + 4 implementations, packages, enums, static factory, Maven |
| 2. Exceptions, collections, generics | Custom exception hierarchy; `ConcurrentHashMap`, `Deque`, `ConcurrentLinkedQueue`; generic `RateLimitStore<K, V>`; comparators for the stats table; `Optional` lookups; `java.time` |
| 3. Files, logging | `config.properties` loading, log file via `java.util.logging`, CSV export |
| 4. JDBC | `DatabaseManager`, two DAOs, `PreparedStatement`/`ResultSet`, transactional batch inserts |
| 5. JavaFX | `BorderPane`/`GridPane`/`VBox`, `TabPane`, `ComboBox`, `TextField`, `Button`, `TableView`, `LineChart`, event handlers, `Alert` validation |

---

## Files the app creates

These files are created in the folder you run from:
- `ratelimiter.db`: the SQLite database. Open it with
  [DB Browser for SQLite](https://sqlitebrowser.org/) to inspect it.
- `ratelimiter.log`: the log file.
- `demo-results.csv`: created by the demo.

All three are git-ignored.
