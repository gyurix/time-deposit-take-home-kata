package org.ikigaidigital.services;

import org.ikigaidigital.db.entities.TimeDeposit;
import org.ikigaidigital.db.repositories.BalanceUpdateLock;
import org.ikigaidigital.db.repositories.TimeDepositRepository;
import org.ikigaidigital.services.dtos.BalanceCredit;
import org.ikigaidigital.services.dtos.BalanceUpdate;
import org.ikigaidigital.services.dtos.SaveOutcome;
import org.ikigaidigital.services.exceptions.AsOfDateInFutureException;
import org.ikigaidigital.services.exceptions.BalanceUpdateInProgressException;
import org.ikigaidigital.services.policies.InterestPlan;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

class TimeDepositServiceTest {

    private static final ZoneId BANK_ZONE = ZoneId.of("Asia/Tokyo");
    private static final Instant APRIL_FIRST_IN_TOKYO = Instant.parse("2024-03-31T15:30:00Z");
    private static final LocalDate OPENED = LocalDate.of(2024, 1, 1);

    private final InMemoryRepository repository = new InMemoryRepository();
    private final RecordingLock lock = new RecordingLock();

    @Test
    void defaultsToTodayInTheBankTimeZone() {
        repository.add(deposit(1, "basic", LocalDate.of(2024, 3, 15)));

        BalanceUpdate update = service(2).updateBalances();

        assertThat(update).isEqualTo(new BalanceUpdate(LocalDate.of(2024, 4, 1), 1, 0, 0, new BigDecimal("0.83")));
        assertThat(repository.deposit(1).lastInterestAppliedDate).isEqualTo(LocalDate.of(2024, 4, 1));
    }

    @Test
    void rejectsAnAsOfDateAfterTodayBeforeTouchingAnyDeposit() {
        repository.add(deposit(1, "basic", null));

        assertThatExceptionOfType(AsOfDateInFutureException.class)
                .isThrownBy(() -> service(2).updateBalances(LocalDate.of(2024, 4, 2)))
                .withMessage("The as-of date 2024-04-02 is after today, 2024-04-01");
        assertThat(lock.runs).isZero();
        assertThat(repository.queriedAfterIds).isEmpty();
    }

    @ParameterizedTest(name = "{0} deposits in batches of {1} -> queries after ids {2}")
    @CsvSource(delimiter = '|', value = {
            "5 | 2 | [0, 2, 4]",
            "4 | 2 | [0, 2, 4]",
            "1 | 2 | [0]",
            "0 | 2 | [0]"
    })
    void creditsEveryDueDepositBatchByBatch(int deposits, int batchSize, String expectedQueries) {
        for (int id = 1; id <= deposits; id++) {
            repository.add(deposit(id, "basic", null));
        }

        BalanceUpdate update = service(batchSize).updateBalances(LocalDate.of(2024, 3, 1));

        assertThat(update.creditedDeposits()).isEqualTo(deposits);
        assertThat(repository.queriedAfterIds).hasToString(expectedQueries);
        assertThat(lock.runs).isEqualTo(1);
    }

    @Test
    void creditsOnlyDepositsThatAreDueAndEarnInterest() {
        repository.add(deposit(1, "basic", null));
        repository.add(deposit(2, "basic", LocalDate.of(2024, 3, 1)));
        repository.add(deposit(3, "basic", LocalDate.of(2024, 2, 29)));
        repository.add(deposit(4, "gold", null));
        repository.add(new StoredDeposit(5, "premium", new BigDecimal("1000.00"), LocalDate.of(2024, 2, 1), null));

        BalanceUpdate update = service(2).updateBalances(LocalDate.of(2024, 3, 10));

        assertThat(update).isEqualTo(new BalanceUpdate(LocalDate.of(2024, 3, 10), 2, 0, 0, new BigDecimal("1.66")));
        assertThat(repository.savedCredits).extracting(BalanceCredit::depositId).containsExactly(1, 3);
    }

    @Test
    void passesThePreviousDateSoAConcurrentlyCreditedDepositIsNotCreditedAgain() {
        repository.add(deposit(1, "basic", LocalDate.of(2024, 2, 10)));

        service(2).updateBalances(LocalDate.of(2024, 3, 10));

        assertThat(repository.savedCredits).containsExactly(new BalanceCredit(1, LocalDate.of(2024, 2, 10),
                new BigDecimal("1000.00"), new BigDecimal("1000.83"), LocalDate.of(2024, 3, 10)));
    }

    @Test
    void countsTheDepositsTheRepositoryRejected() {
        repository.add(deposit(1, "basic", null));
        repository.add(deposit(2, "basic", null));
        repository.add(deposit(3, "basic", null));
        repository.rejectedIds = Set.of(2);

        BalanceUpdate update = service(2).updateBalances(LocalDate.of(2024, 3, 1));

        assertThat(update).isEqualTo(new BalanceUpdate(LocalDate.of(2024, 3, 1), 2, 1, 0, new BigDecimal("1.66")));
        assertThat(repository.deposit(2).lastInterestAppliedDate).isNull();
    }

    @Test
    void doesNotRunWhileAnotherUpdateHoldsTheLock() {
        repository.add(deposit(1, "basic", null));
        lock.held = true;

        assertThatExceptionOfType(BalanceUpdateInProgressException.class)
                .isThrownBy(() -> service(2).updateBalances(LocalDate.of(2024, 3, 1)));
        assertThat(repository.queriedAfterIds).isEmpty();
    }

    @Test
    void retrievesAllDeposits() {
        repository.add(deposit(1, "basic", null));

        assertThat(service(2).retrieve()).extracting(TimeDeposit::getId).containsExactly(1);
    }

    private TimeDepositService service(int batchSize) {
        return new TimeDepositService(repository, lock, new TimeDepositCalculator(List.of(InterestPlan.values())),
                Clock.fixed(APRIL_FIRST_IN_TOKYO, BANK_ZONE), batchSize);
    }

    private static StoredDeposit deposit(int id, String planType, LocalDate lastInterestAppliedDate) {
        return new StoredDeposit(id, planType, new BigDecimal("1000.00"), OPENED, lastInterestAppliedDate);
    }

    private static final class StoredDeposit {

        private final int id;
        private final String planType;
        private final LocalDate openedDate;
        private BigDecimal balance;
        private LocalDate lastInterestAppliedDate;

        StoredDeposit(int id, String planType, BigDecimal balance, LocalDate openedDate, LocalDate lastInterestAppliedDate) {
            this.id = id;
            this.planType = planType;
            this.balance = balance;
            this.openedDate = openedDate;
            this.lastInterestAppliedDate = lastInterestAppliedDate;
        }

        TimeDeposit toDomain() {
            return new TimeDeposit(id, planType, balance, openedDate, lastInterestAppliedDate);
        }
    }

    private static final class InMemoryRepository implements TimeDepositRepository {

        private final TreeMap<Integer, StoredDeposit> deposits = new TreeMap<>();
        private final List<Integer> queriedAfterIds = new ArrayList<>();
        private final List<BalanceCredit> savedCredits = new ArrayList<>();
        private Set<Integer> rejectedIds = Set.of();

        void add(StoredDeposit deposit) {
            deposits.put(deposit.id, deposit);
        }

        StoredDeposit deposit(int id) {
            return deposits.get(id);
        }

        @Override
        public List<TimeDeposit> findAllWithWithdrawals() {
            return deposits.values().stream().map(StoredDeposit::toDomain).toList();
        }

        @Override
        public List<TimeDeposit> findNotCreditedOnOrAfter(LocalDate asOfDate, int afterId, int limit) {
            queriedAfterIds.add(afterId);
            return deposits.tailMap(afterId, false).values().stream()
                    .filter(deposit -> deposit.lastInterestAppliedDate == null || deposit.lastInterestAppliedDate.isBefore(asOfDate))
                    .limit(limit)
                    .map(StoredDeposit::toDomain)
                    .toList();
        }

        @Override
        public SaveOutcome saveCredits(List<BalanceCredit> credits) {
            int saved = 0;
            int rejected = 0;
            BigDecimal interestAdded = BigDecimal.ZERO;
            for (BalanceCredit credit : credits) {
                StoredDeposit deposit = deposits.get(credit.depositId());
                if (rejectedIds.contains(credit.depositId())) {
                    rejected++;
                } else if (Objects.equals(deposit.lastInterestAppliedDate, credit.previousLastInterestAppliedDate())
                        && deposit.balance.compareTo(credit.previousBalance()) == 0) {
                    interestAdded = interestAdded.add(credit.balance().subtract(deposit.balance));
                    deposit.balance = credit.balance();
                    deposit.lastInterestAppliedDate = credit.lastInterestAppliedDate();
                    savedCredits.add(credit);
                    saved++;
                }
            }
            return new SaveOutcome(saved, rejected, interestAdded);
        }
    }

    private static final class RecordingLock implements BalanceUpdateLock {

        private boolean held;
        private int runs;

        @Override
        public <T> T runExclusively(Supplier<T> work) {
            if (held) {
                throw new BalanceUpdateInProgressException();
            }
            runs++;
            return work.get();
        }
    }
}
