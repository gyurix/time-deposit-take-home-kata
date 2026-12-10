# Time Deposit API (Java)

Spring Boot 4 service around the time deposit calculator, with PostgreSQL persistence, an OpenAPI contract,
Swagger UI and a GraalVM native image. The decisions behind it are in [ASSUMPTIONS.md](../ASSUMPTIONS.md), the
performance benchmark in [PERFORMANCE.md](PERFORMANCE.md).

## Java packages

| Package | Responsibility |
|---|---|
| `services` | Balance updates and interest calculation |
| `services.dtos`, `services.policies`, `services.exceptions` | Service inputs and results, interest rules, and service errors |
| `db.entities` | Deposit and withdrawal state |
| `db.repositories`, `db.repositories.jdbc` | Framework-free persistence interfaces and their PostgreSQL implementations, respectively |
| `db.mappers` | Convert JDBC result rows into entities and write results |
| `controllers`, `responses` | HTTP endpoints, error handling, and response DTOs |

Services depend on the repository interfaces, not on JDBC or Spring.

## Prerequisites

- JDK 25 or newer to build and test; JDK 25 is the target and the version used in CI
- GraalVM Community for JDK 25 and its native toolchain for `-Pnative`
- Docker (Testcontainers starts PostgreSQL for the tests)

Maven is provided by the wrapper.

## Build and test

```bash
cd java
./mvnw verify                      # unit and integration tests, then the jar, started and tested as a process
./mvnw -Pnative verify             # run artifact tests against the native executable instead of the jar
./mvnw -Pperformance verify        # performance tests against the jar, see PERFORMANCE.md
./mvnw -Pnative,performance verify # performance tests against the native executable
```

## Run

For the [seeded JVM quick start](../README.md#run-the-seeded-demo), no containers are needed. To build and run the
native executable and PostgreSQL in Docker instead:

```bash
cd java
POSTGRES_PASSWORD=change-me APP_DB_PASSWORD=change-me-too docker compose up --build
```

Compose binds the API inside the container to `0.0.0.0` but publishes it only on host loopback
(`127.0.0.1:8080`), not PostgreSQL or the management port.
The `demo` profile seeds an empty database; the Compose volume keeps data across restarts. Flyway migrates as
`timedeposits`, and the API's data source uses the more limited `timedeposits_app` role.

Or start PostgreSQL yourself and run the jar in the `demo` profile:

```bash
docker run -d --name timedeposits -p 127.0.0.1:5432:5432 \
  -e POSTGRES_DB=timedeposits -e POSTGRES_USER=timedeposits -e POSTGRES_PASSWORD=timedeposits \
  postgres:18-alpine
./mvnw spring-boot:run -Dspring-boot.run.profiles=demo
```

On startup the service retries connection failures for about a minute. It does not retry bad credentials.

Outside `demo`, the service does not seed data and disables Swagger by default. Set the database connection with
`SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`,
`SPRING_DATASOURCE_PASSWORD` and, for a separate migration user, `SPRING_FLYWAY_USER` and `SPRING_FLYWAY_PASSWORD`.

| Setting | Default | Meaning |
|---------|---------|---------|
| `SERVER_ADDRESS` | `127.0.0.1` | API bind address; overridden inside Compose |
| `TIME_DEPOSITS_ZONE` | `UTC` | The bank's time zone; "today" for the default as-of date |
| `TIME_DEPOSITS_BALANCE_UPDATE_BATCH_SIZE` | `10000` | Deposits read, credited and committed per batch |
| `TIME_DEPOSITS_API_DOCUMENTATION` | `false` (`true` in `demo`) | Serve Swagger UI and `/v3/api-docs`; otherwise they answer `404` |

Do not expose the app directly to untrusted clients. It has no authentication or authorization of its own.
See [deployment assumptions](../ASSUMPTIONS.md#high-importance).

## Trigger the endpoints with Swagger

Follow the [seeded Swagger walkthrough](../README.md#try-the-two-endpoints) or the
[fixed-date scenarios](../README.md#small-repeatable-swagger-scenarios) with the editable JSON fixture.
When enabled, the server also serves the contract at <http://localhost:8080/v3/api-docs.yaml>; the committed
copy is [openapi.yaml](openapi.yaml).

GET returns all deposits. POST's optional `date` is
`yyyy-MM-dd` (for example, `?date=2024-02-16`); omit it for today in the configured time zone. Future dates
are rejected. A past date changes eligibility, not the balance used for the calculation. One run considers
only the supplied month; it does not fill missed months.

First POST against the fresh seeded demo (date shown as an example):

```json
{"asOfDate":"2026-12-10","creditedDeposits":3,"interestAdded":"3174.64","rejectedDeposits":0,"skippedChangedDeposits":0}
```

- `interestAdded` is the exact sum of the balance increases saved by this call, in the same units as the balances.
- Zero credits with no rejected or skipped deposits means nothing qualified: there were no deposits, they had
  already been credited for that month or a later month, or they did not earn interest on that date.
- A `200` with rejections or skips is a partial result. Inspect the logs, resolve the reported problems and
  retry with the same date; already credited deposits will not be credited again.
- GET displays all withdrawals and current balances. It is not paginated; very large tables produce large responses.

## Errors

The [OpenAPI Problem schema](openapi.yaml) lists every application error code, including routing errors.
Application-handled HTTP errors use [RFC 9457](https://www.rfc-editor.org/rfc/rfc9457) problem details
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
| `TD-1006` | 400 | As-of date after today |
| `TD-1007` | 409 | Another balance update is running |
| `TD-5000` | 500, or the error's own 5xx | Unexpected error |
| `TD-5001` | 503 | The database cannot be reached or has no free connection within 5 s; `Retry-After: 5` |

Requests that Tomcat rejects while parsing the URL, such as malformed percent-encoding, get Tomcat's own `400`
before the service sees them. Pool size is `SPRING_DATASOURCE_HIKARI_MAXIMUM_POOL_SIZE` (default 10). The balance
update needs at least two connections: it holds one for the lock and borrows another for database work.

Client errors are logged at INFO and unavailability at WARN without a stack trace. Control characters in request
values are replaced to prevent forged log lines. Unexpected errors are logged at ERROR with the stack trace and
answered with a generic message.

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

1. Tries to take a PostgreSQL advisory lock on its own connection. If another update holds it, the attempt
   returns `409` without waiting for that lock.
2. Reads deposits in ascending `id` batches, excluding rows already credited on or after the as-of date.
3. Lets the calculator credit each deposit that its plan's `InterestPolicy` says is due (by default: not yet
   credited in the as-of month or later).
4. Writes each batch with one `UPDATE ... FROM unnest(...)`, which commits on its own. The statement only updates a
   deposit whose `lastInterestAppliedDate` and `balance` still match the values that were read. Rows skipped
   because either changed are counted separately and can be picked up on a later run if still eligible.
5. On a database data-integrity error, splits the batch until it isolates and logs the rejected deposits. Other
   errors stop the run; previous batches stay committed. Rerunning the same date skips already credited deposits.
6. Reports only credits saved by this call, their total interest, and separate counts for rejections and changed rows.

## Interest rules

The standard plans are in the `InterestPlan` enum. The calculator rounds interest half-up to cents and adds it to
the balance. Positive interest records the as-of date even when it rounds to zero cents. The decimal calculation
intentionally differs from legacy floating-point outputs in some cases; see [rounding examples](../ASSUMPTIONS.md#high-importance).

Add a new plan type, such as a tiered rate, as an `InterestPolicy` Spring bean. It is registered by plan name
without changing the calculator. Its due rule still runs after the database's as-of date filter.

## Tests

| Test | Kind | Proves |
|------|------|--------|
| `TimeDepositCalculatorTest` | unit | Literal balances and credit dates at plan boundaries, unknown and wrongly cased plans, and half-cent ties. Separate examples show where the old and new results differ. Also covers due dates, custom policies, and duplicate plan types |
| `TimeDepositServiceTest` | unit, in-memory repository and lock | Default date in the bank's time zone, future dates, batch boundaries, only due deposits, rejected deposits, the lock |
| `TimeDepositApiTest` | Spring and PostgreSQL | Both endpoints end to end with batches of 2: all deposits with withdrawals, money as strings, at most one credit per month (also across a year end and back-dated), future dates, `409` while the lock is held, concurrent runs, the concurrent-change check, a rejected balance, an aborted run resumed, the OpenAPI contract, every problem detail and its log line |
| `ArchitectureTest` | ArchUnit | The hexagonal dependency rule: the core depends on no adapter, Spring, SQL or HTTP |
| `ClasspathMigrationsTest` | unit | How the native executable finds the Flyway migrations and callbacks below each location, reads them, and treats a missing location |
| `ApplicationIT` | the built jar or native executable as a process | Starts the artifact against PostgreSQL with the least-privilege users and the `demo` profile: sample data, a credit run and its repeat, Swagger UI and a served contract identical to `openapi.yaml`, problem details, health probes, no DDL or insert rights, no warning or error in its log; without `demo`, no Swagger UI or contract; started before its database, it waits for it and still stops at once |
| `TimeDepositPerformanceIT` | the built artifact under load | Batch duration, peak memory and HOT updates, see [PERFORMANCE.md](PERFORMANCE.md) |

## CI

`.github/workflows/java.yml` runs `./mvnw -Pnative -DquickBuild verify` on pushes to `main` on the self-hosted
runner labelled `self-hosted, o1, kata`, so the native executable is built and `ApplicationIT` runs against it.
Pull requests do not trigger this workflow.
`.github/workflows/java-performance.yml` runs both performance profiles when started by hand.
`.github/workflows/java-release.yml` runs on a `v*` tag matching the project version: it tests the jar, builds the
optimized Linux x86-64 executable in the Dockerfile's Oracle Linux 9 build stage (glibc 2.34), runs
`ApplicationIT` against that executable and publishes it with the jar and `SHA256SUMS` if all steps pass.

- **Pinning:** actions are pinned by commit SHA and container images by digest. CI and the Docker image use the same
  GraalVM: release 25.6.5.1, which is JDK 25.0.5.1 (the image tag `25i6-25.0.5.1` names both).
- **Caching:** the runner is persistent, so the Maven repository, the GraalVM in the tool cache and the
  Testcontainers images stay on it between runs.
- **Speed:** `-DquickBuild` builds the native image with `-Ob`, which skips the optimisations a release image gets
  (the Docker image is built without it). A newer eligible push cancels an older run. The push trigger watches
  non-Markdown files under `java/` and the Java workflow itself.
