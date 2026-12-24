package socketforge.decks;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import forge.card.ColorSet;
import forge.deck.Deck;
import forge.deck.io.DeckSerializer;
import forge.item.PaperCard;
import socketforge.adventure.saves.Campaign;
import socketforge.solo.limited.Limited;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Decks an app can pick from: the player's own (DeckFiles), the player's campaign
 * decks (Campaign) and Forge's precons. Loaded once, on first use.
 */
public final class DeckCatalog {
    /**
     * A listed deck. format: "commander" when the deck has a commander (Commander, Brawl, Oathbreaker),
     * else "constructed". facts: Forge's facts of it (DeckFacts.facts). legal: the formats Forge's own checks pass (DeckFacts.legal);
     * formats: the ones it is for (DeckFacts.formats).
     */
    public static final class Entry {
        private final String id, name, source, format;
        private final Deck deck;
        private final JsonObject facts;
        private final List<String> legal, formats;

        Entry(String id, String name, String source, Deck deck) {
            this.id = id;
            this.name = name;
            this.source = source;
            this.deck = deck;
            this.format = kindOf(id, deck);
            this.facts = DeckFacts.facts(id, deck, format, DeckFiles.kindOf(id));
            this.legal = DeckFacts.legal(facts);
            this.formats = DeckFacts.formats(facts);
        }

        String id() { return id; }
        public String name() { return name; }
        public String source() { return source; }
        Deck deck() { return deck; }
        public String format() { return format; }
        JsonObject facts() { return facts; }
        String hash() { return facts.get("hash").getAsString(); }
        List<String> legal() { return legal; }
        List<String> formats() { return formats; }
    }

    // ---------- Facts for the app ----------

    /** The hash of the facts last sent to the app, by deck id (deckFacts). */
    private final Map<String, String> sent = new java.util.concurrent.ConcurrentHashMap<>();

    /** The facts of every listed deck whose present version the app hasn't been sent, marked sent. */
    public List<JsonObject> unsent() {
        List<JsonObject> out = new ArrayList<>();
        for (Entry e : entries().values()) {
            if (e.facts() == null || e.hash().equals(sent.get(e.id()))) continue;
            sent.put(e.id(), e.hash());
            out.add(e.facts());
        }
        return out;
    }

    /** The facts of every listed deck, for an app that has just connected. */
    public List<JsonObject> allFacts() {
        List<JsonObject> out = new ArrayList<>();
        for (Entry e : entries().values()) if (e.facts() != null) {
            sent.put(e.id(), e.hash());
            out.add(e.facts());
        }
        return out;
    }

    /**
     * Forge's problem with a deck under a DeckFormat's rules and card pool, or null. Forge's
     * getDeckConformanceProblem leaves out the card pool of formats that filter printings (Brawl's
     * sets, Commander's and Oathbreaker's ban lists); Forge's own deck lists add it
     * (DeckProxy.getAllBrawlDecks, DeckFormat.hasLegalCardsPredicate), card by card as isLegalCard does.
     */
    static String deckRulesProblem(forge.deck.DeckFormat df, String name, Deck d) {
        String p = df.getDeckConformanceProblem(d);
        if (p != null) return p;
        List<String> bad = new ArrayList<>();
        for (var c : d.getAllCardsInASinglePool()) if (!df.isLegalCard(c.getKey())) bad.add(c.getKey().getName());
        return bad.isEmpty() ? null : "not legal in " + name + ": " + String.join(", ", bad) + ".";
    }

    /**
     * Forge's problem with a deck in one of DeckFormats' formats, or null when it's legal. A commander
     * format uses its GameType's deck rules and card pool, as Forge's lobby and deck lists do; a
     * constructed format uses Constructed's deck rules and then the card pool of Forge's GameFormat of
     * that name.
     */
    public static String problem(DeckFormats.Format f, Deck d) { return problem(f, d, () -> constructedProblem(d)); }

    /** Forge's problem with a deck under Constructed's deck rules, or null. */
    static String constructedProblem(Deck d) { return forge.deck.DeckFormat.Constructed.getDeckConformanceProblem(d); }

    /** @param constructed the deck's constructedProblem, which many formats share */
    static String problem(DeckFormats.Format f, Deck d, java.util.function.Supplier<String> constructed) {
        try {
            if (f.gameType() != null) {
                String p = deckRulesProblem(forge.game.GameType.valueOf(f.gameType()).getDeckFormat(), f.name(), d);
                if (p != null || f.gameFormat() == null) return p;
                // Duel Commander, PreDH: Commander's deck rules, then the card pool of Forge's format.
                forge.game.GameFormat gf = forge.model.FModel.getFormats().get(f.gameFormat());
                return gf == null ? "Forge has no " + f.name() + " format." : gf.getDeckConformanceProblem(d);
            }
            String p = constructed.get();
            if (p != null) return p;
            forge.game.GameFormat gf = forge.model.FModel.getFormats().get(f.gameFormat());
            return gf == null ? "Forge has no " + f.name() + " format." : gf.getDeckConformanceProblem(d);
        } catch (RuntimeException e) {
            return "Forge couldn't check it: " + e.getMessage();
        }
    }

    /**
     * Moves back into the Commander section the cards the deck's file lists there and Forge's
     * reader moved to the main deck (DeckFiles.commanderNames): a legendary Equipment an app's format lets lead.
     */
    public static void restoreCommanders(Deck d, Path file) {
        List<String> names;
        try { names = DeckFiles.commanderNames(java.nio.file.Files.readAllLines(file)); }
        catch (java.io.IOException e) { return; }
        forge.deck.CardPool main = d.getMain();
        for (String name : names) {
            if (d.has(forge.deck.DeckSection.Commander) && d.get(forge.deck.DeckSection.Commander).countByName(name) > 0) continue;
            for (var e : new ArrayList<>(main.toFlatList())) {
                if (!e.getName().equals(name)) continue;
                main.remove(e, 1);
                d.getOrCreate(forge.deck.DeckSection.Commander).add(e, 1);
                break;
            }
        }
    }

    /** The most cards a deck a player brings may have, across its sections. */
    private static final int MAX_BROUGHT = 1000;

    /** What is wrong with a deck that is too big to play, or null. */
    public static String tooBig(Deck d) {
        int n = 0;
        for (var s : d) n += s.getValue().countAll();
        return n > MAX_BROUGHT ? "That deck has more than " + MAX_BROUGHT + " cards." : null;
    }

    /**
     * Forge's problem with a deck a guest brings to a lobby of a kind ("constructed" or "commander")
     * and filter (a DeckFormats code, or null), or null. With a filter, the format's rules and card
     * pool, as the deck list's `legal` has them; without one, Forge's deck rules for the kind
     * (Constructed's, or Commander's with its card pool), as a start without allowIllegal checks them.
     */
    public static String broughtProblem(Deck d, String kind, String filter) { return broughtProblem(d, kind, filter, false); }

    /** As broughtProblem, and with anyDeck (a game with no deck rules: Open) only the size cap applies. */
    public static String broughtProblem(Deck d, String kind, String filter, boolean anyDeck) {
        String big = tooBig(d);
        if (big != null || anyDeck) return big;
        if (filter != null) {
            DeckFormats.Format f = DeckFormats.of(filter);
            if (f == null) throw new IllegalArgumentException("Unknown format: " + filter);
            return problem(f, d);
        }
        try {
            if (kind.equals("commander")) return deckRulesProblem(forge.game.GameType.Commander.getDeckFormat(), "Commander", d);
            if (kind.equals("constructed")) return forge.deck.DeckFormat.Constructed.getDeckConformanceProblem(d);
        } catch (RuntimeException e) {
            return "Forge couldn't check it: " + e.getMessage();
        }
        return null;
    }

    /**
     * A deck's cards, line by line as Forge has them, for an app's own checks: each line's name, count,
     * section and Forge set, its printing as Scryfall knows it (`scryfall`: set code and collector
     * number, where Forge has them), whether it is a basic land and whether Forge's AI plays it
     * (CardAiHints.getRemAIDecks, the "RemAIDeck" SVar of a card script); with the deck's facts
     * (DeckFacts.facts).
     * @param file   the deck's file name without ".dck", or null for a deck not saved yet
     * @param folder the subfolder it is in, or null
     */
    static JsonObject deckLines(String file, String folder, Deck d) {
        JsonArray cards = new JsonArray();
        for (String s : DeckSections.SECTIONS) {
            var section = forge.deck.DeckSection.valueOf(s);
            if (!d.has(section)) continue;
            for (var e : d.get(section)) {
                PaperCard c = e.getKey();
                JsonObject o = new JsonObject();
                o.addProperty("name", c.getName());
                o.addProperty("count", e.getValue());
                o.addProperty("section", s);
                o.addProperty("set", c.getEdition());
                JsonObject sf = scryfallPrinting(c);
                sf.remove("name");
                if (sf.size() > 0) o.add("scryfall", sf);
                o.addProperty("basicLand", c.getRules().getType().isBasicLand());
                o.addProperty("aiPlays", !c.getRules().getAiHints().getRemAIDecks());
                cards.add(o);
            }
        }
        JsonObject f = new JsonObject();
        if (file != null) f.addProperty("file", file);
        if (folder != null) f.addProperty("folder", folder);
        f.addProperty("name", d.getName());
        if (d.getComment() != null) f.addProperty("comment", d.getComment());
        f.add("keyCards", keyCardsJson(d));
        f.add("cards", cards);
        String kind = formatOf(d);
        f.add("deck", DeckFacts.facts(file == null ? "check" : file, d, kind, null));
        return f;
    }

    /** A deck's key cards (Forge's KeyCards= header line), as the deck file names them. */
    static JsonArray keyCardsJson(Deck d) {
        JsonArray a = new JsonArray();
        for (String k : d.getKeyCards()) a.add(k);
        return a;
    }

    /**
     * keyCards: the deck's key cards, as the app gives them (names; an empty list clears them). Left
     * out, the deck's own stay. At most 10, each a card name of at most 200 characters.
     */
    public static void setKeyCards(Deck d, JsonObject m) {
        if (!m.has("keyCards") || m.get("keyCards").isJsonNull()) return;
        if (!m.get("keyCards").isJsonArray()) throw new IllegalArgumentException("keyCards is a list of card names.");
        JsonArray a = m.getAsJsonArray("keyCards");
        if (a.size() > 10) throw new IllegalArgumentException("A deck has at most 10 key cards.");
        for (String k : d.getKeyCards()) d.removeKeyCard(k);
        for (var e : a) {
            if (!e.isJsonPrimitive() || e.getAsString().isBlank() || e.getAsString().length() > 200 || e.getAsString().contains(";"))
                throw new IllegalArgumentException("A key card is a card's name.");
            d.addKeyCard(e.getAsString());
        }
    }

    /** A printing as Scryfall knows it: { name, set, number }, `set` its set's Scryfall code, `set` and `number` left out where Forge has neither. */
    static JsonObject scryfallPrinting(PaperCard c) {
        forge.card.CardEdition ed = forge.StaticData.instance().getEditions().get(c.getEdition());
        String set = ed == null ? null : ed.getScryfallCode();
        String number = c.getCollectorNumber();
        JsonObject o = new JsonObject();
        o.addProperty("name", c.getName());
        if (set == null || set.isBlank() || number == null || number.isBlank() || number.equals(forge.item.IPaperCard.NO_COLLECTOR_NUMBER)) return o;
        o.addProperty("set", set);
        o.addProperty("number", number);
        return o;
    }

    /**
     * A listed deck's kind: one of the player's own by its folder (DeckFiles), so an unfinished deck
     * in the Commander folder with no commander yet is still a commander deck; any other by formatOf.
     */
    static String kindOf(String id, Deck d) {
        String folder = DeckFiles.kindOf(id);
        if (folder == null) return formatOf(d);
        return DeckFiles.isCommanderKind(folder) ? "commander" : "constructed";
    }

    /** A deck's Forge tags, sorted as Forge keeps them. */
    public static JsonArray tagsJson(Deck d) {
        JsonArray a = new JsonArray();
        for (String t : new java.util.TreeSet<>(d.getTags())) a.add(t);
        return a;
    }

    /**
     * Replaces a deck's tags with a message's `tags` (a list of strings), when it has them. Forge
     * splits a deck's tags at commas, so a tag may hold none.
     */
    public static void setTags(Deck d, JsonObject m) {
        if (!m.has("tags") || m.get("tags").isJsonNull()) return;
        if (!m.get("tags").isJsonArray()) throw new IllegalArgumentException("tags is a list of strings.");
        java.util.Set<String> tags = new java.util.LinkedHashSet<>();
        for (var e : m.getAsJsonArray("tags")) {
            String t = e.isJsonPrimitive() ? e.getAsString().trim() : "";
            if (t.isEmpty() || t.length() > 400 || t.contains(",") || t.contains("\n")) throw new IllegalArgumentException("Not a deck tag: " + e);
            tags.add(t);
        }
        if (tags.size() > 200) throw new IllegalArgumentException("A deck has at most 200 tags.");
        d.getTags().clear();
        d.getTags().addAll(tags);
    }

    public static String formatOf(Deck d) {
        return d.has(forge.deck.DeckSection.Commander) && !d.get(forge.deck.DeckSection.Commander).isEmpty() ? "commander" : "constructed";
    }

    private final List<Path[]> sources = new ArrayList<>(); // [folder] with a label kept alongside
    private final List<String> labels = new ArrayList<>();
    private final List<String> prefixes = new ArrayList<>();
    /** Whether each source's subfolders are read too. */
    private final List<Boolean> trees = new ArrayList<>();
    private Map<String, Entry> entries;
    /** When each of the player's own deck files was last written, by id (epoch milliseconds). */
    private final Map<String, Long> modified = new java.util.HashMap<>();
    private final Random random = new Random();

    public DeckCatalog add(String prefix, String label, Path folder) { return add(prefix, label, folder, false); }

    /** The prefixes of the folders a random deck is picked from: Forge's precons. */
    private static final java.util.Set<String> RANDOM_PREFIXES = java.util.Set.of("precon", "commander");

    /** Lists the decks in a folder, ids {@code <prefix>:<file name>}; with `tree`, in its subfolders too. */
    public DeckCatalog add(String prefix, String label, Path folder, boolean tree) {
        prefixes.add(prefix);
        labels.add(label);
        sources.add(new Path[]{folder});
        trees.add(tree);
        return this;
    }

    /** Forge's decks folder, for the player's own decks (DeckFiles), or null. */
    private Path mine;

    /** Lists the player's own decks first: every deck in the editor's folders under Forge's decks folder, and their subfolders. */
    public DeckCatalog addMine(Path decks) {
        mine = decks;
        return this;
    }

    /** The player's Adventure saves, whose decks are listed after their own (Campaign), or null. */
    private Campaign campaign;
    private Map<String, Campaign.Slot> campaignRead;

    public DeckCatalog addCampaign(Campaign c) {
        campaign = c;
        return this;
    }

    public Campaign campaign() { return campaign; }

    /** Forgets the decks read, so the next use reads them again (after a deck is saved or deleted). */
    synchronized void reload() { entries = null; }

    public synchronized Map<String, Entry> entries() {
        // A save Adventure has written since is read again (Campaign.slots keeps its map until then).
        if (entries != null && campaign != null && campaign.slots() != campaignRead) entries = null;
        if (entries != null) return entries;
        entries = new LinkedHashMap<>();
        if (mine != null) {
            List<Entry> own = new ArrayList<>();
            for (String folder : DeckFiles.FOLDERS.values()) {
                Path dir = mine.resolve(folder);
                if (!java.nio.file.Files.isDirectory(dir)) continue;
                try (var walk = java.nio.file.Files.walk(dir)) {
                    for (Path f : walk.filter(p -> p.toString().endsWith(".dck") && java.nio.file.Files.isRegularFile(p)).toList()) {
                        Deck d = DeckSerializer.fromFile(f.toFile());
                        if (d == null) continue;
                        restoreCommanders(d, f);
                        String id = DeckFiles.id(mine, f);
                        modified.put(id, java.nio.file.Files.getLastModifiedTime(f).toMillis());
                        own.add(new Entry(id, d.getName(), "My decks", d));
                    }
                } catch (java.io.IOException | RuntimeException e) {
                    System.err.println("Couldn't read the decks in " + dir + ": " + e);
                }
            }
            own.sort(Comparator.comparing(e -> e.name().toLowerCase(java.util.Locale.ROOT)));
            for (Entry e : own) entries.put(e.id(), e);
        }
        if (campaign != null) {
            campaignRead = campaign.slots();
            for (Campaign.Slot s : campaignRead.values()) {
                for (Campaign.DeckRef d : s.decks()) {
                    String id = s.deckId(d.index());
                    entries.put(id, new Entry(id, d.name(), "Campaign", d.deck()));
                }
            }
        }
        for (int i = 0; i < sources.size(); i++) {
            for (File f : deckFiles(sources.get(i)[0], trees.get(i))) {
                Deck d = DeckSerializer.fromFile(f);
                if (d == null) continue;
                restoreCommanders(d, f.toPath());
                // Forge's general precon folder repeats 60 of its Commander precons; list those once.
                if (prefixes.get(i).equals("precon") && formatOf(d).equals("commander")) continue;
                String id = prefixes.get(i) + ":" + f.getName().replaceFirst("\\.dck$", "");
                entries.put(id, new Entry(id, d.getName(), labels.get(i), d));
            }
        }
        return entries;
    }

    /** The .dck files in a folder, and with `tree` in its subfolders, sorted by file name. */
    public static List<File> deckFiles(Path folder, boolean tree) {
        if (!java.nio.file.Files.isDirectory(folder)) return List.of();
        try (var walk = java.nio.file.Files.walk(folder, tree ? Integer.MAX_VALUE : 1)) {
            return walk.filter(p -> p.getFileName().toString().endsWith(".dck") && java.nio.file.Files.isRegularFile(p))
                .sorted(Comparator.comparing(p -> p.getFileName().toString())).map(Path::toFile).toList();
        } catch (java.io.IOException | RuntimeException e) {
            System.err.println("Couldn't read the decks in " + folder + ": " + e);
            return List.of();
        }
    }

    /** Whether a deck is one of Forge's precons, and not one saved on this computer. */
    public static boolean isForges(String id) { return RANDOM_PREFIXES.contains(id.substring(0, Math.max(0, id.indexOf(':')))); }

    /** The prefix of the ids of an extension's decks starts with this. */
    private static final String EXTENSION = "extension-";

    /** Lists an extension's decks, in the folder and its subfolders. */
    public void addExtension(String id, String name, Path folder) { add(EXTENSION + id, name, folder, true); }

    /** Whether everyone may see and play a deck: Forge's precons and the extensions' decks, but not one saved on this computer. */
    public static boolean isForEveryone(String id) { return isForges(id) || id.startsWith(EXTENSION); }

    public Deck get(String id) { return get(id, "constructed", null); }

    /**
     * A deck by id. "random" picks one of Forge's precons in the given format; with a legal code
     * (DeckFormats), one legal in that format.
     */
    public Deck get(String id, String format, String legal) { return get(id, format, legal, false); }

    /** The most decks a random pick for an AI seat tries before it takes one the AI plays badly. */
    static final int AI_TRIES = 25;

    /**
     * As get(id, format, legal). With aiFilter, "random" is for a seat Forge's AI plays and prefers a
     * precon with no cards Forge marks as ones the AI plays badly (Deck.getUnplayableAICards), as
     * Forge's own random deck does with its UI_AUTO_AIDECK_SELECTION preference (RandomDeckGenerator).
     * Forge checks every deck; this tries up to AI_TRIES of them in random order, since each check
     * loads the deck, and takes the first if none passes.
     */
    public Deck get(String id, String format, String legal, boolean aiFilter) {
        if ("random".equals(id)) {
            List<Entry> all = entries().values().stream()
                .filter(e -> e.format().equals(format) && (legal == null || e.legal().contains(legal)))
                .filter(e -> isForges(e.id())).toList();
            if (all.isEmpty()) throw new IllegalArgumentException("Forge has no " + (legal == null || DeckFormats.of(legal) == null ? format : DeckFormats.of(legal).name()) + " deck to pick at random. Choose one.");
            if (!aiFilter) return all.get(random.nextInt(all.size())).deck();
            List<Entry> order = new ArrayList<>(all);
            java.util.Collections.shuffle(order, random);
            for (int i = 0; i < Math.min(AI_TRIES, order.size()); i++) {
                Deck d = order.get(i).deck();
                if (d.getUnplayableAICards().inMainDeck == 0) return d;
            }
            return order.get(0).deck();
        }
        // A limited event's deck (Limited.deckOf): not listed among the decks, but playable by id.
        if (id != null && id.startsWith(Limited.DECK_PREFIX)) return Limited.deckOf(id);
        Entry e = entries().get(id);
        if (e == null) throw new IllegalArgumentException("Unknown deck: " + id);
        return e.deck();
    }

    /** The deck list (the decks message). */
    public JsonObject toJson(boolean saved) {
        JsonArray arr = new JsonArray();
        for (Entry e : entries().values()) {
            if (!saved && !isForEveryone(e.id())) continue;
            JsonObject o = new JsonObject();
            o.addProperty("id", e.id());
            o.addProperty("name", e.name());
            o.addProperty("source", e.source());
            o.addProperty("format", e.format());
            if (DeckFiles.isMine(e.id())) {
                o.addProperty("editable", true);
                Long t = modified.get(e.id());
                if (t != null) o.addProperty("modified", t);
            }
            // A campaign deck: its save and character, for the pickers and the campaign deck editor.
            Campaign.Key ck = Campaign.key(e.id());
            if (ck != null && campaign != null) {
                Campaign.Slot s = campaign.slots().get(ck.slot());
                if (s != null) {
                    JsonObject c = new JsonObject();
                    c.addProperty("save", s.id());
                    c.addProperty("index", ck.index());
                    c.addProperty("label", s.label());
                    c.addProperty("character", s.character());
                    c.addProperty("portrait", Campaign.portraitUrl(s));
                    o.add("campaign", c);
                }
            }
            // The formats Forge's own checks pass (DeckFacts.legal).
            JsonArray legal = new JsonArray();
            for (String code : e.legal()) legal.add(code);
            o.add("legal", legal);
            // The formats the deck is for (its folder's kind, else its own).
            JsonArray formats = new JsonArray();
            for (String code : e.formats()) formats.add(code);
            o.add("formats", formats);
            // The deck's Forge tags, as its file has them: what they mean is the app's.
            o.add("tags", tagsJson(e.deck()));
            addLook(o, e.deck(), e.format());
            arr.add(o);
        }
        JsonObject m = new JsonObject();
        m.addProperty("type", "decks");
        m.add("decks", arr);
        return m;
    }

    /**
     * What a gallery shows of a deck, added to `o`: its `colors` (WUBRG, of its commanders and main
     * deck), `cards`, `commanders` and `keyCard` (the deck file's KeyCards= choice, else the commander,
     * else its costliest creature: KeyCardChoice). For the
     * decks message, and for a deck a person brought to the lobby (Socket Forge's broughtDeck).
     */
    public static void addLook(JsonObject o, Deck d, String format) {
        // A deck in progress in a commander folder may have no Commander section yet.
        List<PaperCard> commanders = format.equals("commander") && d.has(forge.deck.DeckSection.Commander) ? d.get(forge.deck.DeckSection.Commander).toFlatList() : List.of();
        List<PaperCard> cards = new ArrayList<>(commanders);
        cards.addAll(d.getMain().toFlatList());
        boolean[] has = new boolean[5];
        for (PaperCard c : cards) {
            ColorSet cs = c.getRules().getColor();
            has[0] |= cs.hasWhite(); has[1] |= cs.hasBlue(); has[2] |= cs.hasBlack(); has[3] |= cs.hasRed(); has[4] |= cs.hasGreen();
        }
        StringBuilder colors = new StringBuilder();
        for (int i = 0; i < 5; i++) if (has[i]) colors.append("WUBRG".charAt(i));
        o.addProperty("colors", colors.toString());
        o.addProperty("cards", cards.size());
        if (!commanders.isEmpty()) {
            JsonArray cmd = new JsonArray();
            for (PaperCard c : commanders) cmd.add(c.getName());
            o.add("commanders", cmd);
        }
        // The key card: the deck's own KeyCards= choice, else its commander, else its costliest creature (KeyCardChoice).
        List<KeyCardChoice.Card> candidates = new ArrayList<>();
        for (int i = 0; i < cards.size(); i++) {
            PaperCard c = cards.get(i);
            var type = c.getRules().getType();
            candidates.add(new KeyCardChoice.Card(c.getName(), c.getEdition(), i < commanders.size(),
                type.isCreature(), type.isPlaneswalker(), type.isLand(), c.getRules().getManaCost().getCMC()));
        }
        KeyCardChoice.choose(d.getKeyCards(), candidates)
            .ifPresent(k -> {
                JsonObject kc = new JsonObject();
                kc.addProperty("name", k.name());
                kc.addProperty("set", k.set());
                o.add("keyCard", kc);
            });
    }
}
