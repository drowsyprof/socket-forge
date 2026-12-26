package socketforge.solo.conquest;

import com.google.gson.JsonObject;
import forge.card.CardRarity;
import forge.item.PaperCard;
import socketforge.decks.DeckJson;

/**
 * What the conquest's messages share.
 */
final class ConquestJson {
    private ConquestJson() { }

    /** A card for the client (DeckJson.card) with its rarity, Forge's CardRarity name. */
    static JsonObject card(PaperCard c) {
        if (c == null) return null;
        JsonObject o = DeckJson.card(c, null);
        o.addProperty("rarity", c.getRarity().name());
        return o;
    }

    /** A plane's name as Forge shows it: underscores as spaces. */
    static String label(String plane) { return plane == null ? "" : plane.replace('_', ' '); }

    /** A message's field as text, or null. */
    static String str(JsonObject m, String key) {
        return m.has(key) && !m.get(key).isJsonNull() ? m.get(key).getAsString() : null;
    }
}
