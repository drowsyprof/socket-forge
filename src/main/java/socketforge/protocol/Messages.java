package socketforge.protocol;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import io.netty.channel.Channel;
import socketforge.forge.ForgeLoading;
import socketforge.game.Tables;
import socketforge.lobby.Lobbies;
import socketforge.players.Connection;
import socketforge.players.Players;
import socketforge.players.Wire;

import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Takes each message to what handles it, after checking it against the protocol's files and
 * checking that its sender may send it. Each feature registers its own messages (its `register`),
 * so this class names none of them but hello.
 *
 * <p>While Forge is loading only a hello is answered. Every other message is held, and handled in its
 * turn once Forge has loaded, so no handler has to ask whether Forge is there.
 */
public final class Messages {
    /** The version of the protocol in `protocol/`. Raise it when a client made for the old one would stop working. */
    public static final int PROTOCOL = 1;

    public interface Handler { void handle(Request r); }

    private final Players players;
    private final Tables tables;
    private final Lobbies lobbies;
    private final Hello hello;
    private final ForgeLoading loading;
    private final Schema schema = Schema.get();
    private final Map<String, Role> roles = schema.clientMessages();
    private final Map<String, Handler> handlers = new ConcurrentHashMap<>();

    public Messages(Players players, Tables tables, Lobbies lobbies, Hello hello, ForgeLoading loading) {
        this.players = players;
        this.tables = tables;
        this.lobbies = lobbies;
        this.hello = hello;
        this.loading = loading;
    }

    /**
     * Has messages of this type handled so. The role has to be the one the protocol's files give, so
     * that who may send a message can be read both here and there, and never differs.
     */
    public void on(String type, Role role, Handler h) {
        Role described = roles.get(type);
        if (described == null) throw new IllegalStateException("protocol/ doesn't describe the message " + type + ".");
        if (described != role) throw new IllegalStateException("protocol/ says " + type + " is for " + described + ", not " + role + ".");
        if (handlers.putIfAbsent(type, h) != null) throw new IllegalStateException("Two handlers for the message " + type + ".");
    }

    public void on(Collection<String> types, Role role, Handler h) { for (String t : types) on(t, role, h); }

    /** The types with a handler, for tests. */
    public Set<String> types() { return new TreeSet<>(handlers.keySet()); }

    /** A message from a connection's socket. */
    public void received(Channel ch, String text) {
        JsonObject m;
        try { m = JsonParser.parseString(text).getAsJsonObject(); }
        catch (JsonParseException | IllegalStateException e) { refuse(ch, null, "badMessage", "A message has to be a JSON object."); return; }
        String type = Json.text(m, "type");
        Connection c = players.of(ch);
        if (c != null && !c.keepsPace()) {
            refuse(ch, m, "tooFast", "You are sending messages too fast.");
            ch.close();
            return;
        }
        // Before anything else, so a client made for another version hears that, not what it got wrong in this one.
        if ("hello".equals(type) && !hello.speaksOurs(ch, m)) return;
        Schema.Problem p = schema.client(m);
        if (p != null) { refuse(ch, m, type != null && !roles.containsKey(type) ? "unknownMessage" : "badMessage", p.toString()); return; }
        if (c == null) {
            if (type.equals("hello")) hello.enter(ch, m);
            else refuse(ch, m, "badMessage", "Say `hello` first.");
            return;
        }
        if (type.equals("hello")) { refuse(ch, m, "badMessage", "You have said `hello` already."); return; }
        if (c.held == 0 && loading.done()) { handle(c, m); return; }
        // While some are held, later ones wait behind them.
        c.held++;
        loading.whenDone(() -> ch.eventLoop().execute(() -> {
            c.held--;
            if (players.of(ch) == c) handle(c, m);
        }));
    }

    /** Has a message from someone who is in handled, when they may send it. */
    private void handle(Connection c, JsonObject m) {
        Channel ch = c.channel;
        String type = Json.text(m, "type");
        Role role = roles.get(type);
        if (role == Role.ADMIN && !c.player.admin) { refuse(ch, m, "notAllowed", "Only the admin of this server can do that."); return; }
        if (role == Role.EXTENSION && c.player.extension == null) { refuse(ch, m, "notAllowed", "Only an extension's program can do that."); return; }
        if (role == Role.LEADER && !lobbies.leads(c.player)) {
            if (lobbies.in(c.player)) refuse(ch, m, "notAllowed", "Only the leader of your lobby can do that.");
            else refuse(ch, m, "noLobby", "You aren't in a lobby.");
            return;
        }
        Request r = new Request(c, tables.seatOf(c), m);
        try { handlers.get(type).handle(r); }
        catch (RuntimeException | LinkageError e) { r.broke(e); }
        r.handled();
    }

    private static void refuse(Channel ch, JsonObject m, String code, String why) {
        JsonObject e = Json.error(why, code);
        JsonElement ref = m == null ? null : m.get("ref");
        if (ref != null) e.add("ref", ref);
        Wire.send(ch, e);
    }
}
