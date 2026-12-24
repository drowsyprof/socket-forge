package socketforge.game;

import com.google.gson.JsonArray;
import forge.player.GamePlayerUtil;

import java.util.List;

/**
 * Forge's AI profiles (AiProfileUtil, res/ai): how one of its AI players plays.
 */
public final class AiProfiles {
    private AiProfiles() { }

    /**
     * The profile to create a Forge AI player with (GamePlayerUtil.createAiPlayer's override): one of
     * Forge's (AiProfileUtil), a random one for "random", or "" for Forge's own preference. Throws
     * for a name Forge doesn't have.
     */
    public static String chosen(String chosen) {
        if (chosen == null) return "";
        if (chosen.equals("random")) return forge.ai.AiProfileUtil.getRandomProfile();
        if (!forge.ai.AiProfileUtil.getAvailableProfiles().contains(chosen)) throw new IllegalArgumentException("Unknown AI profile: " + chosen + ".");
        return chosen;
    }

    /** Every profile by name, from the usual one through the styles to the strongest: Forge lists them in folder order. */
    public static JsonArray toJson() {
        JsonArray l = new JsonArray();
        List<String> order = List.of("Default", "Cautious", "Reckless", "Experimental", "Hard", "Hardest");
        forge.ai.AiProfileUtil.getAvailableProfiles().stream()
            .sorted(java.util.Comparator.comparingInt((String n) -> order.indexOf(n) < 0 ? order.size() : order.indexOf(n)).thenComparing(n -> n))
            .forEach(l::add);
        return l;
    }
}
