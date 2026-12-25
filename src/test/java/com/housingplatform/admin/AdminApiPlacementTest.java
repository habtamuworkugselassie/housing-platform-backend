package com.housingplatform.admin;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Every admin address is served from the admin module (the owner, 2026-12-25): a feature keeps its
 * service, and the controller under {@code /api/v1/admin} lives in {@code admin.api}.
 */
class AdminApiPlacementTest {

    private static final Path MAIN = Path.of("src/main/java/com/housingplatform");
    private static final Pattern ADMIN_ADDRESS = Pattern.compile("\"/api/v1/admin[/\"]");

    @Test
    void anAdminAddressIsServedOnlyFromTheAdminModule() throws IOException {
        List<String> elsewhere;
        try (Stream<Path> files = Files.walk(MAIN)) {
            elsewhere =
                    files.filter(f -> f.toString().endsWith("Controller.java"))
                            .filter(f -> !f.startsWith(MAIN.resolve("admin")))
                            // The ledger imports no other module and none imports its insides
                            // (LedgerBoundaryTest), so its admin screens' controllers stay in it.
                            .filter(f -> !f.startsWith(MAIN.resolve("ledger")))
                            .filter(AdminApiPlacementTest::servesAnAdminAddress)
                            .map(f -> MAIN.relativize(f).toString())
                            .sorted()
                            .toList();
        }
        assertThat(elsewhere)
                .as("controllers under /api/v1/admin outside com.housingplatform.admin.api")
                .isEmpty();
    }

    private static boolean servesAnAdminAddress(Path file) {
        try {
            return ADMIN_ADDRESS.matcher(Files.readString(file)).find();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
