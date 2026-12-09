package org.ikigaidigital.services;

import org.ikigaidigital.entities.TimeDeposit;

import java.time.LocalDate;
import java.util.List;

public interface TimeDepositRepository {

    List<TimeDeposit> findAllWithWithdrawals();

    List<TimeDeposit> findNotCreditedOnOrAfter(LocalDate asOfDate, int afterId, int limit);

    SaveOutcome saveCredits(List<BalanceCredit> credits);
}
