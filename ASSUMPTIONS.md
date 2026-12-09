# Assumptions

The brief leaves some things open on purpose. This is what I decided for each one, and why. Every link opens the
exact lines of code or the test behind it.

## High importance

| What | Why | Code | Test |
|------|-----|------|------|
| **Architecture.** The business core has no web, database or framework code. Web and database code plug into it. The folders keep familiar names: controllers, services, repositories. | The brief asks for hexagonal architecture. What makes it hexagonal is which way the dependencies point, not the folder names. | [ports][arch-port] | [rules][arch-test] |
| **Deployment.** Neither endpoint authenticates callers. Only run this kata on a trusted machine and network. | Authentication is outside the brief. Compose binds the API to loopback. | [Compose binding][compose-port] | — |
| **Concurrent runs.** Only one balance update runs at a time; a second one is told "busy" (`409`) straight away. Every save also checks that nobody changed the deposit in between. | Two runs at once must never pay interest twice or overwrite each other. | [lock][lock] · [safe save][cas] | [tests][concurrent-test] |
| **Money precision.** All money uses exact decimals instead of floating point. The interest rule is unchanged; only rounding errors are gone. | Floating point cannot store most cent values exactly. Just 3 rare cases change, each tested with old and new value: basic 18.00 now earns 0.02, not 0.01. | [interest][precision] · [rounding][rounding] | [tests][precision-test] |
| **Once a month.** A deposit gets interest at most once per calendar month, however often the update runs. Runs on 31 December and 1 January pay for both months. | The original calculator adds a month on every call, so a simple retry would pay twice. | [rule][due] · [query][due-query] | [rule tests][due-test] · [API test][due-api-test] |
| **Original calculator.** It gives the same results as before, proven with fixed numbers at every age limit. Each plan's rule is its own class, so a new plan is one new class. | The brief says to keep its behaviour and to make the design easy to extend. | [calculator][calculator] · [plan rule][policy] · [registration][registration] | [results][reference-test] · [new plan][extension-test] |
| **Stopped halfway.** The update saves in batches. If it stops, running it again continues where it stopped. A deposit the database refuses is skipped, logged and counted. | One bad record or a crash must not block everyone else or pay anyone twice. | [batches][batches] · [skip bad rows][isolation] | [tests][partial-test] |

## Medium importance

| What | Why | Code | Test |
|------|-----|------|------|
| **Back-dated runs.** An update with an earlier date never pays a month older than one already paid. | Going back in time must not reopen months that were already paid. | [rule][due] | [test][due-api-test] |
| **Date in the future.** Refused. | It would mark a future month as paid and block every run until then. | [code][future] | [test][future-test] |
| **Date parameter.** Optional `date`, written like `2025-01-31`. Empty means today. | A standard date format nobody can misread. | [code][date-param] | [bad date][request-error-test] |
| **Deposits that earned nothing.** They are not marked as paid, so the next run checks them again. | The original only records the date when it actually adds interest. | [code][calculator] | [test][zero-test] |
| **Endpoints.** `GET /time-deposits` lists all deposits. `POST /time-deposits/balance-updates` adds interest and returns counts, not every deposit. | Exactly two endpoints. POST because it changes money; the reply stays small even with millions of deposits. | [code][endpoints] | [test][endpoints-test] |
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
| **Database starting late.** Before it starts, the service waits up to a minute for the database. Ctrl+C still stops it at once. | Containers and servers often start the service before its database is ready; it should wait, not crash. | [config][db-start] | [test][db-start-test] |
| **Demo data and Swagger UI.** Only in the `demo` profile. | Production never gets sample deposits or a public test page. | [sample data][seed] | [no demo data][seed-test] · [no Swagger][swagger-test] |
| **Health check.** On a separate port, `8081`. It is not one of the two endpoints. | Monitoring needs it, but it must not count as or mix with the API. | [config][health] | [test][health-test] |
| **Interest history.** Each payment updates the balance directly. A full payment ledger is out of scope. | The given tables have no place for it. | [save][cas] | — |
| **Java version.** Java 25 instead of 17. | Needed for the fast native build. The other languages' starters are untouched. | [build][java] | — |
| **Negative amounts.** The database refuses a negative balance and a zero or negative withdrawal. | A time deposit cannot be overdrawn. | [table][checks] | — |
| **Table names.** Exactly as given, camelCase. Ids are created by the database. | The brief specifies them. | [tables][schema] | — |
[arch-port]: java/src/main/java/org/ikigaidigital/services/TimeDepositRepository.java
[arch-test]: java/src/test/java/org/ikigaidigital/ArchitectureTest.java#L15-L36
[lock]: java/src/main/java/org/ikigaidigital/repositories/PostgresBalanceUpdateLock.java#L27-L34
[cas]: java/src/main/java/org/ikigaidigital/repositories/JdbcTimeDepositRepository.java#L77-L86
[concurrent-test]: java/src/test/java/org/ikigaidigital/controllers/TimeDepositApiTest.java#L161-L214
[compose-port]: java/compose.yaml#L45
[request-error-test]: java/src/test/java/org/ikigaidigital/controllers/TimeDepositApiTest.java#L288-L298
[precision]: java/src/main/java/org/ikigaidigital/services/InterestPlan.java#L30-L34
[rounding]: java/src/main/java/org/ikigaidigital/services/TimeDepositCalculator.java#L31
[precision-test]: java/src/test/java/org/ikigaidigital/services/TimeDepositCalculatorTest.java#L53-L67
[due]: java/src/main/java/org/ikigaidigital/services/InterestPolicy.java#L14-L16
[due-query]: java/src/main/java/org/ikigaidigital/repositories/JdbcTimeDepositRepository.java#L52-L57
[due-test]: java/src/test/java/org/ikigaidigital/services/TimeDepositCalculatorTest.java#L83-L93
[due-api-test]: java/src/test/java/org/ikigaidigital/controllers/TimeDepositApiTest.java#L126-L136
[calculator]: java/src/main/java/org/ikigaidigital/services/TimeDepositCalculator.java#L25-L36
[policy]: java/src/main/java/org/ikigaidigital/services/InterestPolicy.java
[registration]: java/src/main/java/org/ikigaidigital/config/ApplicationConfiguration.java#L32-L33
[reference-test]: java/src/test/java/org/ikigaidigital/services/TimeDepositCalculatorTest.java#L22-L43
[extension-test]: java/src/test/java/org/ikigaidigital/services/TimeDepositCalculatorTest.java#L105
[batches]: java/src/main/java/org/ikigaidigital/services/TimeDepositService.java#L41-L59
[isolation]: java/src/main/java/org/ikigaidigital/repositories/JdbcTimeDepositRepository.java#L64-L73
[partial-test]: java/src/test/java/org/ikigaidigital/controllers/TimeDepositApiTest.java#L230-L243
[future]: java/src/main/java/org/ikigaidigital/services/TimeDepositService.java#L33-L38
[future-test]: java/src/test/java/org/ikigaidigital/services/TimeDepositServiceTest.java#L44
[date-param]: java/src/main/java/org/ikigaidigital/controllers/TimeDepositController.java#L68-L72
[zero-test]: java/src/test/java/org/ikigaidigital/services/TimeDepositCalculatorTest.java#L41
[endpoints]: java/src/main/java/org/ikigaidigital/controllers/TimeDepositController.java
[endpoints-test]: java/src/test/java/org/ikigaidigital/controllers/TimeDepositApiTest.java#L266
[money-json]: java/src/main/java/org/ikigaidigital/responses/TimeDepositResponse.java#L22-L25
[order]: java/src/main/java/org/ikigaidigital/repositories/JdbcTimeDepositRepository.java#L39-L45
[order-test]: java/src/test/java/org/ikigaidigital/controllers/TimeDepositApiTest.java#L100
[plans]: java/src/main/java/org/ikigaidigital/services/InterestPlan.java#L14-L16
[plan-test]: java/src/test/java/org/ikigaidigital/services/TimeDepositCalculatorTest.java#L25-L37
[today]: java/src/main/java/org/ikigaidigital/services/TimeDepositService.java#L29
[zone]: java/src/main/java/org/ikigaidigital/config/ApplicationConfiguration.java#L27
[today-test]: java/src/test/java/org/ikigaidigital/services/TimeDepositServiceTest.java#L34
[before-open]: java/src/test/java/org/ikigaidigital/services/TimeDepositCalculatorTest.java#L24
[unavailable]: java/src/main/java/org/ikigaidigital/controllers/ErrorType.java#L58
[unavailable-test]: java/src/test/java/org/ikigaidigital/controllers/TimeDepositApiTest.java#L349
[grants]: java/docker/postgres/initdb/10-application-role.sh#L5-L8
[grants-test]: java/src/test/java/org/ikigaidigital/ApplicationIT.java#L171
[seed]: java/src/main/resources/db/demo/afterMigrate__demo_data.sql
[seed-test]: java/src/test/java/org/ikigaidigital/controllers/TimeDepositApiTest.java#L389
[swagger-test]: java/src/test/java/org/ikigaidigital/ApplicationIT.java#L112
[db-start]: java/src/main/java/org/ikigaidigital/config/DatabaseStartupWait.java#L30-L49
[db-start-test]: java/src/test/java/org/ikigaidigital/ApplicationIT.java#L123
[health]: java/src/main/resources/application.yml#L27-L40
[health-test]: java/src/test/java/org/ikigaidigital/ApplicationIT.java#L164
[java]: java/pom.xml#L19
[checks]: java/src/main/resources/db/migration/V1__create_time_deposit_tables.sql#L8-L17
[schema]: java/src/main/resources/db/migration/V1__create_time_deposit_tables.sql
