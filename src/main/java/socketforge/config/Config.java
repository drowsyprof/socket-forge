package socketforge.config;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;

/**
 * The server's settings, as config.json holds them. A Config is always one the server can run with:
 * making a wrong one throws IllegalArgumentException saying what is wrong.
 *
 * @param listen          who can reach the server: programs on this computer, or the network
 * @param port            the port it listens on
 * @param access          what the network needs to connect (NONE only while `listen` is THIS_COMPUTER)
 * @param password        the password, with `access` PASSWORD; it is kept when access changes
 * @param frontend        a folder of web files to serve, or null
 * @param origins         other websites whose pages may connect, such as `https://play.example.com`
 * @param shareSavedDecks whether every player may see and play the decks saved on this computer
 * @param playersCanCreateLobbies whether everyone may create a lobby, or only the admin
 * @param savedGames      how many finished games to keep
 * @param limits          what the server does at most at once
 */
public record Config(Listen listen, int port, Access access, String password, String frontend, List<String> origins,
                     boolean shareSavedDecks, boolean playersCanCreateLobbies, int savedGames, Limits limits) {

    /**
     * @param connections open connections, not counting the admin's
     * @param lobbies     lobbies
     * @param games       games in lobbies, with each match of a tournament counting as one
     * @param aiPlayers   Forge AI players in those games
     */
    public record Limits(int connections, int lobbies, int games, int aiPlayers) {
        public Limits {
            within("limits.connections", connections, 1, 1000);
            within("limits.lobbies", lobbies, 1, 1000);
            within("limits.games", games, 1, 100);
            within("limits.aiPlayers", aiPlayers, 0, 600);
        }

        private Limits with(JsonElement changes) {
            if (!changes.isJsonObject()) throw new IllegalArgumentException("`limits` must be an object.");
            int connections = this.connections, lobbies = this.lobbies, games = this.games, aiPlayers = this.aiPlayers;
            for (var e : changes.getAsJsonObject().entrySet()) {
                int n = whole("limits." + e.getKey(), e.getValue());
                switch (e.getKey()) {
                    case "connections" -> connections = n;
                    case "lobbies" -> lobbies = n;
                    case "games" -> games = n;
                    case "aiPlayers" -> aiPlayers = n;
                    default -> throw new IllegalArgumentException("There is no setting `limits." + e.getKey() + "`.");
                }
            }
            return new Limits(connections, lobbies, games, aiPlayers);
        }

        private JsonObject toJson() {
            JsonObject o = new JsonObject();
            o.addProperty("connections", connections);
            o.addProperty("lobbies", lobbies);
            o.addProperty("games", games);
            o.addProperty("aiPlayers", aiPlayers);
            return o;
        }
    }

    public enum Listen {
        THIS_COMPUTER("this-computer"), NETWORK("network");
        public final String code;
        Listen(String code) { this.code = code; }
    }

    public enum Access {
        NONE(null), PASSWORD("password"), OPEN("open");
        public final String code;
        Access(String code) { this.code = code; }
    }

    public static final Config DEFAULT = new Config(Listen.THIS_COMPUTER, 7171, Access.NONE, null, null, List.of(), false, true, 100, new Limits(50, 10, 6, 12));

    public Config {
        if (port < 1 || port > 65535) throw new IllegalArgumentException("`port` must be from 1 to 65535.");
        within("savedGames", savedGames, 0, 10_000);
        if (password != null && password.isBlank()) password = null;
        if (listen == Listen.NETWORK && access == Access.NONE)
            throw new IllegalArgumentException("With `listen` set to \"network\", set `access` to \"password\" or \"open\" too.");
        if (listen == Listen.NETWORK && access == Access.PASSWORD && password == null)
            throw new IllegalArgumentException("With `access` set to \"password\", set a `password` too.");
        origins = origins.stream().map(Config::origin).toList();
    }

    /** These settings with the ones in `changes` changed. A setting this version doesn't know is refused, so a typo isn't missed. */
    public Config with(JsonObject changes) {
        Listen listen = this.listen;
        Access access = this.access;
        int port = this.port;
        String password = this.password, frontend = this.frontend;
        List<String> origins = this.origins;
        boolean shareSavedDecks = this.shareSavedDecks, playersCanCreateLobbies = this.playersCanCreateLobbies;
        int savedGames = this.savedGames;
        Limits limits = this.limits;
        for (var e : changes.entrySet()) {
            String name = e.getKey();
            JsonElement v = e.getValue();
            switch (name) {
                case "listen" -> listen = pick(name, v, Listen.values(), x -> x.code);
                case "access" -> access = v.isJsonNull() ? Access.NONE : pick(name, v, Access.values(), x -> x.code);
                case "port" -> port = whole(name, v);
                case "password" -> password = text(name, v);
                case "frontend" -> frontend = text(name, v);
                case "origins" -> origins = texts(name, v);
                case "shareSavedDecks" -> shareSavedDecks = yesNo(name, v);
                case "playersCanCreateLobbies" -> playersCanCreateLobbies = yesNo(name, v);
                case "savedGames" -> savedGames = whole(name, v);
                case "limits" -> limits = limits.with(v);
                default -> throw new IllegalArgumentException("There is no setting `" + name + "`.");
            }
        }
        return new Config(listen, port, access, password, frontend, origins, shareSavedDecks, playersCanCreateLobbies, savedGames, limits);
    }

    /** As config.json and the `settings` message have them. */
    public JsonObject toJson() {
        JsonObject o = new JsonObject();
        o.addProperty("listen", listen.code);
        o.addProperty("port", port);
        o.addProperty("access", access.code);
        o.addProperty("password", password);
        o.addProperty("frontend", frontend);
        JsonArray a = new JsonArray();
        origins.forEach(a::add);
        o.add("origins", a);
        o.addProperty("shareSavedDecks", shareSavedDecks);
        o.addProperty("playersCanCreateLobbies", playersCanCreateLobbies);
        o.addProperty("savedGames", savedGames);
        o.add("limits", limits.toJson());
        return o;
    }

    private static <E> E pick(String name, JsonElement v, E[] all, java.util.function.Function<E, String> code) {
        List<String> codes = new ArrayList<>();
        for (E e : all) {
            String c = code.apply(e);
            if (c == null) continue;
            if (v.isJsonPrimitive() && v.getAsString().equals(c)) return e;
            codes.add("\"" + c + "\"");
        }
        throw new IllegalArgumentException("`" + name + "` must be " + String.join(" or ", codes) + ".");
    }

    private static void within(String name, int n, int from, int to) {
        if (n < from || n > to) throw new IllegalArgumentException("`" + name + "` must be from " + from + " to " + to + ".");
    }

    private static int whole(String name, JsonElement v) {
        try { if (v.isJsonPrimitive() && v.getAsJsonPrimitive().isNumber()) return v.getAsBigDecimal().intValueExact(); }
        catch (ArithmeticException e) { /* not whole, or too big */ }
        throw new IllegalArgumentException("`" + name + "` must be a whole number.");
    }

    private static boolean yesNo(String name, JsonElement v) {
        if (v.isJsonPrimitive() && v.getAsJsonPrimitive().isBoolean()) return v.getAsBoolean();
        throw new IllegalArgumentException("`" + name + "` must be true or false.");
    }

    private static String text(String name, JsonElement v) {
        if (v.equals(JsonNull.INSTANCE)) return null;
        if (v.isJsonPrimitive() && v.getAsJsonPrimitive().isString()) return v.getAsString().isBlank() ? null : v.getAsString();
        throw new IllegalArgumentException("`" + name + "` must be text or null.");
    }

    private static List<String> texts(String name, JsonElement v) {
        if (!v.isJsonArray()) throw new IllegalArgumentException("`" + name + "` must be a list.");
        List<String> out = new ArrayList<>();
        for (JsonElement e : v.getAsJsonArray()) {
            String s = text(name, e);
            if (s != null) out.add(s);
        }
        return out;
    }

    /** A website's address as a browser sends it in `Origin`. */
    private static String origin(String s) {
        String o = s.trim().toLowerCase(java.util.Locale.ROOT).replaceFirst("/$", "");
        if (!o.matches("https?://[^/?#@\\s]+")) throw new IllegalArgumentException("`origins` has \"" + s + "\". Write a website's address, such as \"https://play.example.com\".");
        return o;
    }
}
