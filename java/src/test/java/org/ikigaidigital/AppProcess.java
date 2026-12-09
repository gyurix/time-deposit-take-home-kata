package org.ikigaidigital;

import org.testcontainers.postgresql.PostgreSQLContainer;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

public final class AppProcess implements AutoCloseable {

    private static final Duration STARTUP_TIMEOUT = Duration.ofSeconds(120);

    private final Process process;
    private final Path log;
    private final int port;
    private final int managementPort;

    private AppProcess(Process process, Path log, int port, int managementPort) {
        this.process = process;
        this.log = log;
        this.port = port;
        this.managementPort = managementPort;
    }

    public static boolean isNative() {
        return !System.getProperty("app.executable", "").isBlank();
    }

    public static AppProcess start(String name, PostgreSQLContainer postgres, Map<String, String> environment,
                                   String... runtimeOptions) throws Exception {
        AppProcess app = launch(name, postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword(),
                environment, runtimeOptions);
        app.awaitReadiness();
        return app;
    }

    public static AppProcess launch(String name, String jdbcUrl, String username, String password,
                                    Map<String, String> environment, String... runtimeOptions) throws IOException {
        int port = freePort();
        int managementPort = freePort();
        List<String> command = new ArrayList<>();
        if (isNative()) {
            command.add(System.getProperty("app.executable"));
            command.addAll(List.of(runtimeOptions));
        } else {
            command.add(Path.of(System.getProperty("java.home"), "bin", "java").toString());
            command.addAll(List.of(runtimeOptions));
            command.addAll(List.of("-jar", System.getProperty("app.jar")));
        }
        Path log = Path.of("target", name + (isNative() ? "-native" : "-jvm") + ".log");
        ProcessBuilder builder = new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(log.toFile());
        Map<String, String> env = new HashMap<>(Map.of(
                "SERVER_PORT", Integer.toString(port),
                "MANAGEMENT_SERVER_PORT", Integer.toString(managementPort),
                "SPRING_DATASOURCE_URL", jdbcUrl,
                "SPRING_DATASOURCE_USERNAME", username,
                "SPRING_DATASOURCE_PASSWORD", password));
        env.putAll(environment);
        builder.environment().putAll(env);
        return new AppProcess(builder.start(), log, port, managementPort);
    }

    public URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }

    public URI managementUri(String path) {
        return URI.create("http://localhost:" + managementPort + path);
    }

    public long peakResidentMegabytes() throws IOException {
        return Files.readAllLines(Path.of("/proc", Long.toString(process.pid()), "status")).stream()
                .filter(line -> line.startsWith("VmHWM:"))
                .map(line -> Long.parseLong(line.replaceAll("\\D", "")) / 1024)
                .findFirst()
                .orElseThrow();
    }

    public String log() {
        try {
            return Files.readString(log);
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    public int exitCodeWithin(Duration timeout) throws InterruptedException {
        if (!process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
            close();
            throw new IllegalStateException("The application did not exit within " + timeout + ":\n" + log());
        }
        return process.exitValue();
    }

    public boolean stopsWithin(Duration timeout) throws InterruptedException {
        process.destroy();
        return process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS);
    }

    @Override
    public void close() {
        process.destroy();
        try {
            if (!process.waitFor(30, TimeUnit.SECONDS)) {
                process.destroyForcibly().waitFor();
            }
        } catch (InterruptedException exception) {
            process.destroyForcibly();
            Thread.currentThread().interrupt();
        }
    }

    public void awaitLog(String text) throws InterruptedException {
        Instant deadline = Instant.now().plus(STARTUP_TIMEOUT);
        while (!log().contains(text)) {
            if (!process.isAlive()) {
                throw new IllegalStateException("The application exited with " + process.exitValue() + ":\n" + log());
            }
            if (Instant.now().isAfter(deadline)) {
                close();
                throw new IllegalStateException("The application did not log \"" + text + "\" within "
                        + STARTUP_TIMEOUT + ":\n" + log());
            }
            Thread.sleep(200);
        }
    }

    public void awaitReadiness() throws Exception {
        Instant deadline = Instant.now().plus(STARTUP_TIMEOUT);
        try (HttpClient client = HttpClient.newHttpClient()) {
            HttpRequest readiness = HttpRequest.newBuilder(managementUri("/actuator/health/readiness"))
                    .timeout(Duration.ofSeconds(2)).build();
            while (Instant.now().isBefore(deadline)) {
                if (!process.isAlive()) {
                    throw new IllegalStateException("The application exited with " + process.exitValue() + ":\n" + log());
                }
                try {
                    if (client.send(readiness, BodyHandlers.discarding()).statusCode() == 200) {
                        return;
                    }
                } catch (IOException _) {
                }
                Thread.sleep(200);
            }
        }
        close();
        throw new IllegalStateException("The application did not become ready within " + STARTUP_TIMEOUT + ":\n" + log());
    }

    public static int freePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }
}
