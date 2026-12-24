package socketforge.records;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import socketforge.players.Player;
import socketforge.protocol.Messages;
import socketforge.protocol.Request;
import socketforge.protocol.Role;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.function.Predicate;

/** The messages about saved games (`protocol/saved.json`), and who may see which. */
public final class SavedGameMessages {
    private static final int BOARDS = 20;

    private final SavedGames saved;
    /** Whether someone's lobby is playing. They see no saved games then, since those show hands and decks. */
    private final Predicate<Player> plays;

    public SavedGameMessages(SavedGames saved, Predicate<Player> plays) { this.saved = saved; this.plays = plays; }

    public void register(Messages messages) {
        messages.on("listSavedGames", Role.PLAYER, r -> look(r, () -> {
            JsonObject m = answer("savedGames");
            m.add("games", saved.list(id -> maySee(r, id)));
            r.reply(m);
        }));
        messages.on("getSavedGame", Role.PLAYER, r -> lookAt(r, id -> {
            JsonObject m = answer("savedGame"), game = saved.get(id);
            m.add("info", game.get("info"));
            m.add("log", game.get("log"));
            r.reply(m);
        }));
        messages.on("getBoards", Role.PLAYER, r -> lookAt(r, id -> {
            int from = r.message.get("from").getAsInt();
            JsonArray boards = saved.boards(id, from, r.message.has("count") ? r.message.get("count").getAsInt() : BOARDS);
            JsonObject m = answer("boards");
            m.addProperty("game", id);
            m.addProperty("from", from);
            m.add("boards", boards);
            r.reply(m);
        }));
        messages.on("deleteSavedGame", Role.ADMIN, r -> r.on(saved.thread, () -> withGame(r, saved::delete)));
    }

    private interface Work { void with(String id) throws IOException; }

    private void lookAt(Request r, Work work) { look(r, () -> withGame(r, work)); }

    private void look(Request r, Runnable work) {
        if (plays.test(r.from.player)) r.error("Saved games show hands and decks. You can see them when your lobby is done playing.", "lobbyPlaying");
        else r.on(saved.thread, work);
    }

    private void withGame(Request r, Work work) {
        String id = r.message.get("game").getAsString();
        if (!saved.has(id) || !maySee(r, id)) { r.error("There is no saved game with that id.", "noGame"); return; }
        try { work.with(id); }
        catch (IOException e) { throw new UncheckedIOException(e); }
    }

    private boolean maySee(Request r, String id) { return r.admin() || saved.played(r.from.player.id, id); }

    private static JsonObject answer(String type) {
        JsonObject m = new JsonObject();
        m.addProperty("type", type);
        return m;
    }
}
