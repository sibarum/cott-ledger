package sibarum.cott.ledger;

import java.util.Set;

/**
 * What has not been ruled out. One possibility left is settled. None left means nothing fits. If {@code unsettled} is
 * not null, the question could not be worked out and nothing was ruled out; it says why.
 */
public record Answer<T>(Set<T> possible, String unsettled) {

    public Answer {
        possible = Set.copyOf(possible);
    }

    static <T> Answer<T> of(Set<T> possible) {
        return new Answer<>(possible, null);
    }

    static <T> Answer<T> unsettled(Set<T> all, String why) {
        return new Answer<>(all, why);
    }

    public boolean isSettled() {
        return unsettled == null && possible.size() == 1;
    }

    public boolean nothingFits() {
        return unsettled == null && possible.isEmpty();
    }
}
