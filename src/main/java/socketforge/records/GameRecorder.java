package socketforge.records;

import com.google.gson.JsonObject;
import forge.deck.Deck;
import forge.game.GameType;
import forge.game.GameView;
import socketforge.Host;
import socketforge.game.MatchSetup;
import socketforge.game.SeatPlan;
import socketforge.game.Table;
import socketforge.game.Variants;
import socketforge.play.ViewJson;
import socketforge.play.WebGuiGame;
import socketforge.players.Players;

import java.util.ArrayList;
import java.util.List;

/**
 * Records each game for SavedGames, from Forge: its seats, decks and mode as it starts, its boards with
 * every card shown, its sideboarded decks, and its result and Forge's game log at the end.
 */
public final class GameRecorder {
    private final Host host;
    private final Players players;
    private final SavedGames saved;

    public GameRecorder(Host host, Players players, SavedGames saved) { this.host = host; this.players = players; this.saved = saved; }

    /** The game at a table was cut off before its end (a failed start). */
    public void abandoned(Table t) {
        SavedGames.Recording r = t.recording;
        t.recording = null;
        if (r != null) r.abandon();
    }

    /** A seat's deck as it is played, after sideboarding between a match's games. */
    public void seatCards(Table t, int seat, Deck d) {
        SavedGames.Recording r = t.recording;
        if (r != null) r.cards(seat, deckList(d));
    }

    private List<String> whoIsAt(Table t) { return t.sessions.stream().flatMap(s -> players.at(s).stream()).map(p -> p.id).toList(); }

    /** The game's id, as its views' messages have it. A game nobody views has no messages but these. */
    private static String gameId(int gameNo, WebGuiGame[] guis) {
        for (WebGuiGame g : guis) if (g != null) return g.gameId();
        return GameId.of(gameNo, 0);
    }

    /**
     * Starts a game's record: its seats, decks and mode now, its boards as the first GUI sends them, with
     * every card shown, and its result and log at the end. Returns its id.
     */
    public String startRecording(Table t, SeatPlan seats, String[] deckNames, List<Deck> decks, MatchSetup how, int gameNo, WebGuiGame[] guis) {
        String id = gameId(gameNo, guis);
        JsonObject info = new JsonObject();
        info.addProperty("game", id);
        GameType type = how.commanderType();
        info.addProperty("mode", type == null ? "constructed" : type.name().toLowerCase());
        if (how.format() != null) info.addProperty("format", how.format().code());
        if (how.variants().contains(GameType.TwoHeadedGiant)) info.addProperty("twoHeadedGiant", true);
        JsonObject puzzle = t.art.puzzle();
        if (puzzle != null) {
            JsonObject p = new JsonObject();
            p.add("id", puzzle.get("id"));
            p.add("name", puzzle.get("name"));
            info.add("puzzle", p);
        }
        com.google.gson.JsonArray variantCodes = new com.google.gson.JsonArray();
        for (GameType v : how.variants()) { String c = Variants.code(v.name()); if (c != null) variantCodes.add(c); }
        if (!variantCodes.isEmpty()) info.add("variants", variantCodes);
        JsonObject seatList = seats.toJson(i -> false, deckNames);
        com.google.gson.JsonArray list = seatList.getAsJsonArray("seats");
        for (com.google.gson.JsonElement e : list) e.getAsJsonObject().remove("connected");
        if (how.teams() != null) for (int i = 0; i < list.size(); i++) list.get(i).getAsJsonObject().addProperty("team", how.teams()[i]);
        // Each seat's deck list, by section (Main, Commander...), for whoever looks at the game.
        for (int i = 0; i < list.size() && i < decks.size(); i++) list.get(i).getAsJsonObject().add("cards", deckList(decks.get(i)));
        info.add("seats", list);
        SavedGames.Recording recording = saved.start(info);
        t.recording = recording;
        if (recording != null) recording.playedBy(whoIsAt(t));
        // One view is enough: the saved boards show every card, whichever seat's view they came from.
        for (WebGuiGame g : guis) {
            if (g == null) continue;
            g.setRecording(new WebGuiGame.Recording() {
                @Override public void state(GameView view) {
                    if (recording == null && t.hooks == null) return;
                    JsonObject game = ViewJson.game(view, ViewJson.Viewer.all(t.art), x -> null, t.art);
                    // The newest few log lines say what just happened; the whole log is saved at the end.
                    com.google.gson.JsonArray log = savedLog(view), recent = new com.google.gson.JsonArray();
                    for (int k = Math.max(0, log.size() - 6); k < log.size(); k++) recent.add(log.get(k));
                    game.add("log", recent);
                    game.addProperty("logLength", log.size());
                    if (recording != null) recording.board(game);
                    if (t.hooks != null) t.hooks.board(game);
                }
                @Override public void finished(GameView view) {
                    if (t.recording == recording) t.recording = null;
                    if (recording != null) {
                        // Whoever came to watch meanwhile, too.
                        recording.playedBy(whoIsAt(t));
                        recording.finish(result(view), savedLog(view));
                    }
                    host.gameFinished(gameNo, seats.get(0).name(), view);
                }
            });
            break;
        }
        return id;
    }

    /**
     * A deck's cards by section, for the saved game: {"Main": [{"name", "set", "count"}], ...}.
     * Sections with no cards are left out.
     */
    static JsonObject deckList(Deck deck) {
        JsonObject out = new JsonObject();
        for (var section : deck) {
            com.google.gson.JsonArray cards = new com.google.gson.JsonArray();
            for (var entry : section.getValue()) {
                JsonObject c = new JsonObject();
                c.addProperty("name", entry.getKey().getName());
                c.addProperty("set", entry.getKey().getEdition());
                c.addProperty("count", entry.getValue());
                cards.add(c);
            }
            if (!cards.isEmpty()) out.add(section.getKey().name(), cards);
        }
        return out;
    }

    /** A finished game's result for the saved game: who won, a draw, the winning team, the turn. */
    private static JsonObject result(GameView g) {
        JsonObject r = new JsonObject();
        r.addProperty("winner", g.getWinningPlayerName());
        r.addProperty("turn", g.getTurn());
        try {
            forge.game.GameOutcome o = g.getOutcome();
            if (o != null) {
                r.addProperty("draw", o.isDraw());
                if (g.getWinningTeam() >= 0) r.addProperty("winningTeam", g.getWinningTeam());
            }
        } catch (RuntimeException e) { /* the outcome isn't readable: the winner's name is enough */ }
        return r;
    }

    /**
     * The log lines a saved game keeps: Forge's log at its default verbosity (Medium, which leaves out
     * phases, mana and information lines), without its turn lines, since the boards have the turns. Oldest first. Depends on GameLog.getLogEntriesForTypes returning newest first.
     */
    private static final java.util.Set<forge.game.GameLogEntryType> SAVED_LOG = savedLogTypes();
    private static java.util.Set<forge.game.GameLogEntryType> savedLogTypes() {
        java.util.Set<forge.game.GameLogEntryType> t = java.util.EnumSet.copyOf(forge.game.GameLogVerbosity.MEDIUM.getIncludedTypes());
        t.remove(forge.game.GameLogEntryType.TURN);
        return t;
    }
    private static com.google.gson.JsonArray savedLog(GameView g) {
        com.google.gson.JsonArray out = new com.google.gson.JsonArray();
        if (g.getGameLog() == null) return out;
        java.util.List<forge.game.GameLogEntry> entries = new ArrayList<>(g.getGameLog().getLogEntriesForTypes(SAVED_LOG));
        java.util.Collections.reverse(entries);
        for (forge.game.GameLogEntry e : entries) out.add(e.message());
        return out;
    }
}
