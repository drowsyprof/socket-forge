package socketforge.protocol;

import com.google.gson.JsonObject;
import io.netty.channel.Channel;
import socketforge.extensions.Programs;
import socketforge.game.Tables;
import socketforge.lobby.LobbyPrograms;
import socketforge.lobby.Lobbies;
import socketforge.net.FilesToken;
import socketforge.players.Connection;
import socketforge.players.Door;
import socketforge.players.Players;
import socketforge.players.Session;
import socketforge.players.Wire;

import java.net.InetSocketAddress;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** A connection's hello: checks the version of the protocol it speaks, lets it in and welcomes it. */
public final class Hello {
    private final Players players;
    private final Tables tables;
    private final Lobbies lobbies;
    private final Programs programs;
    private final LobbyPrograms lobbyPrograms;
    private final FilesToken files;
    /** The welcome's fields about the server itself (ServerInfo). */
    private final Supplier<JsonObject> server;
    /** Told of each connection that wants every table's events. */
    private final Consumer<Connection> listener;

    public Hello(Players players, Tables tables, Lobbies lobbies, Programs programs, LobbyPrograms lobbyPrograms, FilesToken files, Supplier<JsonObject> server, Consumer<Connection> listener) {
        this.players = players;
        this.tables = tables;
        this.lobbies = lobbies;
        this.programs = programs;
        this.lobbyPrograms = lobbyPrograms;
        this.files = files;
        this.server = server;
        this.listener = listener;
    }

    /** Whether a hello names our protocol's version. Tells the connection when it doesn't. */
    boolean speaksOurs(Channel ch, JsonObject m) {
        String v = Json.text(m, "protocol");
        if (String.valueOf(Messages.PROTOCOL).equals(v)) return true;
        JsonObject e = Json.error("This server speaks version " + Messages.PROTOCOL + " of the protocol" + (v == null ? "." : ", and your app version " + v + "."), "protocol");
        e.addProperty("protocol", Messages.PROTOCOL);
        if (m.has("ref")) e.add("ref", m.get("ref"));
        Wire.send(ch, e);
        return false;
    }

    /** Lets the connection in and welcomes it, or says why not and closes it. */
    void enter(Channel ch, JsonObject m) {
        Connection c;
        try { c = players.enter(ch, address(ch), m); }
        catch (Door.Refused e) {
            JsonObject o = Json.error(e.getMessage(), e.code);
            if (e.wait > 0) o.addProperty("wait", e.wait);
            if (m.has("ref")) o.add("ref", m.get("ref"));
            Wire.send(ch, o);
            ch.close();
            return;
        }
        if (c.player.extension != null) { program(c, m); return; }
        JsonObject w = welcome(c);
        if (m.has("ref")) w.add("ref", m.get("ref"));
        c.send(w);
        tables.arrived(c);
        lobbies.arrived(c);
        players.sendAdmin(players.toJson());
        if (c.events) listener.accept(c);
    }

    /** An extension's program: on one seat of a game, or here for all its modes' games. */
    private void program(Connection c, JsonObject m) {
        JsonObject w = welcome(c);
        w.addProperty("extension", c.player.extension);
        if (m.has("ref")) w.add("ref", m.get("ref"));
        if (m.has("extensionSeat")) {
            JsonObject s = m.getAsJsonObject("extensionSeat");
            Session at = lobbyPrograms.seat(c.player.extension, s.get("game").getAsString(), s.get("seat").getAsInt());
            if (at == null) {
                JsonObject e = Json.error("Your extension's program plays no such seat.", "noGame");
                if (m.has("ref")) e.add("ref", m.get("ref"));
                c.send(e);
                c.channel.close();
                return;
            }
            c.player.at = at;
            c.send(w);
            tables.arrived(c);
            return;
        }
        c.send(w);
        programs.arrived(c);
        lobbyPrograms.arrived(c.player.extension);
    }

    private static String address(Channel ch) {
        return ch.remoteAddress() instanceof InetSocketAddress a && a.getAddress() != null ? a.getAddress().getHostAddress() : "";
    }

    private JsonObject welcome(Connection c) {
        JsonObject w = server.get();
        w.addProperty("type", "welcome");
        w.addProperty("protocol", Messages.PROTOCOL);
        w.add("player", c.player.toJson());
        w.addProperty("playerKey", players.keyOf(c.player));
        w.addProperty("admin", c.player.admin);
        if (c.player.admin && players.peerOn()) w.addProperty("peer", true);
        w.addProperty("canCreateLobbies", lobbies.mayCreate(c.player));
        if (files.needed()) w.addProperty("filesToken", files.value);
        return w;
    }
}
