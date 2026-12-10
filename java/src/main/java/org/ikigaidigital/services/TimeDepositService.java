package org.ikigaidigital.services;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.ikigaidigital.db.entities.TimeDeposit;
import org.ikigaidigital.db.repositories.BalanceUpdateLock;
import org.ikigaidigital.db.repositories.TimeDepositRepository;
import org.ikigaidigital.services.dtos.BalanceCredit;
import org.ikigaidigital.services.dtos.BalanceUpdate;
import org.ikigaidigital.services.dtos.SaveOutcome;
import org.ikigaidigital.services.exceptions.AsOfDateInFutureException;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

@Slf4j
@RequiredArgsConstructor
public class TimeDepositService {

    private final TimeDepositRepository repository;
    private final BalanceUpdateLock lock;
    private final TimeDepositCalculator calculator;
    private final Clock clock;
    private final int batchSize;

    public List<TimeDeposit> retrieve() {
        return repository.findAllWithWithdrawals();
    }

    public BalanceUpdate updateBalances() {
        return updateBalances(LocalDate.now(clock));
    }

    public BalanceUpdate updateBalances(LocalDate asOfDate) {
        LocalDate today = LocalDate.now(clock);
        if (asOfDate.isAfter(today)) {
            throw new AsOfDateInFutureException(asOfDate, today);
        }
        return lock.runExclusively(() -> creditDueDeposits(asOfDate));
    }

    private BalanceUpdate creditDueDeposits(LocalDate asOfDate) {
        long started = System.nanoTime();
        int credited = 0;
        int rejected = 0;
        int skipped = 0;
        BigDecimal interestAdded = BigDecimal.ZERO;
        int afterId = 0;
        List<TimeDeposit> batch;
        do {
            batch = repository.findNotCreditedOnOrAfter(asOfDate, afterId, batchSize);
            List<BalanceCredit> credits = credit(batch, asOfDate);
            if (!credits.isEmpty()) {
                SaveOutcome outcome = repository.saveCredits(credits);
                credited += outcome.saved();
                rejected += outcome.rejected();
                skipped += credits.size() - outcome.saved() - outcome.rejected();
                interestAdded = interestAdded.add(outcome.interestAdded());
            }
            if (!batch.isEmpty()) {
                afterId = batch.getLast().getId();
            }
        } while (batch.size() == batchSize);
        warnAboutConcurrentChanges(skipped, asOfDate);
        long elapsedMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
        if (rejected > 0) {
            log.error("Balance update as of {} credited {} deposits and rejected {} in {} ms",
                    asOfDate, credited, rejected, elapsedMillis);
        } else {
            log.info("Balance update as of {} credited {} deposits in {} ms", asOfDate, credited, elapsedMillis);
        }
        return new BalanceUpdate(asOfDate, credited, rejected, skipped, interestAdded);
    }

    private List<BalanceCredit> credit(List<TimeDeposit> deposits, LocalDate asOfDate) {
        List<BalanceCredit> credits = new ArrayList<>();
        for (TimeDeposit deposit : deposits) {
            LocalDate previousLastInterestAppliedDate = deposit.getLastInterestAppliedDate();
            BigDecimal previousBalance = deposit.getBalance();
            if (calculator.isDue(deposit, asOfDate) && calculator.updateBalance(deposit, asOfDate)) {
                credits.add(new BalanceCredit(deposit.getId(), previousLastInterestAppliedDate, previousBalance,
                        deposit.getBalance(), deposit.getLastInterestAppliedDate()));
            }
        }
        return credits;
    }

    private static void warnAboutConcurrentChanges(int changedConcurrently, LocalDate asOfDate) {
        if (changedConcurrently > 0) {
            log.warn("{} deposits changed while the balance update as of {} credited them and were left as they were",
                    changedConcurrently, asOfDate);
        }
    }
}
