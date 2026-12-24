package socketforge.players;

import socketforge.config.Secrets;
import socketforge.config.Settings;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * Decides who may connect, from the secrets in a hello: the admin key, the password or the join
 * code. Where a connection comes from never makes it the admin's, since any website open on this
 * computer and every peer-to-peer guest arrive from this computer too.
 */
public final class Door {
    /** What a hello showed. Each may be null. */
    public record Shown(String adminKey, String password, String code) { }

    /** A connection isn't let in. `wait` is how many seconds until it may try again, or 0. */
    public static final class Refused extends Exception {
        public final String code;
        public final int wait;
        Refused(String code, String message, int wait) { super(message); this.code = code; this.wait = wait; }
    }

    /** Wrong secrets from one address, and when it may try again. */
    private record Tries(int wrong, long until) { }

    private static final int LONGEST_WAIT = 60, REMEMBERED = 1000;

    private final Settings settings;
    private final String adminKey;
    private final LongSupplier clock;
    /** By address, oldest first. */
    private final Map<String, Tries> tries = new LinkedHashMap<>();
    /** The join code while peer to peer is on, else null. */
    private volatile String joinCode;

    /** @param clock the time in milliseconds */
    public Door(Settings settings, String adminKey, LongSupplier clock) {
        this.settings = settings;
        this.adminKey = adminKey;
        this.clock = clock;
    }

    /** Lets a connection in and says whether it is the admin's, or throws. */
    synchronized boolean enter(Shown shown, String address) throws Refused {
        // The right admin key always works: no one else's wrong tries can lock the admin out.
        if (Secrets.same(shown.adminKey, adminKey)) { tries.remove(address); return true; }
        Tries t = tries.get(address);
        long left = t == null ? 0 : t.until - clock.getAsLong();
        if (left > 0) throw new Refused("tooManyTries", "Too many wrong tries. Wait a moment, then try again.", (int) Math.ceil(left / 1000.0));
        if (shown.adminKey != null) throw wrong(address, "That isn't this server's admin key.");
        if (shown.code != null) {
            String code = joinCode;
            if (code == null || !Secrets.same(Secrets.plainCode(shown.code), Secrets.plainCode(code))) throw wrong(address, "That join code doesn't work. It may be from an earlier session.");
        } else if (settings.needsSecret()) {
            if (shown.password == null) throw new Refused("notAllowed", "This server needs a password.", 0);
            if (!Secrets.same(shown.password, settings.now().password())) throw wrong(address, "Wrong password.");
        }
        tries.remove(address);
        return false;
    }

    /** Counts a wrong try. The wait doubles with each: 1, 2, 4 seconds, up to a minute. */
    synchronized Refused wrong(String address, String message) {
        Tries before = tries.remove(address);
        int n = before == null ? 1 : before.wrong + 1;
        int wait = n > 6 ? LONGEST_WAIT : 1 << n - 1;
        tries.put(address, new Tries(n, clock.getAsLong() + wait * 1000L));
        if (tries.size() > REMEMBERED) tries.remove(tries.keySet().iterator().next());
        return new Refused("notAllowed", message, wait);
    }

    /** The join code, or null while peer to peer is off. */
    public String joinCode() { return joinCode; }

    /** Turns peer to peer on or off. Turning it on keeps the code there is, unless a new one is asked for. */
    public synchronized void peer(boolean on, boolean newCode) {
        if (!on) joinCode = null;
        else if (joinCode == null || newCode) joinCode = Secrets.joinCode();
    }
}
