package sibarum.cott.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The examples in the documents, against what the calculator says. Each block of code starts anew, a line after {@code "> "} is typed, and what stands
 * under it is the answer.
 *
 * <p>If answers were changed on purpose, {@code mvn test -Dtest=ExamplesTest -Dexamples.update=true} writes the new ones into the documents. Look at the
 * difference before you commit it.
 */
class ExamplesTest {

    private static final String TYPED = "> ";

    @ParameterizedTest
    @ValueSource(strings = {"README.md", "docs/reference.md"})
    void saysWhatTheDocumentSays(String name) throws IOException {
        Path file = Path.of("..").resolve(name); // the documents are in the root folder, above this module
        String text = Files.readString(file);
        String end = text.contains("\r\n") ? "\r\n" : "\n";
        String before = text.replace("\r\n", "\n");
        assertTrue(before.contains("\n" + TYPED), "no examples in " + name);
        String now = answered(before);
        if (Boolean.getBoolean("examples.update")) {
            if (!now.equals(before)) {
                Files.writeString(file, now.replace("\n", end));
            }
            return;
        }
        // Only the first that differs, as the whole document is too much to read.
        List<String> was = before.lines().toList();
        List<String> is = now.lines().toList();
        String typed = "";
        for (int k = 0; k < Math.min(was.size(), is.size()); k++) {
            typed = was.get(k).startsWith(TYPED) ? was.get(k) : typed;
            assertEquals(was.get(k), is.get(k), name + ":" + (k + 1) + ", after " + typed
                    + "\nIf that is on purpose: mvn test -Dtest=ExamplesTest -Dexamples.update=true\n");
        }
        assertEquals(was.size(), is.size(), name);
    }

    /** The same text, with the answers that the calculator gives now. */
    private static String answered(String text) {
        List<String> out = new ArrayList<>();
        Calculator calculator = null;
        boolean answer = false;
        for (String line : text.split("\n", -1)) {
            if (line.startsWith("```")) {
                calculator = calculator == null ? new Calculator() : null;
                answer = false;
            } else if (calculator != null && line.startsWith(TYPED)) {
                out.add(line);
                String said = calculator.enter(line.substring(TYPED.length()));
                if (!said.isEmpty()) {
                    out.addAll(said.lines().toList());
                }
                answer = true;
                continue;
            }
            if (!answer) {
                out.add(line);
            }
        }
        return String.join("\n", out);
    }
}
