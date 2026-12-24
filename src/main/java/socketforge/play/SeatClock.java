package socketforge.play;

/**
 * Counts one seat's time against its limits. Its caller says what the seat decides now (any object
 * that is another one for another decision, or null), the turn and the time. No Forge objects.
 */
final class SeatClock {
    private final long decisionMs, turnMs;
    private Object decision;
    private int turn = -1;
    /** When this decision began, since when it hasn't been added to `spent`, and this turn's time before then. */
    private long began, counted, spent;

    SeatClock(TimeLimits limits) {
        decisionMs = limits.decision() * 1000L;
        turnMs = limits.turn() * 1000L;
    }

    /** The milliseconds left for this decision, by the limit that ends first: 0 once it is overdue, null without a decision or a limit. */
    synchronized Long left(Object decision, int turn, long now) {
        if (turn != this.turn) { this.turn = turn; spent = 0; counted = now; }
        if (decision != this.decision) {
            if (this.decision != null) spent += now - counted;
            this.decision = decision;
            began = counted = now;
        }
        if (decision == null || decisionMs == 0 && turnMs == 0) return null;
        long left = Long.MAX_VALUE;
        if (decisionMs > 0) left = decisionMs - (now - began);
        if (turnMs > 0) left = Math.min(left, turnMs - spent - (now - counted));
        return Math.max(0, left);
    }
}
