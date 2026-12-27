package socketforge.solo.conquest;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import forge.gamemodes.planarconquest.ConquestController;
import forge.gamemodes.planarconquest.ConquestData;
import forge.gamemodes.planarconquest.ConquestPlane;
import forge.gamemodes.planarconquest.ConquestPreferences.CQPref;
import forge.gamemodes.planarconquest.ConquestUtil;
import forge.item.PaperCard;
import forge.localinstance.properties.ForgeConstants;
import forge.model.FModel;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Starting a new conquest, a choice at a time, as Forge's NewConquestScreen does.
 */
final class NewConquest {
    private NewConquest() { }

    /** The commanders a new conquest can start with on a plane: the plane's commanders (SelectStartingCommanderStep). */
    static JsonObject commanders(String plane) {
        ConquestPlane p = ConquestPlanes.reachable(plane);
        JsonObject m = new JsonObject();
        m.addProperty("type", "conquestStartCommanders");
        m.addProperty("plane", p.getName());
        JsonArray arr = new JsonArray();
        for (PaperCard c : p.getCommanders()) arr.add(ConquestJson.card(c));
        m.add("cards", arr);
        return m;
    }

    private static PaperCard commander(ConquestPlane p, String name, String set) {
        PaperCard any = null;
        for (PaperCard c : p.getCommanders()) {
            if (!c.getName().equals(name)) continue;
            if (set == null || c.getEdition().equals(set)) return c;
            any = c;
        }
        if (any == null) throw new IllegalArgumentException(name + " isn't one of " + ConquestJson.label(p.getName()) + "'s commanders.");
        return any;
    }

    /**
     * The starting planeswalkers for a commander: Forge's choice, those within its colour identity
     * (ConquestUtil.getStartingPlaneswalkerOptions; a plane that ignores Forge's excluded sets offers
     * their planeswalkers too).
     */
    static JsonObject planeswalkers(String plane, String commander, String set) {
        ConquestPlane p = ConquestPlanes.reachable(plane);
        PaperCard c = commander(p, commander, set);
        JsonObject m = new JsonObject();
        m.addProperty("type", "conquestStartPlaneswalkers");
        m.addProperty("commander", c.getName());
        JsonArray arr = new JsonArray();
        List<PaperCard> list = new ArrayList<>();
        for (PaperCard pw : ConquestUtil.getStartingPlaneswalkerOptions(c, p)) list.add(pw);
        list.sort((a, b) -> a.getName().compareTo(b.getName()));
        for (PaperCard pw : list) arr.add(ConquestJson.card(pw));
        m.add("cards", arr);
        return m;
    }

    /**
     * Starts a new conquest as NewConquestScreen.newConquest does: Forge asks for its name, then makes
     * it with the chosen plane, commander (and its generated deck) and planeswalker, and makes it the
     * current conquest. False when the name was cancelled.
     */
    static boolean create(JsonObject m) {
        ConquestPlane plane = ConquestPlanes.reachable(ConquestJson.str(m, "plane"));
        PaperCard commander = commander(plane, ConquestJson.str(m, "commander"), ConquestJson.str(m, "commanderSet"));
        String pwName = ConquestJson.str(m, "planeswalker"), pwSet = ConquestJson.str(m, "planeswalkerSet");
        PaperCard planeswalker = null;
        for (PaperCard pw : ConquestUtil.getStartingPlaneswalkerOptions(commander, plane)) {
            if (!pw.getName().equals(pwName)) continue;
            // The printing asked for, or the first by that name.
            if (planeswalker == null || pw.getEdition().equals(pwSet)) planeswalker = pw;
        }
        if (planeswalker == null) throw new IllegalArgumentException(pwName + " can't start a conquest with " + commander.getName() + ".");
        String name = ConquestUtil.promptForName();
        if (name == null) return false;
        if (new File(ForgeConstants.CONQUEST_SAVE_DIR, name.replace(' ', '_')).exists()) {
            throw new IllegalArgumentException("A conquest named " + name + " already exists.");
        }
        ConquestController qc = ConquestSaves.controller();
        qc.setModel(new ConquestData(name, plane, planeswalker, commander));
        qc.getDecks().add(qc.getModel().getCommanders().iterator().next().getDeck()); // keeps the starting deck
        qc.getModel().saveData();
        FModel.getConquestPreferences().setPref(CQPref.CURRENT_CONQUEST, name);
        FModel.getConquestPreferences().save();
        return true;
    }
}
