package org.ikigaidigital.services;

import org.ikigaidigital.entities.TimeDeposit;

import java.math.BigDecimal;
import java.time.LocalDate;

public interface InterestPolicy {

    String planType();

    BigDecimal interest(TimeDeposit deposit, LocalDate asOfDate);

    default boolean isDue(TimeDeposit deposit, LocalDate asOfDate) {
        LocalDate lastInterestAppliedDate = deposit.getLastInterestAppliedDate();
        return lastInterestAppliedDate == null || lastInterestAppliedDate.isBefore(asOfDate.withDayOfMonth(1));
    }
}
