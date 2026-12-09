package org.ikigaidigital;

import java.math.BigDecimal;
import java.time.LocalDate;

public class TimeDeposit {
    private int id;
    private String planType;
    private BigDecimal balance;
    private LocalDate openedDate;
    private LocalDate lastInterestAppliedDate;

    public TimeDeposit(int id, String planType, BigDecimal balance, LocalDate openedDate) {
        this(id, planType, balance, openedDate, null);
    }

    public TimeDeposit(int id, String planType, BigDecimal balance, LocalDate openedDate,
                       LocalDate lastInterestAppliedDate) {
        this.id = id;
        this.planType = planType;
        this.balance = balance;
        this.openedDate = openedDate;
        this.lastInterestAppliedDate = lastInterestAppliedDate;
    }

    public int getId() { return id; }

    public String getPlanType() {
        return planType;
    }

    public BigDecimal getBalance() {
        return balance;
    }

    public LocalDate getOpenedDate() {
        return openedDate;
    }

    public LocalDate getLastInterestAppliedDate() {
        return lastInterestAppliedDate;
    }

    public void setBalance(BigDecimal balance) {
        this.balance = balance;
    }

    public void setLastInterestAppliedDate(LocalDate lastInterestAppliedDate) {
        this.lastInterestAppliedDate = lastInterestAppliedDate;
    }
}
