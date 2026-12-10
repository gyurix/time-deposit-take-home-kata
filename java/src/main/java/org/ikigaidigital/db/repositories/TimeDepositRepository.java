package org.ikigaidigital.db.repositories;

import org.ikigaidigital.db.entities.TimeDeposit;
import org.ikigaidigital.services.dtos.BalanceCredit;
import org.ikigaidigital.services.dtos.SaveOutcome;

import java.time.LocalDate;
import java.util.List;

public interface TimeDepositRepository {

    List<TimeDeposit> findAllWithWithdrawals();

    List<TimeDeposit> findNotCreditedOnOrAfter(LocalDate asOfDate, int afterId, int limit);

    SaveOutcome saveCredits(List<BalanceCredit> credits);
}
