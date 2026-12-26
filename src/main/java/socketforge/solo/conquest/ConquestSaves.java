package socketforge.solo.conquest;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import forge.gamemodes.planarconquest.ConquestController;
import forge.gamemodes.planarconquest.ConquestData;
import forge.gamemodes.planarconquest.ConquestPreferences.CQPref;
import forge.localinstance.properties.ForgeConstants;
import forge.model.FModel;
import forge.util.FileUtil;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * The conquest being played, and Forge's saved conquests, in its conquest saves folder (LoadConquestScreen).
 */
final class ConquestSaves {
    private ConquestSaves() { }

    static ConquestController controller() { return FModel.getConquest(); }

    /** The conquest being played, loading the one Forge last played (CQPref.CURRENT_CONQUEST) if none is. */
    static ConquestData model() {
        ConquestData m = controller().getModel();
        if (m != null) return m;
        String current = FModel.getConquestPreferences().getPref(CQPref.CURRENT_CONQUEST);
        for (ConquestData d : saved()) {
            if (d.getName().equals(current)) { controller().setModel(d); return d; }
        }
        return null;
    }

    static ConquestData need() {
        ConquestData m = model();
        if (m == null) throw new IllegalArgumentException("No conquest is open.");
        return m;
    }

    /** Forge's saved conquests: each folder of its conquest saves folder (LoadConquestScreen). */
    private static List<ConquestData> saved() {
        List<ConquestData> out = new ArrayList<>();
        File[] dirs = new File(ForgeConstants.CONQUEST_SAVE_DIR).listFiles();
        if (dirs == null) return out;
        for (File f : dirs) if (f.isDirectory()) {
            try { out.add(new ConquestData(f)); }
            catch (RuntimeException e) { System.err.println("Could not read the conquest in " + f + ": " + e); }
        }
        out.sort((a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        return out;
    }

    static JsonObject list() {
        JsonObject m = new JsonObject();
        m.addProperty("type", "conquests");
        JsonArray arr = new JsonArray();
        String current = FModel.getConquestPreferences().getPref(CQPref.CURRENT_CONQUEST);
        for (ConquestData d : saved()) {
            JsonObject o = new JsonObject();
            o.addProperty("name", d.getName());
            o.addProperty("progress", d.getProgress());
            o.addProperty("cards", d.getUnlockedCardCount());
            o.addProperty("shards", d.getAEtherShards());
            try {
                o.addProperty("plane", ConquestJson.label(d.getCurrentPlane().getName()));
                o.add("commander", ConquestJson.card(d.getSelectedCommander().getCard()));
                o.add("planeswalker", ConquestJson.card(d.getPlaneswalker()));
            } catch (RuntimeException e) { /* an unreadable save still lists */ }
            if (d.getName().equals(current)) o.addProperty("current", true);
            arr.add(o);
        }
        m.add("conquests", arr);
        return m;
    }

    /** Opens a saved conquest, as LoadConquestScreen.changeConquest does. */
    static void load(String name) {
        for (ConquestData d : saved()) {
            if (d.getName().equals(name)) {
                FModel.getConquestPreferences().setPref(CQPref.CURRENT_CONQUEST, d.getName());
                FModel.getConquestPreferences().save();
                controller().setModel(d);
                return;
            }
        }
        throw new IllegalArgumentException("There is no conquest named " + name + ".");
    }

    /** Deletes a saved conquest's folder, as LoadConquestScreen.deleteConquest does; not the open one during a battle. */
    static void delete(String name, boolean battling) {
        for (ConquestData d : saved()) {
            if (!d.getName().equals(name)) continue;
            ConquestData open = controller().getModel();
            if (open != null && open.getDirectory().equals(d.getDirectory())) {
                if (battling) throw new IllegalStateException("Finish the battle first.");
                controller().setModel(null);
            }
            FileUtil.deleteDirectory(d.getDirectory());
            return;
        }
        throw new IllegalArgumentException("There is no conquest named " + name + ".");
    }
}
