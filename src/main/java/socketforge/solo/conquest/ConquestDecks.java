package socketforge.solo.conquest;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import forge.StaticData;
import forge.card.CardEdition;
import forge.deck.CardPool;
import forge.deck.Deck;
import forge.deck.DeckFormat;
import forge.deck.DeckSection;
import forge.gamemodes.planarconquest.ConquestCommander;
import forge.gamemodes.planarconquest.ConquestUtil;
import forge.item.PaperCard;
import socketforge.decks.DeckJson;
import socketforge.decks.LimitedPool;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A commander's deck, and the cards it can take (ConquestDeckEditor).
 */
final class ConquestDecks {
    private ConquestDecks() { }

    /**
     * A commander's deck for Forge's conquest deck editor (FDeckEditor.EditorConfigPlanarConquest): the
     * commander, the deck, and the cards it can take: the unlocked cards outside exile
     * (ConquestUtil.getAvailablePool), in the sideboard, and basic lands in any number.
     */
    static JsonObject deck(ConquestCommander c) {
        Deck d = c.getDeck();
        JsonObject m = new JsonObject();
        m.addProperty("type", "conquestDeck");
        m.addProperty("kind", "conquest");
        m.addProperty("name", c.getName());
        m.add("commander", ConquestJson.card(c.getCard()));
        Map<String, Integer> pool = available(), deck = new LinkedHashMap<>();
        for (var e : d.getMain()) deck.merge(e.getKey().getName(), e.getValue(), Integer::sum);
        Map<String, Integer> rest = LimitedPool.rest(pool, deck);
        JsonObject sections = new JsonObject();
        JsonArray cmd = new JsonArray();
        JsonObject cc = ConquestJson.card(c.getCard());
        cc.addProperty("count", 1);
        cmd.add(cc);
        sections.add("Commander", cmd);
        sections.add("Main", DeckJson.sectionsJson(d).get("Main"));
        JsonArray side = new JsonArray();
        Map<String, PaperCard> printing = printings();
        for (var e : rest.entrySet()) {
            PaperCard pc = printing.get(e.getKey());
            if (pc == null || pc.getName().equals(c.getName())) continue;
            JsonObject o = ConquestJson.card(pc);
            o.addProperty("count", e.getValue());
            side.add(o);
        }
        sections.add("Sideboard", side);
        m.add("sections", sections);
        String problem = DeckFormat.PlanarConquest.getDeckConformanceProblem(d);
        if (problem != null) m.addProperty("problem", problem);
        return m;
    }

    /** The cards a deck can take, by name: ConquestUtil.getAvailablePool, each printing once. */
    private static Map<String, Integer> available() {
        Map<String, Integer> m = new LinkedHashMap<>();
        for (var e : ConquestUtil.getAvailablePool()) m.merge(e.getKey().getName(), e.getValue(), Integer::sum);
        return m;
    }

    private static Map<String, PaperCard> printings() {
        Map<String, PaperCard> m = new LinkedHashMap<>();
        for (var e : ConquestUtil.getAvailablePool()) m.putIfAbsent(e.getKey().getName(), e.getKey());
        return m;
    }

    /**
     * Saves a commander's deck: main is a list of { name, count }, each from the available cards (and
     * any number of basic lands, from the planes' sets as Forge's basic land dialog offers them). The
     * deck keeps its commander; Forge's deck rules are checked when the commander battles.
     */
    static void save(ConquestCommander c, JsonArray main) {
        Map<String, Integer> want = new LinkedHashMap<>();
        for (JsonElement e : main) {
            JsonObject o = e.getAsJsonObject();
            int n = o.has("count") ? o.get("count").getAsInt() : 1;
            if (n < 0 || n > 250) throw new IllegalArgumentException("Bad count for " + ConquestJson.str(o, "name"));
            if (n > 0) want.merge(ConquestJson.str(o, "name"), n, Integer::sum);
        }
        String problem = LimitedPool.problem(available(), want);
        if (problem != null) throw new IllegalArgumentException(problem.replace("pool", "collection"));
        Deck old = c.getDeck();
        Map<String, PaperCard> printing = new LinkedHashMap<>();
        for (var e : old.getMain()) printing.putIfAbsent(e.getKey().getName(), e.getKey());
        printings().forEach(printing::putIfAbsent);
        Deck d = new Deck(c.getName());
        d.setDirectory(old.getDirectory());
        d.getOrCreate(DeckSection.Commander).add(c.getCard());
        CardPool cards = new CardPool();
        for (var e : want.entrySet()) {
            PaperCard pc = printing.get(e.getKey());
            if (pc == null && LimitedPool.BASICS.contains(e.getKey())) pc = basic(e.getKey(), old);
            if (pc == null) throw new IllegalArgumentException("Forge has no card named " + e.getKey() + ".");
            cards.add(pc, e.getValue());
        }
        d.getMain().addAll(cards);
        ConquestSaves.controller().getDecks().add(d);
        c.reloadDeck();
    }

    /** A basic land from the first of the planes' sets that has one (ConquestUtil.getBasicLandSets), else Forge's default printing. */
    private static PaperCard basic(String name, Deck deck) {
        try {
            for (CardEdition ed : ConquestUtil.getBasicLandSets(deck)) {
                PaperCard pc = StaticData.instance().getCommonCards().getCard(name, ed.getCode());
                if (pc != null) return pc;
            }
        } catch (RuntimeException e) { /* fall back */ }
        return StaticData.instance().getCommonCards().getCard(name);
    }
}
