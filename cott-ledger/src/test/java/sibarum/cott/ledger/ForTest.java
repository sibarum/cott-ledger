package sibarum.cott.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Reading the head of a {@code for}. */
class ForTest {

    private final Ledger ledger = new Ledger();
    private final Map<String, Integer> names = new LinkedHashMap<>();
    private final Map<String, Typed.Macro> macros = new HashMap<>();
    private final Map<String, Scopes.Scope> scopes = new HashMap<>();

    private Typed.Line read(String line) {
        return Typed.read(line, ledger, names, macros, scopes, new HashSet<>(), new Turns(ledger));
    }

    private void head(String expected, String line) {
        List<String> all = read(line).head().variables().stream().map(v -> v.type() + " " + v.name()).toList();
        assertEquals(expected, String.join(", ", all), line);
    }

    private static void cannotRead(String why, String line) {
        Calculator c = new Calculator();
        c.enter("F is made from x");
        String answer = c.enter(line);
        assertTrue(answer.startsWith("cannot read that: ") && answer.contains(why), line + ": " + answer);
    }

    @Test
    void typesAndNames() {
        head("any x", "for any x: x + 0 = x");
        head("fraction a, fraction b", "for fraction a, b: (-1)^a (-1)^b = (-1)^(a + b)");
        head("any a, whole b, ordinary c", "for any a, whole b, ordinary c: a b c = c a b");
        head("whole a, whole b, any c", "for whole a, b, any c: a b =? b a");
        // With no name after it, it is one.
        head("whole any", "for whole any: any = any");
        head("any a, any whole", "for any a, whole: a = whole");
    }

    @Test
    void conditions() {
        Typed.Line line = read("for any x, whole n with x != 0, n is fraction: x/x = 1, n is? whole".replace("= 1", "=? 1"));
        assertEquals(List.of("x != 0", "n is fraction"), line.head().with().stream().map(Typed.Item::text).toList());
        assertEquals(List.of("x/x =? 1", "n is? whole"), line.items().stream().map(Typed.Item::text).toList());
        assertTrue(line.items().stream().allMatch(Typed.Item::asks));
        read("F is made from x");
        assertEquals("F", read("for any a with a in F: a x = x a").head().with().getFirst().member().name());
    }

    @Test
    void itsNamesAreItsOwn() {
        read("a = 2, y = 3");
        Typed.Line line = read("for any a: a y = y a");
        int its = line.head().variables().getFirst().entry();
        assertNotEquals(names.get("a"), its);
        // The one that is not in the head is the one outside.
        assertEquals(new Entry.Closed(Op.MUL, its, names.get("y")), ledger.entry(line.items().getFirst().sides().getFirst()));
        read("for any b: b = b");
        assertFalse(names.containsKey("b"));
    }

    @Test
    void whatCannotBeRead() {
        cannotRead("say of what type n is, as in for any n", "for n: n = n");
        cannotRead("whol is not a type", "for whol n: n = n");
        cannotRead("whol is not a type", "for any a, whol n: n = a");
        cannotRead("a is there twice", "for any a, whole a: a = a");
        cannotRead("a : is missing", "for any a with a = 1");
        cannotRead("is not expected", "for any a, 3: a = a");
        cannotRead("is not expected", "for any a, : a = a");
        cannotRead("after with", "for any a with a != 0, whole b: a = b");
        cannotRead("cannot ask", "for any a with a =? 0: a = a");
        cannotRead("after the :", "for any a: a + 1");
        cannotRead("some of it asks", "for any a: a = a, a =? a");
        cannotRead("something is missing", "for any a:");
        cannotRead("is not expected", "x = 2, for any a: a = a");
    }

    @Test
    void anywhereElseItIsAName() {
        assertNull(read("for = 3").head());
        assertNull(read("for + 1").head());
        assertNull(read("for any a").head());
        Calculator c = new Calculator();
        c.enter("for(x): x^2");
        assertEquals("9", c.enter("for(3)"));
    }

    private final Calculator c = new Calculator();

    private void says(String expected, String line) {
        assertEquals(expected, c.enter(line), line);
    }

    private void notShown(String line) {
        says("not settled: it was not shown, and nothing was found for which it fails", line);
    }

    @Test
    void theLawsAreForWhatIsOrdinary() {
        says("yes, if a and b are ordinary", "for any a, b: a b =? b a");
        says("yes", "for ordinary a, b: a b =? b a");
        says("yes, if b is ordinary", "for whole a, any b: a b =? b a");
        says("yes, if x is ordinary", "for any x: x * 0 =? 0");
        // This needs no law.
        says("yes", "for any x: x =? x");
        // Half of 1 + h is one of these if h^2 = 1, and it is not 1.
        says("yes, if x is ordinary", "for any x with x^2 = x, x != 0: x =? 1");
        says("yes", "for fraction x with x^2 = x, x != 0: x =? 1");
        says("yes", "for any x with x > 0: x + 1 >? 1");
        says("yes, if x is a real number", "for any x: x % 1 <? 1");
    }

    @Test
    void whatFailsIsShownBySomething() {
        says("yes", "for fraction a, b: (-1)^a (-1)^b =? (-1)^(a + b)");
        says("no, as with a = 2, b = 1/2", "for fraction a, b: ((-1)^a)^b =? (-1)^(a b)");
        notShown("for whole a, b: ((-1)^a)^b =? (-1)^(a b)");
        says("no, as with a = 1, b = 1", "for any a, b: (a + b)^2 =? a^2 + b^2");
        says("no, as with x = 2", "for any x: x^2 =? x");
        says("no, as with x = (-1)^(1/2)", "for any x: x^2 >=? 0");
        says("yes", "for fraction x: x^2 >=? 0");
        says("no, as with x = 2^(1/2)", "for any x: x^2 !=? 2");
    }

    @Test
    void whatHasToBeSo() {
        says("yes, if x is not 0 and x is ordinary", "for any x: x/x =? 1");
        says("yes, if x is ordinary", "for any x with x != 0: x/x =? 1");
        says("no, as with n = -1", "for whole n: 2^n is? whole");
        says("yes", "for whole n with n >= 0: 2^n is? whole");
        says("no, as with p = 1, q = 0", "for fraction p, q: p/q is? fraction");
        says("yes", "for fraction p, q with q != 0: p/q is? fraction");
        says("nothing fits what comes before the :", "for whole n with 0 < n < 1: n =? 5");
        says("nothing fits what comes before the :", "for fraction x with x^2 = 2: x =? 1");
    }

    @Test
    void whatWasSaidOutsideCounts() {
        says("", "a = 2");
        says("no, as with a = 1", "for any a: a =? 2");
        says("yes, if x is ordinary", "for any x: a x =? 2x".replace("2x", "x + x"));
        says("2", "a");
        String forgotten = "\ny is not named before the :, so this is only about the y outside";
        says("yes, if x is ordinary" + forgotten, "for any x: x y =? y x");
        c.enter("$H()");
        says("yes", "for whole n: n i =? i n");
        says("", "F is made from i");
        says("yes", "for whole n: n + i in? F");
    }

    @Test
    void withoutLaws() {
        c.enter(":nolaws");
        says("yes", "for any x: x =? x");
        says("yes", "for any x with x = 3: x + 1 =? 4");
        says("not settled: it does not follow from the lines", "for any a, b: a b =? b a");
        // That these differ is only not known.
        says("not settled: it does not follow from the lines", "for fraction a, b: (-1)^a (-1)^b =? (-1)^(a + b)");
        says("no, as with n = 1", "for whole n: n + n =? n");
        assertTrue(c.enter("for any a: a <? 1").contains("needs the laws"));
    }

    @Test
    void examplesFitTheConditions() {
        says("no, as with n = 101", "for whole n with n > 100: n =? 5");
        says("no, as with n = 101", "for whole n with n > 100: n =? 200");
        says("no, as with n = 4", "for whole n: (n - 1)(n - 2) n (n + 1)(n - 3)(n + 2) =? 0");
        says("no, as with x = -3", "for any x with x^2 = 9: x =? 3");
        says("no, as with x = 1/20", "for fraction x with 0 < x < 1/10: x =? 1");
        says("no, as with a = 102, b = 101", "for whole a, b with a > 100, b > 100: a =? b");
    }

    /** Every yes has to hold, and every example has to fail, for polynomials worked out here. */
    @Test
    void againstWhatPolynomialsCome() {
        java.util.Random random = new java.util.Random(9);
        for (int n = 0; n < 25; n++) {
            int p = random.nextInt(5) - 2;
            int q = random.nextInt(5) - 2;
            int r = random.nextInt(5) - 2;
            boolean same = random.nextBoolean();
            int s = same ? p * q + r : p * q + r + 1 + random.nextInt(2);
            String line = "for whole n: (n + (" + p + ")) (n + (" + q + ")) + (" + r + ") =? n^2 + (" + (p + q) + ") n + (" + s + ")";
            assertEquals(same, c.enter(line).equals("yes"), line);
            assertEquals(!same, c.enter(line).equals("no, as with n = 1"), line);
        }
    }
}
