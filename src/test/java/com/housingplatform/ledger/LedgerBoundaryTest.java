package com.housingplatform.ledger;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * The ledger is an independent module. These two checks are what keeps it one: it could be lifted
 * into its own build module, or its own service, without untangling anything.
 */
class LedgerBoundaryTest {

    private static final Path MAIN = Path.of("src/main/java/com/housingplatform");
    private static final Pattern IMPORT =
            Pattern.compile(
                    "^import (?:static )?(com\\.housingplatform\\.[\\w.]+);", Pattern.MULTILINE);

    /** The little of the shared kernel the ledger uses. Adding to this list is a decision. */
    private static final Set<String> SHARED_ALLOWED =
            Set.of(
                    "com.housingplatform.shared.domain.Currency",
                    "com.housingplatform.shared.exception.BusinessException",
                    "com.housingplatform.shared.exception.ResourceNotFoundException",
                    "com.housingplatform.shared.security.UserContext",
                    "com.housingplatform.shared.security.annotation.AuthPolicyScope");

    /** What another module may use: the services it reports through, and the words they take. */
    private static final Set<String> OPEN_TO_OTHERS =
            Set.of(
                    "com.housingplatform.ledger.service.Ledger",
                    "com.housingplatform.ledger.service.LedgerBookSource",
                    "com.housingplatform.ledger.service.LedgerJournalService",
                    "com.housingplatform.ledger.service.PayoutAccounts",
                    "com.housingplatform.ledger.domain.EntryPurpose",
                    "com.housingplatform.ledger.domain.MoneyChannel",
                    "com.housingplatform.ledger.domain.OwnerType",
                    "com.housingplatform.ledger.domain.OperationKind",
                    "com.housingplatform.ledger.domain.LinkType",
                    "com.housingplatform.ledger.domain.JournalKind");

    @Test
    void theLedgerImportsNothingFromTheOtherModules() throws IOException {
        List<String> offences = new ArrayList<>();
        for (Path file : javaFiles(MAIN.resolve("ledger"))) {
            for (String imported : imports(file)) {
                boolean own = imported.startsWith("com.housingplatform.ledger.");
                if (!own && !SHARED_ALLOWED.contains(imported)) {
                    offences.add(MAIN.relativize(file) + " imports " + imported);
                }
            }
        }
        assertThat(offences).isEmpty();
    }

    @Test
    void otherModulesReachTheLedgerOnlyThroughItsServiceAndItsRecords() throws IOException {
        List<String> offences = new ArrayList<>();
        for (Path file : javaFiles(MAIN)) {
            if (file.startsWith(MAIN.resolve("ledger"))) {
                continue;
            }
            for (String imported : imports(file)) {
                if (!imported.startsWith("com.housingplatform.ledger.")) {
                    continue;
                }
                boolean open =
                        OPEN_TO_OTHERS.contains(imported)
                                || imported.startsWith("com.housingplatform.ledger.dto.");
                if (!open) {
                    offences.add(MAIN.relativize(file) + " imports " + imported);
                }
            }
        }
        assertThat(offences).isEmpty();
    }

    private static List<Path> javaFiles(Path root) throws IOException {
        try (Stream<Path> walk = Files.walk(root)) {
            return walk.filter(p -> p.toString().endsWith(".java")).toList();
        }
    }

    private static List<String> imports(Path file) throws IOException {
        List<String> found = new ArrayList<>();
        Matcher m = IMPORT.matcher(Files.readString(file));
        while (m.find()) {
            found.add(m.group(1));
        }
        return found;
    }
}
