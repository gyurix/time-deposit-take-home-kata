package org.ikigaidigital.config;

import org.flywaydb.core.api.FlywayException;
import org.flywaydb.core.api.Location;
import org.flywaydb.core.api.ResourceProvider;
import org.flywaydb.core.api.resource.LoadableResource;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

class ClasspathMigrationsTest {

    private static final String MIGRATION = "db/migration/V1__create_time_deposit_tables.sql";
    private static final String[] SQL = {".sql"};

    private static ResourceProvider migrations(boolean failOnMissingLocations, String... locations) {
        Location[] parsed = new Location[locations.length];
        for (int i = 0; i < locations.length; i++) {
            parsed[i] = Location.fromPath("classpath:", locations[i]);
        }
        return new ClasspathMigrations(ClasspathMigrationsTest.class.getClassLoader(), parsed, StandardCharsets.UTF_8,
                failOnMissingLocations);
    }

    @Test
    void findsTheMigrationsAndCallbacksBelowEachLocation() {
        ResourceProvider migrations = migrations(true, "db");

        assertThat(migrations.getResources("V", SQL))
                .extracting(LoadableResource::getAbsolutePath, LoadableResource::getRelativePath)
                .containsExactly(tuple(MIGRATION, "migration/V1__create_time_deposit_tables.sql"));
        assertThat(migrations.getResources("afterMigrate", SQL))
                .extracting(LoadableResource::getAbsolutePath)
                .containsExactly("db/demo/afterMigrate__demo_data.sql");
        assertThat(migrations.getResources("R", SQL)).isEmpty();
        assertThat(migrations.getResources("", SQL)).hasSize(2);
    }

    @Test
    void readsAResourceByItsPath() throws IOException {
        LoadableResource migration = migrations(true, "db/migration").getResource(MIGRATION);

        try (Reader reader = migration.read()) {
            assertThat(reader.readAllAsString()).contains("CREATE TABLE \"timeDeposits\"");
        }
        assertThat(migrations(true, "db/migration").getResource("db/missing.sql")).isNull();
    }

    @Test
    void reportsAMissingLocationOnlyWhenAsked() {
        assertThat(migrations(false, "db/missing").getResources("V", SQL)).isEmpty();
        assertThatThrownBy(() -> migrations(true, "db/missing"))
                .isInstanceOf(FlywayException.class)
                .hasMessage("Migration location not found: classpath:db/missing");
    }

    @Test
    void supportsOnlyPlainClasspathLocations() {
        Location classpath = Location.fromPath("classpath:", "db");
        Location filesystem = Location.fromPath("filesystem:", "/migrations");
        Location wildcard = Location.fromWildcardPath("classpath:", "db", "db/**/demo", Pattern.compile("db/.*/demo"));

        assertThat(ClasspathMigrations.supports(new Location[] {classpath})).isTrue();
        assertThat(ClasspathMigrations.supports(new Location[] {classpath, filesystem})).isFalse();
        assertThat(ClasspathMigrations.supports(new Location[] {wildcard})).isFalse();
    }
}
