package org.ikigaidigital.services;

import org.ikigaidigital.db.entities.TimeDeposit;
import org.ikigaidigital.services.policies.InterestPolicy;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

public class TimeDepositCalculator {

    private static final InterestPolicy NO_INTEREST = new NoInterest();

    private final Map<String, InterestPolicy> policiesByPlanType;

    public TimeDepositCalculator(Collection<? extends InterestPolicy> policies) {
        policiesByPlanType = policies.stream()
                .collect(Collectors.toUnmodifiableMap(InterestPolicy::planType, Function.identity()));
    }

    public void updateBalance(List<TimeDeposit> deposits, LocalDate asOfDate) {
        deposits.forEach(deposit -> updateBalance(deposit, asOfDate));
    }

    public boolean updateBalance(TimeDeposit deposit, LocalDate asOfDate) {
        BigDecimal interest = policyFor(deposit).interest(deposit, asOfDate);
        deposit.setBalance(deposit.getBalance().add(interest.setScale(2, RoundingMode.HALF_UP)));
        if (interest.signum() > 0) {
            deposit.setLastInterestAppliedDate(asOfDate);
            return true;
        }
        return false;
    }

    public boolean isDue(TimeDeposit deposit, LocalDate asOfDate) {
        return policyFor(deposit).isDue(deposit, asOfDate);
    }

    private InterestPolicy policyFor(TimeDeposit deposit) {
        return policiesByPlanType.getOrDefault(deposit.getPlanType(), NO_INTEREST);
    }

    private record NoInterest() implements InterestPolicy {

        @Override
        public String planType() {
            return "";
        }

        @Override
        public BigDecimal interest(TimeDeposit deposit, LocalDate asOfDate) {
            return BigDecimal.ZERO;
        }

        @Override
        public boolean isDue(TimeDeposit deposit, LocalDate asOfDate) {
            return false;
        }
    }
}
