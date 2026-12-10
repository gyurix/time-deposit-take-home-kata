package org.ikigaidigital.db.mappers;

import org.ikigaidigital.db.entities.TimeDeposit;
import org.ikigaidigital.db.entities.Withdrawal;
import org.ikigaidigital.services.dtos.SaveOutcome;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.RowMapper;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public final class TimeDepositMapper {

    public static final RowMapper<TimeDeposit> DEPOSIT = (rs, _) -> new TimeDeposit(rs.getInt("id"),
            rs.getString("planType"), rs.getBigDecimal("balance"), rs.getObject("openedDate", LocalDate.class),
            rs.getObject("lastInterestAppliedDate", LocalDate.class));
    public static final RowMapper<SaveOutcome> SAVE_OUTCOME =
            (rs, _) -> new SaveOutcome(rs.getInt("saved"), 0, rs.getBigDecimal("interest_added"));

    private TimeDepositMapper() {
    }

    public static final class DepositAssembler implements RowCallbackHandler {

        private final List<TimeDeposit> deposits = new ArrayList<>();
        private final List<Withdrawal> withdrawals = new ArrayList<>();
        private TimeDeposit deposit;

        @Override
        public void processRow(ResultSet rs) throws SQLException {
            if (deposit == null || deposit.getId() != rs.getInt("id")) {
                flush();
                deposit = DEPOSIT.mapRow(rs, 0);
            }
            int withdrawalId = rs.getInt("withdrawalId");
            if (!rs.wasNull()) {
                withdrawals.add(new Withdrawal(withdrawalId, rs.getBigDecimal("amount"), rs.getObject("date", LocalDate.class)));
            }
        }

        public List<TimeDeposit> deposits() {
            flush();
            return deposits;
        }

        private void flush() {
            if (deposit != null) {
                deposits.add(new TimeDeposit(deposit.getId(), deposit.getPlanType(), deposit.getBalance(),
                        deposit.getOpenedDate(), deposit.getLastInterestAppliedDate(), withdrawals));
                withdrawals.clear();
                deposit = null;
            }
        }
    }
}
