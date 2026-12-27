package sibarum.cott.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;
import org.junit.jupiter.api.Test;

/** Names for all that can be made from a few things, in the calculator. */
class ScopesTest {

    private final Calculator c = new Calculator();

    private void says(String expected, String line) {
        assertEquals(expected, c.enter(line), line);
    }

    private void notFound(String line) {
        String answer = c.enter(line);
        assertTrue(answer.startsWith("not settled: nothing found so far puts "), line + ": " + answer);
    }

    private void cannotRead(String why, String line) {
        String answer = c.enter(line);
        assertTrue(answer.startsWith("cannot read that: ") && answer.contains(why), line + ": " + answer);
    }

    @Test
    void addingSubtractingAndMultiplying() {
        says("", "F is made from x, r");
        says("yes", "x^2 + 3r in F?");
        says("yes", "x r - r x^5 in F?");
        says("yes", "3/4 in F?");
        says("yes", "x/2 in F?");
        notFound("y in F?");
        notFound("1/x in F?");
        notFound("2^(1/2) in F?");
        notFound("1/0 in F?");
        says("yes, if x is not 0", "x/x in F?");
    }

    @Test
    void whatWasSaidCounts() {
        says("", "F is made from x");
        notFound("y in F?");
        says("", "y = x + 1");
        says("yes", "y^9 in F?");
        says("", "2z = x y");
        says("yes", "z in F?");
        says("took back 2z = x y", ":undo");
        notFound("z in F?");
    }

    @Test
    void madeFromMoreThanNames() {
        says("", "G is made from a^2, a + b");
        says("yes", "a^4 + 1 in G?");
        says("yes", "a^2 + 2a b + b^2 in G?");
        notFound("a in G?");
        notFound("b^2 in G?");
    }

    @Test
    void whereOrderMatters() {
        c.enter("$Calculus()");
        says("", "F is made from x");
        says("yes", "D x - x D in F?");
        says("yes", "J D x in F?");
        // Whatever is made from x goes past x, and these do not.
        says("no", "D x in F?");
        says("no", "J in F?");
        c.enter("$H()");
        says("", "Q is made from i, j");
        says("yes", "k in Q?");
    }

    @Test
    void complexesAndQuaternions() {
        says("", "Complexes is made from i");
        notFound("j in Complexes?");
        c.enter("$H()");
        says("", "Quaternions is made from i, j, k");
        says("yes", "i in Quaternions?");
        says("yes", "j^2 in Complexes?");
        says("no", "j in Complexes?");
        says("no", "1 + 2j in Complexes?");
        says("no", "j in Complexes?, 2 =? 2");
        // These could still be numbers, or 0.
        notFound("y in Complexes?");
        notFound("y j in Complexes?");
    }

    @Test
    void numbersAlone() {
        says("", "N is made from 1");
        says("yes", "4^(1/2) in N?");
        says("no", "2^(1/2) in N?");
        notFound("y in N?");
        c.enter("$C()");
        says("no", "i in N?");
        says("no", "1/i in N?");
    }

    /** Two that square to zero may be so many of each other. */
    @Test
    void notNoWhereItCouldBe() {
        c.enter("$Dual(e)");
        c.enter("$Dual(f)");
        says("", "E is made from e");
        notFound("f in E?");
        assertEquals("", c.enter("f = 2e").replaceAll("no ordinary.*", ""));
        says("yes", "f in E?");
    }

    @Test
    void yesAndNoForQuaternions() {
        c.enter("$H()");
        says("", "A is made from 1 + 2i");
        says("", "B is made from i + j");
        Random random = new Random(7);
        for (int n = 0; n < 40; n++) {
            int a = random.nextInt(5) - 2;
            int b = random.nextInt(3) - 1;
            int d = random.nextInt(3) - 1;
            int e = random.nextInt(3) - 1;
            String text = "(" + a + ") + (" + b + ") i + (" + d + ") j + (" + e + ") k in ";
            says(d == 0 && e == 0 ? "yes" : "no", text + "A?");
            says(b == d && e == 0 ? "yes" : "no", text + "B?");
        }
    }

    @Test
    void withoutLawsOnlyAsWritten() {
        says("", "F is made from x");
        c.enter(":nolaws");
        says("yes", "x^2 - 3/4 in F?");
        notFound("x/x in F?");
    }

    @Test
    void askedWithOthers() {
        says("", "F is made from x");
        says("yes", "x in F?, 2 =? 2");
        says("no", "D in F?, 2 =? 3");
        cannotRead("some of it asks", "x in F?, x = 2");
        cannotRead("only one thing", "x =? 2 in F?");
        cannotRead("a macro says things", "$M(a): a in F?");
    }

    @Test
    void namesAreKeptApart() {
        says("", "F is made from x");
        says("F is made from x", ":scopes");
        says("F is made from x", ":list");
        cannotRead("F is a scope and not a value", "F + 1");
        cannotRead("F is a scope and not a value", "x in F");
        cannotRead("G is not a scope", "x in G?");
        cannotRead("already defined", "F is made from y");
        cannotRead("already defined", "F(x): x");
        cannotRead("H is a scope", "H is made from H");
        says("", "y = 2");
        cannotRead("already a value", "y is made from x");
        says("", "f(x): x");
        cannotRead("already defined", "f is made from x");
        // Anywhere else these are names.
        says("", "in = 3, is = 4");
        says("yes", "in in F?");
        says("12", "in is");
    }

    /** Whatever is made from products of two has only terms of even degree. */
    @Test
    void nothingElseIsFoundToBeInIt() {
        says("", "F is made from x^2, x y, y^2");
        Random random = new Random(5);
        for (int n = 0; n < 60; n++) {
            StringBuilder text = new StringBuilder("1");
            boolean even = true;
            for (int k = 0; k < 3; k++) {
                int a = random.nextInt(4);
                int b = random.nextInt(4);
                // They are all added, so none cancels.
                even &= (a + b) % 2 == 0;
                text.append(" + ").append(1 + random.nextInt(5)).append(" x^").append(a).append(" y^").append(b);
            }
            String answer = c.enter(text + " in F?");
            assertEquals(even, answer.equals("yes"), text + ": " + answer);
        }
    }
}
