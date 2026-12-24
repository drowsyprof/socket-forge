package socketforge.play;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.HashSet;
import java.util.Set;

/**
 * How one person likes to play: the steps they stop at and what they are asked. A client sends
 * these in `personal`; what it leaves out is the default.
 *
 * <p>The steps are the names of Forge's PhaseType. That enum itself can't be used before Forge has
 * loaded, and a player can connect before.
 *
 * @param stopsMine   the steps of their own turn where they get priority with an empty stack
 * @param stopsTheirs the same for everyone else's turns
 */
public record Personal(SeatPrompts prompts, Set<String> stopsMine, Set<String> stopsTheirs) {
    public static final Personal DEFAULT = new Personal(SeatPrompts.DEFAULT,
        Set.of("MAIN1", "COMBAT_DECLARE_ATTACKERS", "MAIN2"),
        Set.of("COMBAT_DECLARE_BLOCKERS", "END_OF_TURN"));

    static Personal from(JsonObject m) {
        JsonObject stops = m.has("stops") ? m.getAsJsonObject("stops") : new JsonObject();
        return new Personal(SeatPrompts.from(m), phases(stops, "mine", DEFAULT.stopsMine), phases(stops, "theirs", DEFAULT.stopsTheirs));
    }

    private static Set<String> phases(JsonObject stops, String whose, Set<String> otherwise) {
        if (!stops.has(whose)) return otherwise;
        Set<String> out = new HashSet<>();
        for (JsonElement e : stops.getAsJsonArray(whose)) out.add(e.getAsString());
        return out;
    }
}
