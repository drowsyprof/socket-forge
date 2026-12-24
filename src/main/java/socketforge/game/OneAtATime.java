package socketforge.game;

import java.util.function.Consumer;

/**
 * A value that a whole program shares, for games that each need their own. A game puts its value in
 * place, and can keep it there for a moment: whoever needs another one waits that long. Nothing has
 * to give it back, so a game that stops halfway blocks nobody.
 */
final class OneAtATime<T> {
    private final Consumer<T> place;
    private final long keepNanos;
    private T current;
    private long until = System.nanoTime();

    /**
     * @param place puts a value in place
     * @param keepMillis how long a kept value stays
     */
    OneAtATime(Consumer<T> place, long keepMillis) {
        this.place = place;
        this.keepNanos = keepMillis * 1_000_000;
    }

    /** Puts a value in place, once nobody keeps another. */
    synchronized void put(T value, boolean keep) {
        boolean interrupted = false;
        for (long left; !value.equals(current) && (left = until - System.nanoTime()) > 0; ) {
            try { wait(left / 1_000_000, (int) (left % 1_000_000)); }
            catch (InterruptedException e) { interrupted = true; break; }
        }
        place.accept(value);
        current = value;
        if (keep) until = System.nanoTime() + keepNanos;
        if (interrupted) Thread.currentThread().interrupt();
    }
}
