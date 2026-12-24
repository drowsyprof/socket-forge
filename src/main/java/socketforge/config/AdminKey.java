package socketforge.config;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;

/**
 * The key that proves a connection belongs to whoever runs this server. It is in a file of its own,
 * not in config.json, so the settings can be shared in a bug report.
 */
public final class AdminKey {
    public static final String FILE = "admin.key";

    private AdminKey() { }

    /** The key in this folder, made the first time. */
    public static String in(Path folder) throws IOException {
        Path file = folder.resolve(FILE);
        if (!Files.exists(file)) make(file);
        String key = Files.readString(file).trim();
        if (key.length() < 20) throw new IOException(file + " doesn't hold a key. Delete it, and Socket Forge makes a new one.");
        return key;
    }

    private static void make(Path file) throws IOException {
        Files.createDirectories(file.getParent());
        try {
            // Only this user may read it. On Windows the user's data folder already sees to that.
            if (Files.getFileStore(file.getParent()).supportsFileAttributeView("posix"))
                Files.createFile(file, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
            else Files.createFile(file);
            Files.writeString(file, Secrets.key() + "\n", StandardOpenOption.WRITE);
        } catch (FileAlreadyExistsException e) { /* another Socket Forge started at the same moment: use its key */ }
    }
}
