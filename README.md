# Time Deposit API

My Java solution to the [time deposit kata](ORIGINAL-TASK.md). The bank's existing interest calculator keeps its
results and now sits behind a REST API with exactly two endpoints, backed by PostgreSQL.

- **Same results as the original calculator**, proven by tests with fixed expected numbers at every age limit.
- **Interest is paid at most once a month per deposit**, so a retried, repeated or parallel update never pays twice.
- **Exact money**: decimals everywhere, never floating point.
- **Ready to run**: a tested native binary on every release, Docker Compose for a full local setup, and CI on every
  push.

## How to read this project

| Start with | What you find |
|------------|---------------|
| [ORIGINAL-TASK.md](ORIGINAL-TASK.md) | The assignment, unchanged |
| [ASSUMPTIONS.md](ASSUMPTIONS.md) | Every open point of the brief, what I decided and why, with links to the code and the test for each |
| [java/README.md](java/README.md) | Build options, settings, error codes, architecture, the balance update step by step, the test suite |
| [java/openapi.yaml](java/openapi.yaml) | The API contract; a test fails if it no longer matches the code |
| [java/PERFORMANCE.md](java/PERFORMANCE.md) | Load tests: up to 1,000,000 deposits, latency, memory |
| [AI_USAGE.md](AI_USAGE.md) | How I used AI: setup, models, turns and tokens |

To walk through the code, follow the "High importance" table in [ASSUMPTIONS.md](ASSUMPTIONS.md): every row links
straight to the lines that implement it and to the test that proves it.

## Run it

### Option 1: one script (installs what it needs)

```bash
./scripts/runWithData.sh   # sample data and Swagger UI, with a fresh database on every start
./scripts/run.sh           # an empty database that keeps its data between runs
./scripts/runTests.sh      # every test; needs Docker, which the tests use to start PostgreSQL
```

On first use, the scripts download JDK 25 (the GraalVM that CI uses, unless a JDK 25 is installed already) and
PostgreSQL 18 into `.tools/`, each checked against a pinned checksum. Running needs no Docker and no root rights,
on Linux x86-64 or ARM64 and on macOS with Apple silicon. Ctrl+C stops the service and its database.

### Option 2: download the release (nothing to build)

You need Docker for PostgreSQL, plus either Linux x86-64 with glibc 2.34 or newer (Ubuntu 22.04, Debian 12, RHEL 9
or later) for the native binary, or Java 25 for the jar.

```bash
docker run -d --name timedeposits -p 127.0.0.1:5432:5432 \
  -e POSTGRES_DB=timedeposits -e POSTGRES_USER=timedeposits -e POSTGRES_PASSWORD=timedeposits \
  postgres:18-alpine

curl -LO https://github.com/gyurix/time-deposit-take-home-kata/releases/download/v1.0.0/time-deposit-kata-v1.0.0-linux-x86_64
chmod +x time-deposit-kata-v1.0.0-linux-x86_64
./time-deposit-kata-v1.0.0-linux-x86_64 --spring.profiles.active=demo
```

On any other system, download `time-deposit-kata-v1.0.0.jar` from the same
[release](https://github.com/gyurix/time-deposit-take-home-kata/releases/tag/v1.0.0) and run
`java -jar time-deposit-kata-v1.0.0.jar --spring.profiles.active=demo`. `SHA256SUMS` lists the files' checksums.

The `demo` profile loads sample deposits and serves Swagger UI. Without it, the service starts empty and expects
real database credentials, see [java/README.md](java/README.md#run).

### Option 3: Docker Compose (only Docker needed)

Builds the native image inside Docker and starts it with PostgreSQL:

```bash
cd java
POSTGRES_PASSWORD=change-me APP_DB_PASSWORD=change-me-too docker compose up --build
```

### Option 4: build and test from source

Needs JDK 25 and Docker, or use `./scripts/runTests.sh`; see
[java/README.md](java/README.md#build-and-test).

```bash
cd java
./mvnw verify
```

## Try the two endpoints

Open Swagger UI at <http://localhost:8080/swagger-ui/index.html>.

1. **List all deposits:** open `GET /time-deposits`, click **Try it out**, then **Execute**.
   The first sample deposit starts at `"1234567.00"` and has two withdrawals.
2. **Add this month's interest:** open `POST /time-deposits/balance-updates`, click **Try it out** and **Execute**.
   Leave `date` empty for today, or enter a past date like `2026-11-16`. The reply counts the deposits that were
   paid.
3. **See the result:** run step 1 again. Running step 2 again in the same month pays nothing more.

The same with curl:

```bash
curl http://localhost:8080/time-deposits
curl -X POST "http://localhost:8080/time-deposits/balance-updates"
```

## Releases

Pushing a tag like `v1.0.0` runs [java-release.yml](.github/workflows/java-release.yml). It tests the jar, builds
an optimized native binary on Oracle Linux 9 so it runs on older Linux systems too, tests that exact binary against
PostgreSQL, and publishes it with the jar and checksums as a GitHub release.
