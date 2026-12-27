package sibarum.cott.ledger;

/** What an entry comes to when every opened pair is taken as given. */
sealed interface Meaning {

    record Exact(Form form) implements Meaning {}

    /** No value satisfies the entry. */
    record Nothing() implements Meaning {}

    /** Every value satisfies it, as with {@code 0/0}. */
    record Anything() implements Meaning {}

    /** Not worked out, which is not a claim about the entry. */
    record Unsettled(String why) implements Meaning {}
}
