package org.ikigaidigital.services;

import java.time.LocalDate;

public record BalanceUpdate(LocalDate asOfDate, int creditedDeposits, int rejectedDeposits) {
}
