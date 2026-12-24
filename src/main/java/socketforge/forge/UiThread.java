package socketforge.forge;

/**
 * Forge's UI thread: ours (HeadlessGui), or that of the Forge front end this server runs inside (Adventure).
 */
public final class UiThread {
    private UiThread() { }

    /** Runs work on Forge's UI thread. It has to be short: every table shares the thread. */
    public static void post(Runnable r) {
        forge.gui.GuiBase.getInterface().invokeInEdtLater(r);
    }
}
