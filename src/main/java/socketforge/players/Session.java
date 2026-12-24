package socketforge.players;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import socketforge.game.Table;
import socketforge.play.Personal;
import socketforge.protocol.Json;
import socketforge.records.GameId;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;

/**
 * The connections for one seat. Every connection on the seat (browser tabs, a program) sees
 * it: messages go to all of them, and any of them can act. A connection that joins (or a tab that
 * reloads) gets the latest state, prompt and open questions again.
 */
public final class Session {
    private final Set<Connection> connections = new CopyOnWriteArraySet<>();
    private final List<JsonObject> replay = new ArrayList<>();
    /** The table this session is a seat of, or null for a player's own session (Player.home) and in tests. */
    public final Table table;
    /** Its place in the table's list of seats. */
    public final int seat;
    /**
     * How the person on the seat likes to play, kept here for the seat's next games: a client sends
     * it once, which can be before a game's view of the seat exists.
     */
    public volatile Personal personal = Personal.DEFAULT;

    public Session(int seat) { this(null, seat); }

    public Session(Table table, int seat) { this.table = table; this.seat = seat; }

    /** Tells every connection on this seat that something it asked for failed. */
    public void error(String message, String code) { send(Json.error(message, code)); }

    public synchronized void attach(Connection c) {
        if (!connections.add(c)) return;
        for (JsonObject m : replay) c.send(m);
    }

    public synchronized void detach(Connection c) { connections.remove(c); }

    /** Whether anyone is on the seat now. */
    public boolean connected() { return !connections.isEmpty(); }

    /** The game this seat is in now (Games.replace); messages from an earlier one are dropped. */
    private int game;
    public synchronized void setGame(int gameNo) { game = gameNo; }

    /**
     * Sends a message to every connection on the seat. Messages with a "key" are kept and resent on
     * reconnect, newest per key. A message from a game another has replaced goes nowhere: Forge can
     * finish an old game after the new one started, and its end would otherwise be kept and shown
     * with the new game.
     */
    public void send(JsonObject msg) { send(msg, null, null); }

    /** As send, for an answer: the connection that asked gets the message with the `ref` of its request. */
    public synchronized void send(JsonObject msg, Connection asker, JsonElement ref) {
        if (msg.has("game") && GameId.number(msg.get("game").getAsString()) < game) return;
        if (msg.has("key")) {
            String key = msg.get("key").getAsString();
            replay.removeIf(m -> m.get("key").getAsString().equals(key));
            replay.add(msg);
        }
        for (Connection c : connections) if (c != asker || ref == null) c.send(msg);
        if (asker == null || ref == null) return;
        JsonObject answer = msg.deepCopy();
        answer.add("ref", ref);
        asker.send(answer);
    }

    /** The kept message with this key, or null (for tests). */
    synchronized JsonObject kept(String key) {
        for (JsonObject m : replay) if (m.get("key").getAsString().equals(key)) return m;
        return null;
    }

    public synchronized void forget(String key) {
        replay.removeIf(m -> m.get("key").getAsString().equals(key));
    }

    public synchronized void forgetPrefix(String prefix) {
        replay.removeIf(m -> m.get("key").getAsString().startsWith(prefix));
    }
}
