package socketforge.solo.conquest;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import forge.gamemodes.planarconquest.ConquestData;
import forge.gamemodes.planarconquest.ConquestPreferences;
import forge.gamemodes.planarconquest.ConquestPreferences.CQPref;
import forge.gamemodes.planarconquest.ConquestUtil;
import forge.item.PaperCard;
import forge.model.FModel;
import forge.util.Localizer;

import java.util.ArrayList;
import java.util.List;

/**
 * The cards a conquest has unlocked, and exiling them for shards (ConquestCollectionScreen).
 */
final class ConquestCollection {
    private ConquestCollection() { }

    /** The unlocked cards and the exiled ones, each with the shards exiling it gives or retrieving it costs. */
    static JsonObject list() {
        ConquestData model = ConquestSaves.need();
        JsonObject m = new JsonObject();
        m.addProperty("type", "conquestCollection");
        JsonArray cards = new JsonArray();
        List<PaperCard> all = new ArrayList<>();
        model.getUnlockedCards().forEach(all::add);
        all.sort((a, b) -> a.getName().compareTo(b.getName()));
        for (PaperCard c : all) {
            JsonObject o = ConquestJson.card(c);
            boolean exiled = model.isInExile(c);
            if (exiled) {
                o.addProperty("exiled", true);
                o.addProperty("retrieveCost", ConquestUtil.getShardValue(c, CQPref.AETHER_BASE_RETRIEVE_COST));
            } else {
                o.addProperty("value", ConquestUtil.getShardValue(c, CQPref.AETHER_BASE_EXILE_VALUE));
            }
            cards.add(o);
        }
        m.add("cards", cards);
        m.addProperty("shards", model.getAEtherShards());
        ConquestPreferences prefs = FModel.getConquestPreferences();
        double base = prefs.getPrefInt(CQPref.AETHER_BASE_DUPLICATE_VALUE);
        m.addProperty("info", Localizer.getInstance().getMessage("lblExileRetrieveProportion",
            Math.round(100 * prefs.getPrefInt(CQPref.AETHER_BASE_EXILE_VALUE) / base), Math.round(100 * prefs.getPrefInt(CQPref.AETHER_BASE_RETRIEVE_COST) / base)));
        return m;
    }

    /** Exiles cards for shards, or retrieves them for shards, with Forge's own checks and confirmation (ConquestData.exileCards and retrieveCardsFromExile). */
    static void exileOrRetrieve(boolean exile, JsonArray list) {
        ConquestData model = ConquestSaves.need();
        List<PaperCard> cards = new ArrayList<>();
        for (JsonElement e : list) {
            JsonObject o = e.getAsJsonObject();
            PaperCard found = null;
            for (PaperCard c : model.getUnlockedCards()) {
                if (c.getName().equals(ConquestJson.str(o, "name")) && (!o.has("set") || c.getEdition().equals(ConquestJson.str(o, "set")))
                        && (!o.has("art") || c.getArtIndex() == o.get("art").getAsInt())) { found = c; break; }
            }
            if (found == null) throw new IllegalArgumentException("You haven't unlocked " + ConquestJson.str(o, "name") + ".");
            if (model.isInExile(found) != !exile) throw new IllegalArgumentException(found.getName() + (exile ? " is already in exile." : " isn't in exile."));
            if (!cards.contains(found)) cards.add(found);
        }
        int total = 0;
        for (PaperCard c : cards) total += ConquestUtil.getShardValue(c, exile ? CQPref.AETHER_BASE_EXILE_VALUE : CQPref.AETHER_BASE_RETRIEVE_COST);
        if (exile) model.exileCards(cards, total);
        else model.retrieveCardsFromExile(cards, total);
    }
}
