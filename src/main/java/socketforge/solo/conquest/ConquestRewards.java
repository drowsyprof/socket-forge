package socketforge.solo.conquest;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import forge.gamemodes.planarconquest.ConquestAwardPool;
import forge.gamemodes.planarconquest.ConquestBattle;
import forge.gamemodes.planarconquest.ConquestChaosBattle;
import forge.gamemodes.planarconquest.ConquestData;
import forge.gamemodes.planarconquest.ConquestEvent;
import forge.gamemodes.planarconquest.ConquestPreferences;
import forge.gamemodes.planarconquest.ConquestPreferences.CQPref;
import forge.gamemodes.planarconquest.ConquestReward;
import forge.model.FModel;
import forge.util.MyRandom;

import java.util.List;

/**
 * What a battle won gives, taken as the map screen gives it when it opens again
 * (ConquestMultiverseScreen.onActivate): badges, commanders, the Chaos Wheel and boosters.
 */
final class ConquestRewards {
    /** What was given, each a step the client shows in turn. */
    final JsonArray steps = new JsonArray();
    /** Whether the Chaos Wheel brought a chaos battle. */
    boolean chaosBattle;

    private ConquestRewards() { }

    /** The rewards for a battle won, each a step the client shows in turn (ConquestRules.afterBattle). */
    static ConquestRewards of(ConquestBattle b) {
        ConquestRewards r = new ConquestRewards();
        if (b.wasConquered()) r.give(b);
        return r;
    }

    private void give(ConquestBattle b) {
        ConquestData model = ConquestSaves.need();
        boolean chaos = b instanceof ConquestChaosBattle;
        boolean first = false;
        if (!chaos) {
            ConquestEvent.ConquestEventRecord rec = model.getCurrentPlaneData().getEventRecord(b.getLocation());
            first = rec != null && rec.getWins(b.getTier()) == 1 && rec.getHighestConqueredTier() == b.getTier();
        }
        ConquestPreferences prefs = FModel.getConquestPreferences();
        for (String step : ConquestRules.afterBattle(true, chaos, first)) {
            switch (step) {
                case "chaosBoosters" -> boosters(((ConquestChaosBattle) b).getAwardPool(), 3);
                case "badge" -> {
                    int emblems = prefs.getPrefInt(CQPref.PLANESWALK_CONQUER_EMBLEMS);
                    model.rewardPlaneswalkEmblems(emblems);
                    JsonObject o = step("badge");
                    o.addProperty("tier", b.getTier());
                    o.addProperty("emblems", emblems);
                    steps.add(o);
                }
                case "commander" -> {
                    ConquestReward r = ConquestSaves.controller().awardRegionCommander(b.getLocation());
                    model.saveData();
                    if (r != null) {
                        JsonObject o = step("commander");
                        o.addProperty("region", b.getLocation().getRegion().getName());
                        o.add("card", ConquestJson.card(r.getCard()));
                        if (r.isDuplicate()) o.addProperty("shards", r.getReplacementShards());
                        steps.add(o);
                    }
                }
                case "wheel" -> {
                    float rotation = ConquestRules.spinWheel(MyRandom.getRandom());
                    ConquestEvent.ChaosWheelOutcome outcome = ConquestEvent.ChaosWheelOutcome.getWheelOutcome(rotation);
                    JsonObject o = step("wheel");
                    o.addProperty("outcome", outcome.name().toLowerCase());
                    o.addProperty("rotation", rotation);
                    steps.add(o);
                    boolean all = model.getUnlockedPlaneCount() == model.getAccessiblePlaneCount();
                    for (String give : ConquestRules.wheelGives(outcome.name(), all)) wheel(give, model, prefs);
                }
                default -> { }
            }
        }
        model.saveData();
    }

    private void wheel(String give, ConquestData model, ConquestPreferences prefs) {
        switch (give) {
            case "booster" -> boosters(model.getCurrentPlane().getAwardPool(), 1);
            case "booster2" -> boosters(model.getCurrentPlane().getAwardPool(), 2);
            case "shards", "shards2" -> {
                int n = prefs.getPrefInt(CQPref.AETHER_WHEEL_SHARDS) * (give.equals("shards2") ? 2 : 1);
                model.rewardAEtherShards(n);
                model.saveData();
                JsonObject o = step("shards");
                o.addProperty("amount", n);
                steps.add(o);
            }
            case "emblems" -> {
                int n = prefs.getPrefInt(CQPref.PLANESWALK_WHEEL_EMBLEMS);
                model.rewardPlaneswalkEmblems(n);
                model.saveData();
                JsonObject o = step("emblems");
                o.addProperty("amount", n);
                steps.add(o);
            }
            case "allPlanes" -> steps.add(step("allPlanes"));
            case "chaos" -> { chaosBattle = true; steps.add(step("chaos")); }
            default -> { }
        }
    }

    /** Boosters as AwardBoosterHelper gives them: each a step, then the shards for duplicates. */
    private void boosters(ConquestAwardPool pool, int count) {
        ConquestData model = ConquestSaves.need();
        int before = model.getAEtherShards();
        for (int n = 1; n <= count; n++) {
            List<ConquestReward> rewards = ConquestSaves.controller().awardBooster(pool);
            JsonObject o = step("booster");
            o.addProperty("n", n);
            o.addProperty("of", count);
            JsonArray cards = new JsonArray();
            for (ConquestReward r : rewards) {
                JsonObject c = ConquestJson.card(r.getCard());
                if (r.isDuplicate()) c.addProperty("shards", r.getReplacementShards());
                cards.add(c);
            }
            o.add("cards", cards);
            steps.add(o);
        }
        int got = model.getAEtherShards() - before;
        if (got > 0) {
            JsonObject o = step("shards");
            o.addProperty("amount", got);
            o.addProperty("duplicates", true);
            steps.add(o);
        }
        model.saveData();
    }

    private static JsonObject step(String kind) {
        JsonObject o = new JsonObject();
        o.addProperty("kind", kind);
        return o;
    }
}
