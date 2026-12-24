package socketforge.game;

import com.google.gson.JsonObject;
import forge.deck.Deck;
import forge.game.GameType;
import forge.game.player.RegisteredPlayer;
import socketforge.decks.DeckCatalog;
import socketforge.decks.DeckFormats;
import socketforge.decks.IllegalDeck;
import socketforge.play.TimeLimits;
import socketforge.settings.ForgeSettings;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

/**
 * How a match is set up: Forge's variants (Commander, Brawl, Oathbreaker, Two-Headed Giant) and
 * one team number per seat, in seat order. Seats are built the way Forge's own lobby builds them.
 *
 * @param format the format whose deck rules the decks keep to (DeckFormats: Brawl, Modern...), or null
 * @param archenemy the archenemy's seat in Archenemy, or -1
 * @param avatars each seat's Vanguard avatar by card name, in seat order ("" or missing: the deck's own, else random), or null
 * @param base the game type Forge plays the match as (Draft, Sealed...), or null for Constructed
 * @param tuning what the mode changes in the match's rules and seats (Quest's life and cards in play), or null
 * @param portraits each seat's portrait, a Forge avatar index (Portraits), in seat order: null where there is none; or null
 * @param rules the game's rules, or null for Options' defaults
 * @param limits how long its people may think
 * @param added the cards that an extension's program made for it
 */
public record MatchSetup(EnumSet<GameType> variants, int[] teams, boolean allowIllegal, DeckFormats.Format format,
             int archenemy, List<String> avatars, GameType base, MatchTuning tuning, List<Integer> portraits, GameRulesChoice rules, TimeLimits limits, AddedCards added) {
    public MatchSetup(EnumSet<GameType> variants, int[] teams, boolean allowIllegal, DeckFormats.Format format,
          int archenemy, List<String> avatars, GameType base, MatchTuning tuning) {
        this(variants, teams, allowIllegal, format, archenemy, avatars, base, tuning, null, null, TimeLimits.NONE, AddedCards.NONE);
    }
    /** This setup with the seats' portraits (Portraits.ofSeats). */
    public MatchSetup withPortraits(List<Integer> p) {
        return new MatchSetup(variants, teams, allowIllegal, format, archenemy, avatars, base, tuning, p == null ? null : java.util.Collections.unmodifiableList(new ArrayList<>(p)), rules, limits, added);
    }
    /** This setup with the lobby's rules (GameRulesChoice), or null for Options' defaults. */
    MatchSetup withRules(GameRulesChoice r) {
        return new MatchSetup(variants, teams, allowIllegal, format, archenemy, avatars, base, tuning, portraits, r, limits, added);
    }
    MatchSetup withLimits(TimeLimits l) {
        return new MatchSetup(variants, teams, allowIllegal, format, archenemy, avatars, base, tuning, portraits, rules, l, added);
    }
    MatchSetup withAdded(AddedCards a) {
        return new MatchSetup(variants, teams, allowIllegal, format, archenemy, avatars, base, tuning, portraits, rules, limits, a);
    }
    /** Seat i's portrait, or null. */
    Integer portrait(int i) { return portraits == null || i >= portraits.size() ? null : portraits.get(i); }
    public MatchSetup(EnumSet<GameType> variants, int[] teams, boolean allowIllegal, DeckFormats.Format format,
          int archenemy, List<String> avatars, GameType base) {
        this(variants, teams, allowIllegal, format, archenemy, avatars, base, null);
    }
    static final MatchSetup CONSTRUCTED = new MatchSetup(EnumSet.noneOf(GameType.class), null, false, null, -1, null, null);

    public static MatchSetup from(JsonObject m, int seats) {
        String mode = m.has("mode") ? m.get("mode").getAsString() : "constructed";
        EnumSet<GameType> v = EnumSet.noneOf(GameType.class);
        // A DeckFormats code plays as its Forge GameType (Brawl, Oathbreaker...) or as Constructed (Modern...).
        DeckFormats.Format format = DeckFormats.of(mode);
        // Drafted decks play by Forge's Draft rules (a Commander draft's as CommanderDraft, with Commander's).
        GameType base = null;
        switch (mode) {
            case "constructed" -> { }
            case "commander" -> v.add(GameType.Commander);
            case "draft", "commanderDraft" -> {
                base = mode.equals("draft") ? GameType.Draft : GameType.CommanderDraft;
                if (base == GameType.CommanderDraft) v.add(GameType.Commander);
            }
            default -> {
                if (format == null) throw new IllegalArgumentException("Unknown mode: " + mode);
                if (format.gameType() != null) v.add(GameType.valueOf(format.gameType()));
            }
        }
        int[] teams = null;
        boolean shared = false;
        if (m.has("twoHeadedGiant") && m.get("twoHeadedGiant").getAsBoolean()) {
            if (seats != 4) throw new IllegalArgumentException("Two-Headed Giant needs four players: two teams of two.");
            v.add(GameType.TwoHeadedGiant);
            teams = new int[]{0, 0, 1, 1}; // Forge pairs seats in order: the first two seats are a team.
        } else if (m.has("teams") && m.get("teams").isJsonArray()) {
            var arr = m.getAsJsonArray("teams");
            if (arr.size() != seats) throw new IllegalArgumentException("teams needs one number per seat, in seat order.");
            teams = new int[seats];
            for (int i = 0; i < seats; i++) teams[i] = arr.get(i).getAsInt();
            if (java.util.Arrays.stream(teams).distinct().count() < 2) throw new IllegalArgumentException("Everyone is on the same team.");
            // sharedTeamTurns: each team shares its life and turns (CR 805, 810), by Forge's Two-Headed
            // Giant team rules, which work for a team of any size. Teams of one need none of it.
            if (m.has("sharedTeamTurns") && m.get("sharedTeamTurns").getAsBoolean()) {
                if (m.has("variants")) throw new IllegalArgumentException("Shared team turns take no other variants.");
                int[] t = teams;
                if (java.util.Arrays.stream(t).anyMatch(x -> java.util.Arrays.stream(t).filter(y -> y == x).count() > 1)) v.add(GameType.TwoHeadedGiant);
                shared = true;
            }
        }
        // Forge's variants on top of the format (Variants): Archenemy, Planechase, Vanguard...
        if (m.has("variants") && m.get("variants").isJsonArray()) {
            List<String> codes = new ArrayList<>();
            for (var e : m.getAsJsonArray("variants")) codes.add(e.getAsString());
            for (String t : Variants.parse(codes)) v.add(GameType.valueOf(t));
        }
        // Forge's lobby keeps Two-Headed Giant from Commander; shared team turns may bring Commander decks.
        String clash = shared ? null : Variants.conflict(names(v));
        if (clash != null) throw new IllegalArgumentException(clash);
        int archenemy = -1;
        if (v.contains(GameType.Archenemy)) {
            if (teams != null) throw new IllegalArgumentException("Archenemy seats its own teams: the archenemy against everyone else.");
            archenemy = m.has("archenemy") ? m.get("archenemy").getAsInt() : 0;
            teams = Variants.archenemyTeams(seats, archenemy);
        }
        List<String> avatars = null;
        if (m.has("avatars") && m.get("avatars").isJsonArray()) {
            avatars = new ArrayList<>();
            for (var e : m.getAsJsonArray("avatars")) avatars.add(e.isJsonNull() ? "" : e.getAsString());
        }
        // A match of several games (LobbyMatch): its length and sideboarding go to Forge's rules and the seats' views.
        LobbyMatch lm = LobbyMatch.from(m);
        return new MatchSetup(v, teams, m.has("allowIllegal") && m.get("allowIllegal").getAsBoolean(), format, archenemy, avatars, base,
            lm.games() > 1 ? lm : MatchTuning.ONE_GAME)
            // The lobby's rules (GameRulesChoice): what it leaves out is Options' default.
            .withRules(m.has("rules") ? ForgeSettings.defaultRules().with(m.get("rules")) : null).withLimits(TimeLimits.from(m));
    }

    /** GameTypes by name, as Variants takes them. */
    static java.util.Set<String> names(java.util.Set<GameType> v) {
        java.util.Set<String> s = new java.util.HashSet<>();
        for (GameType t : v) s.add(t.name());
        return s;
    }

    /** The commander variant in use, for its deck rules, or null. */
    public GameType commanderType() {
        for (GameType t : List.of(GameType.Oathbreaker, GameType.Brawl, GameType.TinyLeaders, GameType.DuelCommander, GameType.Commander)) if (variants.contains(t)) return t;
        return null;
    }

    /** The code in the deck list's `legal` that a random deck needs, or null when Forge's list doesn't say (Commander, drafts). */
    String legalCode() { return format != null ? format.code() : commanderType() == null && base == null ? "constructed" : null; }

    /** Whether the variants deal every seat its deck (Momir Basic, MoJhoSto), so nobody chooses one. */
    public boolean dealsDecks() { return Variants.dealer(names(variants)) != null; }

    /** Forge's problem with a deck under this setup's deck rules, or null. Forge's lobby checks the same as a match starts (GameLobby.startGame). */
    public String problem(Deck d) {
        if (allowIllegal || dealsDecks()) return null;
        if (format != null) return DeckCatalog.problem(format, d);
        GameType t = base != null ? base : commanderType() != null ? commanderType() : GameType.Constructed;
        return t.getDeckFormat().getDeckConformanceProblem(d);
    }

    /** What this setup's deck rules are called. */
    public String rulesName() {
        return format != null ? format.name() : (base != null ? base : commanderType() != null ? commanderType() : GameType.Constructed).name();
    }

    /** Throws with every deck's problems under this setup's deck rules, unless illegal decks are allowed. */
    void check(List<Deck> all) {
        List<String> problems = new ArrayList<>();
        for (Deck d : all) {
            String p = problem(d);
            if (p != null) problems.add(d.getName() + ": " + p);
        }
        if (!problems.isEmpty()) throw new IllegalDeck("Not legal for " + rulesName() + ": " + String.join(" ", problems));
    }

    /**
     * A seat as Forge's lobby builds it (GameLobby.startGame): the deck's own scheme and planar
     * decks and Vanguard avatar where it has them, else Forge's random ones (DeckgenUtil, and a
     * random avatar as FVanguardChooser picks one).
     */
    public RegisteredPlayer seat(Deck deck, int index, int seats, boolean ai) {
        if (variants.isEmpty()) {
            RegisteredPlayer rp = new RegisteredPlayer(deck);
            if (teams != null) rp.setTeamNumber(teams[index]);
            if (base != null && base.isCardPoolLimited()) rp.assignConspiracies();
            return rp;
        }
        boolean schemer = Variants.hasSchemes(names(variants), index, archenemy);
        Iterable<forge.item.PaperCard> schemes = schemer
            ? section(deck, forge.deck.DeckSection.Schemes, forge.deck.DeckgenUtil::generateSchemePool).toFlatList() : null;
        Iterable<forge.item.PaperCard> planes = variants.contains(GameType.Planechase)
            ? section(deck, forge.deck.DeckSection.Planes, forge.deck.DeckgenUtil::generatePlanarPool).toFlatList() : null;
        forge.deck.CardPool avatar = variants.contains(GameType.Vanguard) ? avatarFor(deck, index, ai) : null;
        RegisteredPlayer rp = RegisteredPlayer.forVariants(seats, variants, deck, schemes, schemer, planes, avatar);
        if (teams != null) rp.setTeamNumber(teams[index]);
        // A draft's conspiracies start in the command zone (GauntletMini.startRound).
        if (base != null && base.isCardPoolLimited()) rp.assignConspiracies();
        return rp;
    }

    private static forge.deck.CardPool section(Deck deck, forge.deck.DeckSection s, java.util.function.Supplier<forge.deck.CardPool> random) {
        forge.deck.CardPool own = deck.get(s);
        return own != null && own.countAll() > 0 ? own : random.get();
    }

    /** The seat's Vanguard avatar: the one named for it, else its deck's, else a random one Forge allows for that kind of player. */
    private forge.deck.CardPool avatarFor(Deck deck, int index, boolean ai) {
        forge.deck.CardPool pool = new forge.deck.CardPool();
        String named = avatars != null && index < avatars.size() ? avatars.get(index) : "";
        if (named != null && !named.isEmpty()) {
            forge.item.PaperCard c = null;
            for (forge.item.PaperCard p : forge.model.FModel.getAvatarPool().toFlatList()) if (p.getName().equals(named)) { c = p; break; }
            if (c == null) throw new IllegalArgumentException("Forge has no Vanguard avatar named " + named + ".");
            pool.add(c);
            return pool;
        }
        forge.deck.CardPool own = deck.get(forge.deck.DeckSection.Avatar);
        if (own != null && own.countAll() > 0) return own;
        // FVanguardChooser's random choice: no avatar marked for no random decks, nor for no AI decks on an AI's seat.
        List<forge.item.PaperCard> allowed = new ArrayList<>();
        for (forge.item.PaperCard p : forge.model.FModel.getAvatarPool().toFlatList()) {
            var hints = p.getRules().getAiHints();
            if (hints.getRemRandomDecks() || (ai && hints.getRemAIDecks())) continue;
            allowed.add(p);
        }
        pool.add(forge.util.Aggregates.random(allowed));
        return pool;
    }
}
