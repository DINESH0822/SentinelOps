package com.sentinelops.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Verifies modular package structure and prevents shared infrastructure from depending on domain modules.
 */
class ModuleBoundaryTest {

    private static final Path JAVA_ROOT = Path.of("src/main/java/com/sentinelops");

    private static final List<String> DOMAIN_MODULES = List.of(
            "identity",
            "environment",
            "telemetry",
            "ingestion",
            "normalization",
            "detection",
            "threatintelligence",
            "correlation",
            "incidents",
            "monitoring",
            "tracing",
            "playbooks",
            "response",
            "notifications",
            "audit",
            "reporting");

    private static final List<String> SHARED_PACKAGES = List.of(
            "shared/config",
            "shared/exception",
            "shared/security",
            "shared/response",
            "shared/validation",
            "shared/observability");

    @Test
    void allPlannedPackagesExistWithPackageInfo() {
        List<String> allModules = Stream.concat(SHARED_PACKAGES.stream(), DOMAIN_MODULES.stream()).toList();
        for (String module : allModules) {
            Path packageInfo = JAVA_ROOT.resolve(module).resolve("package-info.java");
            assertThat(packageInfo)
                    .as("Expected package-info.java for module %s", module)
                    .exists()
                    .isRegularFile();
        }
    }

    @Test
    void sharedPackagesDoNotImportDomainModules() throws IOException {
        Path sharedRoot = JAVA_ROOT.resolve("shared");
        List<Path> sharedJavaFiles;
        try (Stream<Path> walk = Files.walk(sharedRoot)) {
            sharedJavaFiles = walk.filter(p -> p.toString().endsWith(".java")).toList();
        }

        assertThat(sharedJavaFiles).isNotEmpty();

        for (Path file : sharedJavaFiles) {
            List<String> lines = Files.readAllLines(file);
            for (String line : lines) {
                String trimmed = line.trim();
                if (!trimmed.startsWith("import ")) {
                    continue;
                }
                for (String domainModule : DOMAIN_MODULES) {
                    assertThat(trimmed)
                            .as("Shared file %s must not import domain module %s", file, domainModule)
                            .doesNotContain("com.sentinelops." + domainModule + ".");
                }
            }
        }
    }
}
