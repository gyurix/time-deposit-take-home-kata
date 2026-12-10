package org.ikigaidigital.controllers;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.Location;
import org.ikigaidigital.TestPostgres;
import org.ikigaidigital.db.entities.TimeDeposit;
import org.ikigaidigital.db.repositories.TimeDepositRepository;
import org.ikigaidigital.db.repositories.jdbc.PostgresBalanceUpdateLock;
import org.ikigaidigital.services.TimeDepositService;
import org.ikigaidigital.services.dtos.BalanceCredit;
import org.ikigaidigital.services.dtos.SaveOutcome;
import org.ikigaidigital.services.exceptions.BalanceUpdateInProgressException;
import org.ikigaidigital.services.policies.InterestPolicy;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.testcontainers.context.ImportTestcontainers;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.async.AsyncRequestTimeoutException;
import org.springframework.web.server.ResponseStatusException;

import jakarta.servlet.RequestDispatcher;
import javax.sql.DataSource;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {"time-deposits.api-documentation=true", "time-deposits.balance-update.batch-size=2"})
@AutoConfigureMockMvc
@ImportTestcontainers(TestPostgres.class)
@ExtendWith(OutputCaptureExtension.class)
@Sql("/time-deposits.sql")
class TimeDepositApiTest {

    private static final Path CONTRACT = Path.of("openapi.yaml");

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private TimeDepositService updateBalances;

    @Autowired
    private TimeDepositRepository repository;

    @Autowired
    private ApiExceptionHandler exceptionHandler;

    @Autowired
    private Flyway flyway;

    @Test
    void returnsAllDepositsWithTheirWithdrawalsInOrder() {
        assertThat(getDeposits())
                .hasStatusOk()
                .bodyJson().isStrictlyEqualTo("""
                        [
                          {"id": 1, "planType": "basic", "balance": "1234567.00",
                           "openedDate": "2024-01-01", "lastInterestAppliedDate": null,
                           "withdrawals": [
                             {"id": 2, "amount": "100.00", "date": "2024-01-10"},
                             {"id": 1, "amount": "250.00", "date": "2024-01-20"}
                           ]},
                          {"id": 2, "planType": "student", "balance": "10000.00",
                           "openedDate": "2023-01-01", "lastInterestAppliedDate": null, "withdrawals": []},
                          {"id": 3, "planType": "premium", "balance": "1234567.00",
                           "openedDate": "2024-01-01", "lastInterestAppliedDate": null, "withdrawals": []},
                          {"id": 4, "planType": "premium", "balance": "10000.00",
                           "openedDate": "2023-06-01", "lastInterestAppliedDate": "2024-02-05", "withdrawals": []}
                        ]
                        """);
    }

    @Test
    void returnsAnEmptyListWhenThereAreNoDeposits() {
        jdbc.sql("TRUNCATE \"withdrawals\", \"timeDeposits\"").update();
        assertThat(getDeposits()).hasStatusOk().bodyJson().isStrictlyEqualTo("[]");
    }

    @ParameterizedTest(name = "updates as of {0}")
    @CsvSource(delimiter = '|', value = {
            "2024-01-20            | 1234567.00 -, 10000.00 -, 1234567.00 -, 10000.00 2024-02-05",
            "2024-02-16            | 1235595.81 2024-02-16, 10000.00 -, 1239711.03 2024-02-16, 10000.00 2024-02-05",
            "2024-02-16 2024-02-29 | 1235595.81 2024-02-16, 10000.00 -, 1239711.03 2024-02-16, 10000.00 2024-02-05",
            "2024-12-31 2025-01-01 | 1236625.47 2025-01-01, 10000.00 -, 1244876.49 2025-01-01, 10083.51 2025-01-01",
            "2024-12-15 2025-01-15 | 1236625.47 2025-01-15, 10000.00 -, 1244876.49 2025-01-15, 10083.51 2025-01-15",
            "2025-01-15 2024-12-15 | 1235595.81 2025-01-15, 10000.00 -, 1239711.03 2025-01-15, 10041.67 2025-01-15",
            "today                 | 1235595.81 2025-03-04, 10000.00 -, 1239711.03 2025-03-04, 10041.67 2025-03-04"
    })
    void updatesBalancesAtMostOncePerMonthAndOnlyForwards(String asOfDates, String expectedBalances) {
        assertThat(Arrays.stream(asOfDates.split(" ")).map(date -> updateBalances(date.equals("today") ? null : date)))
                .allSatisfy(update -> assertThat(update).hasStatusOk());

        assertThat(balances()).isEqualTo(expectedBalances);
    }

    @Test
    void reportsCreditsIncludingTheExactInterestAndSameMonthNoOp() {
        assertThat(updateBalances("2024-02-16")).hasStatusOk().bodyJson().isStrictlyEqualTo("""
                {"asOfDate": "2024-02-16", "creditedDeposits": 2, "interestAdded": "6172.84",
                 "rejectedDeposits": 0, "skippedChangedDeposits": 0}""");
        assertThat(updateBalances("2024-02-20")).hasStatusOk().bodyJson().isStrictlyEqualTo("""
                {"asOfDate": "2024-02-20", "creditedDeposits": 0, "interestAdded": "0.00",
                 "rejectedDeposits": 0, "skippedChangedDeposits": 0}""");
    }

    @Test
    void rejectsAnAsOfDateAfterToday() {
        assertThat(updateBalances("2025-03-05")).hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson().isLenientlyEqualTo("""
                        {"code": "TD-1006", "title": "As-of date in the future"}""");

        assertThat(balances()).isEqualTo("1234567.00 -, 10000.00 -, 1234567.00 -, 10000.00 2024-02-05");
    }

    @Test
    void answersConflictWhileAnotherUpdateIsRunning() throws Exception {
        try (Connection connection = dataSource.getConnection()) {
            holdBalanceUpdateLock(connection);

            assertThat(updateBalances("2024-02-16")).hasStatus(HttpStatus.CONFLICT)
                    .bodyJson().isLenientlyEqualTo("""
                            {"code": "TD-1007", "status": 409}""");
            connection.rollback();
            connection.setAutoCommit(true);
        }

        assertThat(updateBalances("2024-02-16")).hasStatusOk();
        assertThat(balances()).isEqualTo("1235595.81 2024-02-16, 10000.00 -, 1239711.03 2024-02-16, 10000.00 2024-02-05");
    }

    @Test
    void creditsEachDepositOnceWhenUpdatesRunConcurrently() throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        Callable<Integer> update = () -> {
            start.await();
            try {
                return updateBalances.updateBalances(LocalDate.of(2024, 2, 16)).creditedDeposits();
            } catch (BalanceUpdateInProgressException _) {
                return 0;
            }
        };
        List<Future<Integer>> results = new ArrayList<>();
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < 8; i++) {
                results.add(executor.submit(update));
            }
            start.countDown();
        }

        assertThat(results).extracting(Future::resultNow).containsOnly(0, 2).contains(2).filteredOn(credited -> credited == 2)
                .hasSize(1);
        assertThat(balances()).isEqualTo("1235595.81 2024-02-16, 10000.00 -, 1239711.03 2024-02-16, 10000.00 2024-02-05");
    }

    @Test
    void leavesADepositAsItIsWhenItChangedSinceItWasRead() {
        TimeDeposit deposit = repository.findNotCreditedOnOrAfter(LocalDate.of(2024, 2, 16), 0, 1).getFirst();
        jdbc.sql("UPDATE \"timeDeposits\" SET \"lastInterestAppliedDate\" = DATE '2024-02-10' WHERE \"id\" = 1").update();

        SaveOutcome outcome = repository.saveCredits(List.of(new BalanceCredit(deposit.getId(),
                deposit.getLastInterestAppliedDate(), deposit.getBalance(), new BigDecimal("1235595.81"),
                LocalDate.of(2024, 2, 16))));

        assertThat(outcome).isEqualTo(new SaveOutcome(0, 0, BigDecimal.ZERO));
        assertThat(balances()).startsWith("1234567.00 2024-02-10,");
    }

    @Test
    void leavesADepositAsItIsWhenItsBalanceChangedSinceItWasRead() {
        TimeDeposit deposit = repository.findNotCreditedOnOrAfter(LocalDate.of(2024, 2, 16), 0, 1).getFirst();
        jdbc.sql("UPDATE \"timeDeposits\" SET \"balance\" = \"balance\" - 1000 WHERE \"id\" = 1").update();

        SaveOutcome outcome = repository.saveCredits(List.of(new BalanceCredit(deposit.getId(),
                deposit.getLastInterestAppliedDate(), deposit.getBalance(), new BigDecimal("1235595.81"),
                LocalDate.of(2024, 2, 16))));

        assertThat(outcome).isEqualTo(new SaveOutcome(0, 0, BigDecimal.ZERO));
        assertThat(balances()).startsWith("1233567.00 -,");
        assertThat(updateBalances("2024-02-16")).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                {"creditedDeposits": 2}""");
        assertThat(balances()).startsWith("1234594.97 2024-02-16,");
    }

    @Test
    void rejectsOnlyTheDepositWhoseNewBalanceDoesNotFit(CapturedOutput output) {
        insertDeposit("basic", "99999999999999999.99");
        insertDeposit("basic", "100.00");

        assertThat(updateBalances("2024-02-16")).hasStatusOk().bodyJson().isStrictlyEqualTo("""
                {"asOfDate": "2024-02-16", "creditedDeposits": 3, "interestAdded": "6172.92",
                 "rejectedDeposits": 1, "skippedChangedDeposits": 0}""");

        assertThat(balances()).endsWith("99999999999999999.99 -, 100.08 2024-02-16");
        assertThat(output.getOut()).contains("ERROR", "Deposit 5 could not be credited", "numeric field overflow",
                "Balance update as of 2024-02-16 credited 3 deposits and rejected 1");
    }

    @Test
    void resumesAnAbortedUpdateWithoutCreditingAnyDepositTwice(CapturedOutput output) {
        insertDeposit("faulty", "100.00");
        insertDeposit("basic", "100.00");

        assertThat(updateBalances("2024-02-16")).hasStatus(HttpStatus.INTERNAL_SERVER_ERROR)
                .bodyJson().isStrictlyEqualTo("""
                        {"type": "urn:time-deposits:error:TD-5000", "title": "Unexpected error", "status": 500,
                         "detail": "An unexpected error occurred", "instance": "/time-deposits/balance-updates",
                         "code": "TD-5000"}""");
        assertThat(output.getOut()).contains("ERROR", "POST /time-deposits/balance-updates failed with TD-5000",
                "java.lang.IllegalStateException: The faulty plan cannot compute interest");
        assertThat(balances()).isEqualTo("1235595.81 2024-02-16, 10000.00 -, 1239711.03 2024-02-16, "
                + "10000.00 2024-02-05, 100.00 -, 100.00 -");

        jdbc.sql("UPDATE \"timeDeposits\" SET \"planType\" = 'gold' WHERE \"id\" = 5").update();

        assertThat(updateBalances("2024-02-16")).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                {"creditedDeposits": 1}""");
        assertThat(balances()).isEqualTo("1235595.81 2024-02-16, 10000.00 -, 1239711.03 2024-02-16, "
                + "10000.00 2024-02-05, 100.00 -, 100.08 2024-02-16");
    }

    @Test
    void documentsExactlyTheTwoEndpoints() {
        var apiDocs = assertThat(mvc.get().uri("/v3/api-docs")).hasStatusOk().bodyJson();

        apiDocs.extractingPath("$.paths").asMap().containsOnlyKeys("/time-deposits", "/time-deposits/balance-updates");
        apiDocs.extractingPath("$.paths['/time-deposits']").asMap().containsOnlyKeys("get");
        apiDocs.extractingPath("$.paths['/time-deposits/balance-updates']").asMap().containsOnlyKeys("post");
        apiDocs.extractingPath("$.components.schemas.Problem.properties").asMap()
                .containsOnlyKeys("type", "title", "status", "detail", "instance", "code");
    }

    @Test
    void matchesTheCommittedContract() throws Exception {
        String generated = mvc.get().uri("/v3/api-docs.yaml").exchange().getResponse().getContentAsString();
        if (Boolean.getBoolean("openapi.update")) {
            Files.writeString(CONTRACT, generated);
        }

        assertThat(generated)
                .as("openapi.yaml is out of date; regenerate it with ./mvnw test -Dtest=TimeDepositApiTest -Dopenapi.update=true")
                .isEqualTo(Files.readString(CONTRACT));
        assertThat(generated.lines().map(String::strip).filter(line -> line.startsWith("- TD-"))
                .map(line -> line.substring(2)))
                .containsExactlyInAnyOrderElementsOf(Arrays.stream(ErrorType.values()).map(ErrorType::getCode).toList());
    }

    @ParameterizedTest(name = "{0} {1} accepting {2} -> {3} {4}")
    @CsvSource({
            "POST, /time-deposits/balance-updates?date=16-02-2024, application/json, 400, TD-1001, Invalid parameter",
            "POST, /time-deposits/balance-updates?date=2025-03-05, application/json, 400, TD-1006, As-of date in the future",
            "PUT,  /time-deposits,                                 application/json, 405, TD-1003, Method not allowed",
            "GET,  /unknown,                                       text/html, 404, TD-1002, Resource not found",
            "GET,  /time-deposits,                                 application/xml, 406, TD-1004, Not acceptable"
    })
    void answersClientErrorsAsProblemDetailsAndLogsThemAtInfo(String method, String uri, String accept,
                                                              int status, String code, String title,
                                                              CapturedOutput output) {
        var request = mvc.method(HttpMethod.valueOf(method)).uri(uri).header(HttpHeaders.ACCEPT, accept);
        var response = assertThat(request)
                .hasStatus(status)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        response.bodyJson().isLenientlyEqualTo("""
                {"type": "urn:time-deposits:error:%s", "title": "%s", "status": %d, "instance": "%s", "code": "%s"}"""
                .formatted(code, title, status, uri.split("\\?")[0], code));
        response.bodyJson().extractingPath("$").asMap()
                .containsOnlyKeys("type", "title", "status", "detail", "instance", "code");

        assertThat(output.getOut())
                .contains(" INFO ", method + " " + uri.split("\\?")[0] + " rejected with " + code)
                .doesNotContain(" WARN ", " ERROR ");
    }

    @Test
    void namesTheAllowedMethodsOfTheResource() {
        assertThat(mvc.put().uri("/time-deposits")).hasStatus(HttpStatus.METHOD_NOT_ALLOWED).hasHeader(HttpHeaders.ALLOW, "GET");
    }

    @Test
    void doesNotLetARequestValueForgeLogLines(CapturedOutput output) {
        assertThat(mvc.post().uri("/time-deposits/balance-updates").param("date", "2024\nFAKE ERROR line"))
                .hasStatus(HttpStatus.BAD_REQUEST);

        assertThat(output.getOut()).contains("rejected with TD-1001", "2024_FAKE ERROR line").doesNotContain("\nFAKE");
    }

    @ParameterizedTest(name = "{0} -> {1} {2}")
    @CsvSource({
            "payload too large, 413, TD-1000",
            "async timeout,     503, TD-5000"
    })
    void keepsTheStatusOfOtherSpringErrors(String error, int status, String code) throws Exception {
        ServletWebRequest request = new ServletWebRequest(new MockHttpServletRequest("POST", "/time-deposits"),
                new MockHttpServletResponse());

        ResponseEntity<Object> response = error.equals("async timeout")
                ? exceptionHandler.handleException(new AsyncRequestTimeoutException(), request)
                : exceptionHandler.handleOtherException(new ResponseStatusException(HttpStatus.CONTENT_TOO_LARGE), request);

        assertThat(response).isNotNull();
        assertThat(response.getStatusCode().value()).isEqualTo(status);
        assertThat(response.getBody()).isInstanceOfSatisfying(ProblemDetail.class,
                problem -> assertThat(problem.getProperties()).containsEntry("code", code));
    }

    @Test
    void answersAnUnavailableDatabaseWithRetryAfterAndNoStackTrace(CapturedOutput output) {
        ServletWebRequest request = new ServletWebRequest(new MockHttpServletRequest("GET", "/time-deposits"),
                new MockHttpServletResponse());

        ResponseEntity<Object> response = exceptionHandler.handleOtherException(
                new CannotGetJdbcConnectionException("Connection is not available"), request);

        assertThat(response.getStatusCode().value()).isEqualTo(503);
        assertThat(response.getHeaders().getFirst(HttpHeaders.RETRY_AFTER)).isEqualTo("5");
        assertThat(response.getBody()).isInstanceOfSatisfying(ProblemDetail.class,
                problem -> assertThat(problem.getProperties()).containsEntry("code", "TD-5001"));
        assertThat(output.getOut()).contains(" WARN ", "unavailable with TD-5001").doesNotContain(" ERROR ", "\tat ");
    }

    @ParameterizedTest(name = "/error with status {0} -> {1} {2}")
    @CsvSource({
            ",    404, TD-1002",
            "400, 400, TD-1000",
            "503, 503, TD-5001"
    })
    void answersTheContainerErrorPageAsAProblemDetail(Integer containerStatus, int status, String code) {
        var request = mvc.get().uri("/error");

        assertThat(containerStatus == null ? request : request.requestAttr(RequestDispatcher.ERROR_STATUS_CODE, containerStatus))
                .hasStatus(status)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson().isLenientlyEqualTo("""
                        {"code": "%s", "status": %d}""".formatted(code, status));
    }

    @Test
    void ignoresClientsThatDisconnected(CapturedOutput output) {
        ServletWebRequest request = new ServletWebRequest(new MockHttpServletRequest("GET", "/time-deposits"),
                new MockHttpServletResponse());

        assertThat(exceptionHandler.handleOtherException(new IOException("Broken pipe"), request)).isNull();
        assertThat(output.getOut()).doesNotContain(" ERROR ", " WARN ", "TD-5000");
    }

    @Test
    void doesNotSeedDemoDataOutsideTheDemoProfile() {
        assertThat(flyway.getConfiguration().getLocations()).extracting(Location::getDescriptor)
                .containsExactly("classpath:db/migration");
    }

    private MvcTestResult getDeposits() {
        return mvc.get().uri("/time-deposits").exchange();
    }

    private MvcTestResult updateBalances(String date) {
        MockMvcTester.MockMvcRequestBuilder request = mvc.post().uri("/time-deposits/balance-updates");
        return (date == null ? request : request.param("date", date)).exchange();
    }

    private String balances() {
        return jdbc.sql("""
                SELECT string_agg("balance" || ' ' || coalesce("lastInterestAppliedDate"::TEXT, '-'), ', ' ORDER BY "id")
                FROM "timeDeposits\"""").query(String.class).single();
    }

    private void insertDeposit(String planType, String balance) {
        jdbc.sql("""
                        INSERT INTO "timeDeposits" ("planType", "openedDate", "balance")
                        VALUES (?, DATE '2024-01-01', ?::NUMERIC)""")
                .params(planType, balance)
                .update();
    }

    private static void holdBalanceUpdateLock(Connection connection) throws Exception {
        connection.setAutoCommit(false);
        try (PreparedStatement statement = connection.prepareStatement("SELECT pg_advisory_xact_lock(?)")) {
            statement.setLong(1, PostgresBalanceUpdateLock.BALANCE_UPDATE_LOCK);
            statement.execute();
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class TestConfig {

        @Bean
        @Primary
        Clock fixedClock() {
            return Clock.fixed(Instant.parse("2025-03-04T10:00:00Z"), ZoneOffset.UTC);
        }

        @Bean
        InterestPolicy faultyPolicy() {
            return new InterestPolicy() {

                @Override
                public String planType() {
                    return "faulty";
                }

                @Override
                public BigDecimal interest(TimeDeposit deposit, LocalDate asOfDate) {
                    throw new IllegalStateException("The faulty plan cannot compute interest");
                }
            };
        }
    }
}
