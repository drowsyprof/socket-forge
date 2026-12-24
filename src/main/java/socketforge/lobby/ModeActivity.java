package socketforge.lobby;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import socketforge.extensions.AddedCard;
import socketforge.extensions.ExtensionMode;
import socketforge.extensions.Manifest;
import socketforge.game.GameHooks;
import socketforge.game.Table;
import socketforge.lobby.Lobby.Member;
import socketforge.lobby.Lobby.Seat;
import socketforge.lobby.Lobby.State;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/**
 * The games of a mode whose extension has a program. It asks the program what to do at each step that
 * the manifest's `uses` names: whether the decks and the lobby will do, how the seats start, what to
 * change before the first turn, and whether another game follows. protocol/programs.json has the
 * questions.
 *
 * <p>Nothing waits for an answer while it holds the lobbies' lock or a thread that others need. Only a
 * game's own thread waits, before its first turn.
 */
final class ModeActivity extends MatchActivity {
    /** How long a program may take to answer. Before the first turn, how long until the players are told what they wait for. */
    static final long PATIENCE = 30_000;

    final Manifest by;
    private final ExtensionMode mode;
    /** The leader's choices, with the cards of the decks among them. */
    private final JsonObject options;
    /** Which game of the series this is, from 1. */
    private int number = 1;
    /** The game's seats as the program knows them (`gameSeat`). */
    private JsonArray seats;
    /** The question the program has now, or null, and since when it hasn't been waiting for a player. */
    private CompletableFuture<JsonObject> question;
    private long askedAt;
    /** Whether the game stands still for the answer. */
    private boolean paused;
    /** The seats the program plays. */
    private final Set<Integer> programSeats = new HashSet<>();

    ModeActivity(Lobbies lobbies, Lobby lobby, Member starter, Manifest by) {
        super(lobbies, lobby, starter);
        this.by = by;
        mode = lobby.mode;
        options = lobby.setup.has("options") ? lobby.setup.getAsJsonObject("options").deepCopy() : new JsonObject();
        lobby.notes.clear();
        lobby.status = null;
        lobby.kept = null;
        seats = plainSeats();
    }

    private boolean uses(String ability) { return by.uses().contains(ability); }

    // ---------- Asking ----------

    /** Under the lock. `then` runs under it too, unless the activity is over by that time. */
    private void ask(String type, JsonObject m, Consumer<JsonObject> then) {
        m.addProperty("type", type);
        askedAt = lobbies.clock.getAsLong();
        CompletableFuture<JsonObject> q = question = lobbies.programs.ask(by.id(), m);
        q.thenAccept(answer -> now(() -> {
            question = null;
            try { then.accept(answer); }
            catch (LobbyProblem | IllegalArgumentException e) { fail(e.getMessage()); }
        }));
    }

    /** What every question about this lobby has. */
    private JsonObject about() {
        JsonObject m = new JsonObject();
        m.addProperty("lobby", lobby.id);
        m.addProperty("mode", mode.id());
        m.add("options", options.deepCopy());
        m.addProperty("number", number);
        if (lobby.kept != null) m.add("data", lobby.kept.deepCopy());
        return m;
    }

    /** A player answered a question of the program's, so it has its time again. */
    void playerAnswered() { askedAt = lobbies.clock.getAsLong(); }

    @Override void tick() {
        if (question == null || lobby.notes.asking() || lobbies.clock.getAsLong() - askedAt < PATIENCE) return;
        if (!paused) { fail("The extension " + by.name() + " doesn't answer."); return; }
        if (lobby.waitsFor != null) return;
        lobby.waitsFor = "The game waits for the extension " + by.name() + ". Its leader can end the game.";
        lobbies.send(lobby);
    }

    // ---------- Getting a game ready ----------

    @Override void begin() {
        lobbies.checkBans(lobby, setup);
        for (var e : options.entrySet())
            if (mode.isDeck(e.getKey())) e.setValue(lobbies.games.cards(e.getValue(), true));
        now(() -> {
            // Getting ready can take a while, so everyone sees that it has begun.
            lobbies.send(lobby);
            checkDecks(0);
        });
    }

    /** Asks about each seat's deck, one after another, then about the lobby. */
    private void checkDecks(int seat) {
        JsonArray list = setup.getAsJsonArray("seats");
        boolean checks = uses("checkDeck") && !(setup.has("allowIllegal") && lobby.setup.has("allowIllegal") && lobby.setup.get("allowIllegal").getAsBoolean());
        for (int i = seat; checks && i < list.size(); i++) {
            JsonObject s = list.get(i).getAsJsonObject();
            JsonObject cards = s.has("deck") ? lobbies.games.cards(s.get("deck"), true) : null;
            if (cards == null) continue;
            int next = i + 1;
            ask("askDeck", LobbyPrograms.askDeck(mode, options, cards), a -> {
                if (!a.get("ok").getAsBoolean()) throw new LobbyProblem("illegalDeck", s.get("name").getAsString() + "'s deck isn't legal for " + mode.name() + ". " + message(a, ""));
                checkDecks(next);
            });
            return;
        }
        checkLobby();
    }

    private static String message(JsonObject answer, String otherwise) { return answer.has("message") ? answer.get("message").getAsString() : otherwise; }

    private void checkLobby() {
        if (!uses("checkLobby")) { prepare(); return; }
        JsonObject m = about();
        m.add("seats", seats.deepCopy());
        ask("askLobby", m, a -> {
            if (!a.get("ok").getAsBoolean()) throw new LobbyProblem("notReady", message(a, mode.name() + " can't be played like this."));
            prepare();
        });
    }

    private void prepare() {
        programSeats.clear();
        seats = plainSeats();
        if (!uses("prepareGame")) { startWith(setup.deepCopy(), List.of()); return; }
        JsonObject m = about();
        m.add("seats", seats.deepCopy());
        JsonArray decks = new JsonArray();
        for (JsonElement s : setup.getAsJsonArray("seats")) decks.add(s.getAsJsonObject().get("deck").deepCopy());
        m.add("decks", decks);
        ask("askPrepare", m, a -> {
            PreparedGame ready = PreparedGame.of(setup, seats, a, by);
            seats = ready.seats();
            programSeats.addAll(ready.programSeats());
            startWith(ready.game(), ready.cards());
        });
    }

    /** The seats as the lobby has them, without the program's. */
    private JsonArray plainSeats() {
        JsonArray out = new JsonArray();
        JsonArray list = setup.getAsJsonArray("seats");
        for (int i = 0; i < lobby.seats.size(); i++) {
            Seat s = lobby.seats.get(i);
            if (s.gameSeat == null) continue;
            JsonObject o = new JsonObject(), start = list.get(s.gameSeat).getAsJsonObject();
            o.addProperty("seat", s.gameSeat);
            o.addProperty("lobbySeat", i);
            o.addProperty("name", start.has("name") ? start.get("name").getAsString() : "Forge");
            if (s.member != null) o.addProperty("player", s.member.player.id);
            o.addProperty("playedBy", s.member != null ? "player" : "ai");
            out.add(o);
        }
        return out;
    }

    private void startWith(JsonObject game, List<AddedCard> cards) {
        lobbies.games.onSetupThread(() -> {
            try { play(game, cards, hooks); }
            catch (LobbyProblem | IllegalArgumentException e) { now(() -> fail(e.getMessage())); }
            catch (RuntimeException e) {
                System.err.println("A game of " + mode.name() + " couldn't be started:");
                e.printStackTrace();
                now(() -> fail("Something went wrong in Socket Forge. Its log has the details."));
            }
        });
    }

    // ---------- While it is played ----------

    @Override void started() { lobbies.programs.tell(by.id(), gameJson()); }

    /** The `modeGame` message, or null while no game is being played. */
    JsonObject gameJson() {
        if (table == null || lobby.state != State.PLAYING || lobby.game == null) return null;
        JsonObject m = about();
        m.addProperty("type", "modeGame");
        m.addProperty("game", lobby.game);
        m.add("seats", seats.deepCopy());
        return m;
    }

    /** Whether the program plays a seat of the game being played. */
    boolean programPlays(int seat) { return programSeats.contains(seat); }

    Table table() { return table; }

    private final GameHooks hooks = new GameHooks() {
        @Override public void firstTurn() {
            if (!uses("beforeFirstTurn")) return;
            CompletableFuture<JsonObject> q;
            synchronized (lobbies) {
                if (!lobbies.does(lobby, ModeActivity.this)) return;
                JsonObject m = new JsonObject();
                m.addProperty("type", "askFirstTurn");
                m.addProperty("lobby", lobby.id);
                m.addProperty("game", lobby.game);
                askedAt = lobbies.clock.getAsLong();
                paused = true;
                q = question = lobbies.programs.ask(by.id(), m);
            }
            try { q.get(); }
            catch (Exception e) { return; }
            now(() -> {
                question = null;
                paused = false;
                if (lobby.waitsFor == null) return;
                lobby.waitsFor = null;
                lobbies.send(lobby);
            });
        }

        @Override public void board(JsonObject board) {
            if (!uses("watchGame")) return;
            JsonObject m = new JsonObject();
            m.addProperty("type", "watchedGame");
            m.addProperty("lobby", lobby.id);
            Table t = table;
            if (t == null) return;
            m.addProperty("game", t.lastGameId);
            JsonArray ids = new JsonArray();
            for (int id : t.playerIds()) ids.add(id);
            // Forge hasn't made the game's players yet.
            if (ids.isEmpty()) return;
            m.add("players", ids);
            m.add("board", board);
            lobbies.programs.tell(by.id(), m);
        }
    };

    @Override void over(LobbyGames.Over how) {
        if (!uses("series")) { super.over(how); return; }
        JsonObject m = new JsonObject();
        m.addProperty("lobby", lobby.id);
        m.addProperty("game", lobby.game);
        JsonArray winners = new JsonArray();
        lobbies.games.winners(table).forEach(winners::add);
        m.add("winners", winners);
        ask("askGameOver", m, a -> {
            if (a.get("goesOn").getAsBoolean() && !broken) pause();
            else lobbies.done(lobby);
        });
    }

    @Override Runnable next() {
        if (!uses("series")) return super.next();
        if (lobby.state != State.BETWEEN) throw new LobbyProblem("noGame", "There is no next game in this match.");
        lobbies.nobodyPlaysAlone(lobby);
        lobby.state = State.PLAYING;
        number++;
        return () -> now(() -> {
            lobbies.send(lobby);
            prepare();
        });
    }

    @Override void handTo(Seat s, Member to) {
        if (question != null && !paused) throw new LobbyProblem("lobbyPlaying", "The game is starting or ending. Try again in a moment.");
        if (s.member != null && lobby.notes.asking(s.member.player)) throw new LobbyProblem("notReady", s.member.player.name() + " has a question to answer first.");
        lobbies.checkShows(lobby, to);
        Member from = s.member;
        super.handTo(s, to);
        lobby.notes.move(from.player, to.player);
        for (Member m : List.of(from, to)) lobbies.tell(m.player, lobby.notes.toJson(lobby.id, m.player));
        for (JsonElement e : seats) if (e.getAsJsonObject().get("seat").getAsInt() == s.gameSeat) e.getAsJsonObject().addProperty("player", to.player.id);
        if (gameJson() != null) lobbies.programs.tell(by.id(), gameJson());
    }

    @Override void left(Seat s) {
        super.left(s);
        // Nobody starts a game that someone has left.
        if (question != null && !paused && s.gameSeat != null && lobbies.does(lobby, this)) fail("Someone left as the game was starting.");
    }

    @Override void end() {
        if (question != null) {
            boolean waits = paused;
            question.cancel(false);
            question = null;
            if (!waits) { lobbies.done(lobby); return; }
        }
        super.end();
    }

    @Override void stopped() {
        if (question != null) question.cancel(false);
        question = null;
        lobby.waitsFor = null;
        lobby.notes.clearQuestions();
        JsonObject m = new JsonObject();
        m.addProperty("type", "modeEnded");
        m.addProperty("lobby", lobby.id);
        lobbies.programs.tell(by.id(), m);
    }
}
