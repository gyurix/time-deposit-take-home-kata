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
on Linux x86-64/ARM64 or Apple silicon macOS. The API listens on loopback by default. Ctrl+C stops both
processes. For an empty database that persists between runs, use `./scripts/run.sh` instead. The app does not
authenticate requests; keep it off untrusted networks.

If you ran an earlier build against a persistent database, use a fresh database for this version: the initial
Flyway migration changed. Do not delete an existing database or repair its checksum to bypass validation.

Other options: [Docker Compose or an existing PostgreSQL server](java/README.md#run) and
[native builds](java/README.md#build-and-test). See the [script guide](scripts/README.md) for what each script
starts, changes, or resets.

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

### Why the built-in demo adds 3174.64

For the first run with `date` left blank, interest is the current balance times the annual rate divided by
12, rounded half-up **per deposit**. The withdrawal amounts are already reflected in the current balance.

| Eligible sample deposit | Calculation | Interest |
|---|---|---:|
| Basic, 1234567.00 | 1234567 × 1% ÷ 12 = 1028.805833… | 1028.81 |
| Student, 25000.00 | 25000 × 3% ÷ 12 | 62.50 |
| Premium, 500000.00 | 500000 × 5% ÷ 12 = 2083.333333… | 2083.33 |
| **Total** | Sum of the three rounded credits | **3174.64** |

The other student deposit is too old, the younger basic and premium deposits are too new, and the unknown
`gold` plan earns nothing. The premium deposit shown in the table was last credited in the previous month.

### Small, repeatable Swagger scenarios

Stop the built-in demo first. Run `./scripts/run.sh --scratch` and open
[Swagger UI](http://localhost:8080/swagger-ui/index.html). Expand an endpoint, click **Try it out**, then
**Execute**. Run the steps in the order shown; a POST changes what the next POST can credit.

1. **Empty database:** GET returns `[]`. POST with `date=2024-03-01` returns `200`, zero credits and
   `"interestAdded": "0.00"`. Nothing changed.
2. **Load three deposits:** in a second terminal, run `./scripts/seed.sh` (needs `psql`). GET now shows
   basic `18.00`, student `1200.00`, and premium `1200.00`. The basic deposit's withdrawals appear in
   date order even though they are reversed in [the JSON fixture](scripts/fixtures/swagger.json).
3. **Credit March 1:** POST with `date=2024-03-01` gives two credits totaling `"3.02"`. GET shows
   balances of `"18.02"`, `"1203.00"`, and `"1200.00"`:

   | Deposit | Why |
   |---|---|
   | Basic | 60 days old (over 30). `18.00 × 1% ÷ 12 = 0.015` rounds up to `0.02`. |
   | Student | 60 days old (31–365). `1200.00 × 3% ÷ 12 = 3.00`. |
   | Premium | Exactly 45 days old. It must be older than 45 days, so it earns nothing yet. |

4. **Retry March 1:** repeat the same POST. It returns zero credits and `"0.00"`: basic and student are
   already paid for March, and premium is still too young on that date.
5. **Become eligible March 2:** POST with `date=2024-03-02`. Only premium is now eligible (46 days old);
   `1200.00 × 5% ÷ 12 = 5.00`, so GET shows its new balance `"1205.00"`. The two March 1 credits stay put.
6. **Reject a bad date:** POST with `date=01-03-2024` returns `400` / `TD-1001`. A correctly formatted
   future date such as `9999-12-31` returns `400` / `TD-1006`. Neither changes any balance.

Restart the scratch launcher and rerun the seeder to repeat the scenarios. Run `./scripts/seed.sh --list`
to see more [profiles and their expected results](scripts/README.md#seed-profiles). You can also
[load your own fixture](scripts/README.md#load-your-own-fixture).

## Verify and read further

- **Tests:** `./scripts/runTests.sh` runs the default Maven verification suite. It needs running Docker for
  PostgreSQL Testcontainers. Native and performance tests are [opt-in](java/README.md#build-and-test).
- **Contract and implementation:** [OpenAPI](java/openapi.yaml) · [Java guide](java/README.md) ·
  [performance benchmark](java/PERFORMANCE.md).
- **Assignment and process:** [original brief](ORIGINAL-TASK.md) · [assumptions](ASSUMPTIONS.md) ·
  [AI usage](AI_USAGE.md).
- **Packaging:** the [release workflow](.github/workflows/java-release.yml) tests and publishes the jar, the
  Linux x86-64 native binary, and their checksums when a matching version tag is built successfully.
