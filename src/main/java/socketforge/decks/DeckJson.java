package socketforge.decks;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import forge.StaticData;
import forge.card.CardDb;
import forge.card.CardRules;
import forge.card.CardType;
import forge.card.ColorSet;
import forge.deck.CardPool;
import forge.deck.Deck;
import forge.deck.DeckSection;
import forge.item.PaperCard;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Cards and decks as clients see them, and a client's decklist as one of Forge's decks.
 */
public final class DeckJson {
    private DeckJson() { }

    /** A card for the client: { name, set, art, number, img, type, cost, text, pt, mv, colors, identity, group, rarity }. */
    public static JsonObject card(PaperCard c, CardQuery.Facts f) {
        CardRules r = c.getRules();
        JsonObject o = new JsonObject();
        o.addProperty("name", c.getName());
        o.addProperty("set", c.getEdition());
        o.addProperty("art", c.getArtIndex());
        // A printing with a flavor name from its edition (Godzilla Series cards, custom editions).
        if (c.hasFlavorName()) o.addProperty("flavorName", c.getDisplayName());
        if (!forge.item.IPaperCard.NO_COLLECTOR_NUMBER.equals(c.getCollectorNumber())) o.addProperty("number", c.getCollectorNumber());
        // Forge's image key for this printing, for /img (CardImages).
        o.addProperty("img", c.getImageKey(false));
        o.addProperty("type", f != null ? f.typeLine() : r.getType().toString());
        String cost = r.getManaCost().getSimpleString();
        o.addProperty("cost", r.getManaCost().isNoCost() ? "" : cost);
        // For the card's text plate where there's no image (Alchemy's rebalanced cards aren't on Scryfall).
        String text = r.getOracleText();
        if (text != null && !text.isBlank()) o.addProperty("text", text.replace("\\n", "\n"));
        if (r.getPower() != null && r.getToughness() != null && !r.getPower().isEmpty()) o.addProperty("pt", r.getPower() + "/" + r.getToughness());
        else if (r.getInitialLoyalty() != null && !r.getInitialLoyalty().isEmpty()) o.addProperty("pt", r.getInitialLoyalty());
        o.addProperty("mv", r.getManaCost().getCMC());
        o.addProperty("colors", f != null ? f.colors() : letters(r.getColor()));
        o.addProperty("identity", f != null ? f.identity() : letters(r.getColorIdentity()));
        o.addProperty("group", f != null ? f.group() : group(r.getType()));
        o.addProperty("rarity", c.getRarity().name());
        return o;
    }

    /** The card's group in the deck list (an app's deck list), from its types. */
    static String group(CardType t) {
        if (t.isLand() && !t.isCreature()) return "land";
        if (t.isCreature()) return "creature";
        if (t.isPlaneswalker()) return "planeswalker";
        if (t.isBattle()) return "battle";
        if (t.isInstant()) return "instant";
        if (t.isSorcery()) return "sorcery";
        if (t.isArtifact()) return "artifact";
        if (t.isEnchantment()) return "enchantment";
        return "other";
    }

    public static String letters(ColorSet cs) {
        StringBuilder b = new StringBuilder();
        if (cs.hasWhite()) b.append('W');
        if (cs.hasBlue()) b.append('U');
        if (cs.hasBlack()) b.append('B');
        if (cs.hasRed()) b.append('R');
        if (cs.hasGreen()) b.append('G');
        return b.toString();
    }

    /** A deck's Commander, Main and Sideboard sections for the client: each card with its count. */
    public static JsonObject sectionsJson(Deck d) {
        JsonObject sections = new JsonObject();
        for (String s : DeckSections.SECTIONS) {
            JsonArray list = new JsonArray();
            CardPool p = d.get(DeckSection.valueOf(s));
            if (p != null) {
                List<Map.Entry<PaperCard, Integer>> rows = new ArrayList<>();
                p.forEach(rows::add);
                rows.sort(Comparator.comparing((Map.Entry<PaperCard, Integer> r) -> r.getKey().getName()).thenComparing(r -> r.getKey().getEdition()).thenComparingInt(r -> r.getKey().getArtIndex()));
                for (var r : rows) {
                    JsonObject c = card(r.getKey(), null);
                    c.addProperty("count", r.getValue());
                    list.add(c);
                }
            }
            sections.add(s, list);
        }
        return sections;
    }

    /** A deck as a client would send it (`decklist`): `build` makes the same one of it. */
    public static JsonObject decklist(Deck d) {
        JsonObject sections = new JsonObject();
        for (String s : DeckSections.SECTIONS) {
            CardPool p = d.get(DeckSection.valueOf(s));
            if (p == null || p.isEmpty()) continue;
            JsonArray list = new JsonArray();
            for (var e : p) {
                JsonObject c = new JsonObject();
                c.addProperty("name", e.getKey().getName());
                c.addProperty("set", e.getKey().getEdition());
                c.addProperty("art", e.getKey().getArtIndex());
                c.addProperty("count", e.getValue());
                list.add(c);
            }
            sections.add(s, list);
        }
        JsonObject o = new JsonObject();
        o.addProperty("name", d.getName());
        o.add("sections", sections);
        return o;
    }

    /** Puts the client's sections into a deck, each card found in Forge's card database. */
    public static Deck build(Deck d, List<DeckSections.Line> lines) { return build(d, lines, name -> null); }

    /** @param own a card that isn't in the database, by its name, or null */
    public static Deck build(Deck d, List<DeckSections.Line> lines, java.util.function.Function<String, PaperCard> own) {
        CardDb db = StaticData.instance().getCommonCards();
        Map<String, CardPool> pools = new LinkedHashMap<>();
        for (String s : DeckSections.SECTIONS) pools.put(s, new CardPool());
        for (DeckSections.Line l : lines) {
            PaperCard c = own.apply(l.name());
            pools.get(l.section()).add(c != null ? c : resolve(db, l), l.count());
        }
        for (var p : pools.entrySet()) d.putSection(DeckSection.valueOf(p.getKey()), p.getValue());
        return d;
    }

    /** The printing a client's card line names: its set and art, else its set, else Forge's default printing. */
    static PaperCard resolve(CardDb db, DeckSections.Line l) {
        PaperCard c = l.set() == null ? null : l.art() > 0 ? db.getCard(l.name(), l.set(), l.art()) : db.getCard(l.name(), l.set());
        if (c == null && l.set() != null) c = db.getCard(l.name(), l.set());
        if (c == null) c = db.getCard(l.name());
        if (c == null) throw new IllegalArgumentException("Forge has no card named " + l.name() + ".");
        return c;
    }
}
