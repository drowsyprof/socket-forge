package socketforge.players;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.netty.channel.Channel;
import socketforge.config.Secrets;
import socketforge.config.Settings;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.UnaryOperator;

/**
 * Everyone who has connected since the server started, and the connections open now. Players are
 * remembered by their key until the server stops, as games are.
 */
public final class Players {
    /** How many players without a connection are remembered. Past that, the ones who came first are forgotten. */
    private static final int REMEMBERED = 1000;

    private final Settings settings;
    private final Door door;
    /** By id, in the order they came. */
    private final Map<String, Player> players = new LinkedHashMap<>();
    private final Map<Channel, Connection> connections = new ConcurrentHashMap<>();
    private int count, programs;
    /** The extension that a key for its program belongs to, or null (Programs). */
    private final UnaryOperator<String> extensions;

    public Players(Settings settings, Door door, UnaryOperator<String> extensions) { this.settings = settings; this.door = door; this.extensions = extensions; }

    /** Whether peer to peer is on (Door). */
    public boolean peerOn() { return door.joinCode() != null; }

    /** Lets a connection in with its hello, as a new player or the one its player key names. */
    public synchronized Connection enter(Channel ch, String address, JsonObject hello) throws Door.Refused {
        if (hello.has("extensionKey")) return enterProgram(ch, address, text(hello, "extensionKey"));
        boolean admin = door.enter(new Door.Shown(text(hello, "adminKey"), text(hello, "password"), text(hello, "code")), address);
        Player p = known(text(hello, "playerKey"), admin);
        if (p != null && p.banned) throw new Door.Refused("banned", "The admin of this server has banned you.", 0);
        if (!admin && connections.values().stream().filter(c -> !c.player.admin && c.player.extension == null).count() >= settings.now().limits().connections())
            throw new Door.Refused("full", "This server is full.", 0);
        if (p == null) {
            p = new Player("p" + ++count, Secrets.key(), admin, "Player " + count);
            players.put(p.id, p);
            forgetOldest();
        }
        p.profile(hello);
        boolean events = admin && hello.has("supports") && hello.getAsJsonArray("supports").contains(new com.google.gson.JsonPrimitive("events"));
        Connection c = new Connection(ch, p, events, System.currentTimeMillis());
        connections.put(ch, c);
        return c;
    }

    /** An extension's program. It is no player: it isn't listed, counted or remembered. */
    private Connection enterProgram(Channel ch, String address, String key) throws Door.Refused {
        String extension = extensions.apply(key);
        if (extension == null) throw door.wrong(address, "No extension of this server has that key.");
        Connection c = new Connection(ch, new Player("x" + ++programs, key, false, extension, extension), false, System.currentTimeMillis());
        connections.put(ch, c);
        return c;
    }

    private static String text(JsonObject m, String name) { return m.has(name) ? m.get(name).getAsString() : null; }

    /** The player a key belongs to, or null. The admin's key is needed for the admin's player, whatever player key is shown. */
    private Player known(String key, boolean admin) {
        if (key != null) for (Player p : players.values()) if (Secrets.same(p.key, key) && p.admin == admin) return p;
        return null;
    }

    private void forgetOldest() {
        if (players.size() <= REMEMBERED) return;
        // A banned player is kept: their key has to stay refused.
        players.values().stream().filter(p -> !p.banned && !here(p)).findFirst().ifPresent(p -> players.remove(p.id));
    }

    /** A connection closed. Returns it, or null when it never got in. */
    public Connection closed(Channel ch) { return connections.remove(ch); }

    /** An open connection that has said hello, or null. */
    public Connection of(Channel ch) { return connections.get(ch); }

    public Collection<Connection> connections() { return List.copyOf(connections.values()); }

    /** Whether a player has a connection open. */
    public boolean here(Player p) { return connections.values().stream().anyMatch(c -> c.player == p); }

    public synchronized Player get(String id) { return players.get(id); }

    /** The players on a seat, whether or not they are connected now. */
    public synchronized List<Player> at(Session seat) { return players.values().stream().filter(p -> p.at == seat).toList(); }

    /** Closes a player's connections. With `ban`, their key is refused from now on. */
    public synchronized void remove(Player p, boolean ban) {
        if (ban) p.banned = true;
        JsonObject m = new JsonObject();
        m.addProperty("type", "error");
        m.addProperty("code", ban ? "banned" : "kicked");
        m.addProperty("message", ban ? "The admin of this server has banned you." : "The admin of this server has removed you.");
        for (Connection c : connections()) if (c.player == p) { c.send(m); c.channel.close(); }
    }

    /** Sends to each of a player's connections. */
    public void send(Player p, JsonObject m) { for (Connection c : connections()) if (c.player == p) c.send(m); }

    /** Sends to each of the admin's connections. */
    public void sendAdmin(JsonObject m) { for (Connection c : connections()) if (c.player.admin) c.send(m); }

    /** Sends to the connections that asked for every table's events. */
    public void sendEvents(JsonObject m) { for (Connection c : connections()) if (c.events) c.send(m); }

    /** The `players` message: everyone here, and everyone banned. For the admin. */
    public synchronized JsonObject toJson() {
        JsonArray list = new JsonArray();
        List<Player> all = new ArrayList<>(players.values());
        for (Player p : all) {
            boolean here = here(p);
            if (!here && !p.banned) continue;
            JsonObject o = p.toJson();
            o.addProperty("here", here);
            if (p.admin) o.addProperty("admin", true);
            if (p.banned) o.addProperty("banned", true);
            list.add(o);
        }
        JsonObject m = new JsonObject();
        m.addProperty("type", "players");
        m.add("players", list);
        return m;
    }

    /** The key to give a player in their welcome. */
    public String keyOf(Player p) { return p.key; }
}
