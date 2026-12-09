package org.ikigaidigital;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

class TimeDepositCalculatorTest {

    private static final LocalDate OPENED = LocalDate.of(2024, 1, 1);

    private final TimeDepositCalculator calculator = new TimeDepositCalculator();

    @ParameterizedTest(name = "{0} {1} aged {2} days -> balance {4}, last applied {5}")
    @CsvSource(nullValues = "null", value = {
            "basic,   1234567.00,  -1, null,       1234567.00, null",
            "basic,   1234567.00,  29, null,       1234567.00, null",
            "basic,   1234567.00,  30, null,       1234567.00, null",
            "basic,   1234567.00,  31, null,       1235595.81, 2024-02-01",
            "basic,   1234567.00, 400, null,       1235595.81, 2025-02-04",
            "student, 1234567.00,  30, null,       1234567.00, null",
            "student, 1234567.00,  31, null,       1237653.42, 2024-02-01",
            "student, 1234567.00, 365, null,       1237653.42, 2024-12-31",
            "student, 1234567.00, 366, 2024-01-20, 1234567.00, 2024-01-20",
            "premium, 1234567.00,  45, null,       1234567.00, null",
            "premium, 1234567.00,  46, null,       1239711.03, 2024-02-16",
            "premium,   10000.00,  60, null,         10041.67, 2024-03-01",
            "gold,    1234567.00, 400, null,       1234567.00, null",
            "Basic,   1234567.00, 400, null,       1234567.00, null",
            "basic,         6.00,  31, null,             6.01, 2024-02-01",
            "premium,       3.60,  46, null,             3.62, 2024-02-16",
            "basic,         0.40,  31, null,             0.40, 2024-02-01",
            "premium,       0.00,  60, null,             0.00, null"
    })
    void keepsTheReferenceResults(String planType, BigDecimal balance, int ageInDays, LocalDate lastInterestAppliedDate,
                                  BigDecimal expectedBalance, LocalDate expectedLastInterestAppliedDate) {
        TimeDeposit deposit = new TimeDeposit(1, planType, balance, OPENED, lastInterestAppliedDate);

        calculator.updateBalance(List.of(deposit), OPENED.plusDays(ageInDays));

        assertThat(deposit.getBalance()).isEqualTo(expectedBalance);
        assertThat(deposit.getLastInterestAppliedDate()).isEqualTo(expectedLastInterestAppliedDate);
    }

    @ParameterizedTest(name = "{0} {1} credited {2}x -> {3}, the double reference gave {4}")
    @CsvSource({
            "basic,                   18.00, 1,                18.02,              18.01",
            "basic,                   30.00, 1,                30.03,              30.02",
            "student,                  6.00, 1,                 6.02,               6.01",
            "basic,                 1000.00, 2,              1001.66, 1001.6600000000001",
            "basic, 12345678901234567.89, 1, 12355966966985596.70,  12355966966985596"
    })
    void fixesTheDoublePrecisionDefectsOfTheReference(String planType, BigDecimal balance, int credits,
                                                       BigDecimal expectedBalance, BigDecimal referenceBalance) {
        TimeDeposit deposit = new TimeDeposit(1, planType, balance, OPENED, null);

        IntStream.range(0, credits).forEach(_ -> calculator.updateBalance(List.of(deposit), OPENED.plusDays(31)));

        assertThat(deposit.getBalance()).isEqualTo(expectedBalance).isNotEqualByComparingTo(referenceBalance);
    }
}
