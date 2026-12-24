package socketforge.players;

import com.google.gson.JsonObject;
import socketforge.play.Personal;

import java.util.HashSet;
import java.util.Set;

/** Someone on this server: a person or a program. They stay the same player when they reconnect with their key. */
public final class Player {
    /** For others to see: `p1`. */
    public final String id;
    /** Proves a later connection is this player's. Only they are told. */
    final String key;
    public final boolean admin;
    /** The id of the extension whose program this is, or null for a player. */
    public final String extension;
    private volatile String name;
    private volatile boolean bot, llm;
    private volatile Integer portrait;
    private volatile boolean sideboards = true;
    /** What their client can show besides the game, by its latest hello. */
    private volatile Set<String> supports = Set.of();
    volatile boolean banned;
    /** How fast they may chat: ten messages at once, then one a second. */
    private Pace chat;
    /** Their connections while they have no seat at a table. */
    public final Session home = new Session(-1);
    /** The seat they are on, or null. They come back to it when they reconnect. */
    public volatile Session at;
    /** Their own settings for playing (the `personal` message), which follow them from seat to seat. */
    public volatile Personal personal = Personal.DEFAULT;

    Player(String id, String key, boolean admin, String name) { this(id, key, admin, name, null); }

    Player(String id, String key, boolean admin, String name, String extension) { this.id = id; this.key = key; this.admin = admin; this.name = name; this.extension = extension; }

    public String name() { return name; }
    /** Whether a program makes this player's decisions. Clients say so themselves. */
    public boolean bot() { return bot; }
    /** Whether that program uses generative AI. */
    public boolean llm() { return llm; }

    /** Their picture, by its number among Forge's (Portraits), or null. Forge may not have it. */
    public Integer portrait() { return portrait; }
    /** Whether Forge should ask them to sideboard between the games of a match. */
    public boolean sideboards() { return sideboards; }

    /** Whether their client says it supports an optional part of the protocol. */
    public boolean supports(String part) { return supports.contains(part); }

    /** Counts something they say in a chat. False when it is too much. */
    public synchronized boolean mayChat(long now) {
        if (chat == null) chat = new Pace(10, 1, now);
        return chat.allows(now);
    }

    /** Changes what a hello or setProfile gives, and leaves alone what it leaves out. */
    void profile(JsonObject m) {
        if (m.has("name")) {
            String n = m.get("name").getAsString().replaceAll("\\p{Cntrl}", " ").trim();
            if (!n.isEmpty()) name = n;
        }
        if (m.has("llm")) llm = m.get("llm").getAsBoolean();
        if (m.has("bot")) bot = m.get("bot").getAsBoolean();
        if (m.has("portrait")) portrait = m.get("portrait").isJsonNull() ? null : m.get("portrait").getAsInt();
        if (m.has("sideboard")) sideboards = m.get("sideboard").getAsBoolean();
        if (m.has("supports")) {
            Set<String> s = new HashSet<>();
            m.getAsJsonArray("supports").forEach(e -> s.add(e.getAsString()));
            supports = Set.copyOf(s);
        }
        // An LLM is always a Bot too.
        if (llm) bot = true;
    }

    /** As others see them. */
    public JsonObject toJson() {
        JsonObject o = new JsonObject();
        o.addProperty("id", id);
        o.addProperty("name", name);
        if (bot) o.addProperty("bot", true);
        if (llm) o.addProperty("llm", true);
        if (portrait != null) o.addProperty("portrait", portrait);
        return o;
    }
}
