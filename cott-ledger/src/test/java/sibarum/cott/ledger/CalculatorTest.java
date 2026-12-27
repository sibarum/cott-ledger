package sibarum.cott.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class CalculatorTest {

    private final Calculator c = new Calculator();

    private void says(String expected, String line) {
        assertEquals(expected, c.enter(line), line);
    }

    @Test
    void asTypedUntilSomethingIsSaid() {
        says("(x + y)^2", "(x+y)^2");
        says("", "x = 2 - y");
        says("4", "(x+y)^2");
        says("4", "x^2 + 2 x y + y^2");
        says("same", "x + y =? 2");
        says("", "y = 5");
        says("-3", "x");
    }

    @Test
    void aSpaceMultipliesAndAnUnbrokenNameDoesNot() {
        says("same", "2 x y =? 2*x*y");
        says("same", "2x (y + 1) =? 2*x*(y + 1)");
        says("not settled: they can be the same or different", "2 xy =? 2 x y");
        says("same", "x2 =? x2");
        says("same", "1/2 x =? x/2");
        says("same", "a/b c =? (a/b)*c");
    }

    @Test
    void theOrderOfOperations() {
        says("-9", "-3^2");
        says("9", "(-3)^2");
        says("512", "2^3^2");
        says("7", "1 + 2 * 3");
        says("1/2  ~  0.5", "2^-1");
        says("-6", "2 * -3");
        says("-1", "2 -3");
        says("1", "8/4/2");
        says("3/10  ~  0.3", "0.1 + 0.2");
        says("same", "x -y =? x - y");
    }

    @Test
    void anythingInTermsOfTheRest() {
        says("", "x + y = z");
        says("z - y", "x");
        says("", "a b = z");
        says("z/b", "a");
        says("", "p^2 = q");
        says("p, where p^2 = q", "p");
    }

    @Test
    void conditionsAreInTheNamesTyped() {
        says("", "x + y = z");
        says("1, if x is not 0", "x/x");
        // What the answer still divides by can be seen.
        says("p/q", "2 p/(2 q)");
        says("p/q, if r is not 0", "(p r)/(q r)");
        says("p/(p + 1), if p is not 0", "p^2/(p^2 + p)");
        says("same, if p is not 0", "(p + 1)/p =? 1 + 1/p");
        says("different, if p is not 0", "1/p =? 1/p + 1");
        says("different, if p is not 0", "1/p =? 0");
        says("not settled: they can be the same or different", "1/p =? 1");
        says("1", "(1/x) x");
        says("same, if x is not 0", "x (1/x) =? 1");
    }

    @Test
    void whatIsNotOrdinary() {
        says("no ordinary value fits w, so the laws are not used there", "w = 1/0");
        says("1/0", "w");
        says("1", "w*0");
        says("Rejected! Reason: 1 and 0 would have to be the same", "w = 5");
        says("w = 1/0", ":list");
        says("no ordinary value fits q, so the laws are not used there", "q = q + 1");
        // 0 is one zero, so that many of it go into itself once.
        says("1", "0/0");
        says("25", "(2 + 3)^2");
    }

    @Test
    void whatIsOverAZeroSaidByNames() {
        says("", "x = 1");
        says("1/0 (not an ordinary value)", "1/(x-1)");
        says("5/0 (not an ordinary value)", "5/(x - 1)");
        says("same", "1/(x - 1) =? 1/0");
        says("1", "1/(x - 1) * 0");
        says("no ordinary value fits y, so the laws are not used there", "y = 1/(x - 1)");
        says("1/0 (not an ordinary value)", "y");
        says("1/2  ~  0.5", "1/(x + 1)");
        says("", "a = b");
        says("1/0 (not an ordinary value)", "1/(a - b)");
    }

    @Test
    void linesThatDisagree() {
        says("", "x = 5");
        assertTrue(c.enter("x = 6").startsWith(Calculator.REJECTED));
        says("5", "x");
        says("took back x = 5", ":undo");
        says("", "x = 6");
        says("6", "x");
    }

    @Test
    void moreThanOneNumber() {
        says("", "x^2 = 2");
        says("2^(1/2)  ~  1.41421356237... or -2^(1/2)  ~  -1.41421356237...", "x");
        says("2^(1/2)  ~  1.41421356237...", "2^(1/2)");
        says("", "n^3 = 1");
        says("1 or (-1 + (-3)^(1/2))/2 or (-1 - (-3)^(1/2))/2", "n");
        says("", "i^2 = -1");
        says("i, where i^2 = -1 (no real number)", "i");
        says("", "k (k - 1)(k^2 - 2) = 0");
        says("2^(1/2)  ~  1.41421356237... or 1 or 0 or -2^(1/2)  ~  -1.41421356237...", "k");
    }

    @Test
    void withoutLaws() {
        says("", "x = 2 - y");
        says("no laws: only the lines as written", ":nolaws");
        says("4", "(x+y)^2");
        says("(y+x)^2", "(y+x)^2");
        says("laws hold for ordinary values", ":nolaws");
        says("4", "(y+x)^2");
    }

    @Test
    void whatCannotBeRead() {
        for (String line : new String[] {"5 +", "(2", "2)", "3 $ 4", "3 # 4", "x,", ", x", "x, y = 2", "x: 2", "1.2.3", "= 3", "x = ", "x ? y", "?", "* 2", "()",
            "(".repeat(5000), "-".repeat(5000) + "1"}) {
            assertTrue(c.enter(line).startsWith("cannot read that"), line);
        }
        says("nothing yet", ":list");
    }

    @Test
    void severalThingsOnALine() {
        says("", "x = 1, y = 2");
        says("1\n2\n3", "x, y, x + y");
        says("same", "x =? 1, y =? 2");
        says("different", "x =? 1, y =? 3");
        // Both or neither.
        assertTrue(c.enter("z = 4, x = 2").startsWith(Calculator.REJECTED));
        says("z", "z");
        says("took back x = 1, y = 2", ":undo");
        says("x", "x");
    }

    @Test
    void complexNumbers() {
        says("", "$C()");
        says("i, where i^2 = -1 (no real number)", "i");
        says("-1", "i^2");
        says("5 + i", "(2 + 3i)(1 - i)");
        says("-i", "1/i");
        says("1/2 - 1/2 i", "1/(1 + i)");
        says("x^2 + y^2", "(x + i y)(x - i y)");
        says("", "z = 1 + i");
        says("1 + i", "z");
        says("2 i", "z^2");
        says("-1 + i", "i z");
        says("i x - x", "i z x");
        says("$C()\n  i + (-i) = 0\n  i (-i) = 1\nz = 1 + i", ":list");
    }

    private static final String ORDER = ", so the order of * may matter there";

    @Test
    void quaternions() {
        says("no ordinary value fits i, j, k" + ORDER, "$H()");
        says("k\n-k\ni\n-i\nj\n-j", "i j, j i, j k, k j, k i, i k");
        says("-1\n-1\n-1", "k^2, i j k, (i j)^2");
        says("different", "i j =? j i");
        says("same", "2 i =? i 2, x i =? i x");
        says("1 + i + j + k\n1 + i + j - k", "(1 + i)(1 + j), (1 + j)(1 + i)");
        says("a^2 + b^2 + c^2 + d^2", "(a + b i + c j + d k)(a - b i - c j - d k)");
        says("-i", "1/i");
        says("same", "1/(1 + i + j) =? (1 - i - j)/3");
        says("1\n1", "(1 + i + j)(1/(1 + i + j)), (1/(1 + i + j))(1 + i + j)");
        says("-1", "i^-2");
        says("1/2 - 1/2 i", "1/(1 + i)");
        says("4096", "(1 + i + j + k)^12");
        says("no ordinary value fits z" + ORDER, "z = 1 + i + 2k");
        says("-4 + 2 i + 4 k", "z^2");
        says("", "n = z (1 - i - 2k)");
        says("6", "n");
        says("1 + i, if x is not 0", "x/x + i");
        // Others keep every law, and what divides by zero keeps none.
        says("4", "(2 + 2)^2/4");
        says("no ordinary value fits w, so the laws are not used there", "w = 1/0");
        says("k", "i j");
    }

    @Test
    void quaternionsByTheirLinesOnly() {
        says("no ordinary value fits i, j, k" + ORDER, "i^2 = -1, j^2 = -1, i j = k, j i = -k");
        says("i", "j k");
        says("", ":clear");
        // Said one at a time, the last one shows it.
        says("", "p^2 = -1");
        says("", "q^2 = -1");
        says("", "p q = r");
        says("no ordinary value fits p, q, r" + ORDER, "q p = -r");
        says("-1", "r^2");
    }

    @Test
    void orderThatNumbersFitStaysOrdinary() {
        says("", "x y = 6");
        says("", "y x = z");
        says("6", "z");
        says("no ordinary value but 0 fits k, so it is 0; if not meant, try k != 0", "i j = k, j i = -k");
        says("0", "k");
    }

    @Test
    void whatNeverComesBack() {
        says("no ordinary value fits p, q" + ORDER, "p q - q p = 1");
        says("different", "p q =? q p");
        says("same", "p^2 q =? q p^2 + 2 p");
        says("same", "p q^3 =? q^3 p + 3 q^2");
    }

    @Test
    void someThingsCannotBeUndone() {
        says("no ordinary value fits a, b" + ORDER, "a^2 = 1, b^2 = 1, a b = -b a");
        says("0", "(1 + a)(1 - a)");
        says("1/(1 + a) (not an ordinary value)", "1/(1 + a)");
        says("same", "1/(1 + 2a) =? (2a - 1)/3");
        // Asking has not changed anything.
        says("different", "a =? 1");
        says("-1", "(a b)^2");
    }

    @Test
    void ifThatDoesNotFitEitherNoLawIsLeft() {
        says("no ordinary value fits x, so the laws are not used there", "x = x + 1");
        says("no ordinary value fits y, so the laws are not used there", "2y = 4, 3y = 9");
        assertTrue(c.enter("i + j = 2, j + i = 3").endsWith("so the laws are not used there"));
    }

    @Test
    void asking() {
        says("", "x = 2");
        says("same", "x =? 2");
        says("same", "x=?2=?1+1");
        says("different", "x =? 2 =? 3");
        says("different", "x =? 2, x =? 3");
        says("yes", "x !=? 3");
        says("no", "x !=? 2");
        says("", "$K(a, b): a = b");
        says("same", "$K(x, 2)?");
        says("different", "$K(x, 2)?, $K(x, 3)?");
        says("same", "$K(x, 2)?, x =? 2");
        assertTrue(c.enter("x = 2?").endsWith("to ask, write =?, !=? or <? between two things, is? or in? before a type or a scope, or ? right after a macro"));
        for (String line : new String[] {"x =? 2, y = 3", "$K(y, 2), x =? 2", "x = 2 =? 2", "x =? 2 = 2", "x =? 2 != 3", "x !=? 2 !=? 3", "x =?",
            "=? 2", "x ?= 2", "x = ? 2", "$R(a): a =? 1", "$R(a): $K(a, 1)?", "$R(a): a !=? 1"}) {
            assertTrue(c.enter(line).startsWith("cannot read that"), line);
        }
        // Asking says nothing, and a line that cannot be read does not either.
        says("x = 2\n$K(a, b): a = b", ":list");
    }

    @Test
    void whatDiffers() {
        says("", "x != 0");
        says("1", "x/x");
        says("different", "x =? 0");
        says("yes", "x !=? 0");
        says("not settled: they can be the same or different", "x !=? 2");
        assertTrue(c.enter("x = 0").startsWith(Calculator.REJECTED));
        says("", "x^2 = 3x");
        says("3", "x");
        says("no", "x !=? 3");
        says("yes", "x =? 3, x !=? 4");
        says("x != 0\nx^2 = 3x", ":list");
        assertTrue(c.enter("1 != 1").startsWith(Calculator.REJECTED));
        for (String line : new String[] {"x != ", "!= 2", "x ! 2", "a != b != c", "a = b != c", "a != b = c", "x != 1, 2"}) {
            assertTrue(c.enter(line).startsWith("cannot read that"), line);
        }
        says("", ":clear");
        says("no laws: only the lines as written", ":nolaws");
        says("", "x != 1");
        says("different", "x =? 1");
        assertTrue(c.enter("x = 1").startsWith(Calculator.REJECTED));
    }

    @Test
    void dualNumbers() {
        says("no ordinary value fits e" + ORDER, "$Dual(e)");
        says("0\ne", "e^2, e");
        says("x^3 + 3 x^2 e", "(x + e)^3");
        says("1 - e", "1/(1 + e)");
        says("1/e (not an ordinary value)", "1/e");
        says("different", "e =? 0");
        says("different", "2 e =? 0");
        says("not settled: they can be the same or different", "x e =? 0");
        says("", "x != 0");
        says("different", "x e =? 0");
        says("(x - e)/x^2", "1/(x + e)");
    }

    @Test
    void goldenRatio() {
        says("phi\npsi", "phi, psi");
        says("", "$Phi()");
        says("(1 + 5^(1/2))/2  ~  1.61803398874...", "phi");
        says("same", "1/phi =? phi - 1");
        says("", "$Psi()");
        says("(1 - 5^(1/2))/2  ~  -0.618033988749...", "psi");
        says("1\n-1\n123", "phi + psi, phi psi, phi^10 + psi^10");
        says("different", "phi =? psi");
        says("yes", "$Phi()?, $Psi()?");
        says("", "$Phi(g)");
        says("same", "g =? phi");
        assertTrue(c.enter("phi = 2").startsWith(Calculator.REJECTED));
    }

    @Test
    void splitComplexNumbers() {
        says("no ordinary value fits h" + ORDER, "$Split()");
        says("1\n0", "h^2, (1 + h)(1 - h)");
        says("a^2 - b^2", "(a + b h)(a - b h)");
        says("2/3 - 1/3 h", "1/(2 + h)");
        says("1/(1 + h) (not an ordinary value)", "1/(1 + h)");
        says("different", "h =? 1");
        says("yes", "$Split()?");
        says("", ":clear");
        says("", "h^2 = 1");
        says("1 or -1", "h");
    }

    /** {@code D} finds slopes, {@code J} undoes it from one side, and {@code v} is what does not move. */
    @Test
    void integrals() {
        says("no ordinary value fits x, D, J, v" + ORDER, "$Calculus()");
        says("x v", "J v");
        says("1/3 x^3 v", "J x^2 v");
        says("x v + 3 x^2 v + 3 x^3 v", "J (1 + 3 x)^2 v");
        says("x^3 v", "D J x^3 v");
        // What stood still is lost, so the other side is not undone.
        says("x^2 v", "J D (x^2 + 7) v");
        says("different", "J D =? 1");
        // Integration by parts, which was not said.
        says("same", "x J - J x =? J^2");
        // Read off at a, an integral is a number.
        c.enter("u x = a u, u v = 1");
        says("1/3 a^3", "u J x^2 v");
        says("same", "u J (x^3 + x) v =? a^4/4 + a^2/2");
    }

    /** The rules stop before they get this far by themselves, but not before what was said. */
    @Test
    void whatWasSaidIsUsedHoweverLong() {
        c.enter("$Calculus()");
        c.enter("r (1 + x^2) = 1, (1 + x^2) r = 1, r x = x r");
        c.enter("u x = u, u v = 1");
        c.enter("J x^5 v = 1/6 x^6 v");
        says("1/6  ~  0.166666666666...", "u J x^5 v");
    }

    @Test
    void integralsOfWhatIsItsOwnSlope() {
        c.enter("$Calculus()");
        c.enter("D y - y D = y, x y = y x, J D y = y - 1 + J D");
        says("-v + y v", "J y v");
        says("v - y v + x y v", "J x y v");
    }

    @Test
    void integralsOfSineAndCosine() {
        c.enter("$Calculus()");
        c.enter("D s - s D = c, D c - c D = -s, s c = c s, x s = s x, x c = c x");
        c.enter("J D s = s, J D c = c - 1 + J D");
        says("s v", "J c v");
        says("-v + c v + x s v", "J x c v");
        says("v", "(s^2 + c^2) v");
    }

    /** From 0 there is no integral of one over x: J would undo D from both sides, and v would be 0. */
    @Test
    void noIntegralOfOneOverXFromZero() {
        c.enter("$Calculus()");
        says("no ordinary value fits x, D, J, v, r, so the laws are not used there", "x r = 1, r x = 1");
    }

    @Test
    void theLogarithmStartsAtOne() {
        c.enter("D x - x D = 1");
        c.enter("D J = 1");
        c.enter("J D (x - 1) = x - 1");
        c.enter("D v = 0, v != 0");
        c.enter("x r = 1, r x = 1, D l - l D = r, x l = l x, J D l = l");
        says("l v", "J r v");
        says("v - x v + x l v", "J l v");
    }

    /** Two directions that go past each other: {@code D} and {@code J} for x, {@code E} and {@code K} for the other. */
    private void twoDirections(String y) {
        c.enter("$Calculus()");
        c.enter("$Calculus(" + y + ", E, K, v)");
        c.enter("D " + y + " = " + y + " D, E x = x E, x " + y + " = " + y + " x");
    }

    @Test
    void partialSlopes() {
        twoDirections("y");
        says("2 x y^3 v", "D x^2 y^3 v");
        says("3 x^2 y^2 v", "E x^2 y^3 v");
        says("6 x y^2 v", "D E x^2 y^3 v");
        says("6 x y^2 v", "E D x^2 y^3 v");
        // Laplace's equation.
        says("0", "(D^2 + E^2) (x^3 - 3 x y^2) v");
        says("4 v", "(D^2 + E^2) (x^2 + y^2) v");
    }

    @Test
    void integralsInTwoDirections() {
        twoDirections("y");
        c.enter("J y = y J, K x = x K");
        says("1/6 x^3 y^2 v", "J K x^2 y v");
        says("1/6 x^3 y^2 v", "K J x^2 y v");
        // Of functions that nothing is said of, this is not known.
        says("not settled: they can be the same or different", "J K =? K J");
    }

    @Test
    void slopesOfComplexFunctions() {
        twoDirections("y");
        c.enter("i^2 = -1, i x = x i, i y = y i, i D = D i, i E = E i");
        says("0", "(D + i E) (x + i y)^3 v");
        says("2 v", "(D + i E) (x - i y) v");
    }

    @Test
    void definedByItsOwnIntegral() {
        c.enter("$Calculus()");
        c.enter("f = v + J f");
        says("f", "D f");
        says("-f + v + x f", "J x f");
        c.enter("g = v - J J g");
        says("-g", "D^2 g");
    }

    /** What starts as x^2 and spreads as heat does. That it is a polynomial has to be said, or more than one would fit. */
    @Test
    void heat() {
        twoDirections("t");
        c.enter("K x = x K, K D = D K");
        c.enter("h = x^2 v + K D^2 h");
        says("same", "E h =? D^2 h");
        says("not settled: they can be the same or different", "h =? (x^2 + 2 t) v");
        c.enter("D^4 h = 0");
        says("same", "h =? (x^2 + 2 t) v");
    }

    /** What the lines settle of an unknown is shown, and holds in a book that never heard of it. */
    @Test
    void anUnknownIsSolvedFor() {
        solves("h = x^2 v + K D^2 h, D^4 h = 0", "2 t v + x^2 v", "E (%s) =? D^2 (%s)");
        solves("h = x^4 v + K D^2 h, D^6 h = 0", "12 t^2 v + 12 x^2 t v + x^4 v", "E (%s) =? D^2 (%s)");
        // A wave, at rest at first.
        solves("h = x^3 v + K K D^2 h, D^5 h = 0", "3 x t^2 v + x^3 v", "E^2 (%s) =? D^2 (%s)");
    }

    private void solves(String lines, String solution, String equation) {
        c.enter(":clear");
        twoDirections("t");
        c.enter("K x = x K, K D = D K");
        c.enter(lines);
        says(solution, "h");
        says("same", "h =? " + solution);
        c.enter(":clear");
        twoDirections("t");
        says("same", equation.replace("%s", solution));
    }

    @Test
    void anUnknownIsGivenByOlderOnesOnly() {
        c.enter("$H()");
        says("i", "i");
        says("j", "j");
        says("i j", "k");
        says("k", "i j");
        c.enter(":clear");
        c.enter("$Calculus()");
        c.enter("f = v + J f");
        // Only f itself says what f is.
        says("f", "f");
        says("v", "v");
        c.enter("g = x^2 v");
        says("x^2 v", "g");
    }

    @Test
    void dividingByAMixture() {
        says("no ordinary value fits e" + ORDER, "$Dual(e)");
        says("(x - e)/x^2", "1/(x + e)");
        says("1", "(x + e)/(x + e)");
        // What stands before e is the slope.
        says("same, if x^2 + 1 is not 0", "(x + e)^3/(1 + (x + e)^2) =? x^3/(1 + x^2) + e (3x^2 + x^4)/(1 + x^2)^2");
        says("no ordinary value fits f" + ORDER, "f = 1/(x + e)");
        says("(x - e)/x^2", "f");
        says("1 + e", "1 + e");
        // Only what divides is new, and not what it divides by.
        says("no ordinary value fits g, so the laws are not used there", "g = 1/e");
        says("", "n = (x e + x)/(1 + e)");
        says("x", "n");
        says("0", "e^2");
        says("no ordinary value fits f, so the laws are not used there\nno ordinary value but 0 fits n, so it is 0; if not meant, try n != 0", "x = 0");
        says("1/(0 + e) (not an ordinary value)", "1/(x + e)");
        says("", ":clear");
        says("no ordinary value fits i, j, k" + ORDER, "$H()");
        says("(x - i)/(x^2 + 1)", "1/(x + i)");
        says("(a - b i - c j - d k)/(a^2 + b^2 + c^2 + d^2)", "1/(a + b i + c j + d k)");
        says("", "x = 2");
        says("2/5 - 1/5 i", "1/(x + i)");
        says("no ordinary value fits e" + ORDER, "$Dual(e), e i = i e, e j = j e");
        says("-i - j e", "1/(i + e j)");
        says("", ":clear");
        says("no ordinary value fits h" + ORDER, "$Split()");
        says("(x - h)/(x^2 - 1)", "1/(x + h)");
        says("", "x = 1");
        says("1/(1 + h) (not an ordinary value)", "1/(x + h)");
    }

    /** Multiplying out is worth it only where something that was said makes use of it. */
    @Test
    void whatDoesNotSimplifyStaysAsTyped() {
        c.enter("$H()");
        c.enter("i + j + k = x");
        c.enter("$Split()");
        says("x h\n(x h)^2\nh x h - x", "x h, (x h)^2, h x h - x");
        // What it stands for is still said, and so is all that does simplify.
        says("i + j + k\n-3\n1 + i + j + k", "x, x^2, 1 + x");
        says(c.enter("i j + i k - 1"), "i x");
        says("not settled: they can be the same or different", "(x h)^2 =? -3");
        c.enter("i h = h i, j h = h j");
        says("-3", "(x h)^2");
    }

    @Test
    void sayingThatOrderMatters() {
        says("no ordinary value fits x, y" + ORDER, "x y != y x");
        says("x y - y x", "x y - y x");
        says("same", "(x + y)^2 =? x^2 + x y + y x + y^2");
        says("same", "a x =? x a");
    }

    @Test
    void aMacroTakesNamesAndExpressions() {
        says("", "$C(j)");
        says("-1", "j^2");
        says("i^2", "i^2");
        says("", ":clear");
        says("", "$C(p, q)");
        says("-p", "q");
        says("p, where p^2 = -1 (no real number)", "p");
        says("same", "$C(p)?");
        says("", ":clear");
        says("", "$C(2 u)");
        says("-1/4  ~  -0.25", "u^2");
    }

    @Test
    void aMacroIsSaidWholeOrNotAtAll() {
        says("", "i = 5");
        assertTrue(c.enter("$C()").startsWith(Calculator.REJECTED));
        says("i = 5", ":list");
        says("5", "i");
        says("", "$C(j), k = 2");
        says("took back $C(j), k = 2", ":undo");
        says("k", "k");
    }

    @Test
    void theListShowsWhatMacrosSay() {
        says("", "$C(p, q)");
        says("", "$C(2 u), k = 2");
        says("", "$T(a, b, c = c): 2a + b = 7, a != b, $C(a - 5 + c)");
        String made = "p + q = 0\n  p q = 1";
        String list = "$C(p, q)\n  " + made + "\n$C(2 u), k = 2\n  (2 u) + (-(2 u)) = 0\n  (2 u) (-(2 u)) = 1\n"
                + "$T(a, b, c = c): 2a + b = 7, a != b, $C(a - 5 + c)";
        says(list, ":list");
        // What is given goes in as a whole, and a number does not run into the one before it.
        says("", "$T(5, 1 - y)");
        String third = "2(5) + (1 - y) = 7\n  5 != (1 - y)\n  (5 - 5 + c) + (-(5 - 5 + c)) = 0\n  (5 - 5 + c) (-(5 - 5 + c)) = 1";
        says(list + "\n$T(5, 1 - y)\n  " + third, ":list");
        // Typed by hand, they say the same.
        says("", ":clear");
        for (String line : (made + "\n" + third).split("\n")) {
            says("", line);
        }
        says("", "$T(a, b, c = c): 2a + b = 7, a != b, $C(a - 5 + c)");
        says("yes", "$C(p, q)?, $T(5, 1 - y)?");
        says("4", "y");
    }

    /** Exactly, keeping zeros and ones, and as a decimal unless that is a plain whole number. */
    @Test
    void numbersAreReadBothWays() {
        says("1/2  ~  0.5\n5", "3/6, 2 + 3");
        says("5 - 5  ~  0", "5 - 5");
        says("1/(1 + 0)  ~  1\n1", "1/(1 + 0), (1/(1 + 0))(1 + 0)");
        // A sign is not a zero, and a zero beside a name is kept.
        says("-5\n-x\nx + 0", "-5, -x, x + 0");
        says("1, if x is not 0", "x/x");
        says("", "x = 5 - 5");
        says("5 - 5  ~  0\n2 + (5 - 5)  ~  2", "x, x + 2");
        says("", ":clear");
        says("", "x^2 = 2, x != 2^(1/2)");
        // No polynomial says that, but the root itself is left out.
        says("-2^(1/2)  ~  -1.41421356237...", "x");
        says("", ":clear");
        says("", "x^2 = 3x, x != 0");
        says("3", "x");
    }

    @Test
    void makingAMacro() {
        says("", "$Sum(s, a, b = a): a + b = s");
        says("", "$Sum(10, x)");
        says("5", "x");
        says("", "$Two(a, b, c = c): $Sum(a, b), $Sum(c, b, 1)");
        says("", "$Two(6, y)");
        says("3\n4", "y, c");
        says("$C(a = i, b = -a): a + b = 0, a b = 1\n$H(a = i, b = j, c = k): a^2 = -1, b^2 = -1, a b = c, b a = -c\n$Dual(a = eps): a^2 = 0, a != 0\n$Split(a = h): a^2 = 1, a != 1, a != -1\n$Phi(p = phi): p^2 = p + 1, p > 0\n$Psi(p = psi): p^2 = p + 1, p < 0\n$Slope(m = m, h = h): m (-1)^(1/2) ((-1)^(2h) + 1) = (-1)^(2h) - 1, 0 <= h < 1\n$Polar(x = x, y = y, r = r, h = h): r = (x^2 + y^2)^(1/2), x + y (-1)^(1/2) = r (-1)^h, 0 <= h < 2\n$Calculus(x = x, D = D, J = J, v = v): D x - x D = 1, D J = 1, J D x = x, D v = 0, v != 0\n$Pi(p = pi): $Calculus(), r (1 + x^2) = 1, (1 + x^2) r = 1, r x = x r, u x = u, u v = 1, p = 4 u J r v\n$Sum(s, a, b = a): a + b = s\n$Two(a, b, c = c): $Sum(a, b), $Sum(c, b, 1)", ":macros");
        says("", ":clear");
        assertTrue(c.enter("$Sum(1, 2)").startsWith("cannot read that: there is no $Sum"));
    }

    @Test
    void macrosThatCannotBeRead() {
        for (String line : new String[] {"$", "$None()", "$C(1, 2, 3)", "$C(", "$C(1", "2 $C()", "$C() + 1", "$C(): a = 1", "$K(a): a",
            "$K(a): $K(a)", "$K(a, a): a = 1", "$K(2): x = 1", "$K(a):", "$K(a): a =? 1", "$K(a = ): a = 1", "$K(a = b c d +): a = 1",
            "$K(a: a = 1"}) {
            assertTrue(c.enter(line).startsWith("cannot read that"), line);
        }
        says("nothing yet", ":list");
        says("", "$K(a): a = 1");
        assertTrue(c.enter("$K()").endsWith("$K needs something for a"));
        // Each says the one before twice.
        String before = "$K(a)";
        for (int k = 0; k < 9; k++) {
            c.enter("$T" + k + "(a): " + before + ", " + before);
            before = "$T" + k + "(a)";
        }
        assertTrue(c.enter("$T8(x)").startsWith("cannot read that"));
    }

    @Test
    void aQuestionLeavesNothingBehind() {
        says("1/0", "1/0");
        says("x", "x");
        says("nothing yet", ":list");
        says("", "x = y = 3");
        says("6", "x + y");
    }
}
