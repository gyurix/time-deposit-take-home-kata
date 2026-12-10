package org.ikigaidigital.services.dtos;

import java.math.BigDecimal;
import java.time.LocalDate;

public record BalanceUpdate(LocalDate asOfDate, int creditedDeposits, int rejectedDeposits,
                            int skippedChangedDeposits, BigDecimal interestAdded) {
}
