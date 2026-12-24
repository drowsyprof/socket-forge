package socketforge.play;

import com.google.gson.JsonObject;

/**
 * How long the people in a game may think: seconds for one decision, and seconds for all of a player's
 * decisions in one turn, whoever's turn it is. 0 is no limit. Forge has no such limits (SeatTimer).
 */
public record TimeLimits(int decision, int turn) {
    public static final TimeLimits NONE = new TimeLimits(0, 0);

    /** A setup's `timers`. */
    public static TimeLimits from(JsonObject setup) {
        if (!setup.has("timers")) return NONE;
        JsonObject t = setup.getAsJsonObject("timers");
        return new TimeLimits(t.has("decision") ? t.get("decision").getAsInt() : 0, t.has("turn") ? t.get("turn").getAsInt() : 0);
    }

    boolean any() { return decision > 0 || turn > 0; }
}
