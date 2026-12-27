package socketforge.solo.conquest;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import forge.gamemodes.planarconquest.ConquestData;
import forge.gamemodes.planarconquest.ConquestPlane;
import forge.gamemodes.planarconquest.ConquestPreferences;
import forge.gamemodes.planarconquest.ConquestPreferences.CQPref;
import forge.item.PaperCard;
import forge.model.FModel;

/**
 * The planes there are to reach, and planeswalking between them (ConquestPlaneSelector, ConquestPlaneswalkScreen).
 */
final class ConquestPlanes {
    private ConquestPlanes() { }

    /** The planes a planeswalker can reach (ConquestPlaneSelector): for a new conquest's first plane, and for planeswalking. */
    static JsonObject list() {
        JsonObject m = new JsonObject();
        m.addProperty("type", "conquestPlanes");
        ConquestData model = ConquestSaves.controller().getModel();
        JsonArray arr = new JsonArray();
        for (ConquestPlane p : FModel.getPlanes()) {
            if (p.isUnreachable()) continue;
            JsonObject o = new JsonObject();
            o.addProperty("name", p.getName());
            o.addProperty("label", ConquestJson.label(p.getName()));
            o.addProperty("description", p.getDescription() == null ? "" : p.getDescription().replace("\\n", "\n"));
            JsonArray art = new JsonArray();
            for (PaperCard c : p.getPlaneCards()) { art.add(ConquestJson.card(c)); if (art.size() >= 6) break; }
            o.add("art", art);
            if (model != null) {
                o.addProperty("unlocked", model.isPlaneUnlocked(p));
                if (p == model.getCurrentPlane()) o.addProperty("current", true);
            }
            arr.add(o);
        }
        m.add("planes", arr);
        if (model != null) {
            m.addProperty("emblems", model.getPlaneswalkEmblems());
            m.addProperty("unlockCost", unlockCost(model));
        }
        return m;
    }

    private static int unlockCost(ConquestData model) {
        ConquestPreferences prefs = FModel.getConquestPreferences();
        return ConquestRules.unlockCost(prefs.getPrefInt(CQPref.PLANESWALK_FIRST_UNLOCK), prefs.getPrefInt(CQPref.PLANESWALK_UNLOCK_INCREASE), model.getUnlockedPlaneCount());
    }

    /** The plane by that name, refusing one a planeswalker can never reach. */
    static ConquestPlane reachable(String name) {
        ConquestPlane p = name == null ? null : FModel.getPlanes().get(name);
        if (p == null || p.isUnreachable()) throw new IllegalArgumentException("There is no plane to reach named " + name + ".");
        return p;
    }

    /** Planeswalks to an unlocked plane, or unlocks one for planeswalk emblems (ConquestPlaneswalkScreen). */
    static void planeswalk(String name) {
        ConquestData model = ConquestSaves.need();
        ConquestPlane p = reachable(name);
        if (p == model.getCurrentPlane()) return;
        if (model.isPlaneUnlocked(p)) {
            model.planeswalkTo(p);
            model.saveData();
            return;
        }
        int cost = unlockCost(model);
        if (!model.spendPlaneswalkEmblems(cost)) {
            throw new IllegalArgumentException("Unlocking " + ConquestJson.label(p.getName()) + " takes " + cost + " planeswalk emblems; you have " + model.getPlaneswalkEmblems() + ".");
        }
        model.unlockPlane(p);
        model.saveData();
    }
}
