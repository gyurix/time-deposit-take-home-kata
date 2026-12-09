package org.ikigaidigital.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.ZoneId;

@ConfigurationProperties("time-deposits")
public record TimeDepositProperties(@DefaultValue("UTC") ZoneId zone, @DefaultValue BalanceUpdate balanceUpdate) {

    public record BalanceUpdate(@DefaultValue("10000") int batchSize) {

        public BalanceUpdate {
            if (batchSize < 1) {
                throw new IllegalArgumentException("time-deposits.balance-update.batch-size must be positive");
            }
        }
    }
}
