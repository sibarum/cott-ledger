package sibarum.cott.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;

/**
 * Has Z3 look for numbers that go against what the calculator says ({@link Audit}). It needs {@code -Dz3=} and where Z3 is, and is skipped without it.
 * {@code -Daudit.random=200} also tries so many random sessions, and {@code -Daudit.seed=} others. See docs/audit.md.
 */
class AuditTest {

    private static final int MILLIS = 3000;
    private static final int THREADS = Math.max(1, Math.min(8, Runtime.getRuntime().availableProcessors() / 2));

    private static Path z3() {
        String where = System.getProperty("z3");
        assumeTrue(where != null, "no -Dz3= with the place of Z3");
        return Path.of(where);
    }

    private static List<Audit.Verdict> verdicts(String... lines) {
        try (Z3 z3 = new Z3(z3(), MILLIS)) {
            return new Audit(z3).session(List.of(lines)).stream().map(Audit.Finding::verdict).distinct().toList();
        }
    }

    @Test
    void rightAnswersHold() {
        assertEquals(List.of(Audit.Verdict.HOLDS), verdicts("x^2 = 2, x > 0", "x", "x <? 3/2", "x =? 1"));
        assertEquals(List.of(Audit.Verdict.HOLDS), verdicts("i^2 = -1", "1/(3 + 4i)", "(1 + i)^8", "i <? 1", "i &? -i"));
        assertEquals(List.of(Audit.Verdict.HOLDS), verdicts("(-8)^(1/3)", "((-3)^2)^(1/2)", "x/x =? 1", "w = 1/0"));
        assertEquals(List.of(Audit.Verdict.HOLDS), verdicts("x % 6 = 4", "x % 2", "x % 4", "for whole n: n (n + 1) (n + 2) % 1 =? 0"));
    }

    @Test
    void rightAreasHold() {
        try (Z3 z3 = new Z3(z3(), MILLIS)) {
            for (List<String> s : List.of(
                    List.of("$Pi()", "pi", "pi/2 - 1", "pi >? 3.14159265358979323846264338327", "pi <? 3.14159265358979323846264338328", "pi = 22/7", "y pi = 2", "y",
                            "b^2 = pi, b > 0", "b", "y > 1"),
                    List.of("$Calculus()", "r (4 - x^2) = 1, (4 - x^2) r = 1, r x = x r", "u x = u, u v = 1", "a = u J r x v, b = u J r^2 v", "a", "b", "u J x^5 v", "a <? b"))) {
                List<Audit.Finding> all = new Audit(z3).session(s);
                assertTrue(all.stream().allMatch(f -> f.verdict() == Audit.Verdict.HOLDS || f.claim().equals("about more than numbers")), all::toString);
                assertTrue(all.stream().filter(f -> f.verdict() == Audit.Verdict.HOLDS).count() >= 8, all::toString);
            }
        }
    }

    @Test
    void wrongAreasAreFound() {
        try (Z3 z3 = new Z3(z3(), MILLIS)) {
            Audit audit = new Audit(z3, a -> a.equals("yes") ? "no" : a.equals("no") ? "yes" : a.equals("different") ? "same" : a.replace("14159", "14158").replace("6931", "6932"));
            for (List<String> s : List.of(List.of("$Pi()", "pi", "pi <? 3", "pi >? 3.14159265358979323846264338327", "pi =? 22/7"),
                    List.of("$Calculus()", "r (1 + x) = 1, (1 + x) r = 1, r x = x r", "u x = u, u v = 1", "u J r v", "u J r v <? 7/10"))) {
                List<Audit.Finding> asked = audit.session(s).stream().filter(f -> !f.line().contains(" = ") && !f.line().startsWith("$") && !f.claim().equals("it is one of these")).toList();
                assertTrue(asked.size() >= 2 && asked.stream().allMatch(f -> f.verdict() == Audit.Verdict.WRONG), asked::toString);
            }
        }
    }

    /** Z3 is what vouches for the bounds, so it has to refuse a polynomial that is not close enough, and a function without a value somewhere. */
    @Test
    void badBoundsAreRefused() {
        Rational one = Rational.ONE;
        Rational half = Rational.of(1, 2);
        try (Z3 z3 = new Z3(z3(), MILLIS)) {
            Strips.Under log = new Strips.Under(List.of(one), List.of(one, one), Rational.ZERO, one);
            // 1/(3/2 + t/4) is 2/3 - t/9 and at most 1/40 more.
            List<Rational> near = List.of(Rational.of(2, 3), Rational.of(-1, 9));
            Rational quarter = Rational.of(1, 4);
            assertEquals(Z3.Told.IMPOSSIBLE, z3.ask(Strips.against(log, new Strips.Guess(near, Rational.of(1, 40)), half, quarter)));
            assertEquals(Z3.Told.POSSIBLE, z3.ask(Strips.against(log, new Strips.Guess(near, Rational.of(1, 100)), half, quarter)));
            Strips.Under pole = new Strips.Under(List.of(one), List.of(Rational.of(-1), Rational.of(2)), Rational.ZERO, one);
            assertEquals(Z3.Told.POSSIBLE, z3.ask(Strips.against(pole, new Strips.Guess(List.of(one), Rational.of(1000)), half, half)));
            assertEquals(null, Strips.bounds(pole, z3));
        }
    }

    /** An audit that finds nothing says little if it never could. */
    @Test
    void wrongAnswersAreFound() {
        try (Z3 z3 = new Z3(z3(), MILLIS)) {
            Audit audit = new Audit(z3, a -> switch (a) {
                case "same" -> "different";
                case "different" -> "same";
                case "yes" -> "no";
                case "no" -> "yes";
                default -> a.replace("41421", "41422").replace("16", "17");
            });
            List<Audit.Finding> all = new ArrayList<>();
            for (List<String> s : List.of(List.of("x^2 = 2, x > 0", "x", "x <? 3/2", "x =? 1"), List.of("i^2 = -1", "(1 + i)^8", "i &? -i", "i i =? -1"))) {
                all.addAll(audit.session(s).stream().filter(f -> !f.claim().equals("numbers fit it") && !f.claim().equals("it is one of these")
                        || f.answer().equals("17")).toList());
            }
            assertEquals(6, all.size());
            all.forEach(f -> assertEquals(Audit.Verdict.WRONG, f.verdict(), f.toString()));
        }
    }

    /** What the other tests type, so that Z3 checks the same answers as they do. */
    @Test
    void sessionsOfTheTests() throws Exception {
        z3();
        audit(Files.readString(Path.of("src/test/resources/sessions.txt")));
    }

    @Test
    void randomSessions() throws Exception {
        int many = Integer.getInteger("audit.random", 0);
        assumeTrue(many > 0, "no -Daudit.random= with how many");
        Random random = new Random(Long.getLong("audit.seed", 1));
        StringBuilder all = new StringBuilder();
        for (int k = 0; k < many; k++) {
            for (int n = 1 + random.nextInt(3); n > 0; n--) {
                all.append(relation(random, "")).append('\n');
            }
            all.append(List.of("x", "y", expression(random, 2)).get(random.nextInt(3))).append('\n');
            for (int n = 0; n < 3; n++) {
                all.append(relation(random, "?")).append('\n');
            }
            all.append('\n');
        }
        audit(all.toString());
    }

    private static String relation(Random random, String ask) {
        String sign = List.of("=", "=", "=", "!=", "<", "<=", "&").get(random.nextInt(7));
        return expression(random, random.nextInt(3)) + " " + sign + ask + " " + expression(random, random.nextInt(3));
    }

    private static String expression(Random random, int depth) {
        if (depth == 0 || random.nextInt(5) == 0) {
            return List.of("x", "y", "z", "x", "y", "z", "1", "2", "3", "(-1)", "(1/2)", "0", "(-1)^(1/2)").get(random.nextInt(13));
        }
        String a = expression(random, depth - 1);
        return switch (random.nextInt(9)) {
            case 0, 1, 2 -> "(" + a + " + " + expression(random, depth - 1) + ")";
            case 3 -> "(" + a + " - " + expression(random, depth - 1) + ")";
            case 4, 5 -> "(" + a + ")*(" + expression(random, depth - 1) + ")";
            case 6 -> "(" + a + ")/(" + expression(random, depth - 1) + ")";
            case 7 -> "(" + a + ")^2";
            default -> "(" + a + ")^" + List.of("(1/2)", "3", "(-1)").get(random.nextInt(3));
        };
    }

    /** Checks sessions with an empty line between them, side by side, and fails with every answer that is wrong. */
    private static void audit(String text) throws InterruptedException, IOException {
        Path program = z3();
        List<List<String>> sessions = new ArrayList<>();
        for (String s : text.replace("\r\n", "\n").split("\n\n")) {
            sessions.add(s.lines().toList());
        }
        // The long ones first, so that none of them is left alone at the end.
        sessions.sort(Comparator.comparing((List<String> s) -> -s.size()));
        List<Audit.Finding> findings = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(THREADS)) {
            List<Future<List<Audit.Finding>>> all = sessions.stream().map(s -> pool.submit(() -> {
                try (Z3 z3 = new Z3(program, MILLIS)) {
                    return new Audit(z3).session(s);
                }
            })).toList();
            for (Future<List<Audit.Finding>> f : all) {
                findings.addAll(f.get());
            }
        } catch (ExecutionException e) {
            throw new IllegalStateException(e.getCause());
        }
        Map<Audit.Verdict, Integer> count = new EnumMap<>(Audit.Verdict.class);
        List<Audit.Finding> once = findings.stream().distinct().toList();
        once.forEach(f -> count.merge(f.verdict(), 1, Integer::sum));
        System.out.println(sessions.size() + " sessions: " + count);
        Path report = Path.of("target", "audit.txt");
        Files.createDirectories(report.getParent());
        Files.writeString(report, String.join("\n\n", once.stream().filter(f -> f.verdict() != Audit.Verdict.HOLDS)
                .sorted(Comparator.comparing(Audit.Finding::verdict)).map(Audit.Finding::toString).toList()));
        List<String> wrong = once.stream().filter(f -> f.verdict() == Audit.Verdict.WRONG || f.verdict() == Audit.Verdict.MISSED).map(Audit.Finding::toString).toList();
        assertTrue(wrong.isEmpty(), () -> wrong.size() + " to look at, and all that did not hold is in " + report + ":\n" + String.join("\n\n", wrong));
    }
}
