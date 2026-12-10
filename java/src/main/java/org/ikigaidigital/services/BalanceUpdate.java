package org.ikigaidigital.services;

import java.math.BigDecimal;
import java.time.LocalDate;

public record BalanceUpdate(LocalDate asOfDate, int creditedDeposits, int rejectedDeposits,
                            int skippedChangedDeposits, BigDecimal interestAdded) {
}
