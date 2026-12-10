# Performance

`TimeDepositPerformanceIT` starts the built artifact, the jar or the native executable, as its own process and
drives it over HTTP, the way a client would.

- **Process:** each scenario starts a fresh application process with `-Xmx384m`. "Peak RSS" is the process's
  peak resident memory (`VmHWM`) at the end of the scenario, so it includes the heap, the metaspace or image heap,
  the threads and the connection pool. It does not include PostgreSQL's memory.
- **Data:** mixed plans, ages and balances, with two withdrawals per deposit.
- **Database:** PostgreSQL 18 in Testcontainers on tmpfs with `fsync`, `synchronous_commit` and `full_page_writes`
  off. These timings do not include durable disk commits and are not production capacity estimates.
- **Checks:** status 200, expected credit counts, under 120 s, peak RSS under 1 GiB and at least 90% HOT updates
  (row updates that avoid rewriting indexes).

Run them with:

```bash
./mvnw -Pperformance verify        # the jar
./mvnw -Pnative,performance verify # the native executable
```

`.github/workflows/java-performance.yml` runs both when started by hand.

## Workload

One `POST /time-deposits/balance-updates?date=2025-01-15` at each size: 10,000, 100,000 and 1,000,000
deposits, of which about 93% are due. The test logs elapsed time, peak RSS and HOT update percentage.
GET returns every deposit and withdrawal in one unpaginated response; this bulk-update benchmark does not
measure retrieval performance.

## Design choices

| Choice | Why |
|--------|-----|
| Plain SQL through `JdbcClient` | Retrieval is one join query without a transaction; each update batch is written with a single `UPDATE ... FROM unnest(ids, balances, dates, previous dates)` instead of one statement per row |
| Keyset pagination by `id`, batches of 10,000 committed one by one | Memory is bounded by the batch size, not the table size; a stopped run keeps its credited batches and a repeated run continues with the rest |
| Skip deposits credited on or after the as-of date | A same-date repeat skips rows already credited; rows that never earned interest can still be read. A later date in the same month can credit newly eligible deposits. |
| A transaction-level advisory lock on its own connection | Serializes balance updates without locking each row; a second run is answered `409` at once instead of holding a connection while it waits |
| `fillfactor = 50` and no index on `lastInterestAppliedDate` | The new row versions fit on the same page and no index changes, so the monthly update is a HOT update that does not touch the indexes |
| Index on (`timeDepositId`, `date`, `id`) including `amount` | Withdrawals are read in order from the index alone |
| Virtual threads (`spring.threads.virtual.enabled`) | A request waiting on the database does not hold a platform thread |
| Plan lookup by map | Constant time per deposit |
