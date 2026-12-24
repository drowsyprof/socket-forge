package socketforge.game;

import com.google.gson.JsonObject;
import forge.game.player.RegisteredPlayer;
import forge.gamemodes.match.HostedMatch;
import socketforge.play.WebGuiGame;
import socketforge.players.Session;
import socketforge.records.SavedGames;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * One table of the host: the game played at it, its seats and their connections (docs/multi-table.md).
 * The main table, id 0, plays every mode the host had before tables; the app's matches open more, one per
 * match it plays at once. Game numbers are one count for the whole host (Games.number).
 */
public final class Table {
    /** The main table's id. */
    public static final int MAIN = 0;

    public final int id;
    /** A session per seat, made the first time a seat is used. */
    public final List<Session> sessions = new CopyOnWriteArrayList<>();
    /** The current game's GUI for each connection's seat (and the first seat's watching view). */
    public volatile WebGuiGame[] games = new WebGuiGame[0];
    /** The seats of the game being played; matchPlan, the seats its match started with (continueMatch). */
    public volatile SeatPlan plan, matchPlan;
    public volatile HostedMatch match;
    public volatile RegisteredPlayer[] registered = new RegisteredPlayer[0];
    /** The current game's deck names, by seat, for the seats message. */
    public volatile String[] deckNames;
    /** The pictures, music and variants of the game played here (the main table's are MatchArt's own). */
    public final MatchArt.Art art;
    /** The id of the last game started here. */
    public volatile String lastGameId;
    /** The game being saved, or null when none is. */
    public volatile SavedGames.Recording recording;

    /** The match of several games played here, for its next game; null when the last start wasn't one. */
    public volatile MatchRun run;

    /** What an extension's program does with this table's game, or null. */
    public volatile GameHooks hooks;

    /** Run when a game failed as Forge started it (Games.startFailed), or null. */
    public volatile Runnable whenStartFails;

    public Table(int id) {
        this.id = id;
        this.art = id == MAIN ? MatchArt.MAIN : new MatchArt.Art();
    }

    /** The session for a seat, made the first time it's used. */
    public Session session(int seat) {
        synchronized (sessions) {
            while (sessions.size() <= seat) sessions.add(new Session(this, sessions.size()));
            return sessions.get(seat);
        }
    }

    /** The current game's GUI for a seat, or null when the seat isn't a connection's seat in it. */
    WebGuiGame gameFor(int seat) {
        WebGuiGame[] g = games;
        return seat >= 0 && seat < g.length ? g[seat] : null;
    }

    /** Each seat's player id in the game (`board.players`), by seat, or an empty list before Forge has made the game. */
    public List<Integer> playerIds() {
        HostedMatch m = match;
        RegisteredPlayer[] seats = registered;
        forge.game.Game g = m == null ? null : m.getGame();
        List<Integer> out = new ArrayList<>();
        if (g != null) for (RegisteredPlayer s : seats) for (forge.game.player.Player p : g.getRegisteredPlayers()) if (p.getRegisteredPlayer() == s) out.add(p.getId());
        return out.size() == seats.length ? out : List.of();
    }

    /** Every session at this table, for messages about the whole table. */
    public void sendAll(JsonObject m) {
        for (Session s : sessions) s.send(m.deepCopy());
    }

    public boolean isMain() { return id == MAIN; }
}
