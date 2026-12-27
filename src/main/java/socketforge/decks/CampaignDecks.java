package socketforge.decks;

import com.google.gson.JsonObject;
import forge.deck.Deck;
import forge.deck.DeckSection;
import forge.item.PaperCard;
import socketforge.adventure.saves.Campaign;
import socketforge.protocol.Json;

import java.io.IOException;

/**
 * The deck editor's messages about an Adventure character's cards and decks, which are in Adventure's own
 * saves (Campaign).
 */
final class CampaignDecks {
    private final DeckCatalog catalog;
    private final Campaign campaign;

    CampaignDecks(DeckCatalog catalog, Campaign campaign) {
        this.catalog = catalog;
        this.campaign = campaign;
    }

    /**
     * campaignCards: an Adventure character's collection, for a campaign deck's search: how many of each card
     * it owns (`owned`, by name) and the printing it owns of each (`printings`, as the editor shows a card).
     */
    JsonObject cards(String id) {
        if (id == null) throw new IllegalArgumentException("Which campaign?");
        forge.deck.CardPool collection = campaign.slot(id).collection();
        JsonObject owned = new JsonObject(), printings = new JsonObject();
        for (var e : Campaign.byName(collection).entrySet()) owned.addProperty(e.getKey(), e.getValue());
        for (var e : collection) {
            PaperCard c = e.getKey();
            if (!printings.has(c.getName())) printings.add(c.getName(), DeckJson.card(c, null));
        }
        JsonObject o = new JsonObject();
        o.addProperty("type", "campaignCards");
        o.addProperty("campaign", id);
        o.add("owned", owned);
        o.add("printings", printings);
        return o;
    }

    /**
     * A deck from an Adventure save, for the editor: as getDeck, with `campaign` saying which save and
     * slot, the save's version (for saveCampaignDeck), the character, whether Adventure is open, and
     * how many of each card the character owns.
     */
    JsonObject deck(String id) {
        Campaign.Key k = Campaign.key(id);
        Campaign.Slot s = campaign.slot(k.slot());
        Campaign.DeckRef d = s.decks().stream().filter(x -> x.index() == k.index()).findFirst().orElse(null);
        Deck deck = d != null ? d.deck() : new Deck("Deck " + (k.index() + 1));
        JsonObject o = new JsonObject();
        o.addProperty("type", "deck");
        o.addProperty("id", id);
        o.addProperty("name", deck.getName());
        o.addProperty("source", "Campaign");
        o.addProperty("kind", deck.has(DeckSection.Commander) && !deck.get(DeckSection.Commander).isEmpty() ? "commander" : "adventure");
        o.addProperty("editable", false);
        o.add("sections", DeckJson.sectionsJson(deck));
        o.add("campaign", campaignJson(s, k.index()));
        return o;
    }

    private JsonObject campaignJson(Campaign.Slot s, int index) {
        JsonObject c = new JsonObject();
        c.addProperty("save", s.id());
        c.addProperty("index", index);
        c.addProperty("version", s.version());
        c.addProperty("label", s.label());
        c.addProperty("character", s.character());
        c.addProperty("portrait", Campaign.portraitUrl(s));
        c.addProperty("adventureOpen", campaign.adventureOpen());
        JsonObject owned = new JsonObject();
        Campaign.byName(s.collection()).forEach(owned::addProperty);
        c.add("owned", owned);
        return c;
    }

    /** saveCampaignDeck: the deck in its save's slot (Campaign.saveDeck), then the deck again with the save's new version. */
    JsonObject save(JsonObject m) {
        Campaign.Key k = Campaign.key(Json.text(m, "id"));
        if (k == null) throw new IllegalArgumentException("Not a campaign deck.");
        String name = Json.text(m, "name");
        if (name == null || name.isBlank() || name.length() > 100) throw new IllegalArgumentException("Name the deck.");
        long version = m.has("version") && m.get("version").isJsonPrimitive() ? m.get("version").getAsLong() : -1;
        Deck d = DeckJson.build(new Deck(name.trim()), DeckSections.parse(m));
        try { campaign.saveDeck(k.slot(), k.index(), name, d, version); }
        catch (IOException ex) { throw new IllegalArgumentException("Couldn't save the deck in the Adventure save: " + ex.getMessage()); }
        catalog.reload();
        JsonObject o = deck(Json.text(m, "id"));
        o.addProperty("type", "deckSaved");
        return o;
    }

    /** closeAdventure: our Adventure saves its game and quits (Campaign.closeAdventure). */
    JsonObject closeAdventure() {
        campaign.closeAdventure();
        JsonObject o = new JsonObject();
        o.addProperty("type", "adventureClosed");
        return o;
    }
}
