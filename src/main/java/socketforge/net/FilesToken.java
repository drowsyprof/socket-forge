package socketforge.net;

import socketforge.config.Secrets;
import socketforge.config.Settings;

/**
 * Lets the browser fetch card pictures and lists from a server with a password. An address can end
 * up in logs and history, so it carries this token, made anew at each start, and never the password.
 */
public final class FilesToken {
    public final String value = Secrets.key();
    private final Settings settings;

    public FilesToken(Settings settings) { this.settings = settings; }

    public boolean needed() { return settings.needsSecret(); }

    boolean allows(String given) { return !needed() || Secrets.same(given, value); }
}
