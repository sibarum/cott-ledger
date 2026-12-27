package sibarum.cott.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.Test;

/** What is left over, and so what is whole or divisible. */
class RestsTest {

    private final Calculator c = new Calculator();

    private void says(String expected, String line) {
        assertEquals(expected, c.enter(line), line);
    }

    @Test
    void numbers() {
        says("1\n2\n0\n4", "7 % 2, -1 % 3, 6 % 2, 1 + 7 % 4");
        says("3/2  ~  1.5", "7.5 % 2");
        assertTrue(c.enter("5 % 0").startsWith("cannot read that"));
        says("2^(1/2) % 1  ~  0.414213562373...", "2^(1/2) % 1");
        says("", "$Pi()");
        says("pi % 1  ~  0.141592653589...", "pi % 1");
        says("2", "2 % pi");
        says("Rejected! Reason: pi % 1 is not 0", "pi % 1 = 0");
    }

    @Test
    void unknowns() {
        says("x % 2", "x % 2");
        says("3 (x % 2)^2", "3 (x % 2)^2");
        says("same", "(x + 3) % 3 =? x % 3");
        says("same", "(x % 6) % 3 =? x % 3");
        says("", "x % 2 = 0");
        says("0\n1\n0", "(x + 4) % 2, (x + 5) % 2, x^2 % 4");
        says("2 or 0", "x % 4");
        says("different", "x =? 3");
        says("1", "(-1)^x");
        says("Rejected! Reason: x % 4 is not 1", "x % 4 = 1");
        says("", ":clear");
        says("", "x % y = 0, z = x/y");
        says("0", "z % 1");
        c.enter(":nolaws");
        says("x % 2", "x % 2");
    }

    @Test
    void whole() {
        says("", "k % 1 = 0");
        says("1\n0", "1^k, k^2 % 1");
        says("different", "k =? 1/2");
        says("1 or 0", "k % 2");
        says("", "0 < k <= 3");
        says("3 or 2 or 1\n7 or 5 or 3", "k, 2k + 1");
        says("not settled: they can be the same or different", "k =? 3");
        says("different", "k =? 4");
        says("", "k != 2");
        says("3 or 1", "k");
        says("different", "k =? 2");
        says("not settled: they can be the same or different", "k =? 3");
        says("", "k != 1");
        says("3", "k");
        says("same", "k =? 3");
        says("Rejected! Reason: k and 3 are the same", "k != 3");
        says("", ":clear");
        says("", "k % 1 = 0");
        says("Rejected! Reason: this cannot hold together with what was said before", "0 < k < 1");
    }

    /** Only one real number fits, but others do that turn. */
    @Test
    void exponents() {
        says("", "2^x = 8");
        says("3, if x is a real number\n4, if x is a real number", "x, x + 1");
        says("", "x > 0");
        says("3\n6", "x, 2x");
        says("same", "x =? 3");
        says("", ":clear");
        says("", "4^y = 8, y > 0, 2^z = 9, z > 0");
        says("3/2  ~  1.5\nz  ~  3.16992500144...", "y, z");
        says("yes", "3.16 <? z, z <? 3.17");
    }

    private String all(List<int[]> said, int by) {
        List<Integer> out = new ArrayList<>();
        for (int r = by - 1; r >= 0; r--) {
            int rest = r;
            boolean fits = false;
            for (int n = 0; n < 2520 && !fits; n++) {
                int at = n;
                fits = n % by == rest && said.stream().allMatch(s -> at * s[0] % s[1] == s[2]);
            }
            if (fits) {
                out.add(r);
            }
        }
        return String.join(" or ", out.stream().map(Object::toString).toList());
    }

    /** What can be left is found by trying as well. */
    @Test
    void agreesWithTrying() {
        Random random = new Random(5);
        for (int n = 0; n < 60; n++) {
            c.enter(":clear");
            c.enter("n % 1 = 0");
            int it = random.nextInt(2520);
            List<int[]> said = new ArrayList<>();
            for (int k = 0; k < 1 + n % 2; k++) {
                int times = 1 + random.nextInt(3);
                int by = 2 + random.nextInt(8);
                int rest = random.nextInt(4) == 0 ? random.nextInt(by) : it * times % by;
                said.add(new int[] {times, by, rest});
                boolean fits = !all(said, 1).isEmpty();
                String line = times + "n % " + by + " = " + rest;
                assertEquals(fits, c.enter(line).isEmpty(), c.enter(":list") + "\n" + line);
                if (!fits) {
                    said.removeLast();
                }
            }
            int by = 2 + random.nextInt(8);
            assertEquals(all(said, by), c.enter("n % " + by), c.enter(":list") + "\nn % " + by);
        }
    }
}
