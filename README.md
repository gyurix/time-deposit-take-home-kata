# Time Deposit API

Java solution to the [time deposit kata](ORIGINAL-TASK.md): two REST operations backed by PostgreSQL. Literal
regression tests pin the original plan rates and age boundaries. This is **not exact legacy parity**: decimal
arithmetic corrects some payouts, and POST credits each deposit at most
once per calendar month. See [decisions and trade-offs](ASSUMPTIONS.md#high-importance).

## Run the seeded demo

```bash
./scripts/runWithData.sh
```

This builds the JVM app and starts a fresh, seeded PostgreSQL database on port `54329`. On first use it downloads
PostgreSQL 18 and, if needed, JDK 25 into `.tools/` and verifies their checksums. No Docker or root required
on Linux x86-64/ARM64 or Apple silicon macOS. Ctrl+C stops both processes. For an empty database that persists
between runs, use `./scripts/run.sh` instead. Use these commands only on a trusted machine and network: the app
does not authenticate requests.

If you ran an earlier build against a persistent database, use a fresh database for this version: the initial
Flyway migration changed. Do not delete an existing database or repair its checksum to bypass validation.

Other options: [Docker Compose or an existing PostgreSQL server](java/README.md#run) and
[native builds](java/README.md#build-and-test).

## Try the two endpoints

Open Swagger UI at <http://localhost:8080/swagger-ui/index.html>.

1. **List all deposits:** open `GET /time-deposits`, click **Try it out**, then **Execute**.
   The first sample deposit starts at `"1234567.00"` and has two withdrawals.
2. **Add this month's interest:** open `POST /time-deposits/balance-updates`, click **Try it out** and **Execute**.
   Leave `date` empty for today. On a fresh demo database, three deposits earn `"3174.64"` in total.
3. **Check the result:** run GET again. The first deposit now has a balance of `"1235595.81"`. Repeat POST with
   the response's `asOfDate` as `date`: on the unchanged dataset it reports zero credits and `"0.00"` added.

The same with curl:

```bash
curl http://localhost:8080/time-deposits
curl -X POST "http://localhost:8080/time-deposits/balance-updates"
```

## Verify and read further

- **Tests:** `./scripts/runTests.sh` runs the default Maven verification suite. It needs running Docker for
  PostgreSQL Testcontainers. Native and performance tests are [opt-in](java/README.md#build-and-test).
- **Contract and implementation:** [OpenAPI](java/openapi.yaml) · [Java guide](java/README.md) ·
  [performance benchmark](java/PERFORMANCE.md).
- **Assignment and process:** [original brief](ORIGINAL-TASK.md) · [assumptions](ASSUMPTIONS.md) ·
  [AI usage](AI_USAGE.md).
- **Packaging:** the [release workflow](.github/workflows/java-release.yml) tests and publishes the jar, the
  Linux x86-64 native binary, and their checksums when a matching version tag is built successfully.
