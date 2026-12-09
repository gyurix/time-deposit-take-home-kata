package org.ikigaidigital.config;

import org.flywaydb.core.api.FlywayException;
import org.flywaydb.core.api.Location;
import org.flywaydb.core.api.ResourceProvider;
import org.flywaydb.core.api.resource.LoadableResource;
import org.flywaydb.core.internal.resource.classpath.ClassPathResource;
import org.flywaydb.core.internal.util.StringUtils;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;

final class ClasspathMigrations implements ResourceProvider {

    private static final String CLASSPATH = "classpath:";

    private final List<LoadableResource> resources;

    ClasspathMigrations(ClassLoader classLoader, Location[] locations, Charset encoding, boolean failOnMissingLocations) {
        PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver(classLoader);
        List<LoadableResource> found = new ArrayList<>();
        for (Location location : locations) {
            try {
                Resource root = resolver.getResource(location.getDescriptor());
                if (!root.exists()) {
                    if (failOnMissingLocations) {
                        throw new FlywayException("Migration location not found: " + location.getDescriptor());
                    }
                    continue;
                }
                String rootUri = root.getURI().toString().replaceAll("/+$", "");
                for (Resource resource : resolver.getResources(location.getDescriptor() + "/**/*")) {
                    String relativePath = resource.getURI().toString().substring(rootUri.length()).replaceAll("^/+", "");
                    if (!relativePath.isEmpty() && !relativePath.endsWith("/") && resource.isReadable()) {
                        found.add(new ClassPathResource(location, location.getRootPath() + "/" + relativePath,
                                classLoader, encoding));
                    }
                }
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        resources = List.copyOf(found);
    }

    static boolean supports(Location[] locations) {
        return Arrays.stream(locations)
                .allMatch(location -> CLASSPATH.equals(location.getPrefix()) && location.getPathRegex() == null);
    }

    @Override
    public LoadableResource getResource(String name) {
        return resources.stream()
                .filter(resource -> resource.getAbsolutePath().equals(name) || resource.getRelativePath().equals(name))
                .findFirst()
                .orElse(null);
    }

    @Override
    public Collection<LoadableResource> getResources(String prefix, String[] suffixes) {
        return resources.stream()
                .filter(resource -> StringUtils.startsAndEndsWith(resource.getFilename(), prefix, suffixes))
                .toList();
    }
}
