package org.ikigaidigital.db.repositories.jdbc;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.ikigaidigital.db.entities.TimeDeposit;
import org.ikigaidigital.db.mappers.TimeDepositMapper;
import org.ikigaidigital.db.repositories.TimeDepositRepository;
import org.ikigaidigital.services.dtos.BalanceCredit;
import org.ikigaidigital.services.dtos.SaveOutcome;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

@Slf4j
@Repository
@RequiredArgsConstructor
public class JdbcTimeDepositRepository implements TimeDepositRepository {

    private static final String DEPOSIT_COLUMNS = """
            d."id", d."planType", d."balance", d."openedDate", d."lastInterestAppliedDate"
            """;

    private final JdbcClient jdbc;

    @Override
    public List<TimeDeposit> findAllWithWithdrawals() {
        var assembler = new TimeDepositMapper.DepositAssembler();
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
                .query(TimeDepositMapper.DEPOSIT)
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
                .query(TimeDepositMapper.SAVE_OUTCOME)
                .single();
    }
}
