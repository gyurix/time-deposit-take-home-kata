package org.ikigaidigital.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.event.ApplicationEnvironmentPreparedEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.context.aot.AbstractAotProcessor;
import org.springframework.core.env.Environment;

import java.io.Serial;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.Properties;

@Slf4j
public class DatabaseStartupWait implements ApplicationListener<ApplicationEnvironmentPreparedEvent> {

    private static final Duration TIMEOUT = Duration.ofMinutes(1);
    private static final Duration FIRST_INTERVAL = Duration.ofSeconds(1);
    private static final Duration MAX_INTERVAL = Duration.ofSeconds(10);
    private static final Duration STOP_TIMEOUT = Duration.ofSeconds(10);
    private static final String CONNECT_TIMEOUT_SECONDS = "5";

    private Thread waitingThread;
    private boolean stopRequested;

    @Override
    public void onApplicationEvent(ApplicationEnvironmentPreparedEvent event) {
        Environment environment = event.getEnvironment();
        String url = environment.getProperty("spring.datasource.url");
        if (url == null || Boolean.getBoolean(AbstractAotProcessor.AOT_PROCESSING)) {
            return;
        }
        Properties properties = new Properties();
        properties.setProperty("connectTimeout", CONNECT_TIMEOUT_SECONDS);
        setIfPresent(properties, "user", environment.getProperty("spring.datasource.username"));
        setIfPresent(properties, "password", environment.getProperty("spring.datasource.password"));
        startWaiting();
        SpringApplication.getShutdownHandlers().add(this::stopWaiting);
        try {
            awaitDatabase(url, properties);
        } catch (InterruptedException _) {
            Thread.currentThread().interrupt();
        }
        if (finishWaiting()) {
            log.info("Stopped while waiting for the database");
            throw new Cancelled();
        }
    }

    private void awaitDatabase(String url, Properties properties) throws InterruptedException {
        Instant deadline = Instant.now().plus(TIMEOUT);
        Duration interval = FIRST_INTERVAL;
        while (true) {
            try (var _ = DriverManager.getConnection(url, properties)) {
                return;
            } catch (SQLException exception) {
                if (!isUnavailable(exception) || Instant.now().plus(interval).isAfter(deadline)) {
                    return;
                }
                log.info("Waiting for the database: {} Next attempt in {} s", exception.getMessage(), interval.toSeconds());
            }
            Thread.sleep(interval);
            interval = interval.multipliedBy(2);
            if (interval.compareTo(MAX_INTERVAL) > 0) {
                interval = MAX_INTERVAL;
            }
        }
    }

    private static boolean isUnavailable(SQLException exception) {
        String state = exception.getSQLState();
        return state != null && (state.startsWith("08") || state.equals("57P03"));
    }

    private static void setIfPresent(Properties properties, String key, String value) {
        if (value != null) {
            properties.setProperty(key, value);
        }
    }

    private synchronized void startWaiting() {
        waitingThread = Thread.currentThread();
    }

    private synchronized boolean finishWaiting() {
        waitingThread = null;
        return stopRequested;
    }

    private void stopWaiting() {
        Thread waiting;
        synchronized (this) {
            waiting = waitingThread;
            if (waiting == null) {
                return;
            }
            stopRequested = true;
            waiting.interrupt();
        }
        try {
            waiting.join(STOP_TIMEOUT);
        } catch (InterruptedException _) {
            Thread.currentThread().interrupt();
        }
    }

    public static class Cancelled extends SpringApplication.AbandonedRunException {

        @Serial
        private static final long serialVersionUID = 1L;
    }
}
