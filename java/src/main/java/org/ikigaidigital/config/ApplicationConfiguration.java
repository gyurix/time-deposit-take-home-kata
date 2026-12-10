package org.ikigaidigital.config;

import org.ikigaidigital.db.repositories.BalanceUpdateLock;
import org.ikigaidigital.db.repositories.TimeDepositRepository;
import org.ikigaidigital.services.TimeDepositCalculator;
import org.ikigaidigital.services.TimeDepositService;
import org.ikigaidigital.services.policies.InterestPlan;
import org.ikigaidigital.services.policies.InterestPolicy;
import org.springframework.aot.hint.RuntimeHints;
import org.springframework.aot.hint.RuntimeHintsRegistrar;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.ImportRuntimeHints;

import java.time.Clock;
import java.util.Arrays;
import java.util.stream.Stream;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(TimeDepositProperties.class)
@ImportRuntimeHints(ApplicationConfiguration.DemoDataHints.class)
public class ApplicationConfiguration {

    @Bean
    Clock clock(TimeDepositProperties properties) {
        return Clock.system(properties.zone());
    }

    @Bean
    TimeDepositCalculator timeDepositCalculator(ObjectProvider<InterestPolicy> additionalPolicies) {
        return new TimeDepositCalculator(Stream.concat(Arrays.stream(InterestPlan.values()), additionalPolicies.orderedStream())
                .toList());
    }

    @Bean
    TimeDepositService timeDepositService(TimeDepositRepository repository, BalanceUpdateLock lock,
                                          TimeDepositCalculator calculator, Clock clock, TimeDepositProperties properties) {
        return new TimeDepositService(repository, lock, calculator, clock, properties.balanceUpdate().batchSize());
    }

    static final class DemoDataHints implements RuntimeHintsRegistrar {

        @Override
        public void registerHints(RuntimeHints hints, ClassLoader classLoader) {
            hints.resources().registerPattern("db/demo/*.sql");
        }
    }
}
