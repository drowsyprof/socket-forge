package socketforge.records;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.Executor;
import java.util.function.IntSupplier;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * The games the server has saved, each in a folder of its own: `game.json` has its `info` and `log`,
 * and `boards.jsonl.gz` a board on each line. The folder's name ends in `.part` until the game is over.
 * What goes into them comes from Forge through GameRecorder. `protocol/saved.json` describes it.
 *
 * <p>All of it happens on one thread, {@link #thread}, so that a game never waits for the disk. A
 * Recording goes there by itself. Everything else is to be called there. A game that can't be saved
 * is let go of, and the log says why.
 */
public final class SavedGames {
    private static final String GAME = "game.json", BOARDS = "boards.jsonl.gz", PART = ".part";
    /** An unfinished game this old was cut off by the server stopping. A newer one may be another server's. */
    private static final Duration LEFT_OVER = Duration.ofDays(1);

    /** The thread for everything here. */
    public final Executor thread;
    private final Path folder;
    private final IntSupplier keep;
    private final LongSupplier clock;
    /** Each game's info without its decks' cards, by id. Ids sort by when a game started. */
    private final TreeMap<String, JsonObject> games = new TreeMap<>();
    /** Who played or watched each game, by player id. Not on the disk, since players get new ids when the server restarts. */
    private final Map<String, Set<String>> players = new HashMap<>();

    /**
     * @param folder where the games are, or null to save none
     * @param keep   how many to keep
     */
    public SavedGames(Path folder, IntSupplier keep, LongSupplier clock, Executor thread) {
        this.folder = folder;
        this.keep = keep;
        this.clock = clock;
        this.thread = thread;
        if (folder != null) thread.execute(this::load);
    }

    private void load() {
        if (!Files.isDirectory(folder)) return;
        try (DirectoryStream<Path> all = Files.newDirectoryStream(folder, Files::isDirectory)) {
            for (Path game : all) {
                String name = game.getFileName().toString();
                try {
                    if (!name.endsWith(PART)) games.put(name, withoutCards(read(game).getAsJsonObject("info")));
                    else if (Files.getLastModifiedTime(game).toInstant().isBefore(Instant.ofEpochMilli(clock.getAsLong()).minus(LEFT_OVER))) remove(game);
                } catch (IOException | RuntimeException e) { System.err.println("Could not read the saved game in " + game + ": " + e); }
            }
        } catch (IOException e) { System.err.println("Could not read the saved games: " + e); }
    }

    // ---------- Saving ----------

    /** A game being saved. */
    public final class Recording {
        private final JsonObject info;
        private final Path part;
        private final Set<String> who = new HashSet<>();
        private BufferedWriter boards;
        private String last;
        private int count;
        private boolean closed;

        private Recording(JsonObject info) {
            this.info = info;
            part = folder.resolve(id() + PART);
        }

        private String id() { return info.get("game").getAsString(); }

        private void open() throws IOException {
            Files.createDirectories(part);
            boards = new BufferedWriter(new OutputStreamWriter(new GZIPOutputStream(Files.newOutputStream(part.resolve(BOARDS))), StandardCharsets.UTF_8));
        }

        /** The board has changed. One that is the same as the last isn't saved again. */
        public void board(JsonObject board) {
            work(() -> {
                String line = board.toString();
                if (line.equals(last)) return;
                last = line;
                count++;
                boards.write(line);
                boards.write('\n');
            });
        }

        /** A seat plays with other cards than the game's info said. */
        public void cards(int seat, JsonObject cards) {
            work(() -> info.getAsJsonArray("seats").get(seat).getAsJsonObject().add("cards", cards));
        }

        /** Lets these players see the game when it is over. */
        public void playedBy(Collection<String> ids) { work(() -> who.addAll(ids)); }

        /** The game is over, and is kept. */
        public void finish(JsonObject result, JsonArray log) {
            work(() -> {
                closed = true;
                boards.close();
                info.addProperty("ended", clock.getAsLong());
                info.add("result", result);
                info.addProperty("boards", count);
                JsonObject game = new JsonObject();
                game.add("info", info);
                game.add("log", log);
                Files.writeString(part.resolve(GAME), game.toString());
                Files.move(part, folder.resolve(id()));
                games.put(id(), withoutCards(info));
                players.put(id(), who);
                while (games.size() > keep.getAsInt()) delete(games.firstKey());
            });
        }

        /** The game was cut off, and isn't kept. */
        public void abandon() {
            work(() -> {
                closed = true;
                boards.close();
                remove(part);
            });
        }

        private void work(Work w) {
            thread.execute(() -> {
                if (closed) return;
                try { w.run(); }
                catch (IOException | RuntimeException e) {
                    closed = true;
                    System.err.println("Could not save the game " + id() + ": " + e);
                    try { if (boards != null) boards.close(); }
                    catch (IOException again) { /* said already */ }
                }
            });
        }
    }

    private interface Work { void run() throws IOException; }

    /**
     * Starts saving a game, or returns null when none are saved.
     *
     * @param info `savedGameInfo` as far as it is known, with the seats' cards
     */
    public Recording start(JsonObject info) {
        if (folder == null || keep.getAsInt() == 0) return null;
        info.addProperty("started", clock.getAsLong());
        Recording r = new Recording(info);
        r.work(r::open);
        return r;
    }

    // ---------- Reading ----------

    public boolean has(String id) { return games.containsKey(id); }

    /** Whether a player played or watched a game. */
    public boolean played(String player, String id) { return players.getOrDefault(id, Set.of()).contains(player); }

    /** The infos of the games that pass, the newest first. */
    public JsonArray list(Predicate<String> which) {
        JsonArray out = new JsonArray();
        games.descendingMap().forEach((id, info) -> { if (which.test(id)) out.add(info); });
        return out;
    }

    /** A game's `info` and `log`. */
    public JsonObject get(String id) throws IOException { return read(at(id)); }

    /** Some of a game's boards. The ones before them have to be read too, since they are packed together. */
    public JsonArray boards(String id, int from, int count) throws IOException {
        JsonArray out = new JsonArray();
        try (BufferedReader in = new BufferedReader(new InputStreamReader(new GZIPInputStream(Files.newInputStream(at(id).resolve(BOARDS))), StandardCharsets.UTF_8))) {
            String line;
            for (int i = 0; i < from + count && (line = in.readLine()) != null; i++) if (i >= from) out.add(JsonParser.parseString(line));
        }
        return out;
    }

    public void delete(String id) throws IOException {
        Path game = at(id);
        games.remove(id);
        players.remove(id);
        remove(game);
    }

    /** A game's folder. Only an id that is known makes a path, so no request can reach other files. */
    private Path at(String id) {
        if (!has(id)) throw new IllegalArgumentException("There is no saved game " + id + ".");
        return folder.resolve(id);
    }

    private static JsonObject read(Path game) throws IOException {
        return JsonParser.parseString(Files.readString(game.resolve(GAME))).getAsJsonObject();
    }

    /** Deletes a game's own files, and its folder when nothing else is in it. */
    private static void remove(Path game) throws IOException {
        Files.deleteIfExists(game.resolve(BOARDS));
        Files.deleteIfExists(game.resolve(GAME));
        Files.deleteIfExists(game);
    }

    private static JsonObject withoutCards(JsonObject info) {
        JsonObject o = info.deepCopy();
        for (JsonElement seat : o.getAsJsonArray("seats")) seat.getAsJsonObject().remove("cards");
        return o;
    }
}
