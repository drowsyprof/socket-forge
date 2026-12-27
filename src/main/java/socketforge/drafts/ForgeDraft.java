package socketforge.drafts;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import forge.card.DraftOptions.DoublePick;
import forge.deck.CardPool;
import forge.deck.Deck;
import forge.deck.DeckSection;
import forge.game.GameType;
import forge.gamemodes.limited.BoosterDraft;
import forge.gamemodes.limited.IBoosterDraft;
import forge.gamemodes.limited.LimitedPlayer;
import forge.gamemodes.limited.LimitedPlayerAI;
import forge.item.PaperCard;
import socketforge.decks.DeckJson;
import socketforge.decks.DeckSections;
import socketforge.decks.IllegalDeck;
import socketforge.decks.LimitedPool;
import socketforge.forge.HeadlessGui;
import socketforge.forge.ScriptedAnswers;
import socketforge.solo.limited.Limited;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/**
 * A booster draft of Forge's for several people, set up as Forge's network lobby does it
 * (OnlineLobbyScreen, BoosterDraft.createDraftForNetwork).
 */
public final class ForgeDraft implements Draft {
    private final BoosterDraft draft;
    private final ForgePod pod;
    /** The set the decks' basic lands come from, or null for any. */
    private final String landSet;

    private ForgeDraft(BoosterDraft draft, String landSet) {
        this.draft = draft;
        this.landSet = landSet;
        this.pod = new ForgePod(draft);
    }

    /** Checks a `draftSetup`, without making any packs. IllegalArgumentException says what is wrong with it. */
    public static void check(JsonObject setup) { answers(setup); }

    /** What Forge will ask about the draft, answered. */
    private static List<String> answers(JsonObject setup) {
        DraftPlan plan = DraftPlan.of(setup);
        String pool = setup.get("pool").getAsString();
        return plan.answers(pool, plan.product() == null ? null : DraftChoices.block(pool, plan.product()));
    }

    /**
     * Sets a draft up and opens its first packs, which can take a while: a cube may have to be downloaded.
     *
     * @param setup  a `draftSetup`
     * @param size   how many draft
     * @param people the seats of people. Forge's AI has the others
     */
    public static ForgeDraft of(JsonObject setup, int size, Set<Integer> people) {
        ScriptedAnswers answers = new ScriptedAnswers(answers(setup));
        BoosterDraft d = HeadlessGui.answering(answers, () -> BoosterDraft.createDraftForNetwork(Limited.poolType(setup.get("pool").getAsString())));
        if (answers.problem() != null) throw new IllegalArgumentException("Forge can't make this draft. " + answers.problem());
        if (d == null) throw new IllegalArgumentException("Forge can't make this draft.");
        // Forge keeps the last draft's land set in a static field, so it is read before another draft can change it.
        String landSet = IBoosterDraft.LAND_SET_CODE[0] == null ? null : IBoosterDraft.LAND_SET_CODE[0].getCode();
        d.setPodSize(size);
        String picks = DraftPlan.of(setup).picks();
        d.setDoublePick(picks != null ? DoublePick.valueOf(picks) : d.getDoublePick() == null ? DoublePick.NEVER : d.getDoublePick().resolve(size));
        d.setHumanSeats(people);
        d.initializeBoosters();
        return new ForgeDraft(d, landSet);
    }

    @Override public DraftTable.Pod pod() { return pod; }

    @Override public String product() { return draft.getProductName(); }

    @Override public List<DraftedDeck> finish(List<String> names) {
        List<DraftedDeck> out = new ArrayList<>();
        List<LimitedPlayer> players = draft.getAllPlayers();
        for (int i = 0; i < players.size(); i++) {
            LimitedPlayer p = players.get(i);
            CardPool picks = new CardPool();
            for (var section : p.getDeck()) picks.addAll(section.getValue());
            String name = names.get(i);
            Deck deck = builtOrEmpty(name, () -> {
                if (p instanceof LimitedPlayerAI ai) return new Deck(ai.buildDeck(landSet), name);
                // A person gets a deck to start from, built as Forge builds one from a pool it didn't draft.
                Deck d = new Deck(p.getDeck(), name);
                if (draft.isCommanderDraft()) Limited.buildCommanderFromPicks(d, landSet);
                else Limited.buildFromPicks(d, landSet);
                return d;
            });
            out.add(new Drafted(picks, withTheRest(deck, picks), draft.isCommanderDraft()));
        }
        return out;
    }

    /**
     * The deck Forge builds, or an empty one when it can't, as when nothing in the picks fits together
     * (its builders throw). Its drafter then builds it themself, and nobody else loses their draft.
     */
    static Deck builtOrEmpty(String name, Supplier<Deck> build) {
        try { return build.get(); }
        catch (RuntimeException e) {
            System.err.println("Forge couldn't build a deck of what was drafted for " + name + ": " + e);
            return new Deck(name);
        }
    }

    /** A deck with the picks it doesn't play in its sideboard, and nothing else there. */
    private static Deck withTheRest(Deck deck, CardPool picks) {
        Map<String, Integer> left = LimitedPool.rest(counts(picks), played(deck));
        CardPool side = new CardPool();
        for (var e : picks) {
            int n = Math.min(e.getValue(), left.getOrDefault(e.getKey().getName(), 0));
            if (n == 0) continue;
            side.add(e.getKey(), n);
            left.merge(e.getKey().getName(), -n, Integer::sum);
        }
        deck.putSection(DeckSection.Sideboard, side);
        return deck;
    }

    private static Map<String, Integer> counts(CardPool cards) {
        Map<String, Integer> m = new LinkedHashMap<>();
        for (var e : cards) m.merge(e.getKey().getName(), e.getValue(), Integer::sum);
        return m;
    }

    /** The cards a deck plays, without its sideboard. */
    private static Map<String, Integer> played(Deck deck) {
        Map<String, Integer> m = new HashMap<>(counts(deck.getMain()));
        if (deck.has(DeckSection.Commander)) counts(deck.get(DeckSection.Commander)).forEach((name, n) -> m.merge(name, n, Integer::sum));
        return m;
    }

    /** @param picks everything they drafted, wherever it is in the deck now */
    private record Drafted(CardPool picks, Deck deck, boolean commander) implements DraftedDeck {
        private forge.deck.DeckFormat format() { return (commander ? GameType.CommanderDraft : GameType.Draft).getDeckFormat(); }

        /** All the picks as a deck, which is how Limited wants them to find the commanders. */
        private Deck pool() {
            Deck d = new Deck("picks");
            d.getOrCreate(DeckSection.Sideboard).addAll(picks);
            return d;
        }

        @Override public JsonObject decklist() { return DeckJson.decklist(deck); }

        @Override public JsonObject look() {
            JsonObject o = new JsonObject();
            o.addProperty("name", deck.getName());
            o.addProperty("colors", Limited.colors(deck));
            return o;
        }

        @Override public JsonObject details() {
            JsonObject o = new JsonObject();
            o.addProperty("name", deck.getName());
            o.add("sections", DeckJson.sectionsJson(deck));
            o.addProperty("mainMin", format().getMainRange().getMinimum());
            if (commander) o.add("commanders", commanders());
            String problem = format().getDeckConformanceProblem(deck);
            if (problem != null) o.addProperty("problem", problem);
            return o;
        }

        private JsonArray commanders() { return Limited.commandersJson(pool()); }

        @Override public DraftedDeck with(JsonObject decklist) {
            Deck d = DeckJson.build(new Deck(deck.getName()), DeckSections.parse(decklist));
            Map<String, Integer> may = counts(picks);
            if (commander) may = LimitedPool.withFree(may, Limited.freeCommanders(pool()).stream().map(PaperCard::getName).toList());
            String problem = LimitedPool.problem(may, played(d), "what you drafted");
            if (problem == null) problem = format().getDeckConformanceProblem(d);
            if (problem != null) throw new IllegalDeck(problem);
            return new Drafted(picks, withTheRest(d, picks), commander);
        }
    }
}
