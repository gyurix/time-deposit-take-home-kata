# Local scripts

Run these from the repository root. The launchers build the JAR without running tests, use PostgreSQL on
`127.0.0.1:54329`, and show Swagger on port `8080`. Run only one launcher at a time; stop it with Ctrl+C.
On the supported platforms they fetch and checksum any required tools under `.tools/`; they do not need Docker.

| Script | What it does | What it does not do |
|---|---|---|
| [`runWithData.sh`](runWithData.sh) | Starts the `demo` profile with seven built-in deposits and three withdrawals. Resets only `.tools/data/demo` on each start. | Does not use the JSON fixture or reset the persistent app database. |
| [`run.sh`](run.sh) | Starts without sample data, enables Swagger, and keeps its database in `.tools/data/app`. Put `--scratch` first to start empty every time in `.tools/data/scratch` instead. | Does not import data. The default does not clear anything; `--scratch` resets only the scratch database. |
| [`seed.sh [profile or path]`](seed.sh) | Loads a named JSON fixture or custom file into an **empty, already migrated** database using `psql`. Defaults to `swagger`. | Does not build or start the app, create tables, reset data, or call either API endpoint. |
| [`runTests.sh`](runTests.sh) | Runs Maven `verify` and passes through Maven arguments. Requires running Docker for the isolated Testcontainers databases. | Does not use the demo/scratch database or leave the service running. Native and performance tests are opt-in. |
| [`common.sh`](common.sh) | Shared setup, tool downloads, local database lifecycle, and launch helpers. | Not a command to run directly. |

The API listens on `127.0.0.1` by default. Both launchers pass remaining arguments to Spring Boot, e.g.
`--server.port=8090`. The app does not authenticate requests. Do not expose it to untrusted clients.
The [Compose initialization script](../java/docker/postgres/initdb/10-application-role.sh) runs automatically
when the Compose PostgreSQL volume is new. It creates the restricted application role, not the tables or the
sample data. Do not run it manually. The [Maven wrapper](../java/mvnw) (Windows: [`mvnw.cmd`](../java/mvnw.cmd))
selects the pinned Maven version and runs the goals you pass; it does not start the local demo or seed data.

## Seed profiles

1. Start `./scripts/run.sh --scratch`. Wait for Swagger to respond; Flyway must
   finish before the import.
2. In another terminal, run `./scripts/seed.sh --list` to see the profile names, then run e.g.
   `./scripts/seed.sh eligibility`. The launchers provide PostgreSQL 18; a custom server must be 16 or newer.
   Install the PostgreSQL client (`psql`) if it is not on your PATH.
3. Execute `GET /time-deposits` in Swagger to see the loaded rows. To repeat from a clean slate, stop
   the scratch launcher and restart it before seeding again. Profiles are fixtures, not Spring profiles.

| Profile | Try in Swagger | Expected result |
|---|---|---|
| [`swagger`](fixtures/swagger.json) | POST with `date=2024-03-01`, then repeat, then use `2024-03-02`. | Two credits totaling `3.02`, then zero, then one premium credit of `5.00`. See [the full walkthrough](../README.md#small-repeatable-swagger-scenarios). |
| [`rounding`](fixtures/rounding.json) | POST with `date=2024-03-01`, then GET. | Three credits totaling `0.03`: basic `17.99 × 1% ÷ 12` rounds to `0.01`; `18.00 × 1% ÷ 12` rounds up to `0.02`. Premium `0.01 × 5% ÷ 12` earns positive interest below half a cent: its balance stays `0.01`, but its credit date advances. The zero balance earns nothing and keeps a null date. |
| [`eligibility`](fixtures/eligibility.json) | POST with `date=2024-03-01`, then `2024-04-01`. | March: only the 365-day-old student earns `3.00` (`1200 × 3% ÷ 12`); the 366-day-old student is too old, basic was already paid in March, and `gold` is unknown. April: only basic earns `1.00` (`1200 × 1% ÷ 12`). |

## Load your own fixture

Copy [`swagger.json`](fixtures/swagger.json) and edit it. A file named `scripts/fixtures/my-profile.json`
is automatically available as `./scripts/seed.sh my-profile`. To load a file outside that directory, pass
its path: `./scripts/seed.sh path/to/my-profile.json`. An argument ending in `.json` is a path, not a profile.

The file is a non-empty array of deposits. Each needs `planType`, `openedDate` (`YYYY-MM-DD`), and
`balance` (nonnegative, preferably a string such as `"18.00"`). Omit `lastInterestAppliedDate` or set it
to `null` for never credited. Set `withdrawals` to an array of objects with `date` and positive `amount`,
or omit it or use `null` for none. Dates must be real calendar dates; withdrawals and credits cannot
predate opening. Money accepts up to 17 integer digits and two decimal places; extra precision is
rejected, not rounded. Unknown or duplicate keys are errors. Unknown plan **values** are allowed to
demonstrate the no-interest fallback.

PostgreSQL generates IDs and links withdrawals to the enclosing deposit. The balance already reflects the
withdrawals: loading them does not subtract them again.

The import prints counts after commit. If there are already deposits, it refuses to import. An invalid row
rolls back all rows; PostgreSQL may still skip generated IDs. The default connection is the launchers'
local `timedeposits` database. For another disposable database, set `PGHOST`, `PGPORT`, `PGDATABASE`, and
`PGUSER` (or use `PGSERVICE`). Libpq credentials take precedence over the local demo password. Use the
migration owner or an equivalent role with permission to lock, read and insert into both tables and use
temporary tables; the restricted Compose application role cannot seed.
