package socketforge.protocol;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.handler.codec.http.websocketx.TextWebSocketFrame;
import socketforge.config.Config;
import socketforge.config.Settings;
import socketforge.extensions.Extensions;
import socketforge.extensions.Programs;
import socketforge.forge.ForgeLoading;
import socketforge.game.Tables;
import socketforge.lobby.Lobbies;
import socketforge.lobby.LobbyMessages;
import socketforge.net.FilesToken;
import socketforge.players.AdminMessages;
import socketforge.players.Connection;
import socketforge.players.Door;
import socketforge.players.Players;
import socketforge.tournaments.SavedTournaments;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** The server without Forge: hello, roles, the admin's messages about people, and lobbies. */
final class TestServer {
    static final String ADMIN_KEY = "the admin key";

    final Settings settings;
    long now = 1_000_000;
    final Door door;
    final Programs programs;
    final Players players;
    final Tables tables;
    final FakeLobbyGames games;
    final Lobbies lobbies;
    final Messages messages;
    final SavedTournaments tournaments;
    final ForgeLoading loading;
    /** The types that got as far as a handler of `handleTheRest`. */
    final List<String> handled = new ArrayList<>();

    TestServer(String config) { this(config, Extensions.NONE); }

    TestServer(String config, Extensions extensions) { this(config, extensions, null); }

    /** @param saved the folder for saved tournaments, or null */
    TestServer(String config, Extensions extensions, Path saved) { this(config, extensions, saved, ForgeLoading.over()); }

    TestServer(String config, Extensions extensions, Path saved, ForgeLoading loading) {
        this.loading = loading;
        tournaments = new SavedTournaments(saved, () -> now, Runnable::run);
        settings = Settings.of(Config.DEFAULT.with(json(config)));
        door = new Door(settings, ADMIN_KEY, () -> now);
        programs = new Programs(extensions, () -> { });
        players = new Players(settings, door, programs::owner);
        tables = new Tables(players);
        games = new FakeLobbyGames(tables);
        lobbies = new Lobbies(settings, players, tables, games, extensions, programs, tournaments, () -> now);
        messages = new Messages(players, tables, lobbies, new Hello(players, tables, lobbies, programs, lobbies.programs(), new FilesToken(settings), () -> json("{'forge':'a test'}"), c -> { }), loading);
        new AdminMessages(settings, door, players, tables, lobbies, () -> { }).register(messages);
        new LobbyMessages(lobbies, games).register(messages);
        lobbies.programs().register(messages);
    }

    /** Notes every message that has no handler here yet, so tests can see which got through. */
    TestServer handleTheRest() {
        var have = messages.types();
        Schema.get().clientMessages().forEach((type, role) -> {
            if (!type.equals("hello") && !have.contains(type)) messages.on(type, role, r -> handled.add(type));
        });
        return this;
    }

    static JsonObject json(String s) { return JsonParser.parseString(s.replace('\'', '"')).getAsJsonObject(); }

    Client connect() { return new Client(); }

    /** Connects and says hello with these fields besides the protocol's version. */
    Client hello(String fields) {
        Client c = connect();
        JsonObject m = json(fields);
        m.addProperty("type", "hello");
        m.addProperty("protocol", Messages.PROTOCOL);
        c.send(m.toString());
        return c;
    }

    final class Client {
        final EmbeddedChannel channel = new EmbeddedChannel();

        Client send(String text) { messages.received(channel, text.replace('\'', '"')); return this; }

        /** Every message it has got since the last look. */
        List<JsonObject> got() {
            List<JsonObject> out = new ArrayList<>();
            channel.runPendingTasks();
            for (Object o; (o = channel.readOutbound()) != null; )
                if (o instanceof TextWebSocketFrame f) { out.add(json(f.text())); f.release(); }
            return out;
        }

        /** The newest message of a type among those it has got since the last look, or null. */
        JsonObject got(String type) {
            JsonObject last = null;
            for (JsonObject m : got()) if (m.get("type").getAsString().equals(type)) last = m;
            return last;
        }

        /** The code of the newest error since the last look, or null. */
        String error() {
            JsonObject e = got("error");
            return e == null ? null : e.get("code").getAsString();
        }

        boolean open() { return channel.isOpen(); }

        void close() {
            channel.close();
            Connection c = players.closed(channel);
            if (c == null) return;
            tables.closed(c);
            if (c.player.extension != null) { programs.closed(c); return; }
            lobbies.closed(c);
        }
    }
}
