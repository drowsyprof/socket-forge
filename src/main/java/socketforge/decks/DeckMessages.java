package socketforge.decks;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import forge.deck.Deck;
import socketforge.config.Settings;
import socketforge.media.TokenImages;
import socketforge.players.Connection;
import socketforge.players.Players;
import socketforge.protocol.Json;
import socketforge.protocol.Messages;
import socketforge.protocol.Request;
import socketforge.protocol.Role;

import java.util.List;

/** The messages about decks: the deck list, the deck editor's, and decks people bring with them. */
public final class DeckMessages {
    private final DeckCatalog catalog;
    private final Settings settings;
    private final Players players;
    /** The deck editor, or null where this server has no decks folder of its own (inside Adventure). */
    private DeckEditing deckEditing;

    public DeckMessages(DeckCatalog catalog, Settings settings, Players players) {
        this.catalog = catalog;
        this.settings = settings;
        this.players = players;
    }

    /** Sets the deck editor, once Forge has its folders. */
    public void edits(DeckEditing editing) { deckEditing = editing; }

    public void register(Messages messages) {
        // The first list takes seconds: Forge checks every deck for every format.
        messages.on("listDecks", Role.PLAYER, r -> r.onOwnThread(() -> r.reply(catalog.toJson(seesSaved(r.from)))));
        messages.on("unknownCards", Role.PLAYER, r -> r.reply(unknownCards(r.message)));
        messages.on("broughtDeck", Role.PLAYER, r -> {
            try { r.reply(broughtDeck(r.message)); }
            catch (IllegalArgumentException e) { r.error(e.getMessage(), code(e)); }
        });
        messages.on("getDeck", Role.PLAYER, r -> {
            String id = Json.text(r.message, "id");
            if (id != null && !seesSaved(r.from) && !DeckCatalog.isForEveryone(id)) r.error("The admin of this server doesn't share that deck.", "notAllowed");
            else edit(r);
        });
        messages.on(List.of("checkDeck", "cardPrintings", "tokenPrintings", "importDeck", "exportDeck"), Role.PLAYER, this::edit);
        // Finding every token's picture takes a moment the first time.
        messages.on("listTokens", Role.PLAYER, r -> r.onOwnThread(() -> {
            JsonObject m = new JsonObject();
            m.addProperty("type", "tokens");
            m.add("tokens", tokens());
            r.reply(m);
        }));
        messages.on("campaignCards", Role.ADMIN, this::edit);
        // These write to Forge's decks folder, which changes the deck list everyone sees. It is sent after
        // the answer, since reading every deck again can take longer than a client waits for one.
        messages.on(List.of("saveDeck", "deleteDeck", "saveCampaignDeck"), Role.ADMIN, r -> { if (edit(r)) sendDecks(); });
        // Waits until Adventure has saved and quit.
        messages.on("closeAdventure", Role.ADMIN, r -> r.onOwnThread(() -> { if (edit(r)) sendDecks(); }));
    }

    /** Whether a connection may see the decks saved on this computer, and not only Forge's precons. */
    private boolean seesSaved(Connection c) { return c.player.admin || settings.now().shareSavedDecks(); }

    private JsonArray tokens;

    private synchronized JsonArray tokens() { return tokens == null ? tokens = TokenImages.all() : tokens; }

    /** Has the deck editor answer. False when it refused. */
    private boolean edit(Request r) {
        if (deckEditing == null) { r.error("This server has no decks folder.", "deckFailed"); return false; }
        try { r.reply(deckEditing.handle(r.type, r.message)); return true; }
        catch (IllegalArgumentException e) { r.error(e.getMessage(), code(e)); return false; }
    }

    private static String code(IllegalArgumentException e) { return e instanceof DeckEditing.Refused r ? r.code : "deckFailed"; }

    /** Sends everyone the decks they may see, and new decks' facts to whoever hears events. */
    public void sendDecks() {
        sendFacts(catalog.unsent());
        JsonObject all = null, forges = null;
        for (Connection c : players.connections()) {
            if (seesSaved(c)) c.send(all == null ? all = catalog.toJson(true) : all);
            else c.send(forges == null ? forges = catalog.toJson(false) : forges);
        }
    }

    /** Sends the facts of every listed deck to a connection that hears events. Reading every deck can take seconds. */
    public void sendAllFacts(Connection c) {
        Thread t = new Thread(() -> { JsonObject m = factsJson(catalog.allFacts()); if (m != null) c.send(m); }, "Deck-facts");
        t.setDaemon(true);
        t.start();
    }

    private void sendFacts(List<JsonObject> facts) { JsonObject m = factsJson(facts); if (m != null) players.sendEvents(m); }

    private static JsonObject factsJson(List<JsonObject> facts) {
        if (facts.isEmpty()) return null;
        JsonObject m = new JsonObject();
        m.addProperty("type", "deckFacts");
        JsonArray a = new JsonArray();
        facts.forEach(a::add);
        m.add("decks", a);
        return m;
    }

    /** unknownCards: which of `names` Forge has no card of, as `unknown`. */
    private static JsonObject unknownCards(JsonObject m) {
        JsonArray unknown = new JsonArray();
        if (m.has("names") && m.get("names").isJsonArray()) for (var e : m.getAsJsonArray("names")) {
            String n = e.getAsString();
            if (forge.StaticData.instance().getCommonCards().getCard(n) == null && forge.StaticData.instance().getVariantCards().getCard(n) == null) unknown.add(n);
        }
        JsonObject o = new JsonObject();
        o.addProperty("type", "unknownCards");
        o.add("unknown", unknown);
        return o;
    }

    /**
     * broughtDeck: a deck someone brings with them, checked with Forge: each card
     * must be one of Forge's, and the deck must keep to Forge's rules for its kind and the lobby's filter
     * (DeckCatalog.broughtProblem), unless the lobby has no deck rules. Answers with its name, kind,
     * `problem` (Forge's, when it has one), `look` (DeckCatalog.addLook) and `deck`, its facts
     * (DeckFacts.facts). Nothing is kept: the client sends the deck again when it is played.
     */
    static JsonObject broughtDeck(JsonObject m) {
        String name = Json.text(m, "name");
        name = name == null || name.isBlank() ? "A deck" : name.trim();
        if (name.length() > 100) name = name.substring(0, 100);
        Deck d = DeckEditing.build(new Deck(name), DeckSections.parse(m));
        DeckCatalog.setKeyCards(d, m);
        String kind = DeckCatalog.formatOf(d);
        boolean anyDeck = m.has("anyDeck") && m.get("anyDeck").isJsonPrimitive() && m.get("anyDeck").getAsBoolean();
        JsonObject o = new JsonObject();
        o.addProperty("type", "broughtDeck");
        o.addProperty("name", d.getName());
        o.addProperty("kind", kind);
        String problem = DeckCatalog.broughtProblem(d, kind, Json.text(m, "filter"), anyDeck);
        if (problem != null) o.addProperty("problem", problem);
        JsonObject look = new JsonObject();
        DeckCatalog.addLook(look, d, kind);
        o.add("look", look);
        o.add("deck", DeckFacts.facts("brought", d, kind, null));
        return o;
    }
}
