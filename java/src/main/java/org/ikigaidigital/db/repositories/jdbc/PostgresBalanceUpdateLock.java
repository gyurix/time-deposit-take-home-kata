package org.ikigaidigital.db.repositories.jdbc;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.ikigaidigital.db.repositories.BalanceUpdateLock;
import org.ikigaidigital.services.exceptions.BalanceUpdateInProgressException;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.function.Supplier;

@Slf4j
@Component
@RequiredArgsConstructor
public class PostgresBalanceUpdateLock implements BalanceUpdateLock {

    public static final long BALANCE_UPDATE_LOCK = 0x7D_4E_9051_7A1EL;

    private final JdbcTemplate jdbc;

    @Override
    public <T> T runExclusively(Supplier<T> work) {
        return jdbc.execute((ConnectionCallback<T>) connection -> {
            connection.setAutoCommit(false);
            try {
                if (!tryLock(connection)) {
                    throw new BalanceUpdateInProgressException();
                }
                return work.get();
            } finally {
                release(connection);
            }
        });
    }

    private static void release(Connection connection) {
        try {
            connection.rollback();
            connection.setAutoCommit(true);
        } catch (SQLException exception) {
            log.warn("The balance update lock connection could not be released cleanly; the pool will replace it",
                    exception);
        }
    }

    private static boolean tryLock(Connection connection) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("SELECT pg_try_advisory_xact_lock(?)")) {
            statement.setLong(1, BALANCE_UPDATE_LOCK);
            try (ResultSet resultSet = statement.executeQuery()) {
                resultSet.next();
                return resultSet.getBoolean(1);
            }
        }
    }
}
