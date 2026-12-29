package sibarum.cott.ledger;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Writes entries of a ledger for Z3, each as two real numbers, so that {@code x} may be any complex number. It reads the entries as they were typed and
 * nothing that {@link Ordinary} or {@link Above} make of them, so that it does not share their mistakes.
 *
 * <p>{@code a/b} is some {@code q} with {@code q b = a}. So nothing fits {@code 1/0}, and {@code 0/0} can be anything. Z3 has a {@code /} of its own that gives
 * {@code 1/0} a value, and it is used for numbers only.
 *
 * <p>What cannot be written is a number that nothing is said of, and then this is {@link #isLoose}. What Z3 finds impossible is impossible all the same, but what it
 * finds possible may not be.
 */
final class Smt {

    /**
     * The real part and the other one. If it is known to be a whole number over {@code den}, that number is {@code num}, which Z3 knows as an integer. It finds
     * out far more of those than of real numbers that happen to be whole.
     */
    record Two(String re, String im, String num, BigInteger den) {

        Two(String re, String im) {
            this(re, im, null, null);
        }

        static Two of(String num, BigInteger den) {
            String re = num.matches("[0-9]+") ? num + ".0" : num.matches("\\(- [0-9]+\\)") ? num.replace(")", ".0)") : "(to_real " + num + ")";
            return new Two(den.equals(BigInteger.ONE) || num.equals("0") ? re : "(/ " + re + " " + den + ".0)", ZERO, num, den);
        }

        static Two of(Rational r) {
            String size = r.num().abs().toString();
            return of(r.signum() < 0 ? "(- " + size + ")" : size, r.den());
        }

        boolean isReal() {
            return im.equals(ZERO);
        }
    }

    private static final String ZERO = "0.0";
    private static final Two ONE = Two.of(Rational.ONE);
    private static final int MAX_POWER = 64;

    private final Ledger ledger;
    /** Unknowns that a line says are real, so that there is no need to write their other part. */
    private final Set<Integer> real;
    /** Unknowns that a line says are whole. */
    private final Set<Integer> whole;
    /** What was divided so far. The same over the same is one value, also where it could be any. */
    private final Map<List<Two>, Two> quotients = new HashMap<>();
    private final StringBuilder out = new StringBuilder();
    private final Map<Integer, Two> done = new HashMap<>();
    /** The areas so far, each with its bounds. */
    private final Map<Strips.Under, String> areas = new LinkedHashMap<>();
    private final Map<Strips.Under, Strips.Bounds> bounds = new HashMap<>();
    private final Measured measured;
    private final Z3 z3;
    private int count;
    private boolean loose;

    /** {@code measured} knows which entries are areas, or is {@code null} if none are to be looked for. */
    Smt(Ledger ledger, Set<Integer> real, Set<Integer> whole, Measured measured, Z3 z3) {
        this.ledger = ledger;
        this.measured = measured;
        this.z3 = z3;
        this.real = Set.copyOf(real);
        this.whole = Set.copyOf(whole);
    }

    /** Whether something in it could not be written, so that only "impossible" means anything. */
    boolean isLoose() {
        return loose;
    }

    void loosen() {
        loose = true;
    }

    /** How many areas in it are known by their bounds only, so that "possible" does not mean much. */
    int areas() {
        return areas.size();
    }

    /** That every area is as small as its bounds allow, or as large. */
    String end(boolean low) {
        return and(areas.entrySet().stream().map(a -> "(= " + a.getValue() + " " + text(low ? bounds.get(a.getKey()).low() : bounds.get(a.getKey()).high()) + ")")
                .toArray(String[]::new));
    }

    /** Says that nothing so far is divided by 0, not even 0. */
    void divideByNoZero() {
        List.copyOf(quotients.keySet()).forEach(k -> say(not(same(k.get(1), Two.of(Rational.ZERO)))));
    }

    void say(String formula) {
        if (!formula.equals("true")) {
            out.append("(assert ").append(formula).append(")\n");
        }
    }

    String text() {
        // Z3 has a way of its own for real numbers alone.
        return (Pattern.compile("Int\\b|\\((is_int|to_real|mod) ").matcher(out).find() ? "" : "(set-logic QF_NRA)\n") + out;
    }

    // ---- what is said of two entries ----

    String same(Two a, Two b) {
        return a.num() != null && b.num() != null ? equal(over(a, b), over(b, a)) : and(equal(a.re(), b.re()), equal(a.im(), b.im()));
    }

    String isReal(Two a) {
        return equal(a.im(), ZERO);
    }

    String isWhole(Two a) {
        if (a.num() != null) {
            if (literal(a.num()) != null) {
                return String.valueOf(literal(a.num()).mod(a.den()).signum() == 0);
            }
            return a.den().equals(BigInteger.ONE) ? "true" : "(= (mod " + a.num() + " " + a.den() + ") 0)";
        }
        return and(isReal(a), "(is_int " + a.re() + ")");
    }

    String sign(int left, int right, Typed.Sign sign) {
        Two a = of(left);
        Two b = of(right);
        String along = plus(times(a.re(), b.re()), times(a.im(), b.im()));
        return switch (sign) {
            case SAME -> same(a, b);
            case DIFFERS -> not(same(a, b));
            case BELOW -> both(a, b, "<");
            case AT_MOST -> both(a, b, "<=");
            case ABOVE -> both(a, b, ">");
            case AT_LEAST -> both(a, b, ">=");
            case TOGETHER -> "(> " + along + " 0.0)";
            case NOT_TOGETHER -> "(<= " + along + " 0.0)";
        };
    }

    private String both(Two a, Two b, String order) {
        return a.num() != null && b.num() != null ? "(" + order + " " + over(a, b) + " " + over(b, a) + ")"
                : and(isReal(a), isReal(b), "(" + order + " " + a.re() + " " + b.re() + ")");
    }

    /** What is above the line in {@code a} once both are over the same. */
    private static String over(Two a, Two b) {
        return timesWhole(a.num(), b.den().divide(a.den().gcd(b.den())).toString());
    }

    static String not(String f) {
        return f.equals("true") ? "false" : f.equals("false") ? "true" : "(not " + f + ")";
    }

    static String and(String... all) {
        List<String> parts = new ArrayList<>();
        for (String f : all) {
            if (f.equals("false")) {
                return f;
            }
            if (!f.equals("true")) {
                parts.add(f);
            }
        }
        return parts.isEmpty() ? "true" : parts.size() == 1 ? parts.getFirst() : "(and " + String.join(" ", parts) + ")";
    }

    private static String equal(String a, String b) {
        return a.equals(b) ? "true" : "(= " + a + " " + b + ")";
    }

    // ---- entries ----

    Two of(int id) {
        Two known = done.get(id);
        if (known != null) {
            return known;
        }
        Rational number = number(id);
        List<Measured.Term> made = number != null || measured == null ? null : measured.areas(id);
        Two two = number != null ? Two.of(number) : made != null ? measured(made) : switch (ledger.entry(id)) {
            case Entry.Whole _ -> throw new IllegalStateException("a number");
            case Entry.Closed c when c.op() == Op.ADD -> named(sum(of(c.left()), of(c.right())));
            case Entry.Closed c -> named(product(of(c.left()), of(c.right())));
            case Entry.Completed c when c.op() == Op.ADD -> named(minus(of(c.total()), of(c.side())));
            case Entry.Completed c -> over(of(c.total()), of(c.side()), number(c.side()));
            case Entry.Acted a when a.join() == Op.ADD -> named(product(of(a.number()), of(a.value())));
            case Entry.Acted a -> power(of(a.value()), number(a.value()), number(a.number()), a);
            case Entry.Opened _ -> open();
            case Entry.Unknown _ -> unknown(id);
        };
        done.put(id, two);
        return two;
    }

    private Two measured(List<Measured.Term> terms) {
        Two out = Two.of(Rational.ZERO);
        for (Measured.Term t : terms) {
            Two product = Two.of(t.times());
            for (Strips.Under a : t.areas()) {
                product = named(product(product, area(a)));
            }
            for (int id : t.numbers()) {
                product = named(product(product, of(id)));
            }
            out = named(sum(out, product));
        }
        return out;
    }

    private Two area(Strips.Under a) {
        Strips.Bounds is = Strips.bounds(a, z3);
        if (is == null) {
            throw new Typed.Unreadable("an area that was not measured");
        }
        if (is.low().equals(is.high())) {
            return Two.of(is.low());
        }
        String name = areas.get(a);
        if (name == null) {
            name = fresh("Real");
            areas.put(a, name);
            bounds.put(a, is);
            say("(and (<= " + text(is.low()) + " " + name + ") (<= " + name + " " + text(is.high()) + "))");
        }
        return new Two(name, ZERO);
    }

    private Two unknown(int id) {
        for (Ledger.Rest r : ledger.rests()) {
            if (r.rest() == id) {
                return rest(of(r.total()), of(r.side()), number(r.side()));
            }
        }
        return whole.contains(id) ? Two.of(fresh("Int"), BigInteger.ONE) : new Two(fresh("Real"), real.contains(id) ? ZERO : fresh("Real"));
    }

    /** What is left of {@code total}. That there is something left says that both are real numbers. */
    private Two rest(Two total, Two side, Rational by) {
        say(isReal(total));
        say(isReal(side));
        if (by == null || by.signum() <= 0) {
            Two rest = new Two(fresh("Real"), ZERO);
            say("(> " + side.re() + " 0.0)");
            say("(>= " + rest.re() + " 0.0)");
            say("(< " + rest.re() + " " + side.re() + ")");
            say("(= " + total.re() + " (+ " + rest.re() + " (* " + side.re() + " (to_real " + fresh("Int") + "))))");
            return rest;
        }
        if (total.num() != null) {
            BigInteger den = total.den().multiply(by.den());
            if (literal(total.num()) != null) {
                return Two.of(text(literal(total.num()).multiply(by.den()).mod(by.num().multiply(total.den()))), den);
            }
            return named(Two.of("(mod " + timesWhole(total.num(), by.den().toString()) + " " + by.num().multiply(total.den()) + ")", den));
        }
        // How often it fits is a whole number, and what that leaves is less than one of them.
        String times = fresh("Int");
        Two rest = new Two(named("(- " + total.re() + " (* " + text(by) + " (to_real " + times + ")))"), ZERO);
        say("(>= " + rest.re() + " 0.0)");
        say("(< " + rest.re() + " " + text(by) + ")");
        return rest;
    }

    /** A number that nothing is known of. */
    private Two open() {
        loose = true;
        return new Two(fresh("Real"), fresh("Real"));
    }

    private String fresh(String type) {
        String name = "v" + count++;
        out.append("(declare-const ").append(name).append(' ').append(type).append(")\n");
        return name;
    }

    /** The same, with a name for each part, so that nothing is written twice. */
    private Two named(Two t) {
        return t.num() != null ? Two.of(named(t.num(), "Int"), t.den()) : new Two(named(t.re()), named(t.im()));
    }

    private String named(String s) {
        return named(s, "Real");
    }

    private String named(String s, String type) {
        if (!s.startsWith("(") || s.length() < 40) {
            return s;
        }
        String name = "v" + count++;
        out.append("(define-fun ").append(name).append(" () ").append(type).append(' ').append(s).append(")\n");
        return name;
    }

    /** {@code total} over {@code side}: whatever gives {@code total} times {@code side}. */
    private Two over(Two total, Two side, Rational by) {
        if (by != null && !by.isZero()) {
            return named(product(total, Two.of(Rational.ONE.over(by))));
        }
        Two known = quotients.get(List.of(total, side));
        if (known != null) {
            return known;
        }
        Two q = new Two(fresh("Real"), fresh("Real"));
        say(same(product(q, side), total));
        if (total.isReal() && side.isReal()) {
            say("(or (= " + q.im() + " 0.0) (= " + side.re() + " 0.0))");
        }
        quotients.put(List.of(total, side), q);
        return q;
    }

    private Two power(Two base, Rational isBase, Rational n, Entry.Acted entry) {
        if (n == null || n.num().abs().bitLength() > 16) {
            // What stands there still has to have a value.
            of(entry.number());
            return open();
        }
        if (n.signum() == 0) {
            return ONE;
        }
        int times = n.num().abs().intValueExact();
        Two root = root(base, isBase, n.den());
        if (root == null || times > MAX_POWER) {
            return open();
        }
        Two up = raised(root, times);
        return n.signum() < 0 ? over(ONE, up, null) : up;
    }

    private Two raised(Two base, int times) {
        Two all = null;
        Two square = base;
        for (int n = times; n > 0; n /= 2) {
            if (n % 2 == 1) {
                all = all == null ? square : named(product(all, square));
            }
            if (n > 1) {
                square = named(product(square, square));
            }
        }
        return all;
    }

    /** The root with the shortest way round to it, or {@code null} if it cannot be written. Halves and thirds are taken one after the other. */
    private Two root(Two base, Rational isBase, BigInteger degree) {
        Two out = base;
        boolean above = isBase != null && isBase.signum() > 0;
        for (int d = degree.bitLength() > 8 ? 257 : degree.intValue(); d > 1;) {
            int by = d % 2 == 0 ? 2 : d % 3 == 0 ? 3 : 0;
            if (by == 0 && !above) {
                return null;
            }
            by = by == 0 ? d : by;
            if (d > 256) {
                return null;
            }
            Two r = new Two(fresh("Real"), above ? ZERO : fresh("Real"));
            say(same(raised(r, by), out));
            if (above) {
                say("(> " + r.re() + " 0.0)");
            } else if (by == 2) {
                say("(or (> " + r.re() + " 0.0) (and (= " + r.re() + " 0.0) (>= " + r.im() + " 0.0)))");
            } else {
                // More than -1/3 of half a turn, and no more than 1/3 of it.
                String three = fresh("Real");
                say("(and (= (* " + three + " " + three + ") 3.0) (> " + three + " 0.0))");
                String side = "(* " + three + " " + r.re() + ")";
                say("(or (and (= " + r.re() + " 0.0) (= " + r.im() + " 0.0)) (and (> " + r.re() + " 0.0) (<= " + r.im() + " " + side + ") (> " + r.im() + " (- " + side + "))))");
            }
            out = r;
            d /= by;
        }
        return out;
    }

    // ---- numbers ----

    /** The fraction that an entry is, if it is written with numbers only and nothing is divided by zero. */
    private Rational number(int id) {
        return switch (ledger.entry(id)) {
            case Entry.Whole w -> new Rational(w.value(), BigInteger.ONE);
            case Entry.Closed c -> {
                Rational a = number(c.left());
                Rational b = a == null ? null : number(c.right());
                yield b == null ? null : c.op() == Op.ADD ? a.plus(b) : a.times(b);
            }
            case Entry.Completed c -> {
                Rational a = number(c.total());
                Rational b = a == null ? null : number(c.side());
                yield b == null || c.op() == Op.MUL && b.isZero() ? null : c.op() == Op.ADD ? a.minus(b) : a.over(b);
            }
            default -> null;
        };
    }

    static String text(Rational r) {
        String top = r.num().abs() + ".0";
        String size = r.den().equals(BigInteger.ONE) ? top : "(/ " + top + " " + r.den() + ".0)";
        return r.signum() < 0 ? "(- " + size + ")" : size;
    }

    private static String plus(String a, String b) {
        return a.equals(ZERO) ? b : b.equals(ZERO) ? a : "(+ " + a + " " + b + ")";
    }

    private static String minus(String a, String b) {
        return b.equals(ZERO) ? a : a.equals(ZERO) ? "(- " + b + ")" : "(- " + a + " " + b + ")";
    }

    private static String times(String a, String b) {
        return a.equals(ZERO) || b.equals(ZERO) ? ZERO : a.equals("1.0") ? b : b.equals("1.0") ? a : "(* " + a + " " + b + ")";
    }

    /** The whole number that stands there, or {@code null} if it is anything else. */
    private static BigInteger literal(String s) {
        return s.matches("[0-9]+") ? new BigInteger(s) : s.matches("\\(- [0-9]+\\)") ? new BigInteger(s.substring(3, s.length() - 1)).negate() : null;
    }

    private static String text(BigInteger n) {
        return n.signum() < 0 ? "(- " + n.negate() + ")" : n.toString();
    }

    private static String timesWhole(String a, String b) {
        if (literal(a) != null && literal(b) != null) {
            return text(literal(a).multiply(literal(b)));
        }
        return a.equals("0") || b.equals("0") ? "0" : a.equals("1") ? b : b.equals("1") ? a : "(* " + a + " " + b + ")";
    }

    private static Two wholes(String op, Two a, Two b) {
        BigInteger den = a.den().multiply(b.den()).divide(a.den().gcd(b.den()));
        String x = over(a, b);
        String y = over(b, a);
        if (literal(x) != null && literal(y) != null) {
            return Two.of(text(op.equals("+") ? literal(x).add(literal(y)) : literal(x).subtract(literal(y))), den);
        }
        return Two.of(y.equals("0") ? x : x.equals("0") && op.equals("+") ? y : "(" + op + " " + x + " " + y + ")", den);
    }

    private static Two sum(Two a, Two b) {
        if (a.num() != null && b.num() != null) {
            return wholes("+", a, b);
        }
        return new Two(plus(a.re(), b.re()), plus(a.im(), b.im()));
    }

    private static Two minus(Two a, Two b) {
        if (a.num() != null && b.num() != null) {
            return wholes("-", a, b);
        }
        return new Two(minus(a.re(), b.re()), minus(a.im(), b.im()));
    }

    private static Two product(Two a, Two b) {
        if (a.num() != null && b.num() != null) {
            return Two.of(timesWhole(a.num(), b.num()), a.den().multiply(b.den()));
        }
        return new Two(minus(times(a.re(), b.re()), times(a.im(), b.im())), plus(times(a.re(), b.im()), times(a.im(), b.re())));
    }
}
