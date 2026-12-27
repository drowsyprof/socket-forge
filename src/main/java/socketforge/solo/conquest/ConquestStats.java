package socketforge.solo.conquest;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import forge.gamemodes.planarconquest.ConquestData;
import forge.gamemodes.planarconquest.ConquestPlane;
import forge.gamemodes.planarconquest.IVConquestStats;
import forge.gui.interfaces.IButton;

/**
 * A conquest's statistics, in Forge's own words (ConquestStatsScreen).
 */
final class ConquestStats {
    private ConquestStats() { }

    static JsonObject all() {
        ConquestData model = ConquestSaves.need();
        JsonObject m = new JsonObject();
        m.addProperty("type", "conquestStats");
        m.add("plane", lines(model, model.getCurrentPlane()));
        m.add("all", lines(model, null));
        return m;
    }

    /** Forge's statistics lines (ConquestData.updateStatLabels), as its stats screen shows them. */
    static JsonArray lines(ConquestData model, ConquestPlane plane) {
        ConquestWinLose.Button[] labels = new ConquestWinLose.Button[8];
        for (int i = 0; i < labels.length; i++) labels[i] = new ConquestWinLose.Button();
        IVConquestStats v = new IVConquestStats() {
            @Override public IButton getLblAEtherShards() { return labels[0]; }
            @Override public IButton getLblPlaneswalkEmblems() { return labels[1]; }
            @Override public IButton getLblTotalWins() { return labels[2]; }
            @Override public IButton getLblTotalLosses() { return labels[3]; }
            @Override public IButton getLblConqueredEvents() { return labels[4]; }
            @Override public IButton getLblUnlockedCards() { return labels[5]; }
            @Override public IButton getLblCommanders() { return labels[6]; }
            @Override public IButton getLblPlaneswalkers() { return labels[7]; }
        };
        JsonArray a = new JsonArray();
        try { model.updateStatLabels(v, plane); }
        catch (RuntimeException e) { return a; }
        for (ConquestWinLose.Button b : labels) a.add(b.getText());
        return a;
    }
}
