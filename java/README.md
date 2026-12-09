# Time Deposit API (Java)

Spring Boot 4 service around the time deposit calculator, with PostgreSQL persistence, an OpenAPI contract,
Swagger UI and a GraalVM native image. The decisions behind it are in [ASSUMPTIONS.md](../ASSUMPTIONS.md), the
performance benchmark in [PERFORMANCE.md](PERFORMANCE.md).

## Prerequisites

- Any JDK 25 to build and test (`./mvnw` refuses older ones with a clear message)
- GraalVM Community for JDK 25 only for the native image (`-Pnative`)
- Docker (Testcontainers starts PostgreSQL for the tests)

Maven is provided by the wrapper.

## Build and test

```bash
cd java
./mvnw verify                      # unit and integration tests, then the jar, started and tested as a process
./mvnw -Pnative verify             # the same, then the native executable target/time-deposit-kata, started and tested
./mvnw -Pperformance verify        # performance tests against the jar, see PERFORMANCE.md
./mvnw -Pnative,performance verify # performance tests against the native executable
```

## Run

Everything in containers (PostgreSQL and the native executable, `demo` profile with sample data):

```bash
cd java
POSTGRES_PASSWORD=change-me APP_DB_PASSWORD=change-me-too docker compose up --build
```

The API listens on `127.0.0.1:8080` only. PostgreSQL is not published; Flyway migrates as the schema owner
`timedeposits`, and the service connects as `timedeposits_app`, which may only read and update rows.

Or start PostgreSQL yourself and run the jar in the `demo` profile:

```bash
docker run -d --name timedeposits -p 127.0.0.1:5432:5432 \
  -e POSTGRES_DB=timedeposits -e POSTGRES_USER=timedeposits -e POSTGRES_PASSWORD=timedeposits \
  postgres:18-alpine
./mvnw spring-boot:run -Dspring-boot.run.profiles=demo
```

The service and PostgreSQL may start in any order: before it starts, the service waits up to a minute for the
database to accept connections. Ctrl+C or `SIGTERM` shuts it down cleanly, also while it waits.

Without the `demo` profile the service loads no sample data, serves no Swagger UI and has no database
credentials of its own: set them with `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`,
`SPRING_DATASOURCE_PASSWORD` and, for a separate migration user, `SPRING_FLYWAY_USER` and `SPRING_FLYWAY_PASSWORD`.

| Setting | Default | Meaning |
|---------|---------|---------|
| `TIME_DEPOSITS_ZONE` | `UTC` | The bank's time zone; "today" for the default as-of date |
| `TIME_DEPOSITS_BALANCE_UPDATE_BATCH_SIZE` | `10000` | Deposits read, credited and committed per batch |
| `TIME_DEPOSITS_API_DOCUMENTATION` | `false` (`true` in `demo`) | Serve Swagger UI and `/v3/api-docs`; otherwise they answer `404` |

The documentation switch is checked per request rather than as a Spring condition, because the native image fixes
its beans at build time.

## Trigger the endpoints with Swagger

1. Open <http://localhost:8080/swagger-ui/index.html>. The OpenAPI contract is at
   <http://localhost:8080/v3/api-docs> and, committed, in [openapi.yaml](openapi.yaml).
2. **List all time deposits:** expand `GET /time-deposits`, click **Try it out**, then **Execute**.
3. **Update all balances:** expand `POST /time-deposits/balance-updates`, click **Try it out**, optionally
   enter `date` (`yyyy-MM-dd`, not after today; empty means today), then **Execute**. The response counts the
   credited deposits; retrieve the deposits again to see the new balances. A second run in the same month
   credits nothing.

The same with curl:

```bash
curl http://localhost:8080/time-deposits
curl -X POST "http://localhost:8080/time-deposits/balance-updates"
curl -X POST "http://localhost:8080/time-deposits/balance-updates?date=2026-11-16"
```

## Errors

Every error the service produces is an [RFC 9457](https://www.rfc-editor.org/rfc/rfc9457) problem detail
(`application/problem+json`) with the service's own code, for example:

```json
{"type": "urn:time-deposits:error:TD-1001", "title": "Invalid parameter", "status": 400,
 "detail": "A request parameter or header has an invalid value", "instance": "/time-deposits/balance-updates",
 "code": "TD-1001"}
```

| Code | Status | Meaning |
|------|--------|---------|
| `TD-1000` | the error's own 4xx | Any other invalid request |
| `TD-1001` | 400 | Malformed `date` |
| `TD-1002` | 404 | Unknown path |
| `TD-1003` | 405 | Unsupported method (the `Allow` header names the supported ones) |
| `TD-1004` | 406 | The client does not accept JSON |
| `TD-1005` | 400 | Missing required request value |
| `TD-1006` | 400 | As-of date after today |
| `TD-1007` | 409 | Another balance update is running |
| `TD-5000` | 500, or the error's own 5xx | Unexpected error |
| `TD-5001` | 503 | The database cannot be reached or has no free connection within 5 s; `Retry-After: 5` |

Requests that Tomcat rejects while parsing the URL, such as malformed percent-encoding, get Tomcat's own `400`
before the service sees them. Pool size is `SPRING_DATASOURCE_HIKARI_MAXIMUM_POOL_SIZE` (default 10); a balance
update holds two connections.

Client errors are logged at INFO, unavailability at WARN without a stack trace, with control characters in request values replaced so they cannot forge log
lines. Unexpected errors are logged at ERROR with the stack trace and answered with a generic message.

## Architecture

Hexagonal (ports and adapters) with conventional package names. `ArchitectureTest` enforces the dependency rule.

| Package | Role | Contents |
|---------|------|----------|
| `entities` | core | `TimeDeposit`, `Withdrawal` |
| `services` | core and its ports | `TimeDepositService`, `TimeDepositCalculator`, `InterestPolicy`, `InterestPlan`; the ports `TimeDepositRepository` and `BalanceUpdateLock` |
| `controllers` | inbound adapter | `TimeDepositController`, the problem-detail handlers and `ErrorType` |
| `responses` | inbound adapter | the JSON models: `TimeDepositResponse`, `WithdrawalResponse`, `BalanceUpdateResponse`, `ProblemResponse` |
| `repositories` | outbound adapter | SQL through `JdbcClient`, the PostgreSQL advisory lock |
| `config` | wiring | beans, properties, the bank's clock, OpenAPI and Flyway setup |

The core knows no Spring, SQL or HTTP. It owns the interfaces it needs, so the SQL code depends on the core and
nothing in the core depends on an adapter.

In the native executable, Flyway's own classpath scanner cannot read the image's resources, so the Flyway
configuration hands it the migrations, found through Spring, instead.

## The balance update

1. Takes a transaction-level PostgreSQL advisory lock with `pg_try_advisory_xact_lock` on its own connection. If
   another update holds it, the call is answered with `409` at once.
2. Reads the deposits not credited on or after the as-of date in batches by ascending `id` (keyset pagination).
   The database filter is a superset of any policy's due rule; the policy then decides, so a later run in the same
   month reads the deposits credited earlier in that month and credits none of them.
3. Lets the calculator credit each deposit that its plan's `InterestPolicy` says is due (by default: not yet
   credited in the as-of month or later).
4. Writes each batch with one `UPDATE ... FROM unnest(...)`, which commits on its own. The statement only updates a
   deposit whose `lastInterestAppliedDate` and `balance` are still the values that were read, so even without the
   lock no deposit is credited twice and no concurrent change to a balance is overwritten; the next run in the
   month credits the skipped deposit.
5. If the database rejects a batch's data, it splits the batch in halves until the rejected deposits are alone,
   leaves them as they were and logs them at ERROR. Any other failure stops the run; repeating it credits only what is left.
6. Logs the as-of date, the credited and rejected deposits and the duration, and returns the same counts.

## Interest rules

Each plan type has an `InterestPolicy`: the month's interest for a deposit on a date, and whether a deposit is due
on that date. The calculator rounds the interest half-up to cents, adds it and records the date. The standard
plans are the `InterestPlan` enum. A new or more complex rule (tiers, compounding, another credit
period) is a new `InterestPolicy` Spring bean; it is registered for its plan type automatically and no existing
class changes.

## Tests

| Test | Kind | Proves |
|------|------|--------|
| `TimeDepositCalculatorTest` | unit | The reference results as literal values, unchanged by the move to `BigDecimal` except the precision defects listed last: plan age boundaries (29/30/31, 45/46, 365/366 days), unknown and wrongly cased plans, half-cent ties, date stamping. Each precision defect with its exact result and the reference's value. Due dates, custom policies, duplicate plan types |
| `TimeDepositServiceTest` | unit, in-memory repository and lock | Default date in the bank's time zone, future dates, batch boundaries, only due deposits, rejected deposits, the lock |
| `TimeDepositApiTest` | Spring and PostgreSQL | Both endpoints end to end with batches of 2: all deposits with withdrawals, money as strings, at most one credit per month (also across a year end and back-dated), future dates, `409` while the lock is held, concurrent runs, the concurrent-change check, a rejected balance, an aborted run resumed, the OpenAPI contract, every problem detail and its log line |
| `ArchitectureTest` | ArchUnit | The hexagonal dependency rule: the core depends on no adapter, Spring, SQL or HTTP |
| `ClasspathMigrationsTest` | unit | How the native executable finds the Flyway migrations and callbacks below each location, reads them, and treats a missing location |
| `ApplicationIT` | the built jar or native executable as a process | Starts the artifact against PostgreSQL with the least-privilege users and the `demo` profile: sample data, a credit run and its repeat, Swagger UI and a served contract identical to `openapi.yaml`, problem details, health probes, no DDL or insert rights, no warning or error in its log; without `demo`, no Swagger UI or contract; started before its database, it waits for it and still stops at once |
| `TimeDepositPerformanceIT` | the built artifact under load | Batch duration, peak memory and HOT updates, see [PERFORMANCE.md](PERFORMANCE.md) |

## CI

`.github/workflows/java.yml` runs `./mvnw -Pnative -DquickBuild verify` on pushes to `main` on the self-hosted
runner labelled `self-hosted, o1, kata`, so the native executable is built and `ApplicationIT` runs against it.
Pull requests do not trigger it, so no code from outside the repository runs on that machine.
`.github/workflows/java-performance.yml` runs both performance profiles when started by hand.
`.github/workflows/java-release.yml` runs on a `v*` tag matching the project version: it tests the jar, builds the
optimized executable in the Dockerfile's Oracle Linux 9 build stage (glibc 2.34, so it runs on older systems than
the runner's), runs `ApplicationIT` against that exact executable and publishes it with the jar and `SHA256SUMS` as
a GitHub release.

- **Pinning:** actions are pinned by commit SHA and container images by digest. CI and the Docker image use the same
  GraalVM: release 25.6.5.1, which is JDK 25.0.5.1 (the image tag `25i6-25.0.5.1` names both).
- **Caching:** the runner is persistent, so the Maven repository, the GraalVM in the tool cache and the
  Testcontainers images stay on it between runs.
- **Speed:** `-DquickBuild` builds the native image with `-Ob`, which skips the optimisations a release image gets
  (the Docker image is built without it). A newer push cancels the run of an older one, and changes outside
  `java/` or only to Markdown do not start a run.
