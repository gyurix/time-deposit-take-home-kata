package org.ikigaidigital.config;

import com.zaxxer.hikari.HikariDataSource;
import org.flywaydb.core.api.Location;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.flyway.autoconfigure.FlywayConfigurationCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.NativeDetector;

import java.util.List;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;

@Configuration(proxyBeanMethods = false)
class PersistenceConfiguration {

    @Bean
    FlywayConfigurationCustomizer nativeImageMigrations() {
        return configuration -> {
            Location[] locations = configuration.getLocations();
            if (NativeDetector.inNativeImage() && ClasspathMigrations.supports(locations)) {
                configuration
                        .resourceProvider(new ClasspathMigrations(configuration.getClassLoader(), locations,
                                configuration.getEncoding(), configuration.isFailOnMissingLocations()))
                        .javaMigrationClassProvider(List::of);
            }
        };
    }

    @Bean
    static BeanPostProcessor poolThreadsOutsideTheWebApplication() {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessBeforeInitialization(Object bean, String beanName) {
                if (bean instanceof HikariDataSource dataSource) {
                    dataSource.setThreadFactory(poolThreads(dataSource));
                }
                return bean;
            }
        };
    }

    private static ThreadFactory poolThreads(HikariDataSource dataSource) {
        ClassLoader classLoader = PersistenceConfiguration.class.getClassLoader();
        AtomicInteger count = new AtomicInteger();
        return task -> {
            Thread thread = new Thread(task, dataSource.getPoolName() + ":worker-" + count.incrementAndGet());
            thread.setDaemon(true);
            thread.setContextClassLoader(classLoader);
            return thread;
        };
    }
}
