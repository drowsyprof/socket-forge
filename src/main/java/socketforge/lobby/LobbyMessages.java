package socketforge.lobby;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import socketforge.decks.IllegalDeck;
import socketforge.players.Player;
import socketforge.protocol.Messages;
import socketforge.protocol.Request;
import socketforge.protocol.Role;

import java.util.function.Supplier;

/** The messages about lobbies and chat. */
public final class LobbyMessages {
    private final Lobbies lobbies;
    private final LobbyGames games;

    public LobbyMessages(Lobbies lobbies, LobbyGames games) { this.lobbies = lobbies; this.games = games; }

    public void register(Messages messages) {
        messages.on("listLobbies", Role.PLAYER, r -> r.reply(lobbies.list(r.from.player.admin)));
        messages.on("createLobby", Role.PLAYER, r -> run(r, "setupFailed", () -> r.reply(lobbies.create(r.from.player, r.message))));
        messages.on("joinLobby", Role.PLAYER, r -> run(r, "failed", () -> r.reply(lobbies.join(r.from.player, r.message))));
        messages.on("leaveLobby", Role.PLAYER, r -> run(r, "failed", () -> lobbies.leave(r.from.player)));
        messages.on("takeSeat", Role.PLAYER, r -> run(r, "failed", () ->
            lobbies.takeSeat(r.from.player, r.message.get("seat").isJsonNull() ? null : r.message.get("seat").getAsInt())));
        messages.on("chooseDeck", Role.PLAYER, r -> deck(r, () -> lobbies.chooseDeck(r.from.player, r.message.get("deck"), text(r.message, "vanguard"))));
        messages.on("ready", Role.PLAYER, r -> run(r, "failed", () -> lobbies.ready(r.from.player, r.message.get("ready").getAsBoolean())));
        messages.on("pickCard", Role.PLAYER, r -> run(r, "failed", () ->
            lobbies.pick(r.from.player, r.message.get("round").getAsInt(), r.message.get("pick").getAsInt(), r.message.get("index").getAsInt())));
        messages.on("chat", Role.PLAYER, r -> run(r, "failed", () -> lobbies.chat(r.from.player, r.message.get("text").getAsString())));

        messages.on("changeLobby", Role.LEADER, r -> run(r, "setupFailed", () -> lobbies.change(r.from.player, r.message)));
        messages.on("changeSeat", Role.LEADER, r -> deck(r, () -> lobbies.changeSeat(r.from.player, r.message)));
        messages.on("removePlayer", Role.LEADER, r -> run(r, "failed", () -> lobbies.removePlayer(r.from.player, r.message.get("player").getAsString())));
        messages.on("startGame", Role.LEADER, r -> play(r, () -> lobbies.start(r.from.player)));
        messages.on("draftedDecks", Role.LEADER, r -> run(r, "failed", () -> r.reply(lobbies.draftedDecks(r.from.player))));
        messages.on("nextGame", Role.LEADER, r -> play(r, () -> lobbies.next(r.from.player)));
        messages.on("endGame", Role.LEADER, r -> run(r, "failed", () -> lobbies.end(r.from.player)));

        messages.on("listTournaments", Role.ADMIN, r -> r.reply(savedTournaments()));
        messages.on("resumeTournament", Role.ADMIN, r -> run(r, "setupFailed", () -> r.reply(lobbies.resume(r.from.player, r.message.get("tournament").getAsString()))));
        messages.on("deleteTournament", Role.ADMIN, r -> run(r, "failed", () -> {
            lobbies.deleteTournament(r.message.get("tournament").getAsString());
            r.reply(savedTournaments());
        }));

        messages.on("closeLobby", Role.ADMIN, r -> run(r, "failed", () -> lobbies.closeLobby(r.message.get("lobby").getAsString())));
    }

    private JsonObject savedTournaments() {
        JsonArray list = new JsonArray();
        for (String id : lobbies.tournaments.ids()) {
            JsonObject t = lobbies.tournaments.get(id);
            if (t != null) list.add(TournamentActivity.listed(id, t));
        }
        JsonObject m = new JsonObject();
        m.addProperty("type", "savedTournaments");
        m.add("tournaments", list);
        return m;
    }

    /** Takes a deck. When an extension's program checks it, that is done on another thread, as it can take a while. */
    private void deck(Request r, Runnable work) {
        if (lobbies.hasDecksChecked(r.from.player)) r.onOwnThread(() -> run(r, "deckFailed", work));
        else run(r, "deckFailed", work);
    }

    private static String text(JsonObject m, String field) { return m.has(field) && !m.get(field).isJsonNull() ? m.get(field).getAsString() : null; }

    /** Checks at once whether a game can start, then starts it on the setup thread. */
    private void play(Request r, Supplier<Runnable> game) {
        run(r, "setupFailed", () -> {
            Runnable work = game.get();
            r.on(games::onSetupThread, () -> run(r, "setupFailed", work));
        });
    }

    /** @param otherwise the code when Forge says what is wrong, and the lobby doesn't */
    static void run(Request r, String otherwise, Runnable work) {
        try { work.run(); }
        catch (LobbyProblem e) { r.error(e.getMessage(), e.code); }
        catch (IllegalDeck e) { r.error(e.getMessage(), "illegalDeck"); }
        catch (IllegalArgumentException e) { r.error(e.getMessage(), otherwise); }
    }
}
