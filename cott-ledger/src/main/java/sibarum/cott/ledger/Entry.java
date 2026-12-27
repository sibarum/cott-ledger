package sibarum.cott.ledger;

import java.math.BigInteger;

/**
 * One line of the ledger, kept as written. An entry says how a value is asked for and never what it is. The numbers in
 * it are the ids of other entries.
 */
public sealed interface Entry {

    /** A whole number to start from. */
    record Whole(BigInteger value) implements Entry {}

    /** Both sides are known: {@code left op right}. */
    record Closed(Op op, int left, int right) implements Entry {}

    /** The closing and one side are known: the entry {@code x} with {@code x op side = total}. */
    record Completed(Op op, int total, int side) implements Entry {}

/**
 * A number acting on a value. Acting by a whole number is that many of the value joined by {@code join}, so with
 * {@link Op#ADD} this is {@code number * value}, and with {@link Op#MUL} it is {@code value ^ number}.
 */
record Acted(Op join, int number, int value) implements Entry {}

/**
 * Both closings are known: one side of a pair. {@code pair} is the id of the side written first, so the two sides of
     * a pair carry the same one.
     */
    record Opened(int sum, int product, int pair, boolean first) implements Entry {}

    /** Whatever equals its own definition, which may mention it. See {@link Ledger#define}. */
    record Unknown() implements Entry {}
}
