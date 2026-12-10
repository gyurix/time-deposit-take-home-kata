# Assumptions

This records decisions where the brief leaves room for interpretation, plus intentional departures from the
reference. Those departures are not claims of exact compatibility.

## High importance

| What | Why | Code | Test |
|------|-----|------|------|
| **Architecture.** The business core has no web, database or framework code. Web and database code plug into it. Services use framework-free contracts in `db.repositories`; their JDBC implementations and row mappers stay on the database side. | The brief asks for hexagonal architecture. What makes it hexagonal is which way the dependencies point, not the folder names. | [ports][arch-port] | [rules][arch-test] |
| **Deployment.** Neither endpoint authenticates callers. Only run this kata on a trusted machine and network. | Authentication is outside the brief. The API defaults to loopback; Compose publishes its port only on host loopback. | [default address][server-address] · [Compose binding][compose-port] | — |
| **Concurrent runs.** The database lock allows one balance run at a time. A competing run that reaches the lock gets `409`. Each write also checks the previous balance and credit date. | Keep overlapping runs from paying twice and avoid overwriting balance changes. | [lock][lock] · [guarded write][cas] | [tests][concurrent-test] |
| **Money precision.** Decimal arithmetic intentionally changes some legacy outputs. For example, an eligible basic deposit at 18.00 becomes 18.02 instead of 18.01. | The legacy binary floating-point value can land just below a half-cent tie. The tests show examples, not an exhaustive list. The correction would need approval before replacing the production calculator. | [interest][precision] · [rounding][rounding] | [tests][precision-test] |
| **Once a month.** The API credits each deposit at most once per calendar month. Eligible deposits can earn for both December and January on consecutive days. | The original calculator ignores the last credit date and can pay twice if called twice. The API intentionally changes that behavior so a retry does not pay the same deposit again. | [rule][due] · [query][due-query] | [rule tests][due-test] · [API test][due-api-test] |
| **Original plan rules.** The rates, age boundaries, and unknown-plan behavior are preserved. Plans implement the same policy interface; new plan types can be registered without changing the calculator. | Literal tests characterize the preserved cases; the precision and API differences are listed separately above. | [calculator][calculator] · [plan rule][policy] · [registration][registration] | [results][reference-test] · [new plan][extension-test] |
| **Stopped halfway.** The update saves in batches. Rerunning the same date scans again and skips already credited deposits. A deposit rejected for a data-integrity error is logged and counted. | One bad record or a crash must not block everyone else or pay anyone twice. | [batches][batches] · [skip bad rows][isolation] | [tests][partial-test] |

## Medium importance

| What | Why | Code | Test |
|------|-----|------|------|
| **Back-dated runs.** Use the supplied date for eligibility and the current stored balance for the amount. No balance is reconstructed, no missed months are paid automatically, and a run cannot credit a month at or before the last credited month. | The schema stores a current balance and the last credit date, not historical balance snapshots or a payment ledger. | [rule][due] · [interest][precision] | [test][due-api-test] |
| **Date in the future.** Refused. | It would mark a future month as paid and block every run until then. | [code][future] | [test][future-test] |
| **Date parameter.** Optional `date`, written like `2025-01-31`. Empty means today. | A standard date format nobody can misread. | [code][date-param] | [bad date][request-error-test] |
| **Zero interest.** An unrounded interest amount of zero is not marked as paid. A positive amount that rounds to zero cents still records the date and counts as credited. | The reference checks for positive interest before rounding to cents. | [code][calculator] | [test][zero-test] |
| **Endpoints.** `GET /time-deposits` lists all deposits. `POST /time-deposits/balance-updates` adds interest and returns the total saved interest and counts, not every deposit. | Exactly two endpoints. POST because it changes money; the reply stays small even with millions of deposits. | [code][endpoints] | [test][endpoints-test] |
| **Money in responses.** Amounts are sent as text, like `"1234567.89"`. | Some clients turn numbers into floating point and lose cents. | [code][money-json] | [test][order-test] |
| **Order.** Deposits by id; withdrawals by date. | The same request always gives the same order. | [query][order] | [test][order-test] |
| **Plan names.** Spelling must match exactly: `Basic` earns nothing. Student interest stops at 366 days of age. | That is what the original code does. | [plans][plans] | [tests][plan-test] |
| **Today.** "Today" means today in the bank's time zone (UTC unless configured), not the server's. | The result must not depend on where the server runs. | [code][today] · [time zone][zone] | [test][today-test] |
| **Withdrawals.** Shown, but not used for interest; they are assumed to be already taken off the balance. Adding withdrawals is out of scope. | The original calculator ignores them, and the brief asks for no endpoint to create them. | [query][order] | [test][order-test] |

## Low importance

| What | Why | Code | Test |
|------|-----|------|------|
| **Before the opening date.** An update dated before a deposit was opened adds nothing to it. | Same as the original code. | [calculator][calculator] | [test][before-open] |
| **Busy database.** The answer is "unavailable, retry in 5 seconds" (`503`) instead of a generic error. | Callers know to retry instead of giving up. | [code][unavailable] | [test][unavailable-test] |
| **Database permissions.** The service may only read and update rows. A separate owner account creates the tables. | A bug or an attack through the service cannot drop or alter tables. | [grants][grants] | [test][grants-test] |
| **Database starting late.** The service retries startup connection failures for about a minute. It does not retry bad credentials. | Give PostgreSQL time to start without hiding configuration errors. | [config][db-start] | [test][db-start-test] |
| **Demo data and Swagger UI.** Only `demo` seeds sample deposits. Swagger is enabled by default in `demo` and can be enabled separately, as `scripts/run.sh` does. | Keep sample data and interactive docs opt-in outside local runs. | [sample data][seed] · [Swagger setup][swagger] | [no demo data][seed-test] · [no Swagger by default][swagger-test] |
| **Health check.** On a separate port, `8081`. It is not one of the two endpoints. | Monitoring needs it, but it must not count as or mix with the API. | [config][health] | [test][health-test] |
| **Interest history.** Each payment updates the balance directly. A full payment ledger is out of scope. | The given tables have no place for it. | [save][cas] | — |
| **Java version.** Java 25 instead of 17. | Needed for the fast native build. The other languages' starters are untouched. | [build][java] | — |
| **Negative amounts.** The database refuses a negative balance and a zero or negative withdrawal. | A time deposit cannot be overdrawn. | [table][checks] | — |
| **Table names.** Exactly as given, camelCase. Ids are created by the database. | The brief specifies them. | [tables][schema] | — |

[arch-port]: java/src/main/java/org/ikigaidigital/db/repositories/TimeDepositRepository.java
[arch-test]: java/src/test/java/org/ikigaidigital/ArchitectureTest.java#L15-L49
[lock]: java/src/main/java/org/ikigaidigital/db/repositories/jdbc/PostgresBalanceUpdateLock.java#L27-L34
[cas]: java/src/main/java/org/ikigaidigital/db/repositories/jdbc/JdbcTimeDepositRepository.java#L69-L81
[concurrent-test]: java/src/test/java/org/ikigaidigital/controllers/TimeDepositApiTest.java#L162-L195
[server-address]: java/src/main/resources/application.yml#L27-L28
[compose-port]: java/compose.yaml#L45-L46
[request-error-test]: java/src/test/java/org/ikigaidigital/controllers/TimeDepositApiTest.java#L293-L310
[precision]: java/src/main/java/org/ikigaidigital/services/policies/InterestPlan.java#L30-L34
[rounding]: java/src/main/java/org/ikigaidigital/services/TimeDepositCalculator.java#L32
[precision-test]: java/src/test/java/org/ikigaidigital/services/TimeDepositCalculatorTest.java#L55-L69
[due]: java/src/main/java/org/ikigaidigital/services/policies/InterestPolicy.java#L14-L16
[due-query]: java/src/main/java/org/ikigaidigital/db/repositories/jdbc/JdbcTimeDepositRepository.java#L42-L50
[due-test]: java/src/test/java/org/ikigaidigital/services/TimeDepositCalculatorTest.java#L85-L100
[due-api-test]: java/src/test/java/org/ikigaidigital/controllers/TimeDepositApiTest.java#L125-L140
[calculator]: java/src/main/java/org/ikigaidigital/services/TimeDepositCalculator.java#L26-L37
[policy]: java/src/main/java/org/ikigaidigital/services/policies/InterestPolicy.java
[registration]: java/src/main/java/org/ikigaidigital/config/ApplicationConfiguration.java#L32-L33
[reference-test]: java/src/test/java/org/ikigaidigital/services/TimeDepositCalculatorTest.java#L24-L45
[extension-test]: java/src/test/java/org/ikigaidigital/services/TimeDepositCalculatorTest.java#L107
[batches]: java/src/main/java/org/ikigaidigital/services/TimeDepositService.java#L46-L75
[isolation]: java/src/main/java/org/ikigaidigital/db/repositories/jdbc/JdbcTimeDepositRepository.java#L54-L64
[partial-test]: java/src/test/java/org/ikigaidigital/controllers/TimeDepositApiTest.java#L231-L265
[future]: java/src/main/java/org/ikigaidigital/services/TimeDepositService.java#L38-L44
[future-test]: java/src/test/java/org/ikigaidigital/services/TimeDepositServiceTest.java#L51-L59
[date-param]: java/src/main/java/org/ikigaidigital/controllers/TimeDepositController.java#L58-L62
[zero-test]: java/src/test/java/org/ikigaidigital/services/TimeDepositCalculatorTest.java#L42-L43
[endpoints]: java/src/main/java/org/ikigaidigital/controllers/TimeDepositController.java
[endpoints-test]: java/src/test/java/org/ikigaidigital/controllers/TimeDepositApiTest.java#L268-L276
[money-json]: java/src/main/java/org/ikigaidigital/responses/TimeDepositResponse.java#L22-L25
[order]: java/src/main/java/org/ikigaidigital/db/repositories/jdbc/JdbcTimeDepositRepository.java#L31-L39
[order-test]: java/src/test/java/org/ikigaidigital/controllers/TimeDepositApiTest.java#L98-L116
[plans]: java/src/main/java/org/ikigaidigital/services/policies/InterestPlan.java#L14-L16
[plan-test]: java/src/test/java/org/ikigaidigital/services/TimeDepositCalculatorTest.java#L27-L39
[today]: java/src/main/java/org/ikigaidigital/services/TimeDepositService.java#L35
[zone]: java/src/main/java/org/ikigaidigital/config/ApplicationConfiguration.java#L27-L29
[today-test]: java/src/test/java/org/ikigaidigital/services/TimeDepositServiceTest.java#L41-L48
[before-open]: java/src/test/java/org/ikigaidigital/services/TimeDepositCalculatorTest.java#L26
[unavailable]: java/src/main/java/org/ikigaidigital/controllers/ApiExceptionHandler.java#L65-L68
[unavailable-test]: java/src/test/java/org/ikigaidigital/controllers/TimeDepositApiTest.java#L352-L364
[grants]: java/docker/postgres/initdb/10-application-role.sh#L5-L8
[grants-test]: java/src/test/java/org/ikigaidigital/ApplicationIT.java#L172-L181
[seed]: java/src/main/resources/db/demo/afterMigrate__demo_data.sql
[swagger]: java/src/main/java/org/ikigaidigital/config/OpenApiConfiguration.java#L35-L46
[seed-test]: java/src/test/java/org/ikigaidigital/controllers/TimeDepositApiTest.java#L392-L395
[swagger-test]: java/src/test/java/org/ikigaidigital/ApplicationIT.java#L113-L121
[db-start]: java/src/main/java/org/ikigaidigital/config/DatabaseStartupWait.java#L53-L75
[db-start-test]: java/src/test/java/org/ikigaidigital/ApplicationIT.java#L124-L141
[health]: java/src/main/resources/application.yml#L30-L43
[health-test]: java/src/test/java/org/ikigaidigital/ApplicationIT.java#L165-L169
[java]: java/pom.xml#L19
[checks]: java/src/main/resources/db/migration/V1__create_time_deposit_tables.sql#L7-L16
[schema]: java/src/main/resources/db/migration/V1__create_time_deposit_tables.sql
