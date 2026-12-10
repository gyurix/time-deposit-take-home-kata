package org.ikigaidigital.db.entities;

import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Getter
public class TimeDeposit {

    private final int id;
    private final String planType;
    @Setter
    private BigDecimal balance;
    private final LocalDate openedDate;
    @Setter
    private LocalDate lastInterestAppliedDate;
    private final List<Withdrawal> withdrawals;

    public TimeDeposit(int id, String planType, BigDecimal balance, LocalDate openedDate,
                       LocalDate lastInterestAppliedDate) {
        this(id, planType, balance, openedDate, lastInterestAppliedDate, List.of());
    }

    public TimeDeposit(int id, String planType, BigDecimal balance, LocalDate openedDate,
                       LocalDate lastInterestAppliedDate, List<Withdrawal> withdrawals) {
        this.id = id;
        this.planType = planType;
        this.balance = balance;
        this.openedDate = openedDate;
        this.lastInterestAppliedDate = lastInterestAppliedDate;
        this.withdrawals = List.copyOf(withdrawals);
    }
}
