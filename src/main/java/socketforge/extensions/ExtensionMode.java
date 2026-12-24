package socketforge.extensions;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A mode an extension adds, as its manifest describes it. No Forge objects.
 *
 * @param base the mode of Forge's it is played as
 * @param seats its fixed seats, or an empty list when the leader decides how many there are
 * @param dealsDecks whether its program gives everyone their deck
 * @param ownDeckRules whether its program checks decks in place of Forge
 * @param tournaments whether a tournament can be played with it
 * @param needs what a player's client must be able to show
 */
public record ExtensionMode(String id, String name, String base, List<JsonObject> seats, int min, int max, boolean forgeAi, boolean oneGame, boolean dealsDecks, boolean ownDeckRules,
                            boolean tournaments, Set<String> needs, List<ModeOption> options, JsonObject json) {

    /** @param where the manifest's file, for what is said when it is wrong */
    static ExtensionMode from(JsonObject m, String where) throws BadExtension {
        String id = m.get("id").getAsString(), at = where + ": the mode " + id;
        Manifest.checkId(id, where);
        List<JsonObject> seats = new ArrayList<>();
        for (JsonElement s : list(m, "seats")) seats.add(s.getAsJsonObject());
        if (!seats.isEmpty() && m.has("players")) throw new BadExtension(at + " has both `seats` and `players`. Fixed seats already say how many there are.");
        JsonObject players = m.getAsJsonObject("players");
        int min = players == null ? 2 : players.get("min").getAsInt(), max = players == null ? 6 : players.get("max").getAsInt();
        if (!seats.isEmpty()) min = max = seats.size();
        if (min > max) throw new BadExtension(at + " is for at least " + min + " players and at most " + max + ".");
        List<ModeOption> options = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        for (JsonElement e : list(m, "options")) {
            ModeOption o = new ModeOption(e.getAsJsonObject().get("id").getAsString(), e.getAsJsonObject());
            Manifest.checkId(o.id(), where);
            if (!ids.add(o.id())) throw new BadExtension(at + " has two options with the id " + o.id() + ".");
            if (o.json().get("kind").getAsString().equals("choice") && !o.json().has("choices")) throw new BadExtension(at + ": the option " + o.id() + " has no `choices`.");
            String wrong = o.problem(o.byDefault());
            if (wrong != null) throw new BadExtension(at + ": the default of the option " + o.id() + " is wrong. " + wrong);
            options.add(o);
        }
        if (is(m, "tournaments") && (!seats.isEmpty() || min > 2 || max < 2 || is(m, "dealsDecks") || m.has("playersNeed")))
            throw new BadExtension(at + " can't be for tournaments: two players meet there with decks of their own, so it can't have `seats`, `dealsDecks` or `playersNeed`, and has to be for two.");
        Set<String> needs = new HashSet<>();
        for (JsonElement e : list(m, "playersNeed")) needs.add(e.getAsString());
        return new ExtensionMode(id, m.get("name").getAsString(), m.get("base").getAsString(), List.copyOf(seats), min, max,
            !m.has("forgeAi") || m.get("forgeAi").getAsBoolean(), is(m, "oneGame"), is(m, "dealsDecks"), is(m, "ownDeckRules"), is(m, "tournaments"), Set.copyOf(needs), List.copyOf(options), m);
    }

    private static boolean is(JsonObject m, String field) { return m.has(field) && m.get(field).getAsBoolean(); }

    /** Whether an option takes a deck. */
    public boolean isDeck(String option) { return options.stream().anyMatch(o -> o.id().equals(option) && o.isDeck()); }

    /** The ids of the options that take a ban list. */
    public List<String> banLists() { return options.stream().filter(ModeOption::isBanList).map(ModeOption::id).toList(); }

    private static JsonArray list(JsonObject o, String field) { return o.has(field) ? o.getAsJsonArray(field) : new JsonArray(); }

    /**
     * The mode's options with the leader's choices in place of the defaults.
     *
     * @throws IllegalArgumentException for an option it doesn't have, or a value that option doesn't take
     */
    public JsonObject options(JsonObject chosen) {
        JsonObject out = new JsonObject();
        for (ModeOption o : options) out.add(o.id(), o.byDefault());
        if (chosen == null) return out;
        for (var e : chosen.entrySet()) {
            ModeOption o = options.stream().filter(x -> x.id().equals(e.getKey())).findFirst()
                .orElseThrow(() -> new IllegalArgumentException(name + " has no option " + e.getKey() + "."));
            String wrong = o.problem(e.getValue());
            if (wrong != null) throw new IllegalArgumentException(wrong);
            out.add(o.id(), e.getValue());
        }
        return out;
    }
}
