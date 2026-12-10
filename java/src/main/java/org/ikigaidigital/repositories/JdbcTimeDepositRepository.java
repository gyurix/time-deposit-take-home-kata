package org.ikigaidigital.repositories;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.ikigaidigital.entities.TimeDeposit;
import org.ikigaidigital.entities.Withdrawal;
import org.ikigaidigital.services.BalanceCredit;
import org.ikigaidigital.services.SaveOutcome;
import org.ikigaidigital.services.TimeDepositRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

@Slf4j
@Repository
@RequiredArgsConstructor
public class JdbcTimeDepositRepository implements TimeDepositRepository {

    private static final String DEPOSIT_COLUMNS = """
            d."id", d."planType", d."balance", d."openedDate", d."lastInterestAppliedDate"
            """;
    private static final RowMapper<TimeDeposit> DEPOSIT = (rs, _) -> new TimeDeposit(rs.getInt("id"),
            rs.getString("planType"), rs.getBigDecimal("balance"), rs.getObject("openedDate", LocalDate.class),
            rs.getObject("lastInterestAppliedDate", LocalDate.class));

    private final JdbcClient jdbc;

    @Override
    public List<TimeDeposit> findAllWithWithdrawals() {
        DepositAssembler assembler = new DepositAssembler();
        jdbc.sql("SELECT " + DEPOSIT_COLUMNS + """
                        , w."id" AS "withdrawalId", w."amount", w."date"
                        FROM "timeDeposits" d LEFT JOIN "withdrawals" w ON w."timeDepositId" = d."id"
                        ORDER BY d."id", w."date", w."id\"""")
                .query(assembler);
        return assembler.deposits();
    }

    @Override
    public List<TimeDeposit> findNotCreditedOnOrAfter(LocalDate asOfDate, int afterId, int limit) {
        return jdbc.sql("SELECT " + DEPOSIT_COLUMNS + """
                        FROM "timeDeposits" d
                        WHERE d."id" > ? AND (d."lastInterestAppliedDate" IS NULL OR d."lastInterestAppliedDate" < ?)
                        ORDER BY d."id"
                        LIMIT ?""")
                .params(afterId, asOfDate, limit)
                .query(DEPOSIT)
                .list();
    }

    @Override
    public SaveOutcome saveCredits(List<BalanceCredit> credits) {
        try {
            return update(credits);
        } catch (DataIntegrityViolationException exception) {
            if (credits.size() == 1) {
                log.error("Deposit {} could not be credited", credits.getFirst().depositId(), exception);
                return new SaveOutcome(0, 1, BigDecimal.ZERO);
            }
            int middle = credits.size() / 2;
            return saveCredits(credits.subList(0, middle)).plus(saveCredits(credits.subList(middle, credits.size())));
        }
    }

    private SaveOutcome update(List<BalanceCredit> credits) {
        return jdbc.sql("""
                        WITH credited AS (
                            UPDATE "timeDeposits" d
                            SET "balance" = c."balance", "lastInterestAppliedDate" = c."lastInterestAppliedDate"
                            FROM unnest(?::INTEGER[], ?::NUMERIC[], ?::DATE[], ?::DATE[], ?::NUMERIC[])
                                     AS c("id", "balance", "lastInterestAppliedDate", "previousLastInterestAppliedDate",
                                          "previousBalance")
                            WHERE d."id" = c."id"
                              AND d."lastInterestAppliedDate" IS NOT DISTINCT FROM c."previousLastInterestAppliedDate"
                              AND d."balance" = c."previousBalance"
                            RETURNING d."balance" - c."previousBalance" AS interest
                        )
                        SELECT count(*) AS saved, coalesce(sum(interest), 0) AS interest_added FROM credited""")
                .params(credits.stream().mapToInt(BalanceCredit::depositId).toArray(),
                        credits.stream().map(credit -> credit.balance().toPlainString()).toArray(String[]::new),
                        credits.stream().map(credit -> credit.lastInterestAppliedDate().toString()).toArray(String[]::new),
                        credits.stream().map(BalanceCredit::previousLastInterestAppliedDate)
                                .map(date -> Objects.toString(date, null)).toArray(String[]::new),
                        credits.stream().map(credit -> credit.previousBalance().toPlainString()).toArray(String[]::new))
                .query((rs, _) -> new SaveOutcome(rs.getInt("saved"), 0, rs.getBigDecimal("interest_added")))
                .single();
    }

    private static final class DepositAssembler implements RowCallbackHandler {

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

        List<TimeDeposit> deposits() {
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
