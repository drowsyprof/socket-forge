package socketforge.decks;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import forge.card.ColorSet;
import forge.deck.Deck;
import forge.deck.DeckFormat;
import forge.deck.DeckSection;
import forge.game.GameFormat;
import forge.item.PaperCard;
import socketforge.media.TokenImages;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Forge's own checks of a deck, for every format it has: its deck rules, then its card pools.
 */
final class DeckChecks {
    /** Forge's deck rules for each kind of deck the editor makes (DeckFiles.FOLDERS). */
    static final Map<String, DeckFormat> RULES = new LinkedHashMap<>();
    static {
        RULES.put("constructed", DeckFormat.Constructed);
        RULES.put("commander", DeckFormat.Commander);
        RULES.put("brawl", DeckFormat.Brawl);
        RULES.put("oathbreaker", DeckFormat.Oathbreaker);
        RULES.put("tinyleaders", DeckFormat.TinyLeaders);
        // A campaign deck (Campaign): Adventure's own deck rules.
        RULES.put("adventure", DeckFormat.Adventure);
    }
    static final Map<String, String> NAMES = Map.copyOf(Map.of("constructed", "Constructed", "commander", "Commander", "brawl", "Brawl",
        "oathbreaker", "Oathbreaker", "tinyleaders", "Tiny Leaders", "adventure", "Adventure"));

    private DeckChecks() { }

    /**
     * Forge's own answer for each format: its deck rules for each kind of deck, then its sanctioned
     * card pools. The app's own formats' checks are the app's.
     */
    static JsonObject check(Deck d) {
        JsonArray checks = new JsonArray();
        for (var r : RULES.entrySet()) {
            // Forge's deck rules and card pool, as the menu's format tiles judge decks (DeckCatalog).
            String rules = DeckCatalog.deckRulesProblem(r.getValue(), NAMES.get(r.getKey()), d);
            JsonObject entry = checkEntry(r.getKey(), NAMES.get(r.getKey()), "deck", rules);
            entry.add("main", mainSize(r.getValue()));
            checks.add(entry);
        }
        for (GameFormat f : forge.model.FModel.getFormats().getSanctionedList()) {
            checks.add(checkEntry(f.getName(), f.getName(), "cards", f.getDeckConformanceProblem(d)));
        }
        JsonObject o = new JsonObject();
        o.addProperty("type", "deckCheck");
        JsonObject counts = new JsonObject();
        for (String s : DeckSections.SECTIONS) counts.addProperty(s, d.get(DeckSection.valueOf(s)).countAll());
        o.add("counts", counts);
        // The tokens the deck's cards make (TokenImages), for its token art: each with Forge's default picture.
        o.add("tokens", TokenImages.deckTokens(d));
        // The commanders' colour identity, for searching cards that fit it.
        byte id = 0;
        for (PaperCard c : d.get(DeckSection.Commander).toFlatList()) id |= c.getRules().getColorIdentity().getColor();
        if (!d.get(DeckSection.Commander).isEmpty()) o.addProperty("identity", DeckJson.letters(ColorSet.fromMask(id)));
        o.add("checks", checks);
        // The deck's facts (DeckFacts.facts), for the app's own checks.
        o.add("rules", DeckFacts.facts("check", d, DeckCatalog.formatOf(d), null));
        return o;
    }

    /** The main deck's size under Forge's deck rules: { min, max }, max left out when there is none. */
    private static JsonObject mainSize(DeckFormat f) {
        JsonObject o = new JsonObject();
        o.addProperty("min", f.getMainRange().getMinimum());
        if (f.getMainRange().getMaximum() != Integer.MAX_VALUE) o.addProperty("max", f.getMainRange().getMaximum());
        return o;
    }

    private static JsonObject checkEntry(String format, String name, String rules, String problem) {
        JsonObject c = new JsonObject();
        c.addProperty("format", format);
        c.addProperty("name", name);
        c.addProperty("rules", rules);
        c.addProperty("legal", problem == null);
        if (problem != null) c.addProperty("problem", problem.trim());
        return c;
    }
}
