package org.ikigaidigital.services;

import java.math.BigDecimal;
import java.time.LocalDate;

public record BalanceCredit(int depositId, LocalDate previousLastInterestAppliedDate, BigDecimal previousBalance,
                            BigDecimal balance, LocalDate lastInterestAppliedDate) {
}
