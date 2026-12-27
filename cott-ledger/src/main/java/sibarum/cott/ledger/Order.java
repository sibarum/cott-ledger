package sibarum.cott.ledger;

/** How one value stands to another among the real numbers. */
public enum Order {
    LESS, SAME, GREATER;

    static Order of(int sign) {
        return sign < 0 ? LESS : sign == 0 ? SAME : GREATER;
    }
}
