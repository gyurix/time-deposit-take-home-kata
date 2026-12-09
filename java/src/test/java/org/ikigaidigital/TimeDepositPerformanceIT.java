package org.ikigaidigital;

import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@Slf4j
@Tag("performance")
class TimeDepositPerformanceIT {

    private static final String AS_OF_DATE = "2025-01-15";

    private static final PostgreSQLContainer postgres = TestPostgres.tuned();
    private static final HttpClient client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();

    private AppProcess app;

    @BeforeAll
    static void startDatabase() {
        postgres.start();
    }

    @AfterAll
    static void stopDatabase() {
        client.close();
        postgres.stop();
    }

    @BeforeEach
    void startApplication() throws Exception {
        app = AppProcess.start("performance", postgres, Map.of(), "-Xmx384m");
    }

    @AfterEach
    void stopApplication() throws Exception {
        app.close();
    }

    @ParameterizedTest(name = "{0} deposits -> {1} credited")
    @CsvSource({
            "10000,     9320",
            "100000,   93159",
            "1000000, 931520"
    })
    void creditsEveryDueDepositInOneRun(int deposits, int expectedCredited) throws Exception {
        populate(deposits);
        execute("SELECT pg_stat_reset()");
        Instant started = Instant.now();

        HttpResponse<String> response = client.send(update(), BodyHandlers.ofString());

        Duration elapsed = Duration.between(started, Instant.now());
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("\"creditedDeposits\":" + expectedCredited, "\"rejectedDeposits\":0");
        long[] updates = awaitUpdateStatistics(expectedCredited);
        log.info("| POST update, {} deposits | {} ms | {} % HOT | {} MB peak RSS |", deposits, elapsed.toMillis(),
                100 * updates[1] / updates[0], app.peakResidentMegabytes());
        assertThat(updates[1]).as("HOT updates").isGreaterThanOrEqualTo(updates[0] * 90 / 100);
        assertThat(elapsed).isLessThan(Duration.ofSeconds(120));
        assertThat(app.peakResidentMegabytes()).isLessThan(1_024);
    }

    private HttpRequest update() {
        return HttpRequest.newBuilder(app.uri("/time-deposits/balance-updates?date=" + AS_OF_DATE))
                .POST(HttpRequest.BodyPublishers.noBody()).build();
    }

    private void populate(int deposits) throws SQLException {
        try (Connection connection = connect()) {
            try (Statement statement = connection.createStatement()) {
                statement.execute("TRUNCATE \"withdrawals\", \"timeDeposits\" RESTART IDENTITY");
            }
            try (PreparedStatement statement = connection.prepareStatement("""
                    INSERT INTO "timeDeposits" ("planType", "openedDate", "balance")
                    SELECT (ARRAY ['basic', 'student', 'premium'])[1 + i % 3], DATE '2024-01-01' + i % 365, 1000 + i % 100000
                    FROM generate_series(1, ?) i""")) {
                statement.setInt(1, deposits);
                statement.executeUpdate();
            }
            try (PreparedStatement statement = connection.prepareStatement("""
                    INSERT INTO "withdrawals" ("timeDepositId", "amount", "date")
                    SELECT 1 + i % ?, 10 + i % 500, DATE '2024-06-01' + i % 180
                    FROM generate_series(1, ?) i""")) {
                statement.setInt(1, deposits);
                statement.setInt(2, 2 * deposits);
                statement.executeUpdate();
            }
            try (Statement statement = connection.createStatement()) {
                statement.execute("VACUUM ANALYZE");
            }
        }
    }

    private long[] awaitUpdateStatistics(int expectedUpdates) throws Exception {
        Instant deadline = Instant.now().plusSeconds(30);
        try (Connection connection = connect(); Statement statement = connection.createStatement()) {
            while (true) {
                try (ResultSet rs = statement.executeQuery("""
                        SELECT n_tup_upd, n_tup_hot_upd FROM pg_stat_user_tables WHERE relname = 'timeDeposits'""")) {
                    rs.next();
                    long[] updates = {rs.getLong(1), rs.getLong(2)};
                    if (updates[0] >= expectedUpdates || Instant.now().isAfter(deadline)) {
                        assertThat(updates[0]).isEqualTo(expectedUpdates);
                        return updates;
                    }
                }
                Thread.sleep(200);
            }
        }
    }

    private void execute(String sql) throws SQLException {
        try (Connection connection = connect(); Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    private static Connection connect() throws SQLException {
        return DriverManager.getConnection(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
    }
}
