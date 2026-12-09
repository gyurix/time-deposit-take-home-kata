package org.ikigaidigital.config;

import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.Test;

import java.net.URL;
import java.net.URLClassLoader;

import static org.assertj.core.api.Assertions.assertThat;

class PersistenceConfigurationTest {

    @Test
    void startsPoolThreadsWithTheApplicationClassLoaderEvenFromAWebRequestThread() throws Exception {
        Thread current = Thread.currentThread();
        ClassLoader previous = current.getContextClassLoader();
        try (HikariDataSource dataSource = new HikariDataSource();
             URLClassLoader webApplication = new URLClassLoader(new URL[0], previous)) {
            PersistenceConfiguration.poolThreadsOutsideTheWebApplication()
                    .postProcessBeforeInitialization(dataSource, "dataSource");

            current.setContextClassLoader(webApplication);
            Thread poolThread;
            try {
                poolThread = dataSource.getThreadFactory().newThread(() -> {
                });
            } finally {
                current.setContextClassLoader(previous);
            }

            assertThat(poolThread.getContextClassLoader()).isSameAs(PersistenceConfiguration.class.getClassLoader());
            assertThat(poolThread.isDaemon()).isTrue();
        }
    }
}
