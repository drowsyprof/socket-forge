package socketforge.lobby;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import socketforge.players.Player;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What an extension's mode shows each player of a lobby: its notes to them, and its open questions.
 * Lobbies guards it with its lock.
 */
final class ModeNotes {
    /** How many of each one player can have. */
    private static final int MOST = 50;

    /** By player, then by their ids. */
    private final Map<Player, Map<String, JsonObject>> notes = new HashMap<>(), questions = new HashMap<>();

    /** Adds a note (`modeNote`), or puts it in the place of the one with its id. */
    void note(Player p, JsonObject note) { put(notes, p, note); }

    void removeNote(Player p, String id) { notes.getOrDefault(p, new HashMap<>()).remove(id); }

    /** Adds a question (`modeQuestion`), or puts it in the place of the one with its id. */
    void ask(Player p, JsonObject question) {
        int n = question.getAsJsonArray("choices").size(), min = question.get("min").getAsInt(), max = question.get("max").getAsInt();
        if (min > max || min > n) throw new LobbyProblem("badMessage", "The question asks for " + min + " to " + max + " of " + n + " choices.");
        if (ids(question).size() < n) throw new LobbyProblem("badMessage", "Two choices of the question have the same id.");
        put(questions, p, question);
    }

    private static void put(Map<Player, Map<String, JsonObject>> all, Player p, JsonObject what) {
        Map<String, JsonObject> theirs = all.computeIfAbsent(p, x -> new LinkedHashMap<>());
        theirs.put(what.get("id").getAsString(), what);
        if (theirs.size() > MOST) theirs.remove(theirs.keySet().iterator().next());
    }

    private static Set<String> ids(JsonObject question) {
        Set<String> out = new HashSet<>();
        for (JsonElement c : question.getAsJsonArray("choices")) out.add(c.getAsJsonObject().get("id").getAsString());
        return out;
    }

    /** Closes a question with a player's choices. LobbyProblem says what is wrong with them. */
    void answer(Player p, String id, List<String> choices) {
        JsonObject q = questions.getOrDefault(p, Map.of()).get(id);
        if (q == null) throw new LobbyProblem("badMessage", "That question isn't open.");
        if (new HashSet<>(choices).size() < choices.size() || !ids(q).containsAll(choices)) throw new LobbyProblem("badMessage", "That isn't one of the choices.");
        int min = q.get("min").getAsInt(), max = q.get("max").getAsInt();
        if (choices.size() < min || choices.size() > max) throw new LobbyProblem("badMessage", "Choose " + (min == max ? "exactly " + min : min + " to " + max) + ".");
        questions.get(p).remove(id);
    }

    /** Whether any question is open. */
    boolean asking() { return questions.values().stream().anyMatch(q -> !q.isEmpty()); }

    boolean asking(Player p) { return !questions.getOrDefault(p, Map.of()).isEmpty(); }

    /** Gives a player's notes to whoever plays on for them. */
    void move(Player from, Player to) {
        Map<String, JsonObject> theirs = notes.remove(from);
        if (theirs != null) notes.put(to, theirs);
    }

    /** Forgets a player, and returns the ids of the questions they left open. */
    List<String> forget(Player p) {
        notes.remove(p);
        Map<String, JsonObject> open = questions.remove(p);
        return open == null ? List.of() : List.copyOf(open.keySet());
    }

    void clear() { notes.clear(); questions.clear(); }

    void clearQuestions() { questions.clear(); }

    /** The `modeNotes` message for a player. */
    JsonObject toJson(String lobby, Player p) {
        JsonObject m = new JsonObject();
        m.addProperty("type", "modeNotes");
        m.addProperty("lobby", lobby);
        m.add("notes", list(notes.get(p)));
        m.add("questions", list(questions.get(p)));
        return m;
    }

    boolean any(Player p) { return !notes.getOrDefault(p, Map.of()).isEmpty() || !questions.getOrDefault(p, Map.of()).isEmpty(); }

    private static JsonArray list(Map<String, JsonObject> what) {
        JsonArray a = new JsonArray();
        if (what != null) new ArrayList<>(what.values()).forEach(x -> a.add(x.deepCopy()));
        return a;
    }
}
