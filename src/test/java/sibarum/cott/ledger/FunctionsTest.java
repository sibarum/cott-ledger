package sibarum.cott.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Names for values that depend on others, in the calculator. */
class FunctionsTest {

    private final Calculator c = new Calculator();

    private void says(String expected, String line) {
        assertEquals(expected, c.enter(line), line);
    }

    private void cannotRead(String why, String line) {
        String answer = c.enter(line);
        assertTrue(answer.startsWith("cannot read that: ") && answer.contains(why), line + ": " + answer);
    }

    @Test
    void filledInByPlace() {
        says("", "f(x, y): x^2 + y");
        says("13", "f(3, 4)");
        says("19", "f(4, 3)");
        says("8", "2f(1, 1)^2");
        says("same", "f(a + 1, 2) =? a^2 + 2 a + 3");
        says("f(x, y): x^2 + y", ":functions");
        says("f(x, y): x^2 + y", ":list");
    }

    /** What is outside has nothing to do with the parameters, whatever it is called. */
    @Test
    void allAtOnceAndApartFromOutside() {
        says("", "f(x, y): x^2 + y");
        says("same", "f(y, x) =? y^2 + x");
        says("", "x = 7");
        says("13", "f(3, 4)");
        cannotRead("a is not a parameter", "g(x): a x");
        says("", "g(x, a): a x");
        says("14", "g(x, 2)");
    }

    @Test
    void functionsOfFunctions() {
        says("", "f(x, y): x^2 + y");
        says("", "g(x): f(x, 1)");
        says("", "h(x): g(g(x))");
        says("26", "h(2)");
        cannotRead("k is not a function yet", "k(x): k(x - 1)");
    }

    @Test
    void aBracketRightAfterANameCallsAndASpaceMultiplies() {
        says("same", "a (b + 1) =? a b + a");
        says("same", "a*(b + 1) =? a b + a");
        says("same", "2(b + 1) =? 2 b + 2");
        says("same", "(b + 1)(b - 1) =? b^2 - 1");
        // How it is written says which, and not what was defined.
        cannotRead("a is not a function; to multiply, put a space", "a(b + 1)");
        cannotRead("f is not a function", "f(x) = x^2");
        cannotRead("a is not a function", "$P(a): a(2) = 1");
        says("", "f(x): x + 1");
        says("4", "f(3)");
        cannotRead("f is a function and means nothing by itself yet", "f (3)");
        cannotRead("f is a function and means nothing by itself yet", "f*(3)");
        cannotRead("not expected", "g (x): x");
        says("", "a = 2");
        cannotRead("a is already a value", "a(x): x");
    }

    @Test
    void whatCannotBeRead() {
        says("", "f(x): x^2");
        cannotRead("f takes 1 and was given 2", "f(1, 2)");
        cannotRead("f takes 1 and was given 0", "f()");
        cannotRead("means nothing by itself yet", "f + 5");
        cannotRead("means nothing by itself yet", "f = 3");
        cannotRead("f is already defined", "f(x): x");
        cannotRead("a function needs a parameter", "g(): 5");
        cannotRead("a function is a value and says nothing", "g(x): x = 2");
        cannotRead("two parameters called x", "g(x, x): x");
    }

    @Test
    void inMacrosAndWithSlopes() {
        c.enter("f(x): x^2 + 1");
        c.enter("$I()");
        says("2 x v", "D f(x) v");
        says("x v + 1/3 x^3 v", "J f(x) v");
        says("", "$Z(a): f(a) = 5");
        says("", "$Z(q), q > 0");
        says("2", "q");
    }

    /** How much the order of two things matters. */
    @Test
    void whereOrderMatters() {
        c.enter("h(x, y): x y - y x");
        c.enter("$H()");
        says("2 k", "h(i, j)");
        says("-2 k", "h(j, i)");
        says("same", "h(2, 3) =? 0");
    }
}
