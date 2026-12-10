# Local scripts

Run these from the repository root. The launchers build the JAR without running tests, use PostgreSQL on
`127.0.0.1:54329`, and show Swagger on port `8080`. Run only one launcher at a time; stop it with Ctrl+C.
On the supported platforms they fetch and checksum any required tools under `.tools/`; they do not need Docker.

| Script | What it does | What it does not do |
|---|---|---|
| [`runWithData.sh`](runWithData.sh) | Starts the `demo` profile with seven built-in deposits and three withdrawals. Resets only `.tools/data/demo` on each start. | Does not use the JSON fixture or reset the persistent app database. |
| [`run.sh`](run.sh) | Starts without sample data, enables Swagger, and keeps its database in `.tools/data/app`. Put `--scratch` first to start empty every time in `.tools/data/scratch` instead. | Does not import data. The default does not clear anything; `--scratch` resets only the scratch database. |
| [`seed.sh [fixture.json]`](seed.sh) | Loads JSON into an **empty, already migrated** local database using `psql`. Defaults to [the Swagger fixture](fixtures/swagger.json). | Does not build or start the app, create tables, reset data, or call either API endpoint. |
| [`runTests.sh`](runTests.sh) | Runs Maven `verify` and passes through Maven arguments. Requires running Docker for the isolated Testcontainers databases. | Does not use the demo/scratch database or leave the service running. Native and performance tests are opt-in. |
| [`common.sh`](common.sh) | Shared setup, tool downloads, local database lifecycle, and launch helpers. | Not a command to run directly. |

Both launchers pass remaining arguments to Spring Boot; for example, add `--server.address=127.0.0.1` to bind
the API to loopback. The app does not authenticate requests. Use it only on a trusted machine and network.
The [Compose initialization script](../java/docker/postgres/initdb/10-application-role.sh) runs automatically
when the Compose PostgreSQL volume is new. It creates the restricted application role, not the tables or the
sample data. Do not run it manually. The [Maven wrapper](../java/mvnw) (Windows: [`mvnw.cmd`](../java/mvnw.cmd))
selects the pinned Maven version and runs the goals you pass; it does not start the local demo or seed data.

## Load your own fixture

1. Start `./scripts/run.sh --scratch --server.address=127.0.0.1`. Wait for Swagger to respond; Flyway must
   finish before the import.
2. In another terminal, run `./scripts/seed.sh` or copy [`swagger.json`](fixtures/swagger.json), edit it, and
   run `./scripts/seed.sh path/to/your.json`. Install the PostgreSQL client (`psql`) if it is not on your PATH.
3. Execute `GET /time-deposits` in Swagger to see the loaded rows. To repeat from a clean slate, stop
   the scratch launcher, restart it, and load the fixture again.

The file is a non-empty array of deposits. Each needs `planType`, `openedDate` (`YYYY-MM-DD`), and
`balance` (use a string with two decimal places). Omit `lastInterestAppliedDate` or set it to `null` for
never credited. Optional `withdrawals` is an array of objects with `date` and positive `amount`; omit it if
there are none. PostgreSQL generates the IDs and links withdrawals to their enclosing deposit. The balance
already reflects the withdrawals; loading them does not subtract their amounts again.

The import prints deposit and withdrawal counts. If there are already deposits, it refuses to import. An invalid row
rolls back the import. The default connection is the launchers' local `timedeposits` database. For another
disposable local database, set `PGHOST`, `PGPORT`, `PGDATABASE`, and `PGUSER` as needed, and use
`PGPASSFILE` or `PGPASSWORD` for credentials. The role needs permission to insert into both tables;
the restricted Compose application role cannot do so.
