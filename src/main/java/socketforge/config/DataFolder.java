package socketforge.config;

import java.nio.file.Path;
import java.util.Locale;

/** Socket Forge's own folder: its settings file and admin key. Forge's saves and decks stay in Forge's own folders. */
public final class DataFolder {
    private static final String NAME = "Socket Forge";

    private DataFolder() { }

    /** SOCKET_FORGE_DATA if set, else where this platform keeps an app's data. */
    public static Path path() {
        String set = System.getenv("SOCKET_FORGE_DATA");
        if (set != null && !set.isBlank()) return Path.of(set);
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        Path home = Path.of(System.getProperty("user.home"));
        if (os.contains("win")) return Path.of(System.getenv().getOrDefault("APPDATA", home.toString()), NAME);
        if (os.contains("mac")) return home.resolve("Library/Application Support").resolve(NAME);
        return Path.of(System.getenv().getOrDefault("XDG_DATA_HOME", home.resolve(".local/share").toString()), "socket-forge");
    }
}
