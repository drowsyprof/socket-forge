package socketforge.tournaments;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.TreeMap;
import java.util.concurrent.Executor;
import java.util.function.LongSupplier;

/**
 * The tournaments that aren't played to the end, each in a file of its own. What is in one is
 * TournamentActivity's business. A file that can't be read or written is left out, and the log says why.
 */
public final class SavedTournaments {
    /** How many are kept. The ones saved longest ago go first. */
    static final int KEPT = 20;
    private static final String ENDING = ".json";

    private final Path folder;
    private final LongSupplier clock;
    /** The thread that writes the files, so that nobody waits for the disk. */
    private final Executor thread;
    /** By id. Ids sort by when a tournament started. */
    private final TreeMap<String, JsonObject> saved = new TreeMap<>();

    /** @param folder where they are, or null to keep them only while the server runs */
    public SavedTournaments(Path folder, LongSupplier clock, Executor thread) {
        this.folder = folder;
        this.clock = clock;
        this.thread = thread;
        if (folder == null || !Files.isDirectory(folder)) return;
        try (DirectoryStream<Path> files = Files.newDirectoryStream(folder, "*" + ENDING)) {
            for (Path f : files) {
                String name = f.getFileName().toString();
                try { saved.put(name.substring(0, name.length() - ENDING.length()), JsonParser.parseString(Files.readString(f)).getAsJsonObject()); }
                catch (IOException | RuntimeException e) { System.err.println("Could not read the saved tournament in " + f + ": " + e); }
            }
        } catch (IOException e) { System.err.println("Could not read the saved tournaments: " + e); }
    }

    /** An id for a new tournament. */
    public synchronized String newId() {
        long at = clock.getAsLong();
        while (saved.containsKey(Long.toString(at))) at++;
        return Long.toString(at);
    }

    /** Saves a tournament, in place of what was saved of it before. */
    public synchronized void save(String id, JsonObject tournament) {
        tournament.addProperty("saved", clock.getAsLong());
        saved.put(id, tournament);
        String text = tournament.toString();
        work(id, () -> {
            Files.createDirectories(folder);
            Path part = folder.resolve(id + ".part");
            Files.writeString(part, text);
            Files.move(part, file(id), StandardCopyOption.REPLACE_EXISTING);
        });
        while (saved.size() > KEPT) delete(Collections.min(saved.keySet(), java.util.Comparator.comparingLong(x -> saved.get(x).get("saved").getAsLong())));
    }

    public synchronized void delete(String id) {
        if (saved.remove(id) != null) work(id, () -> Files.deleteIfExists(file(id)));
    }

    /** A saved tournament, or null. */
    public synchronized JsonObject get(String id) { return saved.containsKey(id) ? saved.get(id).deepCopy() : null; }

    /** Their ids, the one saved last first. */
    public synchronized List<String> ids() {
        List<String> ids = new ArrayList<>(saved.keySet());
        ids.sort(java.util.Comparator.comparingLong(x -> -saved.get(x).get("saved").getAsLong()));
        return ids;
    }

    private Path file(String id) { return folder.resolve(id + ENDING); }

    private interface Work { void run() throws IOException; }

    private void work(String id, Work w) {
        if (folder == null) return;
        thread.execute(() -> {
            try { w.run(); }
            catch (IOException e) { System.err.println("Could not save the tournament " + id + ": " + e); }
        });
    }
}
