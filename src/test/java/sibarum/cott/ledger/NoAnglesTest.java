package sibarum.cott.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * Angles, and constants and functions such as pi, sine and the exponential, belong to measurement. None is written yet,
 * so none may appear. When one is, name its file here as the only exception. {@code Logs} bounds logarithms with whole
 * numbers and uses none of these. The macro {@code $Pi} is lines that anyone could type, and says what pi is without naming any constant, so its name
 * may appear.
 */
class NoAnglesTest {

    private static final Pattern BANNED = Pattern.compile(
            "\\bStrictMath\\b|\\b(double|float|Double|Float)\\b|\\bMath\\s*\\.\\s*(?!max\\b|min\\b|abs\\b|floorMod\\b|floorDiv\\b)"
                    + "|import static java\\.lang\\.Math|(?i)\\b(pi|tau|sin|cos|tan|atan2?|sinh|cosh|tanh|radians?|degrees)\\s*\\(");

    @Test
    void theSourceHasNone() throws IOException {
        try (var files = Files.walk(Path.of("src/main/java"))) {
            List<Path> sources = files.filter(f -> f.toString().endsWith(".java")).toList();
            assertTrue(sources.size() > 10, "looked in the wrong place");
            for (Path source : sources) {
                assertEquals(List.of(), Files.readAllLines(source).stream().filter(s -> BANNED.matcher(s.replace("$Pi(", "")).find()).toList(),
                        source.toString());
            }
        }
    }
}
