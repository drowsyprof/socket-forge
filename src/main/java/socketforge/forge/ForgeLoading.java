package socketforge.forge;

import java.util.ArrayList;
import java.util.List;

/**
 * Whether Forge has loaded, and the work that waits until it has. Loading takes many seconds, so the
 * server listens and welcomes people meanwhile, and answers what needs Forge afterwards. No Forge objects.
 */
public final class ForgeLoading {
    /** What waits, the oldest first. Null once Forge has loaded. */
    private List<Runnable> waiting = new ArrayList<>();

    /** For a server that doesn't wait: tests, and Adventure's, where Adventure loads Forge itself. */
    public static ForgeLoading over() {
        ForgeLoading l = new ForgeLoading();
        l.finished();
        return l;
    }

    public synchronized boolean done() { return waiting == null; }

    /** Runs this once Forge has loaded, or now when it has. It has to be short, as handing work to another thread is. */
    public void whenDone(Runnable work) {
        synchronized (this) {
            if (waiting != null) { waiting.add(work); return; }
        }
        work.run();
    }

    /** Forge has loaded, and everything is ready that needs it. */
    public void finished() {
        List<Runnable> now;
        synchronized (this) {
            now = waiting;
            waiting = null;
        }
        if (now != null) now.forEach(Runnable::run);
    }
}
