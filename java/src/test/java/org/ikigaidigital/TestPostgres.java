package org.ikigaidigital;

import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.util.Map;

public final class TestPostgres {

    public static final String IMAGE =
            "postgres@sha256:4239b4eefbca93fc6c8acc998198c6fdccfdf74d1c05f4aebf882998bdc01411";

    @ServiceConnection
    static final PostgreSQLContainer postgres = tuned();

    private TestPostgres() {
    }

    public static PostgreSQLContainer tuned() {
        return new PostgreSQLContainer(DockerImageName.parse(IMAGE).asCompatibleSubstituteFor("postgres"))
                .withTmpFs(Map.of("/var/lib/postgresql", "rw"))
                .withSharedMemorySize(256L * 1024 * 1024)
                .withCommand("postgres", "-c", "fsync=off", "-c", "synchronous_commit=off", "-c", "full_page_writes=off",
                        "-c", "shared_buffers=256MB");
    }
}
