package sibarum.cott.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** Saying and asking of what type something is, and saying that something is in a scope, in the calculator. */
class MembersTest {

    private final Calculator c = new Calculator();

    private void says(String expected, String line) {
        assertEquals(expected, c.enter(line), line);
    }

    private void rejects(String why, String line) {
        assertEquals("Rejected! Reason: " + why, c.enter(line), line);
    }

    private void notSettled(String line) {
        String answer = c.enter(line);
        assertTrue(answer.startsWith("not settled: nothing found so far "), line + ": " + answer);
    }

    private void cannotRead(String why, String line) {
        String answer = c.enter(line);
        assertTrue(answer.startsWith("cannot read that: ") && answer.contains(why), line + ": " + answer);
    }

    @Test
    void eachTypeIsPartOfTheNext() {
        says("", "x = 3");
        for (String type : List.of("whole", "fraction", "ordinary", "any")) {
            says("yes", "x is? " + type);
            says("no", "x !is? " + type);
        }
        says("", "y = 1/2");
        says("no", "y is? whole");
        says("yes", "y is? fraction");
        says("yes", "6/3 is? whole");
        says("no", "2^(1/2) is? fraction");
        says("yes", "2^(1/2) is? ordinary");
    }

    @Test
    void whatIsNotKnownIsOnlyAssumed() {
        says("", "x = 2 - y");
        says("4", "(x + y)^2");
        says("not settled, but x is taken to be ordinary", "x is? ordinary");
        says("yes", "x is? any");
        notSettled("x is? whole");
        notSettled("x is? fraction");
        says("", "y is whole");
        says("yes", "x is? whole");
        says("yes", "x is? ordinary");
    }

    @Test
    void whatWasSaidIsKept() {
        says("", "n is whole");
        says("yes", "n^2 + 3n is? whole");
        notSettled("n/2 is? whole");
        says("yes", "n/2 is? fraction");
        says("0", "n % 1");
        rejects("n is not 1/2", "n = 1/2");
        rejects("n is whole", "n !is whole");
        says("", "q is fraction");
        rejects("then it would not be so that q is fraction", "q^2 = 2");
        says("", "m !is fraction");
        says("no", "m is? whole");
        rejects("then it would not be so that m !is fraction", "m = 3");
        rejects("1/2 is not whole", "1/2 is whole");
        rejects("x is any", "x !is any");
    }

    @Test
    void whatIsNotOrdinary() {
        says("no ordinary value fits w, so the laws are not used there", "w = 1/0");
        says("no", "w is? ordinary");
        says("no", "w is? whole");
        says("no", "1/0 is? ordinary");
        notSettled("0/0 is? whole");
        c.enter("$H()");
        says("no", "i is? ordinary");
        says("no", "j is? fraction");
        says("yes", "j^2 is? whole");
        rejects("j is not whole", "j is whole");
    }

    @Test
    void sayingThatSomethingIsInAScope() {
        says("", "F is made from x");
        says("", "y in F");
        says("yes", "y^2 + x in? F");
        rejects("y is in F", "y !in F");
        says("", "z !in F");
        says("no", "z in? F");
        says("yes", "z !in? F");
        rejects("then it would not be so that z !in F", "z = x + 1");
        c.enter("$Calculus()");
        rejects("D is not in F", "D in F");
    }

    @Test
    void inMacros() {
        says("", "$M(a): a is whole, a > 0");
        says("yes", "$M(3)?");
        says("no", "$M(1/2)?");
        says("", "$M(k)");
        says("yes", "k is? whole");
        says("$M(a): a is whole, a > 0\n$M(k)\n  k is whole\n  k > 0", ":list");
    }

    @Test
    void withoutLaws() {
        c.enter(":nolaws");
        says("", "x = 3");
        says("yes", "x + 1 is? whole");
        says("no", "1/2 is? whole");
        notSettled("n is? ordinary");
        says("", "n is whole");
        says("yes", "n^2 + n is? whole");
        rejects("then it would not be so that n is whole", "n = 1/2");
    }

    @Test
    void howItIsWritten() {
        says("", "F is made from x");
        cannotRead("right after in, as in x in? F", "x in F?");
        cannotRead("right after is, as in n is? whole", "n is whole?");
        cannotRead("F is a scope and not a type", "x is F");
        cannotRead("whole is a type and not a scope", "x in whole");
        cannotRead("whol is not a type", "n is whol");
        cannotRead("comes a type", "n is?");
        cannotRead("some of it asks", "x is? whole, x = 2");
        cannotRead("some of it has an =", "x, x is whole");
        cannotRead("only one thing", "x = 2 is whole");
        // Where nothing is said of a type these are names, once they were used as such.
        says("", "is = 4, whole = 2");
        says("20", "is + is is");
        says("yes", "is is? whole");
    }

    @Test
    void whatEveryNumberThatFitsIs() {
        says("", "x^2 = 9, y = x + 1/2");
        says("yes", "x is? whole");
        says("no", "y is? whole");
        says("yes", "y is? fraction");
        says("", "(z - 3) (2z - 1) = 0");
        notSettled("z is? whole");
        says("yes", "z is? fraction");
        says("", "z > 1");
        says("yes", "z is? whole");
        // Its decimal has nothing after the point as far as it is shown.
        says("", "r^2 = 10^25 + 1, r > 0");
        says("no", "r is? whole");
        says("no", "r is? fraction");
    }

    /** To ask what is left over takes something to be real, and that must not decide the answer. */
    @Test
    void numbersThatAreNotRealCount() {
        says("", "(x - 3) (x^2 + 1) = 0");
        notSettled("x is? whole");
        notSettled("x is? fraction");
        says("", "x <= x");
        says("yes", "x is? whole");
    }

    @Test
    void dividingFractions() {
        says("", "p is fraction, q is fraction, r = p/q");
        says("yes, if q is not 0", "p/q is? fraction");
        says("yes, if q is not 0", "r is? fraction");
        notSettled("q^(-2) is? fraction");
        says("", "q != 0");
        says("yes", "r is? fraction");
        says("yes", "q^(-2) is? fraction");
        says("no", "1/0 is? fraction");
    }

    @Test
    void powersWithAWholeExponent() {
        says("", "n is whole");
        says("yes", "(-1)^n is? whole");
        says("yes", "2^n is? fraction");
        notSettled("2^n is? whole");
        notSettled("0^n is? fraction");
        says("", "n >= 0");
        says("yes", "2^n is? whole");
        notSettled("(1/2)^n is? whole");
    }

    @Test
    void whatIsLeftOver() {
        says("", "n is whole, p is fraction");
        says("yes", "n % 5 is? whole");
        says("yes", "p % 1 is? fraction");
        notSettled("p % 1 is? whole");
        says("", "x % 2 = 0, y % 1 = 1/2");
        says("yes", "x is? whole");
        says("yes", "x is? fraction");
        says("no", "y is? whole");
        says("yes", "y is? fraction");
        says("", "z % 3 = 2^(1/2)");
        notSettled("z is? fraction");
        c.enter(":nolaws");
        notSettled("k % 1 is? whole");
    }

    /** An unknown with a few zeros that are known, by what they are. */
    @Test
    void typesOfZeros() {
        Random random = new Random(3);
        for (int n = 0; n < 25; n++) {
            Calculator one = new Calculator();
            int a = random.nextInt(9) - 4;
            int b = random.nextInt(9) - 4;
            int d = 1 + random.nextInt(3);
            one.enter("(x - (" + a + ")) (" + d + " x - (" + b + ")) = 0");
            assertEquals("yes", one.enter("x is? fraction"), a + ", " + b + "/" + d);
            assertEquals(b % d == 0, one.enter("x is? whole").equals("yes"), a + ", " + b + "/" + d);
        }
    }

    /** Sums of whole numbers over a number, against what they are for a few values. */
    @Test
    void yesOnlyWhereItIsSoForEveryValue() {
        says("", "a is whole, b is whole");
        Random random = new Random(11);
        for (int n = 0; n < 40; n++) {
            int p = random.nextInt(7) - 3;
            int q = random.nextInt(7) - 3;
            int r = random.nextInt(7) - 3;
            int d = 1 + random.nextInt(3);
            String text = "((" + p + ") a^2 + (" + q + ") a b + (" + r + "))/" + d;
            boolean always = true;
            boolean ever = false;
            for (int a = 0; a < 6; a++) {
                for (int b = 0; b < 6; b++) {
                    boolean is = (p * a * a + q * a * b + r) % d == 0;
                    always &= is;
                    ever |= is;
                }
            }
            String answer = c.enter(text + " is? whole");
            assertTrue(!answer.equals("yes") || always, text + ": " + answer);
            assertTrue(!answer.equals("no") || !ever, text + ": " + answer);
            says("yes", text + " is? fraction");
        }
    }
}
