package org.ikigaidigital.services.policies;

import lombok.RequiredArgsConstructor;
import org.ikigaidigital.db.entities.TimeDeposit;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.function.LongPredicate;

@RequiredArgsConstructor
public enum InterestPlan implements InterestPolicy {
    BASIC("basic", new BigDecimal("0.01"), ageInDays -> ageInDays > 30),
    STUDENT("student", new BigDecimal("0.03"), ageInDays -> ageInDays > 30 && ageInDays < 366),
    PREMIUM("premium", new BigDecimal("0.05"), ageInDays -> ageInDays > 45);

    private static final BigDecimal MONTHS_PER_YEAR = BigDecimal.valueOf(12);

    private final String planType;
    private final BigDecimal annualRate;
    private final LongPredicate earnsInterestAtAge;

    @Override
    public String planType() {
        return planType;
    }

    @Override
    public BigDecimal interest(TimeDeposit deposit, LocalDate asOfDate) {
        long ageInDays = ChronoUnit.DAYS.between(deposit.getOpenedDate(), asOfDate);
        return earnsInterestAtAge.test(ageInDays)
                ? deposit.getBalance().multiply(annualRate).divide(MONTHS_PER_YEAR, MathContext.DECIMAL128)
                : BigDecimal.ZERO;
    }
}
