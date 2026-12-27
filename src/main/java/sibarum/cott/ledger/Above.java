package sibarum.cott.ledger;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * What follows from lines that put one value below another. {@code a <= b} says that both are real numbers and that {@code b - a} is not
 * below zero.
 *
 * <p>What is not below zero may be added up, multiplied by a fraction above zero, and multiplied by another, and a square of a real number
 * is one of these too. If some sum of them comes to a number below zero, then nothing fits. So a question is answered by taking the opposite,
 * and looking for such a sum exactly ({@link #cancel}). Only products of two are tried, or of three if there is little to multiply, so what
 * needs more is "not settled".
 *
 * <p>Of two powers of one base the exponents say which is greater, and between two whole numbers there is no other. Both only add to what is known before that
 * sum is looked for.
 *
 * <p>What an entry comes to is left to {@link Ordinary}. Order need not matter for what is compared: {@code u J r v} can be a real number
 * though none of its letters is.
 */
final class Above {

    /** What was found, and what has to be a real number for it. */
    record Told(Answer<Boolean> answer, List<String> real) {}

    /** {@code low} is below {@code high}, or may also be the same if this is not {@code strict}. */
    private record Claim(Words low, Words high, boolean strict) {

        Fact fact() {
            return new Fact(high.minus(low), strict);
        }
    }

    /** What is not below zero, and not zero either if {@code strict}. */
    private record Fact(Words over, boolean strict) {}

    /** Where no one line can be named. */
    static final String CLASH = "this cannot hold together with what was said before";

    private static final Set<Boolean> EITHER = Set.of(true, false);
    /** Past these, products are not tried. */
    private static final int MAX_FACTS = 24;
    private static final int MAX_IN_THREES = 6;
    private static final int MAX_ATOMS = 8;
    private static final int MAX_MADE = 400;
    private static final int MAX_LETTERS = 12;
    private static final int MAX_TURNS = 2000;
    /** Past these, powers are not compared with each other. */
    private static final int MAX_POWERS = 6;
    private static final int MAX_WHOLE_POWER = 64;
    /** More whole numbers than this are not shown one by one. */
    private static final int MAX_SHOWN = 12;

    private final Ledger ledger;
    private final Ordinary ordinary;

    Above(Ledger ledger, Ordinary ordinary) {
        this.ledger = ledger;
        this.ordinary = ordinary;
        ordinary.isNotZero(this::isNotZero);
    }

    private boolean nothingSaid() {
        return ledger.bounds().isEmpty() && !ordinary.mayHaveAreas() && !ordinary.hasOpenPowers();
    }

    /** The decimal of an entry that is made of areas, or {@code null} if it is not. */
    String about(int x) {
        try {
            Known known = new Known(x);
            Interval is = known.of(x) == null || known.areas.isEmpty() ? null : known.areas.value(known.of(x));
            return is == null ? null : Readings.between(end(is.low(), is), end(is.high(), is));
        } catch (Algebra.TooLarge e) {
            return null;
        }
    }

    private static Rational end(BigInteger n, Interval of) {
        return new Rational(n, BigInteger.ONE.shiftLeft(of.bits()));
    }

    /** Whether the lines put {@code p} above zero or below it. */
    private boolean isNotZero(Poly p) {
        if (nothingSaid()) {
            return false;
        }
        try {
            Known known = new Known();
            Words w = known.rules.reduce(Words.of(p));
            return known.isReal(w, Set.of()) && (known.clashesWith(new Claim(w, Words.ZERO, false), Set.of())
                    || known.clashesWith(new Claim(Words.ZERO, w, false), Set.of()));
        } catch (Algebra.TooLarge e) {
            return false;
        }
    }

    /** Why the lines cannot all hold, or {@code null} if nothing shows that. */
    String clash() {
        if (nothingSaid() || ordinary.clash() != null) {
            return null;
        }
        try {
            Known known = new Known();
            return known.isOff() || known.news || known.elsewhere || !known.canBeWhole(null, null) || known.noneIsLeft() || known.clashes(known.claims, Set.of()) ? CLASH : null;
        } catch (Algebra.TooLarge e) {
            return null;
        }
    }

    /** Whether {@code low} is below {@code high}, or no higher if this is not {@code strict}. */
    Told isBelow(int low, int high, boolean strict) {
        if (ordinary.clash() != null) {
            return new Told(Answer.of(Set.of()), List.of());
        }
        try {
            Known known = new Known(low, high);
            for (int id : new int[] {low, high}) {
                if (known.of(id) == null) {
                    String open = ordinary.open(id);
                    // What no number fits is not above or below anything.
                    return new Told(open != null ? Answer.unsettled(EITHER, open) : Answer.of(Set.of(false)), List.of());
                }
            }
            Answer<Boolean> out = known.isBelow(low, high, strict, Set.of());
            if (!out.possible().contains(true) && known.clashes(known.claims, Set.of())) {
                // Lines said without the laws may not fit with them.
                return new Told(Answer.of(Set.of()), List.of());
            }
            if (out.isSettled()) {
                return new Told(out, List.of());
            }
            Set<Integer> maybe = known.maybeReal(low, high);
            if (!maybe.isEmpty() && !known.clashes(known.claims, maybe)) {
                Answer<Boolean> then = known.isBelow(low, high, strict, maybe);
                if (then.isSettled()) {
                    return new Told(then, maybe.stream().map(id -> ordinary.nameOf(id) + " is a real number").toList());
                }
            }
            return new Told(out, List.of());
        } catch (Algebra.TooLarge e) {
            return new Told(Answer.unsettled(EITHER, e.getMessage()), List.of());
        }
    }

    /** What an entry is, if that follows from its being whole or from a power of it, or {@code null}. */
    Ordinary.Found number(int x, String text) {
        if (ordinary.clash() != null || !ordinary.hasWholes() && ledger.rests().isEmpty() && !ordinary.hasOpenPowers()) {
            return null;
        }
        try {
            Known known = new Known(x);
            Words w = known.of(x);
            if (w == null || w.isNumber() || !w.isOrdinary()) {
                return null;
            }
            Interval size = known.areas.value(w);
            if (size != null && size.low().equals(size.high())) {
                return new Ordinary.Found(Ordinary.Kind.NUMBERS, List.of(end(size.low(), size).toString()), null, List.of());
            }
            var is = known.byPower(w);
            if (is != null) {
                boolean exact = is.getKey()[0].equals(is.getKey()[1]);
                String about = exact ? null : Readings.between(is.getKey()[0], is.getKey()[1]);
                return !exact && about == null ? null : new Ordinary.Found(exact ? Ordinary.Kind.NUMBERS : Ordinary.Kind.TERMS,
                        List.of(exact ? is.getKey()[0].toString() : text + "  ~  " + about), null, is.getValue().stream().map(id -> ordinary.nameOf(id) + " is a real number").toList());
            }
            List<Rational> all = known.all(w);
            return all == null || all.isEmpty() ? null : new Ordinary.Found(Ordinary.Kind.NUMBERS, all.stream().map(Rational::toString).toList(), null, List.of());
        } catch (Algebra.TooLarge e) {
            return null;
        }
    }

    /** Whether two entries are the same because neither is above the other, or differ because one is. */
    Answer<Boolean> same(int x, int y) {
        if (ordinary.hasWholes()) {
            try {
                Known known = new Known(x, y);
                if (known.of(x) != null && known.of(y) != null) {
                    Words apart = known.of(x).minus(known.of(y));
                    if (known.isBetween(apart)) {
                        return Answer.of(Set.of(false));
                    }
                    // If few whole numbers are left, zero is the only one, or one of them, or none.
                    List<Rational> all = known.all(apart);
                    if (all != null && !all.isEmpty()) {
                        boolean canBeSame = all.stream().anyMatch(Rational::isZero);
                        return Answer.of(!canBeSame ? Set.of(false) : all.size() == 1 ? Set.of(true) : EITHER);
                    }
                }
            } catch (Algebra.TooLarge e) {
                // Then it is seen below.
            }
        }
        Told up = isBelow(x, y, false);
        Told down = isBelow(y, x, false);
        if (!up.real().isEmpty() || !down.real().isEmpty() || !up.answer().isSettled() && !down.answer().isSettled()) {
            return Answer.of(EITHER);
        }
        // Only what is certain counts: after x >= 0 it is still open whether x <= 0.
        boolean isUp = up.answer().possible().equals(Set.of(true));
        boolean isDown = down.answer().possible().equals(Set.of(true));
        // That one is not at most the other says that they differ, whether or not they are real.
        return isUp && isDown ? Answer.of(Set.of(true)) : isUp && down.answer().isSettled() || isDown && up.answer().isSettled()
                || !isUp && !isDown ? differ(x, y) : Answer.of(EITHER);
    }

    /** Two that are not real numbers may still be the same. */
    private Answer<Boolean> differ(int x, int y) {
        return isBelow(x, x, false).answer().possible().equals(Set.of(true)) || isBelow(y, y, false).answer().possible().equals(Set.of(true))
                ? Answer.of(Set.of(false)) : Answer.of(EITHER);
    }

    /** Without the numbers that are too high or too low. */
    Ordinary.Found narrow(int x, Ordinary.Found all) {
        Ordinary.Found found = ordinary.placed(x, all);
        if (nothingSaid() || found.kind() != Ordinary.Kind.NUMBERS || found.values().size() < 2) {
            return found;
        }
        try {
            Known known = new Known(x);
            Words it = known.of(x);
            if (it == null) {
                return found;
            }
            List<String> values = new ArrayList<>(found.values());
            if (known.isReal(it, Set.of())) {
                values.removeIf(v -> v.endsWith("real"));
            }
            List<String> out = new ArrayList<>();
            boolean done = false;
            for (int k = 0; k < values.size() && !done; k++) {
                out.add(values.get(k));
                if (k + 1 == values.size() || values.get(k + 1).endsWith("real") || !known.isReal(it, Set.of())) {
                    continue;
                }
                // They go down from the greatest.
                Words between = Words.of(Poly.of(number(values.get(k)).plus(number(values.get(k + 1))).times(Rational.of(1, 2))));
                if (known.clashesWith(new Claim(between, it, false), Set.of())) {
                    out.clear();
                }
                done = known.clashesWith(new Claim(it, between, false), Set.of());
            }
            return out.isEmpty() || out.size() == found.values().size() ? found
                    : new Ordinary.Found(found.kind(), out, found.where(), found.when());
        } catch (Algebra.TooLarge e) {
            return found;
        }
    }

    private static Rational number(String text) {
        String[] parts = text.split("/");
        if (parts.length == 2) {
            return new Rational(new BigInteger(parts[0]), new BigInteger(parts[1]));
        }
        BigDecimal d = new BigDecimal(text);
        return d.scale() <= 0 ? new Rational(d.toBigIntegerExact(), BigInteger.ONE) : new Rational(d.unscaledValue(), BigInteger.TEN.pow(d.scale()));
    }

    /** Everything that was said, as far as it can be compared. */
    private final class Known {

        private final Map<Integer, Words> words = new HashMap<>();
        private final Rules rules;
        private final Map<Integer, Poly> under;
        private final Map<Integer, Ordinary.Fits> fits;
        private final Map<Integer, Ordinary.Raised> powers;
        private final List<Words> wholes;
        final List<Claim> claims = new ArrayList<>();
        final Areas areas;
        /** Whether a power of -1 is not where its exponent says. */
        private boolean elsewhere;
        /** Unknowns that are known by how far a power of -1 turned. */
        private final Set<Integer> byTurns = new TreeSet<>();
        /** Whether something that no number fits was said to be above or below another. */
        boolean news;

        Known(int... asked) {
            Set<Integer> ids = new LinkedHashSet<>();
            for (int id : asked) {
                ids.add(id);
            }
            ledger.bounds().forEach(b -> ids.addAll(List.of(b.low(), b.high())));
            if (ordinary.hasWholes()) {
                ledger.differences().forEach(d -> ids.addAll(List.of(d.left(), d.right())));
            }
            Map<Integer, Interval> found = ordinary.areas();
            ids.addAll(found.keySet());
            Ordinary.Shapes shapes = ordinary.shapes(ids);
            words.putAll(shapes.words());
            rules = shapes.rules();
            under = shapes.under();
            fits = shapes.fits();
            powers = shapes.powers();
            wholes = shapes.wholes();
            for (Ledger.Bound b : ledger.bounds()) {
                if (of(b.low()) != null && of(b.high()) != null) {
                    claims.add(claim(b.low(), b.high(), b.strict()));
                } else {
                    news |= isNew(b.low()) || isNew(b.high());
                }
            }
            Map<Integer, Interval> sizes = numbers(found);
            areas = new Areas(rules, sizes);
            powers.keySet().stream().filter(sizes::containsKey).forEach(id -> between(Words.of(Poly.variable(id)), sizes.get(id)));
            byTurns.forEach(id -> between(Words.of(Poly.variable(id)), sizes.get(id)));
            ledger.rests().stream().map(Ledger.Rest::rest).filter(sizes::containsKey).forEach(id -> between(Words.of(Poly.variable(id)), sizes.get(id)));
            found.forEach((id, is) -> {
                if (of(id) != null) {
                    between(of(id), is);
                }
            });
            for (int id : asked) {
                Set<Words.Term> terms = of(id) == null || areas.isEmpty() ? Set.of() : of(id).terms().keySet();
                for (Words.Term t : terms) {
                    // One that has no name, such as u J r v.
                    Words word = new Words(Map.of(new Words.Term(Map.of(), t.word()), Rational.ONE));
                    Interval is = t.word().isEmpty() ? null : areas.value(word);
                    if (is != null) {
                        between(word, is);
                    }
                }
            }
        }

        Words of(int id) {
            return words.get(id);
        }

        /** Whether a line says that something is zero that is not, by the areas in it. */
        boolean isOff() {
            return !areas.isEmpty() && rules.said().stream().map(areas::value).anyMatch(is -> is != null && is.low().signum() * is.high().signum() > 0);
        }

        private void between(Words w, Interval is) {
            claims.add(new Claim(Words.of(Poly.of(end(is.low(), is))), w, false));
            claims.add(new Claim(w, Words.of(Poly.of(end(is.high(), is))), false));
        }

        /** The unknowns that are one real number and no other, and names for one over what is made of them. */
        private Map<Integer, Interval> numbers(Map<Integer, Interval> found) {
            Map<Integer, Interval> out = new TreeMap<>(found);
            List<Fact> said = facts(claims);
            Set<Integer> later = new TreeSet<>();
            fits.forEach((id, f) -> {
                List<Rational[]> left = left(id, f, said);
                if (f.allReal() && left.size() == 1) {
                    // What a power is made of says how large it is, and then a line that says otherwise is seen to be wrong.
                    if (powers.containsKey(id)) {
                        later.add(id);
                    } else {
                        out.putIfAbsent(id, Areas.interval(left.getFirst()[0], left.getFirst()[1]));
                    }
                }
            });
            turned(out, said);
            // One may be made of others.
            for (int before = -1; before != out.size();) {
                before = out.size();
                under.forEach((id, p) -> {
                    Interval is = new Areas(Rules.NONE, out).value(Words.of(p));
                    if (is != null && is.low().signum() * is.high().signum() > 0) {
                        out.put(id, Areas.interval(Rational.ONE.over(end(is.high(), is)), Rational.ONE.over(end(is.low(), is))));
                    }
                });
                powers.forEach((id, p) -> {
                    Areas sizes = new Areas(Rules.NONE, out);
                    Interval base = sizes.value(p.base());
                    Interval exponent = sizes.value(p.exponent());
                    // Whatever is above zero, zero to that power is zero.
                    Interval is = p.base().isZero() && isAbove(p.exponent(), said) == 1 ? Interval.of(Rational.ZERO, Areas.BITS)
                            : base == null || exponent == null ? null : Powers.power(base, exponent);
                    if (is != null) {
                        out.putIfAbsent(id, is);
                    }
                });
                for (Ledger.Rest r : ledger.rests()) {
                    Areas sizes = new Areas(Rules.NONE, out);
                    Interval total = of(r.total()) == null ? null : sizes.value(of(r.total()));
                    Interval side = of(r.side()) == null ? null : sizes.value(of(r.side()));
                    if (total == null || side == null || side.low().signum() <= 0 || out.containsKey(r.rest())) {
                        continue;
                    }
                    BigInteger low = Turns.floor(end(total.low(), total).over(end(total.low().signum() < 0 ? side.low() : side.high(), side)));
                    BigInteger high = Turns.floor(end(total.high(), total).over(end(total.high().signum() < 0 ? side.high() : side.low(), side)));
                    if (low.equals(high)) {
                        out.put(r.rest(), total.plus(side.times(Interval.of(new Rational(low.negate(), BigInteger.ONE), side.bits()))));
                    }
                }
                if (before == out.size() && !later.isEmpty()) {
                    for (int id : later) {
                        Rational[] is = left(id, fits.get(id), said).getFirst();
                        out.putIfAbsent(id, Areas.interval(is[0], is[1]));
                    }
                    later.clear();
                }
            }
            // Now that all are known, whether they agree.
            turned(out, said);
            return out;
        }

        /** What an exponent of -1 is, if it is known where that power is and only one so many turns on is left. */
        private void turned(Map<Integer, Interval> out, List<Fact> said) {
            if (powers.isEmpty()) {
                return;
            }
            ordinary.turned().forEach((id, halves) -> {
                Words exponent = powers.containsKey(id) ? powers.get(id).exponent() : Words.ZERO;
                Set<Integer> in = exponent.unknowns();
                Interval is = in.isEmpty() ? null : new Areas(Rules.NONE, out).value(exponent);
                if (is != null) {
                    // Some whole number of turns has to lie between them.
                    Rational two = Rational.of(2);
                    BigInteger from = Turns.floor(end(is.low(), is).minus(end(halves.high(), halves)).over(two).negate()).negate();
                    elsewhere |= from.compareTo(Turns.floor(end(is.high(), is).minus(end(halves.low(), halves)).over(two))) > 0;
                }
                if (in.size() != 1 || out.containsKey(in.iterator().next())) {
                    return;
                }
                int x = in.iterator().next();
                Words it = Words.of(Poly.variable(x));
                Times by = times(exponent, it);
                Rational[] ends = by == null ? null : ends(said, it);
                if (ends == null || ends[0] == null || ends[1] == null) {
                    return;
                }
                Rational a = by.by().times(ends[0]).plus(by.more());
                Rational b = by.by().times(ends[1]).plus(by.more());
                Rational least = a.compareTo(b) < 0 ? a : b;
                Rational most = a.compareTo(b) < 0 ? b : a;
                Rational low = end(halves.low(), halves);
                Rational high = end(halves.high(), halves);
                Rational two = Rational.of(2);
                // The first that is not below what is left, and the last that is not above.
                BigInteger from = Turns.floor(least.minus(high).over(two).negate()).negate();
                BigInteger to = Turns.floor(most.minus(low).over(two));
                elsewhere |= from.compareTo(to) > 0;
                if (from.equals(to)) {
                    Rational on = new Rational(from, BigInteger.ONE).times(two).minus(by.more());
                    Rational p = low.plus(on).over(by.by());
                    Rational q = high.plus(on).over(by.by());
                    out.put(x, Areas.interval(p.compareTo(q) < 0 ? p : q, p.compareTo(q) < 0 ? q : p));
                    byTurns.add(x);
                }
            });
        }

        /** The least and the greatest that the facts leave for it, each {@code null} if there is none. */
        private static Rational[] ends(List<Fact> facts, Words it) {
            Rational low = null;
            Rational high = null;
            for (Fact f : facts) {
                Times t = times(f.over(), it);
                if (t != null) {
                    Rational end = t.more().negate().over(t.by());
                    if (t.by().signum() > 0) {
                        low = low == null || end.compareTo(low) > 0 ? end : low;
                    } else {
                        high = high == null || end.compareTo(high) < 0 ? end : high;
                    }
                }
            }
            return new Rational[] {low, high};
        }

        private boolean isNew(int id) {
            return of(id) == null && ordinary.open(id) == null;
        }

        private Claim claim(int low, int high, boolean strict) {
            Answer<Boolean> same = strict ? null : ordinary.same(low, high);
            return new Claim(of(low), of(high), strict || same.isSettled() && !same.possible().contains(true));
        }

        Answer<Boolean> isBelow(int low, int high, boolean strict, Set<Integer> real) {
            if (clashesWith(claim(low, high, strict), real)) {
                return Answer.of(Set.of(false));
            }
            boolean both = isReal(of(low), real) && isReal(of(high), real);
            return both && clashesWith(claim(high, low, !strict), real) ? Answer.of(Set.of(true)) : Answer.of(EITHER);
        }

        boolean clashesWith(Claim more, Set<Integer> real) {
            List<Claim> all = new ArrayList<>(List.of(more));
            all.addAll(claims);
            return clashes(all, real);
        }

        /** The unknowns in these that nothing says are real numbers. */
        Set<Integer> maybeReal(int... ids) {
            Set<Integer> known = reals(claims, Set.of());
            Set<Integer> out = new TreeSet<>();
            for (int id : ids) {
                for (int v : of(id).unknowns()) {
                    out.addAll(v >= 0 ? Set.of(v) : under.get(v).variables());
                }
            }
            for (int v : List.copyOf(out)) {
                if (powers.containsKey(v)) {
                    out.addAll(powers.get(v).exponent().unknowns());
                }
            }
            out.removeAll(known);
            out.removeIf(v -> v < 0 || !(ledger.entry(v) instanceof Entry.Unknown));
            return out;
        }

        // ---- which are real ----

        boolean isReal(Words w, Set<Integer> real) {
            return isReal(w, reals(claims, real), sides(claims));
        }

        /** The sides of what was said, and products of two where order matters. */
        private List<Words> sides(List<Claim> claims) {
            Set<Words> out = new LinkedHashSet<>();
            claims.forEach(c -> out.addAll(List.of(c.low(), c.high())));
            // What is whole is real.
            out.addAll(wholes);
            out.removeIf(Words::isNumber);
            List<Words> mixed = out.stream().filter(w -> !w.isOrdinary()).limit(MAX_ATOMS / 2).toList();
            for (Words a : mixed) {
                for (Words b : mixed) {
                    Words p = product(a, b);
                    if (p != null) {
                        out.add(p);
                    }
                }
            }
            return List.copyOf(out);
        }

        private Set<Integer> reals(List<Claim> claims, Set<Integer> more) {
            Set<Integer> out = new TreeSet<>(more);
            fits.forEach((id, f) -> {
                if (f.allReal()) {
                    out.add(id);
                }
            });
            List<Words> sides = sides(claims);
            Set<Integer> all = new TreeSet<>(under.keySet());
            sides.forEach(w -> all.addAll(w.unknowns()));
            powers.forEach((id, p) -> {
                all.add(id);
                all.addAll(p.exponent().unknowns());
            });
            for (boolean changed = true; changed;) {
                changed = false;
                for (int id : all) {
                    if (!out.contains(id) && (id < 0 && under.containsKey(id) && out.containsAll(under.get(id).variables())
                            || powers.containsKey(id) && isReal(powers.get(id).exponent(), out, sides) && isPositive(powers.get(id).base(), claims)
                            || isReal(Words.of(Poly.variable(id)), out, sides))) {
                        changed |= out.add(id);
                    }
                }
            }
            return out;
        }

        /** Whether it is made by adding up {@code sides} and products of {@code reals}. */
        private boolean isReal(Words w, Set<Integer> reals, List<Words> sides) {
            Words left = without(w, reals);
            Map<Words.Term, Words> rows = new HashMap<>();
            for (Words side : sides) {
                Words row = without(side, reals).reduced(rows);
                if (!row.isZero()) {
                    rows.put(row.lead(), row);
                }
            }
            return left.reduced(rows).isZero();
        }

        private static Words without(Words w, Set<Integer> reals) {
            Map<Words.Term, Rational> out = new HashMap<>(w.terms());
            out.keySet().removeIf(t -> t.word().isEmpty() && reals.containsAll(t.ordinary().keySet()));
            return new Words(out);
        }


        // ---- whole numbers ----

        /** {@code by} times something, and {@code more}. */
        private record Times(Rational by, Rational more) {}

        /** How {@code w} is made of {@code of} and a number, or {@code null} if it is not. */
        private static Times times(Words w, Words of) {
            Words.Term t = of.terms().keySet().stream().filter(k -> !k.equals(Words.Term.ONE)).findFirst().orElse(null);
            Rational c = t == null ? null : w.terms().get(t);
            if (c == null) {
                return null;
            }
            Rational by = c.over(of.terms().get(t));
            Words rest = w.minus(of.scale(by));
            return rest.isNumber() ? new Times(by, rest.ordinary().number()) : null;
        }

        /** Between whole numbers there is no other, so what is above one is no less than the next. */
        private void round(List<Fact> facts) {
            for (Fact f : List.copyOf(facts)) {
                for (Words w : wholes) {
                    Times is = times(f.over(), w);
                    if (is == null) {
                        continue;
                    }
                    int sign = is.by().signum();
                    // {@code sign * w} is at least this.
                    Rational least = is.more().negate().over(is.by().abs());
                    BigInteger from = Turns.floor(least.negate()).negate();
                    if (f.strict() && least.den().equals(BigInteger.ONE)) {
                        from = from.add(BigInteger.ONE);
                    }
                    facts.add(new Fact(w.scale(Rational.of(sign)).minus(Words.of(Poly.of(new Rational(from, BigInteger.ONE)))), false));
                }
            }
        }

        /** Whether it is so far from whole numbers that it cannot be zero, as {@code k - 1/2} is. */
        boolean isBetween(Words w) {
            return wholes.stream().map(v -> times(w, v)).anyMatch(t -> t != null && !t.more().over(t.by()).den().equals(BigInteger.ONE));
        }

        /** Whether what has to be whole can be, also where {@code w} is {@code value} if that is not {@code null}. */
        boolean canBeWhole(Words w, Rational value) {
            Words.Term lead = w == null ? null : w.lead();
            List<Map<Powers.Part, Rational>> rows = new ArrayList<>();
            List<Rational> beside = new ArrayList<>();
            for (Words v : wholes) {
                Rational c = w == null ? null : v.terms().get(lead);
                Words is = c == null ? v : v.minus(w.minus(Words.of(Poly.of(value))).scale(c.over(w.terms().get(lead))));
                Map<Powers.Part, Rational> row = new HashMap<>();
                is.terms().forEach((t, n) -> {
                    if (!t.equals(Words.Term.ONE)) {
                        row.put(new Powers.Part(Powers.TURN, t), n);
                    }
                });
                rows.add(row);
                beside.add(is.terms().getOrDefault(Words.Term.ONE, Rational.ZERO));
            }
            return Powers.canBeWhole(rows, beside);
        }

        /** Whether only so many whole numbers were left for something, and then none. */
        boolean noneIsLeft() {
            for (Words w : wholes) {
                List<Rational> all = w.isNumber() ? null : all(w);
                if (all != null && all.isEmpty()) {
                    return true;
                }
            }
            return false;
        }

        /** Whether it was said not to be this. */
        private boolean isRuledOut(Words w, Rational value) {
            for (Ledger.Difference d : ledger.differences()) {
                Words a = of(d.left());
                Words b = of(d.right());
                Times t = a == null || b == null ? null : times(a.minus(b), w);
                if (t != null && t.by().times(value).plus(t.more()).isZero()) {
                    return true;
                }
            }
            return false;
        }

        /** Every number it can be, greatest first, if it is made of one whole number and there are few, or {@code null}. */
        List<Rational> all(Words w) {
            List<Fact> facts = facts(claims);
            compare(claims, reals(claims, Set.of()), facts);
            round(facts);
            for (Words v : wholes) {
                Times is = times(w, v);
                if (is == null) {
                    continue;
                }
                Rational[] ends = ends(facts, v);
                Rational low = ends[0];
                Rational high = ends[1];
                if (low == null || high == null || high.minus(low).compareTo(Rational.of(MAX_SHOWN)) > 0) {
                    continue;
                }
                List<Rational> out = new ArrayList<>();
                for (Rational n = high; n.compareTo(low) >= 0; n = n.minus(Rational.ONE)) {
                    Rational value = is.by().times(n).plus(is.more());
                    Words number = Words.of(Poly.of(value));
                    List<Claim> then = new ArrayList<>(claims);
                    then.add(new Claim(w, number, false));
                    then.add(new Claim(number, w, false));
                    if (canBeWhole(w, value) && !isRuledOut(w, value) && !clashes(then, Set.of())) {
                        out.add(value);
                    }
                }
                out.sort(java.util.Comparator.reverseOrder());
                return out;
            }
            return null;
        }

        // ---- powers ----

        /** Between what the exponent is if the power is a number, as it is 3 for {@code 2^x = 8}. {@code null} if the power or its base is no number. */
        private Rational[] exponent(int id) {
            Words base = powers.get(id).base();
            Words power = rules.reduce(Words.of(Poly.variable(id)));
            if (!base.isNumber() || !power.isNumber() || power.isZero() || base.equals(Words.ONE) || base.isZero()) {
                return null;
            }
            Rational b = base.ordinary().number();
            Rational p = power.ordinary().number();
            return b.signum() < 0 || p.signum() < 0 ? null : Powers.exponent(b, p);
        }

        /** The number that it is because a power of it is known, and the unknowns that have to be real for that, or {@code null}. */
        Map.Entry<Rational[], Set<Integer>> byPower(Words w) {
            for (int id : powers.keySet()) {
                Rational[] is = exponent(id);
                Times t = is == null ? null : times(w, powers.get(id).exponent());
                if (t != null) {
                    Set<Integer> open = new TreeSet<>(powers.get(id).exponent().unknowns());
                    open.removeAll(reals(claims, Set.of()));
                    boolean up = t.by().signum() > 0;
                    return Map.entry(new Rational[] {t.by().times(is[up ? 0 : 1]).plus(t.more()), t.by().times(is[up ? 1 : 0]).plus(t.more())}, open);
                }
            }
            return null;
        }

        /** Whether it is a number above zero, or the lines say so. */
        private boolean isPositive(Words w, List<Claim> claims) {
            return w.isNumber() ? !w.isZero() && w.ordinary().number().signum() > 0 : isAbove(w, facts(claims)) == 1;
        }

        private static List<Fact> facts(List<Claim> claims) {
            return new ArrayList<>(claims.stream().map(Claim::fact).toList());
        }

        /** 1 if the facts put it above zero, 0 if they only say that it is not below, and otherwise -1. */
        private static int isAbove(Words w, List<Fact> facts) {
            for (int sign = 1; sign >= 0; sign--) {
                List<Fact> all = new ArrayList<>(facts);
                all.add(new Fact(w.scale(Rational.of(-1)), sign == 0));
                if (cancel(all)) {
                    return sign;
                }
            }
            return -1;
        }

        /**
         * A real power of what is above zero is above zero. Of two powers of one base the one with the greater exponent is greater, or less if the
         * base is below 1.
         */
        private void compare(List<Claim> claims, Set<Integer> reals, List<Fact> facts) {
            List<Fact> before = List.copyOf(facts);
            // One can be a real number though its exponent is not, and then it can be below zero.
            List<Words> sides = sides(claims);
            List<Integer> all = powers.keySet().stream().filter(reals::contains).filter(id -> isReal(powers.get(id).exponent(), reals, sides))
                    .filter(id -> isPositive(powers.get(id).base(), claims)).toList();
            all.forEach(id -> facts.add(new Fact(Words.of(Poly.variable(id)), true)));
            for (int i = 0; i < Math.min(all.size(), MAX_POWERS); i++) {
                Ordinary.Raised p = powers.get(all.get(i));
                Rational[] is = exponent(all.get(i));
                if (is != null) {
                    facts.add(new Fact(p.exponent().minus(Words.of(Poly.of(is[0]))), false));
                    facts.add(new Fact(Words.of(Poly.of(is[1])).minus(p.exponent()), false));
                }
                Words less = p.base().minus(Words.ONE);
                int up = isAbove(less, before) == 1 ? 1 : isAbove(less.scale(Rational.of(-1)), before) == 1 ? -1 : 0;
                if (up == 0) {
                    continue;
                }
                Map<Words, Words> others = new HashMap<>(wholePowers(p.base(), claims));
                for (int j = 0; j < i; j++) {
                    if (powers.get(all.get(j)).base().equals(p.base())) {
                        others.put(powers.get(all.get(j)).exponent(), Words.of(Poly.variable(all.get(j))));
                    }
                }
                Words power = Words.of(Poly.variable(all.get(i)));
                others.forEach((exponent, other) -> {
                    for (int sign = -1; sign <= 1; sign += 2) {
                        int above = isAbove(p.exponent().minus(exponent).scale(Rational.of(sign)), before);
                        if (above >= 0) {
                            facts.add(new Fact(power.minus(other).scale(Rational.of(sign * up)), above == 1));
                        }
                    }
                });
            }
        }

        /** 1, and the numbers in the claims that are a whole power of the base, by their exponents. */
        private static Map<Words, Words> wholePowers(Words base, List<Claim> claims) {
            Map<Words, Words> out = new HashMap<>(Map.of(Words.ZERO, Words.ONE));
            if (!base.isNumber()) {
                return out;
            }
            Set<Rational> numbers = new LinkedHashSet<>();
            claims.forEach(c -> numbers.add(c.fact().over().terms().getOrDefault(Words.Term.ONE, Rational.ZERO).abs()));
            Rational by = base.ordinary().number();
            Rational power = by;
            for (int n = 1; n <= MAX_WHOLE_POWER && power.num().bitLength() + power.den().bitLength() < 1000; n++) {
                for (int sign = -1; sign <= 1; sign += 2) {
                    Rational r = sign < 0 ? Rational.ONE.over(power) : power;
                    if (numbers.contains(r)) {
                        out.put(Words.of(Poly.of(Rational.of(sign * n))), Words.of(Poly.of(r)));
                    }
                }
                power = power.times(by);
            }
            return out;
        }

        // ---- whether they can all be so ----

        boolean clashes(List<Claim> claims, Set<Integer> more) {
            Set<Integer> reals = reals(claims, more);
            List<Fact> facts = new ArrayList<>(claims.stream().map(Claim::fact).toList());
            int said = facts.size();
            for (int id : reals) {
                Ordinary.Fits f = fits.get(id);
                if (f != null && !bounds(id, f, facts.subList(0, said), facts)) {
                    return true;
                }
            }
            if (!powers.isEmpty()) {
                compare(claims, reals, facts);
            }
            if (!wholes.isEmpty()) {
                round(facts);
            }
            if (cancel(facts)) {
                return true;
            }
            List<Fact> made = products(claims, facts, reals);
            return cancel(made) || threes(facts, made) && cancel(made);
        }

        /** The least and the greatest number that fits an unknown, of those that the facts leave. Says whether there is one. */
        private static boolean bounds(int id, Ordinary.Fits fits, List<Fact> said, List<Fact> out) {
            List<Rational[]> left = left(id, fits, said);
            if (left.isEmpty()) {
                return false;
            }
            Words x = Words.of(Poly.variable(id));
            out.add(new Fact(x.minus(Words.of(Poly.of(left.stream().map(n -> n[0]).min(Rational::compareTo).orElseThrow()))), false));
            out.add(new Fact(Words.of(Poly.of(left.stream().map(n -> n[1]).max(Rational::compareTo).orElseThrow())).minus(x), false));
            return true;
        }

        private static List<Rational[]> left(int id, Ordinary.Fits fits, List<Fact> said) {
            List<Rational[]> left = new ArrayList<>(fits.numbers());
            Words.Term it = new Words.Term(Map.of(id, 1), List.of());
            for (Fact f : said) {
                Rational c = f.over().terms().get(it);
                if (c != null && f.over().minus(new Words(Map.of(it, c))).isNumber()) {
                    Rational least = f.over().terms().getOrDefault(Words.Term.ONE, Rational.ZERO).negate().over(c);
                    left.removeIf(n -> {
                        int sign = c.signum() > 0 ? n[1].compareTo(least) : least.compareTo(n[0]);
                        return sign < 0 || sign == 0 && f.strict();
                    });
                }
            }
            return left;
        }

        /** The facts, with what two of them make, and squares. */
        private List<Fact> products(List<Claim> claims, List<Fact> facts, Set<Integer> reals) {
            List<Fact> out = new ArrayList<>(facts);
            // What bears on the question comes first.
            int n = Math.min(facts.size(), MAX_FACTS);
            for (int i = 0; i < n; i++) {
                for (int j = i; j < n; j++) {
                    Fact a = facts.get(i);
                    Fact b = facts.get(j);
                    Words p = product(a.over(), b.over());
                    if (p != null) {
                        out.add(new Fact(p, a.strict() && b.strict()));
                        both(out, p, a.over(), b.over());
                    }
                }
            }
            Set<Words> atoms = new LinkedHashSet<>();
            for (Claim c : claims) {
                for (Words side : List.of(c.low(), c.high())) {
                    if (side.isOrdinary()) {
                        side.unknowns().stream().filter(reals::contains).forEach(v -> atoms.add(Words.of(Poly.variable(v))));
                    } else {
                        atoms.add(side.minus(Words.of(Poly.of(side.terms().getOrDefault(Words.Term.ONE, Rational.ZERO)))));
                    }
                }
            }
            List<Words> some = new ArrayList<>(List.of(Words.ONE));
            atoms.stream().limit(MAX_ATOMS).forEach(some::add);
            for (int i = 1; i < some.size(); i++) {
                square(out, some.get(i));
                for (int j = 0; j < i; j++) {
                    square(out, some.get(i).plus(some.get(j)));
                    square(out, some.get(i).minus(some.get(j)));
                }
            }
            for (Fact f : facts.subList(0, n)) {
                squares(f.over(), reals).forEach(s -> square(out, s));
            }
            return out;
        }

        /** Adds what three of the facts make, if they are few and ordinary. Says whether it did. */
        private boolean threes(List<Fact> facts, List<Fact> out) {
            int before = out.size();
            List<Fact> some = facts.stream().filter(f -> f.over().isOrdinary()).toList();
            for (int i = 0; i < some.size() && some.size() <= MAX_IN_THREES; i++) {
                for (int j = i; j < some.size(); j++) {
                    Words two = product(some.get(i).over(), some.get(j).over());
                    for (int k = j; k < some.size() && two != null; k++) {
                        Words p = product(two, some.get(k).over());
                        if (p != null) {
                            out.add(new Fact(p, some.get(i).strict() && some.get(j).strict() && some.get(k).strict()));
                        }
                    }
                }
            }
            return out.size() > before;
        }

        private void square(List<Fact> out, Words w) {
            Words p = product(w, w);
            if (p != null && out.size() < MAX_MADE) {
                out.add(new Fact(p, false));
            }
        }

        /** Real numbers go past each other, whatever they are made of. */
        private void both(List<Fact> out, Words p, Words a, Words b) {
            if (!a.isOrdinary() && !b.isOrdinary()) {
                Words other = product(b, a);
                if (other != null && !other.equals(p)) {
                    out.add(new Fact(p.minus(other), false));
                    out.add(new Fact(other.minus(p), false));
                }
            }
        }

        /** {@code null} if it is too long to be worth it. */
        private Words product(Words a, Words b) {
            if (length(a) + length(b) > MAX_LETTERS || a.terms().size() * b.terms().size() > MAX_MADE) {
                return null;
            }
            try {
                return rules.reduce(a.times(b));
            } catch (Algebra.TooLarge e) {
                return null;
            }
        }

        private static int length(Words w) {
            return w.terms().keySet().stream().mapToInt(t -> t.word().size()).max().orElse(0);
        }

        /** What is squared if a polynomial of the second degree is written as squares, as {@code x + 1/2} is for {@code x^2 + x + 1}. */
        private static List<Words> squares(Words w, Set<Integer> reals) {
            List<Words> out = new ArrayList<>();
            if (!w.isOrdinary() || !reals.containsAll(w.unknowns())) {
                return out;
            }
            Poly left = w.ordinary();
            for (int id : w.unknowns()) {
                if (left.degree(id) == 2 && left.part(id, 2).isNumber()) {
                    Rational c = left.part(id, 2).number();
                    Poly root = Poly.variable(id).plus(left.part(id, 1).scale(Rational.ONE.over(c.times(Rational.of(2)))));
                    out.add(Words.of(root));
                    left = left.minus(root.times(root).scale(c));
                }
            }
            return out;
        }
    }

    // ---- sums that cancel ----

    /**
     * Whether some of these, each taken some number of times that is not below zero, add up to zero though one that is above zero is among them.
     * Then they cannot all be so. {@code 1} is always one of them.
     */
    private static boolean cancel(Collection<Fact> all) {
        List<Fact> facts = new ArrayList<>(new LinkedHashSet<>(all));
        facts.add(new Fact(Words.ONE, true));
        if (facts.stream().anyMatch(f -> f.strict() && f.over().isZero())) {
            return true;
        }
        facts.removeIf(f -> f.over().isZero());
        // A product that is in some of them, but never with both signs, cannot cancel.
        for (boolean changed = true; changed;) {
            Map<Words.Term, Integer> signs = new HashMap<>();
            facts.forEach(f -> f.over().terms().forEach((t, c) -> signs.merge(t, c.signum() > 0 ? 1 : 2, (a, b) -> a | b)));
            changed = facts.removeIf(f -> f.over().terms().keySet().stream().anyMatch(t -> signs.get(t) != 3));
        }
        return facts.stream().anyMatch(Fact::strict) && fits(facts);
    }

    /** By the simplex method, exactly, always taking the first column and row that will do, so that it ends. */
    private static boolean fits(List<Fact> facts) {
        Map<Words.Term, Integer> rows = new HashMap<>();
        facts.forEach(f -> f.over().terms().keySet().forEach(t -> rows.putIfAbsent(t, rows.size())));
        int n = facts.size();
        int m = rows.size() + 1;
        // The last row says that what is above zero is taken once in all, and one more below them is what is still missing.
        Rational[][] table = new Rational[m + 1][n + 1];
        for (Rational[] row : table) {
            java.util.Arrays.fill(row, Rational.ZERO);
        }
        for (int j = 0; j < n; j++) {
            int column = j;
            facts.get(j).over().terms().forEach((t, c) -> table[rows.get(t)][column] = c);
            table[m - 1][j] = facts.get(j).strict() ? Rational.ONE : Rational.ZERO;
        }
        table[m - 1][n] = Rational.ONE;
        for (int j = 0; j <= n; j++) {
            for (int i = 0; i < m; i++) {
                table[m][j] = table[m][j].plus(table[i][j]);
            }
        }
        int[] basis = new int[m];
        for (int i = 0; i < m; i++) {
            basis[i] = n + i;
        }
        for (int turn = 0; !table[m][n].isZero(); turn++) {
            if (turn > MAX_TURNS) {
                throw new Algebra.TooLarge("there is too much to compare");
            }
            int in = 0;
            while (in < n && table[m][in].signum() <= 0) {
                in++;
            }
            if (in == n) {
                return false;
            }
            int out = -1;
            Rational least = null;
            for (int i = 0; i < m; i++) {
                if (table[i][in].signum() > 0) {
                    Rational r = table[i][n].over(table[i][in]);
                    int c = least == null ? -1 : r.compareTo(least);
                    if (c < 0 || c == 0 && basis[i] < basis[out]) {
                        out = i;
                        least = r;
                    }
                }
            }
            // What is missing cannot fall for ever, so there is always a row.
            Rational by = table[out][in];
            for (int j = 0; j <= n; j++) {
                table[out][j] = table[out][j].over(by);
            }
            for (int i = 0; i <= m; i++) {
                Rational c = table[i][in];
                if (i != out && !c.isZero()) {
                    for (int j = 0; j <= n; j++) {
                        if (!table[out][j].isZero()) {
                            table[i][j] = table[i][j].minus(table[out][j].times(c));
                        }
                    }
                }
            }
            basis[out] = in;
        }
        return true;
    }
}
