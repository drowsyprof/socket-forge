package socketforge.decks;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import forge.StaticData;
import forge.card.CardDb;
import forge.deck.Deck;
import forge.deck.io.DeckSerializer;
import forge.item.PaperCard;
import socketforge.adventure.saves.Campaign;
import socketforge.media.TokenImages;
import socketforge.protocol.Json;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The deck editor's messages (protocol: Making and editing decks): a deck's cards, its checks
 * (DeckChecks), printings, decklists as text, and saving and deleting the player's own decks in Forge's
 * decks folder (DeckFiles), written by Forge's DeckSerializer as Forge's editor writes them. The decks in
 * an Adventure save are CampaignDecks'. The shape checks are in DeckFiles and DeckSections.
 */
public final class DeckEditing {
    private final DeckCatalog catalog;
    private final Path decks;
    /** The decks in the player's Adventure saves, or null on a host without them. */
    private final CampaignDecks campaign;

    public DeckEditing(DeckCatalog catalog, Path decks) { this(catalog, decks, null); }

    public DeckEditing(DeckCatalog catalog, Path decks, Campaign campaign) {
        this.catalog = catalog;
        this.decks = decks;
        this.campaign = campaign == null ? null : new CampaignDecks(catalog, campaign);
    }

    /** Answers a message (DeckMessages). Throws IllegalArgumentException with a message for the player. */
    JsonObject handle(String t, JsonObject m) {
        return switch (t) {
            case "campaignCards" -> campaign().cards(Json.text(m, "campaign"));
            case "getDeck" -> m.has("deck") && m.get("deck").isJsonObject()
                ? decklistDeck(m.getAsJsonObject("deck"))
                : getDeck(Json.text(m, "id"));
            case "checkDeck" -> checkWithPrecon(m);
            case "saveDeck" -> save(m);
            case "saveCampaignDeck" -> campaign().save(m);
            case "closeAdventure" -> campaign().closeAdventure();
            case "deleteDeck" -> delete(Json.text(m, "id"));
            case "cardPrintings" -> printings(Json.text(m, "name"));
            case "tokenPrintings" -> tokenPrintings(Json.text(m, "script"));
            case "importDeck" -> importDeck(Json.text(m, "text"), Json.text(m, "kind"));
            case "exportDeck" -> exportDeck(m);
            default -> throw new IllegalArgumentException("Unknown message: " + t);
        };
    }

    private CampaignDecks campaign() {
        if (campaign == null) throw new IllegalArgumentException("This host has no Adventure saves.");
        return campaign;
    }

    // ---------- A deck ----------

    /** getDeck: a deck's cards, tags, comment and key cards, and the tokens its cards make. */
    private JsonObject getDeck(String id) {
        if (Campaign.key(id) != null) return campaign().deck(id);
        DeckCatalog.Entry e = catalog.entries().get(id);
        if (e == null) throw new IllegalArgumentException("Unknown deck: " + id);
        JsonObject o = new JsonObject();
        o.addProperty("type", "deck");
        o.addProperty("id", id);
        o.addProperty("name", e.name());
        o.addProperty("source", e.source());
        String kind = DeckFiles.isMine(id) ? DeckFiles.kindOf(id) : e.format();
        o.addProperty("kind", kind == null ? e.format() : kind);
        o.addProperty("editable", DeckFiles.isMine(id));
        addDeck(o, e.deck(), e.formats());
        return o;
    }

    /**
     * getDeck with `deck`, a decklist ({ name, sections, tags, comment, keyCards }, sections as checkDeck's):
     * the deck as getDeck answers for a listed deck, with no id and not editable.
     */
    private static JsonObject decklistDeck(JsonObject list) {
        String name = Json.text(list, "name");
        Deck d = DeckJson.build(new Deck(name == null ? "" : name.trim()), DeckSections.parse(list));
        DeckCatalog.setTags(d, list);
        setComment(d, list);
        DeckCatalog.setKeyCards(d, list);
        String kind = DeckCatalog.formatOf(d);
        JsonObject o = new JsonObject();
        o.addProperty("type", "deck");
        o.addProperty("name", d.getName());
        o.addProperty("kind", kind);
        o.addProperty("editable", false);
        addDeck(o, d, List.of(kind));
        return o;
    }

    /** What getDeck says of a deck beyond its name and kind: formats, tags, comment, key cards, sections and tokens. */
    private static void addDeck(JsonObject o, Deck d, List<String> deckFormats) {
        // The formats the deck is for: its folder's kind, else its own.
        JsonArray formats = new JsonArray();
        for (String code : deckFormats) formats.add(code);
        o.add("formats", formats);
        // The deck's Forge tags and comment, as its file has them: what they mean is the app's.
        o.add("tags", DeckCatalog.tagsJson(d));
        if (d.getComment() != null) o.addProperty("comment", d.getComment());
        o.add("keyCards", DeckCatalog.keyCardsJson(d));
        o.add("sections", DeckJson.sectionsJson(d));
        // The tokens its cards make, each with Forge's default printing's picture.
        o.add("tokens", TokenImages.deckTokens(d));
    }

    /** tokenPrintings: every printing of a token, for the deck editor's token art picker. */
    private static JsonObject tokenPrintings(String script) {
        if (script == null || !script.matches("[a-z0-9_]+")) throw new IllegalArgumentException("Not a token: " + script);
        JsonObject o = new JsonObject();
        o.addProperty("type", "tokenPrintings");
        o.addProperty("script", script);
        o.addProperty("name", TokenImages.name(script));
        o.add("printings", TokenImages.printings(script));
        return o;
    }

    /**
     * Each card line's printing as Scryfall knows it, for the editor's prices: `printings`, by the
     * line's key ("name|set|art"), each `{ name, set, number, count }`,
     * `set` and `number` Scryfall's set code and collector number, left out where Forge has none.
     */
    private void addPrintings(JsonObject o, List<DeckSections.Line> lines) {
        CardDb db = StaticData.instance().getCommonCards();
        JsonObject byKey = new JsonObject();
        for (DeckSections.Line l : lines) {
            JsonObject p = DeckCatalog.scryfallPrinting(DeckJson.resolve(db, l));
            p.addProperty("count", l.count());
            String key = l.name() + "|" + (l.set() == null ? "" : l.set()) + "|" + l.art();
            if (byKey.has(key)) p.addProperty("count", l.count() + byKey.getAsJsonObject(key).get("count").getAsInt());
            byKey.add(key, p);
        }
        o.add("printings", byKey);
    }

    // ---------- Printings and decklists ----------

    /** Every printing Forge has of a card, newest set first. */
    private static JsonObject printings(String name) {
        if (name == null || name.isBlank()) throw new IllegalArgumentException("Which card?");
        List<PaperCard> all = new ArrayList<>(StaticData.instance().getCommonCards().getAllCards(name));
        if (all.isEmpty()) throw new IllegalArgumentException("Forge has no card named " + name + ".");
        var editions = StaticData.instance().getEditions();
        all.sort(Comparator.comparing((PaperCard c) -> {
            var e = editions.get(c.getEdition());
            return e == null || e.getDate() == null ? new java.util.Date(0) : e.getDate();
        }).reversed().thenComparing(PaperCard::getEdition).thenComparingInt(PaperCard::getArtIndex));
        JsonArray list = new JsonArray();
        for (PaperCard c : all) {
            JsonObject o = DeckJson.card(c, null);
            var e = editions.get(c.getEdition());
            if (e != null) {
                o.addProperty("setName", e.getName());
                if (e.getDate() != null) o.addProperty("released", new java.text.SimpleDateFormat("yyyy-MM-dd").format(e.getDate()));
            }
            list.add(o);
        }
        JsonObject o = new JsonObject();
        o.addProperty("type", "printings");
        o.addProperty("name", all.get(0).getName());
        o.add("cards", list);
        return o;
    }

    /** A decklist read by Forge's importer (DeckText), as a deck's sections and the lines Forge couldn't use. */
    private static JsonObject importDeck(String text, String kind) {
        DeckFiles.folderOf(kind);
        DeckText.Imported in = DeckText.read(text, !kind.equals("constructed"));
        JsonObject o = new JsonObject();
        o.addProperty("type", "deckImport");
        if (in.name() != null) o.addProperty("name", in.name());
        o.add("sections", DeckJson.sectionsJson(in.deck()));
        JsonArray problems = new JsonArray();
        for (DeckText.Problem p : in.problems()) {
            JsonObject q = new JsonObject();
            q.addProperty("code", p.code());
            q.addProperty("line", p.line());
            if (p.message() != null) q.addProperty("message", p.message());
            problems.add(q);
        }
        o.add("problems", problems);
        return o;
    }

    /** The deck as text, by Forge (DeckText): `printings` keeps each card's set. */
    private static JsonObject exportDeck(JsonObject m) {
        String name = Json.text(m, "name");
        Deck d = DeckJson.build(new Deck(name == null ? "" : name.trim()), DeckSections.parse(m));
        boolean printings = m.has("printings") && m.get("printings").isJsonPrimitive() && m.get("printings").getAsBoolean();
        JsonObject o = new JsonObject();
        o.addProperty("type", "deckExport");
        o.addProperty("text", DeckText.write(d, printings));
        return o;
    }

    // ---------- Save and delete ----------

    private JsonObject save(JsonObject m) {
        String id = Json.text(m, "id"), from = Json.text(m, "from"), name = Json.text(m, "name"), kind = Json.text(m, "kind");
        if (id != null && !DeckFiles.isMine(id)) throw new IllegalArgumentException("Only your own decks can be saved over. Copy this one to edit it.");
        DeckFiles.folderOf(kind);
        List<DeckSections.Line> lines = DeckSections.parse(m);
        Path target = DeckFiles.target(decks, id, kind, name);
        Path old = id == null ? null : DeckFiles.file(decks, id);
        boolean replace = m.has("replace") && m.get("replace").isJsonPrimitive() && m.get("replace").getAsBoolean();
        if (Files.exists(target) && !target.equals(old) && !replace) {
            throw new Refused("There's already a deck named " + name.trim() + ".", "deckExists");
        }
        // Keep what the deck's file has beyond its cards (its comment, tags, AI hints, other sections).
        String base = id != null ? id : from;
        DeckCatalog.Entry e = base == null ? null : catalog.entries().get(base);
        if (base != null && e == null) throw new IllegalArgumentException("Unknown deck: " + base);
        Deck d = e == null ? new Deck(name.trim()) : new Deck(e.deck(), name.trim());
        DeckJson.build(d, lines);
        // tags, comment and keyCards: the deck's own, as the app gives them. Left out, the file's stay.
        DeckCatalog.setTags(d, m);
        setComment(d, m);
        DeckCatalog.setKeyCards(d, m);
        try {
            Files.createDirectories(target.getParent());
            DeckSerializer.writeDeck(d, target.toFile());
            if (old != null && !old.equals(target)) Files.deleteIfExists(old);
        } catch (IOException ex) {
            throw new IllegalArgumentException("Couldn't save the deck: " + ex.getMessage());
        }
        catalog.reload();
        JsonObject o = new JsonObject();
        o.addProperty("type", "deckSaved");
        o.addProperty("id", DeckFiles.id(decks, target));
        return o;
    }

    /** comment: the deck's Forge comment, as the app gives it; null or "" clears it. Left out, the file's stays. */
    static void setComment(Deck d, JsonObject m) {
        if (!m.has("comment")) return;
        String c = m.get("comment").isJsonNull() ? null : m.get("comment").getAsString();
        if (c != null && c.length() > 2000) throw new IllegalArgumentException("A deck's comment is at most 2,000 characters.");
        d.setComment(c == null || c.isBlank() ? null : c);
    }

    /**
     * checkDeck: Forge's checks of the deck (check), with its Scryfall printings, and with `lines` the
     * deck as it would be saved with the message's `name`, `tags` and `comment`, line by line
     * (DeckCatalog.deckLines, as `lines`), for the app to judge.
     */
    private JsonObject checkWithPrecon(JsonObject m) {
        List<DeckSections.Line> lines = DeckSections.parse(m);
        Deck d = DeckJson.build(new Deck("check"), lines);
        JsonObject o = DeckChecks.check(d);
        addPrintings(o, lines);
        if (m.has("lines") && m.get("lines").isJsonPrimitive() && m.get("lines").getAsBoolean()) {
            String name = Json.text(m, "name");
            d.setName(name == null ? "" : name.trim());
            DeckCatalog.setTags(d, m);
            setComment(d, m);
            DeckCatalog.setKeyCards(d, m);
            o.add("lines", DeckCatalog.deckLines(null, null, d));
        }
        return o;
    }

    private JsonObject delete(String id) {
        Path f = DeckFiles.file(decks, id);
        try { Files.deleteIfExists(f); }
        catch (IOException ex) { throw new IllegalArgumentException("Couldn't delete the deck: " + ex.getMessage()); }
        catalog.reload();
        JsonObject o = new JsonObject();
        o.addProperty("type", "deckDeleted");
        o.addProperty("id", id);
        return o;
    }

    /** A refusal with its own error code. */
    public static final class Refused extends IllegalArgumentException {
        public final String code;
        public Refused(String message, String code) { super(message); this.code = code; }
    }
}
