package socketforge.players;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import io.netty.channel.Channel;
import io.netty.handler.codec.http.websocketx.TextWebSocketFrame;

import java.util.function.Consumer;

/** Writes messages to connections. Everything the server sends goes through here. */
public final class Wire {
    private static final Gson GSON = new GsonBuilder().serializeNulls().create();
    /** Sees each message as it is sent, for checking them against the protocol while testing; or null. */
    private static volatile Consumer<JsonObject> check;

    private Wire() { }

    public static void check(Consumer<JsonObject> c) { check = c; }

    /** Sends a message to one connection, without the server's own notes on it (Session's `key`). Returns how long it was. */
    public static int send(Channel ch, JsonObject m) {
        if (!ch.isActive()) return 0;
        JsonObject out = m;
        if (m.has("key")) {
            out = new JsonObject();
            for (var e : m.entrySet()) if (!e.getKey().equals("key")) out.add(e.getKey(), e.getValue());
        }
        Consumer<JsonObject> c = check;
        if (c != null) c.accept(out);
        String text = GSON.toJson(out);
        ch.writeAndFlush(new TextWebSocketFrame(text));
        return text.length();
    }
}
