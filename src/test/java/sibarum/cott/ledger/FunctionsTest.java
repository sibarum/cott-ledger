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
        // Here it says that a has to be one.
        says("", "$K(a): a(2) = 1");
        cannotRead("5 is not a function", "$K(5)");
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
        c.enter("$Calculus()");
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

    @Test
    void givenToOthers() {
        says("", "s(t): t^2");
        says("", "g(x, y): x^2 + y");
        says("", "h(f): f(3)");
        says("9", "h(s)");
        says("", "twice(f, x): f(f(x))");
        says("81", "twice(s, 3)");
        says("", "f(g1, g2): g1(g2)");
        says("9", "f(h, s)");
        says("16", "f(s, 4)");
        // Its own name is not that of the function outside.
        says("", "k(g): h(g) + g(1)");
        says("10", "k(s)");
        says("", "g0(x): g(x, 1)");
        says("10", "h(g0)");
    }

    @Test
    void whatIsGivenHasToFit() {
        says("", "s(t): t^2");
        says("", "g(x, y): x^2 + y");
        says("", "h(f): f(3)");
        says("", "k(f): h(f) + 1");
        says("", "f(g1, g2): g1(g2)");
        cannotRead("h needs a function of 1 argument for f, and g takes 2", "h(g)");
        cannotRead("h needs a function of 1 argument for f, and 5 is not a function", "h(5)");
        cannotRead("h needs a function of 1 argument for f, and s(2) is not a function", "h(s(2))");
        cannotRead("k needs a function of 1 argument for f, and g takes 2", "k(g)");
        cannotRead("s needs a value for t, and h is a function", "s(h)");
        cannotRead("f needs a function of 1 argument for g2, and g takes 2", "f(h, g)");
        cannotRead("f needs a value for g2, and s is a function", "f(s, s)");
        says("", "p(f): f(h)");
        cannotRead("p needs a function(function(function(value))) for f, and s is a function(value)", "p(s)");
        says("", "first(x, y): x");
        says("1", "first(1, g)");
    }

    @Test
    void usedInOneWayOnly() {
        says("", "f(g1, g2): g1(g2)");
        says("", "s(t): t^2");
        cannotRead("b is called with 1 argument and with 2", "a(b): b(1) + b(1, 2)");
        cannotRead("b is used both as a function and as a value", "a(b): b(1) + b");
        cannotRead("b is used both as a function and as a value", "a(b): b + b(1)");
        cannotRead("b is called with a value and with a function", "a(b): b(1) + b(s)");
        cannotRead("k is not a parameter", "k(x): f(s, k)");
        // Either would go on for ever.
        cannotRead("g would have to take itself", "w(g): g(g)");
        cannotRead("g would have to take itself", "w(g): f(g, g)");
    }

    @Test
    void givenToMacros() {
        says("", "s(t): t^2");
        says("", "g(x, y): x^2 + y");
        says("", "$Q(f, x): f(x) = 7");
        cannotRead("$Q needs a function of 1 argument for f, and g takes 2", "$Q(g, m)");
        cannotRead("$Q needs a function of 1 argument for f, and 3 is not a function", "$Q(3, m)");
        says("", "$Q(s, m)");
        says("7", "m^2");
        says("s(t): t^2\ng(x, y): x^2 + y\n$Q(f, x): f(x) = 7\n$Q(s, m)\n  s(m) = 7", ":list");
        says("", "$W(f = s, x = f(2), y = y): y = x");
        says("", "$W()");
        says("4", "y");
    }

    /** The variable of the function has nothing to do with the one the area is under. */
    @Test
    void aLawAboutAnyFunction() {
        c.enter("$Calculus()");
        c.enter("r (1 + x^2) = 1, (1 + x^2) r = 1, r x = x r");
        c.enter("u x = u, u v = 1");
        c.enter("p = 4 u J r v");
        says("", "$K(f, u = u, J = J, x = x, v = v): 0 <= u J f(x)^2 v");
        says("", "a(t): t^3 / (1 + t^2)");
        says("", "$K(a)");
        says("yes", "p >? 3");
        cannotRead("$K needs a function of 1 argument for f, and D is not a function", "$K(D)");
    }
}
