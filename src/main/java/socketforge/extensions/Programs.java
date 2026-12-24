package socketforge.extensions;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import socketforge.config.Secrets;
import socketforge.players.Connection;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;

/**
 * The programs of the server's extensions: runs them, knows which connection is whose, and keeps the
 * questions they haven't answered, so that one which stops gets them again when it is back. What the
 * questions are about is the lobbies' business (LobbyPrograms). No Forge objects.
 */
public final class Programs {
    /** The most cards a program can make for one game. */
    private static final int MOST_CARDS = 1000;

    /** A question to a program, what waits for its answer, and by name the cards it made for the game that the question is about. */
    private record Open(JsonObject question, CompletableFuture<JsonObject> answer, Map<String, AddedCard> cards) { }

    private static final class Program {
        final Manifest manifest;
        /** Proves that a connection is this extension's program. Its process gets it, and nobody else. */
        final String key = Secrets.key();
        /** Its questions, the oldest first. */
        final Map<Integer, Open> open = new LinkedHashMap<>();
        Connection connection;
        ProgramProcess process;
        /** Why it isn't started any more, or null. */
        String problem;

        Program(Manifest manifest) { this.manifest = manifest; }

        String state() {
            if (manifest.run().isEmpty()) return "none";
            return connection != null ? "running" : problem != null || process == null ? "stopped" : "starting";
        }
    }

    /** By their extensions' ids. */
    private final Map<String, Program> programs = new TreeMap<>();
    private final List<Manifest> extensions;
    private final Runnable changed;
    private int asked;
    /** Where the programs connect, or null until the server listens. */
    private String url;

    /** @param changed run when a program starts or stops */
    public Programs(Extensions extensions, Runnable changed) {
        this.extensions = extensions.all();
        this.changed = changed;
        for (Manifest m : this.extensions) programs.put(m.id(), new Program(m));
    }

    // ---------- Running them ----------

    /** Starts every program, to connect to this address. */
    public synchronized void start(String url) {
        this.url = url;
        for (Program p : programs.values()) if (!p.manifest.run().isEmpty()) start(p);
    }

    private void start(Program p) {
        p.problem = null;
        ProgramProcess[] mine = new ProgramProcess[1];
        mine[0] = p.process = new ProgramProcess(p.manifest, Map.of("SOCKET_FORGE_URL", url, "SOCKET_FORGE_EXTENSION_KEY", p.key), why -> {
            synchronized (this) {
                if (p.process != mine[0]) return;
                p.problem = why;
            }
            System.err.println("The extension " + p.manifest.name() + " doesn't run. " + why);
            changed.run();
        });
        p.process.start();
    }

    /** Stops a program and starts it anew. False when the extension has none. */
    public boolean restart(String id) {
        synchronized (this) {
            Program p = programs.get(id);
            if (p == null || p.manifest.run().isEmpty() || url == null) return false;
            if (p.process != null) p.process.stop();
            if (p.connection != null) p.connection.channel.close();
            start(p);
        }
        changed.run();
        return true;
    }

    public synchronized void stop() { for (Program p : programs.values()) if (p.process != null) p.process.stop(); }

    // ---------- Their connections ----------

    /** The id of the extension a key belongs to, or null. */
    public synchronized String owner(String key) {
        for (Program p : programs.values()) if (Secrets.same(p.key, key)) return p.manifest.id();
        return null;
    }

    /** The key of an extension's program, for tests. */
    public synchronized String key(String id) { return programs.get(id).key; }

    /** A program has connected. An earlier connection of it is closed. */
    public void arrived(Connection c) {
        synchronized (this) {
            Program p = programs.get(c.player.extension);
            if (p.connection != null) p.connection.channel.close();
            p.connection = c;
        }
        changed.run();
    }

    /** Asks a program again what it hasn't answered. */
    public synchronized void repeat(String id) {
        Program p = programs.get(id);
        if (p.connection != null) for (Open o : p.open.values()) p.connection.send(o.question);
    }

    public void closed(Connection c) {
        synchronized (this) {
            Program p = programs.get(c.player.extension);
            if (p.connection != c) return;
            p.connection = null;
        }
        changed.run();
    }

    // ---------- Talking to them ----------

    public synchronized void tell(String id, JsonObject m) {
        Program p = programs.get(id);
        if (p.connection != null) p.connection.send(m);
    }

    /** Asks a program something. Its answer completes what this returns. Cancel that when nobody waits for it any more. */
    public CompletableFuture<JsonObject> ask(String id, JsonObject question) {
        CompletableFuture<JsonObject> answer = new CompletableFuture<>();
        int n;
        synchronized (this) {
            n = ++asked;
            question.addProperty("ask", n);
            Program p = programs.get(id);
            p.open.put(n, new Open(question, answer, new TreeMap<>(String.CASE_INSENSITIVE_ORDER)));
            if (p.connection != null) p.connection.send(question);
        }
        answer.whenComplete((a, e) -> { synchronized (this) { programs.get(id).open.remove(n); } });
        return answer;
    }

    /**
     * Has a card in the game that `askPrepare` is getting ready, in place of an earlier one with its name.
     * False when no such question is open. Together with the question, it is gone once that is over.
     */
    public synchronized boolean register(String id, int ask, AddedCard card) {
        Open o = programs.get(id).open.get(ask);
        if (o == null || !o.question.get("type").getAsString().equals("askPrepare")) return false;
        if (o.cards.size() >= MOST_CARDS && !o.cards.containsKey(card.name())) throw new IllegalArgumentException("A game can have at most " + MOST_CARDS + " cards of its own.");
        o.cards.put(card.name(), card);
        return true;
    }

    private static final Gson GSON = new Gson();
    /** Where `answered` puts the cards in an answer. */
    private static final String CARDS = "registeredCards";

    /** The cards that a program made for the game that this answer is about. */
    public static List<AddedCard> cardsIn(JsonObject answer) {
        List<AddedCard> out = new ArrayList<>();
        if (answer.has(CARDS)) for (var c : answer.getAsJsonArray(CARDS)) out.add(GSON.fromJson(c, AddedCard.class));
        return out;
    }

    /** A program's answer. False when it answers nothing that is open. */
    public boolean answered(String id, JsonObject answer) {
        Open o;
        synchronized (this) {
            o = programs.get(id).open.get(answer.get("ask").getAsInt());
            // Only what registerCard has checked, whatever the program sent under that name.
            answer.add(CARDS, GSON.toJsonTree(o == null ? List.of() : List.copyOf(o.cards.values())));
        }
        // askDeck is answered with answerDeck, and so on.
        if (o == null || !answer.get("type").getAsString().equals(o.question.get("type").getAsString().replaceFirst("ask", "answer"))) return false;
        return o.answer.complete(answer);
    }

    /** The `extensions` message. */
    public synchronized JsonObject toJson() {
        JsonArray list = new JsonArray();
        List<Manifest> sorted = new ArrayList<>(extensions);
        sorted.sort(java.util.Comparator.comparing(Manifest::name));
        for (Manifest m : sorted) {
            Program p = programs.get(m.id());
            JsonObject o = new JsonObject();
            o.addProperty("id", m.id());
            o.addProperty("name", m.name());
            o.addProperty("version", m.version());
            JsonArray modes = new JsonArray();
            for (ExtensionMode mode : m.modes()) modes.add(new JsonPrimitive(mode.name()));
            o.add("modes", modes);
            o.addProperty("program", p.state());
            if (p.problem != null) o.addProperty("problem", p.problem);
            list.add(o);
        }
        JsonObject m = new JsonObject();
        m.addProperty("type", "extensions");
        m.add("extensions", list);
        return m;
    }
}
