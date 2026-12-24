package socketforge.game;

import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import socketforge.play.WebGuiGame;
import socketforge.players.Connection;
import socketforge.players.Player;
import socketforge.players.Players;
import socketforge.players.Session;

import java.util.List;

/**
 * The server's tables, and who sits where (docs/multi-table.md). The main table is always there.
 * Others open for games and matches of their own, and close after them.
 */
public final class Tables {
    private final Players players;

    public Tables(Players players) { this.players = players; }

    /** The main table first, then the others that are open. */
    private final List<Table> tables = new java.util.concurrent.CopyOnWriteArrayList<>();

    /** The main table, id 0, where the admin plays Forge's own modes. */
    public final Table main = addTable(new Table(Table.MAIN));

    private Table addTable(Table t) { tables.add(t); return t; }

    private final java.util.concurrent.atomic.AtomicInteger tableIds = new java.util.concurrent.atomic.AtomicInteger(Table.MAIN);

    /** A new table, for a match played beside the main table's game. */
    public Table open() {
        return addTable(new Table(tableIds.incrementAndGet()));
    }

    /** A table by id, or null. */
    public Table get(int id) {
        for (Table t : tables) if (t.id == id) return t;
        return null;
    }

    /**
     * Closes a table whose game is over. Anyone still at it stands up.
     */
    public void close(Table t) {
        if (t == null || t.isMain()) return;
        tables.remove(t);
        for (Session s : t.sessions) for (Player p : players.at(s)) sit(p, null);
    }

    /** The main table's session for a seat, made the first time it's used. */
    public Session session(int seat) { return main.session(seat); }

    /** The seat a connection's player is on, or their own session while they have none. */
    public Session seatOf(Connection c) {
        Session s = c.player.at;
        return s == null ? c.player.home : s;
    }

    /** The current game's view for a session's seat, or null when no person plays that seat. */
    public WebGuiGame gameFor(Session s) {
        return s.table == null ? null : s.table.gameFor(s.seat);
    }

    // ---------- Players and their seats ----------

    /** A connection came in: to the seat its player had, or the main table's first seat for the admin. */
    public synchronized void arrived(Connection c) {
        Session at = c.player.at;
        if (at != null && !tables.contains(at.table)) at = null;
        if (at == null && c.player.admin) at = main.session(0);
        c.player.at = at;
        settle(c, at);
        if (at != null) sendSeats(at.table);
    }

    /** A connection closed. Its player keeps their seat, for when they come back. */
    public synchronized void closed(Connection c) {
        Session s = seatOf(c);
        s.detach(c);
        if (s.table != null) sendSeats(s.table);
    }

    /** Moves a player, with all their connections, to a seat, or off their seat when it is null. */
    public synchronized void sit(Player p, Session where) {
        Session before = p.at;
        if (before == where) return;
        List<Connection> theirs = players.connections().stream().filter(c -> c.player == p).toList();
        for (Connection c : theirs) seatOf(c).detach(c);
        p.at = where;
        for (Connection c : theirs) settle(c, where);
        if (before != null) sendSeats(before.table);
        if (where != null && (before == null || before.table != where.table)) sendSeats(where.table);
    }

    /** Tells a connection its seat, then sends it what the seat keeps (the state, the prompt, open questions). */
    private void settle(Connection c, Session at) {
        c.send(seatedMessage(at));
        if (at == null) { c.player.home.attach(c); return; }
        prefer(c.player, at);
        at.attach(c);
        WebGuiGame game = gameFor(at);
        if (game != null) game.markDirty();
    }

    /** Has a seat play as this player likes to. */
    public void prefer(Player p, Session at) {
        at.personal = p.personal;
        WebGuiGame game = gameFor(at);
        if (game != null) game.setPersonal(p.personal);
    }

    /** The `seated` message: the table and seat a connection is at now, or nulls when it has none. */
    private static JsonObject seatedMessage(Session s) {
        JsonObject m = new JsonObject();
        m.addProperty("type", "seated");
        m.add("table", s == null ? JsonNull.INSTANCE : new com.google.gson.JsonPrimitive(s.table.id));
        m.add("seat", s == null ? JsonNull.INSTANCE : new com.google.gson.JsonPrimitive(s.seat));
        return m;
    }

    // ---------- What the seats are told ----------

    /** Tells every seat at the main table who sits where and which seats have a connection. */
    public void sendSeats() { sendSeats(main); }

    /** Tells every seat at a table who sits where and which seats have a connection. */
    public void sendSeats(Table t) {
        SeatPlan p = t.plan;
        if (p == null) return;
        JsonObject m = seatsMessage(t, p);
        t.sendAll(m);
        JsonObject event = m.deepCopy();
        event.remove("key");
        event.addProperty("type", "tableSeats");
        event.addProperty("table", t.id);
        players.sendEvents(event);
    }

    /** A new game at a table (the `gameStarted` event), with its seats as `seats` lists them. */
    void gameStarted(Table t, SeatPlan p) {
        JsonObject m = new JsonObject();
        m.addProperty("type", "gameStarted");
        m.addProperty("table", t.id);
        m.add("seats", p.toJson(i -> t.session(i).connected(), t.deckNames).get("seats"));
        players.sendEvents(m);
    }

    private JsonObject seatsMessage(Table t, SeatPlan p) {
        return p.toJson(i -> t.session(i).connected(), t.deckNames);
    }
}
