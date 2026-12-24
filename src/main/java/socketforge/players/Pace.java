package socketforge.players;

/** How fast one connection may send: `burst` messages at once, then `perSecond` for as long as it likes. */
final class Pace {
    private final double burst, perSecond;
    private double left;
    private long at;

    Pace(int burst, int perSecond, long now) { this.burst = burst; this.perSecond = perSecond; this.left = burst; this.at = now; }

    /** Counts a message sent at this time, in milliseconds. False when it is one too many. */
    synchronized boolean allows(long now) {
        left = Math.min(burst, left + (now - at) / 1000.0 * perSecond);
        at = now;
        if (left < 1) return false;
        left--;
        return true;
    }
}
