package org.ikigaidigital;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

class ApplicationIT {

    private static final PostgreSQLContainer postgres = TestPostgres.withApplicationRole();
    private static final HttpClient client = HttpClient.newHttpClient();
    private static AppProcess app;

    @BeforeAll
    static void start() throws Exception {
        postgres.start();
        app = AppProcess.start("application-it", postgres, demoWithLeastPrivilegeUsers());
    }

    private static Map<String, String> demoWithLeastPrivilegeUsers() {
        return Map.of(
                "SPRING_PROFILES_ACTIVE", "demo",
                "SPRING_DATASOURCE_USERNAME", TestPostgres.APPLICATION_USER,
                "SPRING_DATASOURCE_PASSWORD", TestPostgres.APPLICATION_PASSWORD,
                "SPRING_FLYWAY_USER", postgres.getUsername(),
                "SPRING_FLYWAY_PASSWORD", postgres.getPassword());
    }

    @AfterAll
    static void stop() throws Exception {
        if (app != null) {
            app.close();
        }
        client.close();
        postgres.stop();
    }

    @Test
    void servesTheDemoDepositsAndCreditsTheDueOnesOnce() throws Exception {
        HttpResponse<String> deposits = send(HttpRequest.newBuilder(app.uri("/time-deposits")));
        assertThat(deposits.statusCode()).isEqualTo(200);
        assertThat(deposits.body()).contains("\"planType\":\"basic\"", "\"planType\":\"student\"", "\"planType\":\"gold\"", "\"balance\":\"1234567.00\"",
                "\"amount\":\"5000.00\"");

        HttpResponse<String> update = send(post("/time-deposits/balance-updates"));
        assertThat(update.statusCode()).isEqualTo(200);
        assertThat(update.body()).contains("\"creditedDeposits\":3", "\"rejectedDeposits\":0",
                "\"interestAdded\":\"3174.64\"", "\"skippedChangedDeposits\":0");

        assertThat(send(post("/time-deposits/balance-updates")).body())
                .contains("\"creditedDeposits\":0", "\"interestAdded\":\"0.00\"");
    }

    @Test
    void logsNoWarningFromStartToShutdown() throws Exception {
        AppProcess lifecycle = AppProcess.start("application-it-lifecycle", postgres, demoWithLeastPrivilegeUsers());
        try (lifecycle) {
            assertThat(send(HttpRequest.newBuilder(lifecycle.uri("/time-deposits")))
                    .statusCode()).isEqualTo(200);
        }

        String log = lifecycle.log();
        assertThat(log).contains("Started TimeDepositApplication", "HikariPool-1 - Shutdown completed");
        assertThat(withoutTomcatAcceptorClosedOnShutdown(log)).doesNotContainPattern(" (WARN|ERROR) \\d+ --- ");
    }

    /**
     * Tomcat's graceful shutdown stops the acceptor for 10 ms and then closes the server socket. If the acceptor is
     * still inside accept() by then, Tomcat logs the closed socket at ERROR. This is a race inside Tomcat on every
     * normal stop, not a fault of the application, so exactly this stack trace is ignored.
     */
    private static String withoutTomcatAcceptorClosedOnShutdown(String log) {
        return log.replaceAll("""
                (?m)^.* ERROR \\d+ --- .*org\\.apache\\.tomcat\\.util\\.net\\.Acceptor +: Socket accept failed\\R\
                \\Rjava\\.nio\\.channels\\.AsynchronousCloseException\\R(?:\\tat .*\\R)*""", "");
    }

    @Test
    void answersErrorsAsProblemDetails() throws Exception {
        HttpResponse<String> response = send(HttpRequest.newBuilder(app.uri("/time-deposits/balance-updates?date=invalid"))
                .POST(HttpRequest.BodyPublishers.noBody()));

        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(response.headers().firstValue("Content-Type")).hasValue("application/problem+json");
        assertThat(response.body()).contains("\"code\":\"TD-1001\"");
    }

    @Test
    void servesTheSwaggerUiAndTheContractInTheDemoProfile() throws Exception {
        assertThat(send(HttpRequest.newBuilder(app.uri("/swagger-ui/index.html"))).statusCode()).isEqualTo(200);
        assertThat(send(HttpRequest.newBuilder(app.uri("/v3/api-docs.yaml"))).body())
                .isEqualTo(Files.readString(Path.of("openapi.yaml")));
    }

    @Test
    void hidesTheSwaggerUiAndTheContractOutsideTheDemoProfile() throws Exception {
        try (AppProcess production = AppProcess.start("application-it-default", postgres, Map.of())) {
            for (String path : new String[]{"/swagger-ui/index.html", "/swagger-ui.html", "/v3/api-docs", "/v3/api-docs.yaml"}) {
                HttpResponse<String> response = send(HttpRequest.newBuilder(production.uri(path)));
                assertThat(response.statusCode()).as(path).isEqualTo(404);
                assertThat(response.body()).as(path).contains("\"code\":\"TD-1002\"");
            }
        }
    }

    @Test
    void waitsForADatabaseThatStartsAfterIt() throws Exception {
        int databasePort = AppProcess.freePort();
        try (PostgreSQLContainer database = TestPostgres.tuned();
             AppProcess early = AppProcess.launch("application-it-database-later",
                     "jdbc:postgresql://localhost:" + databasePort + "/" + database.getDatabaseName(),
                     database.getUsername(), database.getPassword(), Map.of())) {
            early.awaitLog("Waiting for the database");

            database.setPortBindings(List.of(databasePort + ":5432"));
            database.start();
            early.awaitReadiness();

            HttpResponse<String> deposits = send(HttpRequest.newBuilder(early.uri("/time-deposits")));
            assertThat(deposits.statusCode()).isEqualTo(200);
            assertThat(deposits.body()).isEqualTo("[]");
        }
    }

    @Test
    void stopsAtOnceWhileWaitingForTheDatabase() throws Exception {
        try (AppProcess waiting = AppProcess.launch("application-it-database-missing",
                "jdbc:postgresql://localhost:" + AppProcess.freePort() + "/timedeposits", "nobody", "nobody", Map.of())) {
            waiting.awaitLog("Waiting for the database");

            assertThat(waiting.stopsWithin(Duration.ofSeconds(10))).isTrue();
            assertThat(waiting.log()).contains("Stopped while waiting for the database")
                    .doesNotContainPattern(" (WARN|ERROR) \\d+ --- ").doesNotContain("Exception");
        }
    }

    @Test
    void failsAtOnceWithTheDatabaseErrorWhenTheLoginIsWrong() throws Exception {
        try (AppProcess failing = AppProcess.launch("application-it-wrong-password", postgres.getJdbcUrl(),
                postgres.getUsername(), "wrong-password", Map.of())) {
            assertThat(failing.exitCodeWithin(Duration.ofSeconds(30))).isEqualTo(1);
            assertThat(failing.log()).contains("password authentication failed")
                    .doesNotContain("Waiting for the database", "NoSuchMethodException");
        }
    }

    @Test
    void reportsHealthOnTheManagementPortOnly() throws Exception {
        assertThat(send(HttpRequest.newBuilder(app.managementUri("/actuator/health/liveness"))).body()).contains("\"UP\"");
        assertThat(send(HttpRequest.newBuilder(app.managementUri("/actuator/health/readiness"))).body()).contains("\"UP\"");
        assertThat(send(HttpRequest.newBuilder(app.uri("/actuator/health"))).statusCode()).isEqualTo(404);
    }

    @Test
    void runsWithoutTheRightToChangeTheSchemaOrInsertRows() throws Exception {
        try (Connection connection = DriverManager.getConnection(postgres.getJdbcUrl(), TestPostgres.APPLICATION_USER,
                TestPostgres.APPLICATION_PASSWORD); Statement statement = connection.createStatement()) {
            assertThatExceptionOfType(SQLException.class).isThrownBy(() -> statement.execute("DROP TABLE \"withdrawals\""))
                    .withMessageContaining("must be owner");
            assertThatExceptionOfType(SQLException.class).isThrownBy(() -> statement.execute("""
                            INSERT INTO "withdrawals" ("timeDepositId", "amount", "date") VALUES (1, 1, CURRENT_DATE)"""))
                    .withMessageContaining("permission denied");
        }
    }

    private static HttpRequest.Builder post(String path) {
        return HttpRequest.newBuilder(app.uri(path)).POST(HttpRequest.BodyPublishers.noBody());
    }

    private static HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
        return client.send(request.build(), BodyHandlers.ofString());
    }
}
