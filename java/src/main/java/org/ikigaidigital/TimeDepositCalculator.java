package org.ikigaidigital;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;

public class TimeDepositCalculator {
    private static final BigDecimal MONTHS_PER_YEAR = BigDecimal.valueOf(12);

    public void updateBalance(List<TimeDeposit> xs, LocalDate asOfDate) {
        for (int i = 0; i < xs.size(); i++) {
            BigDecimal interest = BigDecimal.ZERO;
            long age = ChronoUnit.DAYS.between(xs.get(i).getOpenedDate(), asOfDate);

            if (age > 30) {
                if (xs.get(i).getPlanType().equals("student")) {
                    if (age < 366) {
                        interest = monthlyInterest(xs.get(i).getBalance(), "0.03");
                    }
                } else if (xs.get(i).getPlanType().equals("premium")) {
                    if (age > 45) {
                        interest = monthlyInterest(xs.get(i).getBalance(), "0.05");
                    }
                } else if (xs.get(i).getPlanType().equals("basic")) {
                    interest = monthlyInterest(xs.get(i).getBalance(), "0.01");
                }
            }

            xs.get(i).setBalance(xs.get(i).getBalance().add(interest.setScale(2, RoundingMode.HALF_UP)));
            if (interest.signum() > 0) {
                xs.get(i).setLastInterestAppliedDate(asOfDate);
            }
        }
    }

    private static BigDecimal monthlyInterest(BigDecimal balance, String annualRate) {
        return balance.multiply(new BigDecimal(annualRate)).divide(MONTHS_PER_YEAR, MathContext.DECIMAL128);
    }
}
