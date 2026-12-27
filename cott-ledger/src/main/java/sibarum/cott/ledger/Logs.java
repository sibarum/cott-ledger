package sibarum.cott.ledger;

import java.math.BigInteger;
import java.util.List;

/** Bounds on logarithms of whole numbers. They decide only which side of zero a sum is on, once it is known not to be zero. */
final class Logs {

    private static final int MOST_BITS = 1 << 14;

    /** {@code times * log(base)}. */
    record Term(BigInteger times, BigInteger base) {}

    private record Bound(BigInteger value, BigInteger error) {}

    private Logs() {}

    /** The sign of the sum, or 0 if it could not be told. The sum must not be zero. */
    static int sign(List<Term> terms) {
        int size = terms.stream().mapToInt(t -> t.times().bitLength()).max().orElse(0);
        for (int bits = 64; bits <= MOST_BITS; bits *= 2) {
            BigInteger value = BigInteger.ZERO;
            BigInteger error = BigInteger.ZERO;
            for (Term t : terms) {
                Bound b = log(t.base(), bits + size);
                value = value.add(t.times().multiply(b.value()));
                error = error.add(t.times().abs().multiply(b.error()));
            }
            if (value.abs().compareTo(error) > 0) {
                return value.signum();
            }
        }
        return 0;
    }

    /** {@code log(n) * 2^bits}, from {@code n = 2^k * m} with {@code 1 <= m < 2}. */
    private static Bound log(BigInteger n, int bits) {
        int k = n.bitLength() - 1;
        BigInteger power = BigInteger.ONE.shiftLeft(k);
        Bound two = series(BigInteger.ONE, BigInteger.valueOf(3), bits);
        Bound rest = series(n.subtract(power), n.add(power), bits);
        BigInteger times = BigInteger.valueOf(k);
        return new Bound(two.value().multiply(times).add(rest.value()), two.error().multiply(times).add(rest.error()));
    }

    /**
     * {@code log((1 + z) / (1 - z)) = 2 * (z + z^3/3 + ...)} for {@code z = top / bottom}, at most a third. Rounding down
     * loses under three units a term, and the terms left out are under one unit in all.
     */
    private static Bound series(BigInteger top, BigInteger bottom, int bits) {
        BigInteger power = top.shiftLeft(bits).divide(bottom);
        BigInteger topSquared = top.multiply(top);
        BigInteger bottomSquared = bottom.multiply(bottom);
        BigInteger sum = BigInteger.ZERO;
        long terms = 0;
        while (power.signum() > 0) {
            sum = sum.add(power.divide(BigInteger.valueOf(2 * terms + 1)));
            power = power.multiply(topSquared).divide(bottomSquared);
            terms++;
        }
        return new Bound(sum.shiftLeft(1), BigInteger.valueOf(8 * terms + 8));
    }
}
