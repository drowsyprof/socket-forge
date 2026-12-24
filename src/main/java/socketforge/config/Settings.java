package socketforge.config;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/** The server's settings while it runs, and the file they are kept in. */
public final class Settings {
    public static final String FILE = "config.json";

    private final Path file;
    /** The settings the server started with: the port and network it is really on. */
    private final Config started;
    private volatile Config now;

    private Settings(Path file, Config config) { this.file = file; this.started = config; this.now = config; }

    /** The settings in this folder. The file is made with the defaults the first time, so there is something to edit. */
    public static Settings in(Path folder) throws IOException {
        Path file = folder.resolve(FILE);
        if (!Files.exists(file)) {
            Settings s = new Settings(file, Config.DEFAULT);
            s.save(Config.DEFAULT);
            return s;
        }
        try { return new Settings(file, Config.DEFAULT.with(JsonParser.parseString(Files.readString(file)).getAsJsonObject())); }
        catch (IllegalArgumentException e) { throw new IOException(file + ": " + e.getMessage(), e); }
        catch (RuntimeException e) { throw new IOException(file + " isn't valid JSON: " + e.getMessage(), e); }
    }

    /** Settings with no file, for tests and for Adventure's process. */
    public static Settings of(Config config) { return new Settings(null, config); }

    /** The folder of the settings, which is the server's own, or null without a file. */
    public Path folder() { return file == null ? null : file.getParent(); }

    public Config now() { return now; }

    /** Whether other computers can reach the server. It was decided when the server started. */
    public boolean onNetwork() { return started.listen() == Config.Listen.NETWORK; }

    /** The folder of web files to serve, or null: SOCKET_FORGE_FRONTEND if set, by the program that started the server, else the setting's. */
    public String frontend() {
        String set = System.getenv("SOCKET_FORGE_FRONTEND");
        return set != null ? set : now().frontend();
    }

    /** The port to listen on: PORT if set, for running a second server, else the settings'. */
    public int port() {
        String set = System.getenv("PORT");
        return set == null || set.isBlank() ? started.port() : Integer.parseInt(set.trim());
    }

    /** Whether a player has to give the password or a join code to connect. */
    public boolean needsSecret() { return onNetwork() && now.access() != Config.Access.OPEN; }

    /** Changes some settings and saves them. Throws IllegalArgumentException for a wrong one, and then changes none. */
    public synchronized void change(JsonObject changes) throws IOException {
        Config next = now.with(changes);
        save(next);
        now = next;
    }

    /** The settings that were changed but need the server to start again. */
    public List<String> waitForRestart() {
        List<String> out = new ArrayList<>();
        if (now.listen() != started.listen()) out.add("listen");
        if (now.port() != started.port()) out.add("port");
        return out;
    }

    private void save(Config c) throws IOException {
        if (file == null) return;
        Files.createDirectories(file.getParent());
        // Written beside it and moved over, so a crash can't leave half a file.
        Path next = file.resolveSibling(FILE + ".new");
        Files.writeString(next, new GsonBuilder().setPrettyPrinting().serializeNulls().disableHtmlEscaping().create().toJson(c.toJson()) + "\n");
        Files.move(next, file, StandardCopyOption.REPLACE_EXISTING);
    }
}
