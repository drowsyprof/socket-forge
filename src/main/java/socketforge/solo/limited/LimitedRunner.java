package socketforge.solo.limited;

import com.google.gson.JsonObject;
import forge.game.GameType;
import forge.game.GameView;
import socketforge.Host;
import socketforge.decks.IllegalDeck;
import socketforge.game.MatchSetup;
import socketforge.game.SeatPlan;
import socketforge.players.Session;
import socketforge.protocol.Json;
import socketforge.protocol.Messages;
import socketforge.protocol.Request;
import socketforge.protocol.Role;

import java.util.EnumSet;
import java.util.List;

/**
 * Forge's limited events (Limited): making a Sealed pool or a booster or Winston draft with Forge's
 * own setup, and playing an event's rounds against its AI decks (LimitedRun).
 *
 * <p>One of Forge's modes (docs/protocol.md, Forge's modes).
 */
public final class LimitedRunner {
    private final Host host;

    public LimitedRunner(Host host) { this.host = host; }

    /** The draft in progress, whose picks the browser answers (draftPick); null when none is. */
    public volatile Limited.DraftRun draftRun;
    /** The limited event's run of games being played (LimitedRun); null when none is. */
    private volatile LimitedRun limitedRun;
    /**
     * Makes a limited event with Forge's own setup: a Sealed pool (Forge's SealedCardPoolGenerator),
     * a booster draft (BoosterDraft) or a Winston draft (WinstonDraft), for the pool type the message
     * names (LimitedPoolType: Full, Block, Prerelease, FantasyBlock, Custom, Chaos, Import). Forge's
     * setup questions go to the browser (SetupAsker); a draft's picks too (Limited.DraftRun). The new
     * event is saved in Forge's decks folder and sent as `limitedEvent`.
     */
    private void startLimited(JsonObject m, Request from) {
        String kind = Json.text(m, "kind");
        forge.gamemodes.limited.LimitedPoolType pool;
        try {
            pool = Limited.poolType(Json.text(m, "pool"));
            if (!List.of("sealed", "booster", "winston").contains(kind)) throw new IllegalArgumentException("Unknown kind of limited event: " + kind);
        } catch (IllegalArgumentException e) { from.error(e.getMessage(), "setupFailed"); return; }
        host.setupAsker().cancel();
        Limited.DraftRun old = draftRun;
        if (old != null) old.cancel();
        host.onSetupThread(from, () -> {
            Limited.DraftRun run = new Limited.DraftRun(kind);
            try {
                // Only Sealed asks for Jumpstart packets; a draft's questions about boosters are the cards' own.
                // `block` answers Forge's question of which block by name (a prerelease, say).
                String block = m.has("block") && !m.get("block").isJsonNull() ? m.get("block").getAsString() : null;
                host.setupAsker().begin(block == null ? List.of() : List.of(block), false, false, kind.equals("sealed"));
                host.setupAsker().begun();
                host.askThrough(host.setupAsker());
                forge.deck.DeckGroup made;
                String storeKind = kind.equals("booster") ? "draft" : kind;
                if (kind.equals("sealed")) {
                    made = Limited.newSealed(pool);
                } else {
                    draftRun = run;
                    if (kind.equals("winston")) {
                        var w = forge.gamemodes.limited.WinstonDraft.createDraft(pool);
                        made = w == null ? null : run.winston(w, from::send);
                    } else {
                        var d = forge.gamemodes.limited.BoosterDraft.createDraft(pool);
                        made = d == null ? null : run.booster(d, from::send);
                    }
                }
                if (made == null) {
                    if (!host.setupAsker().cancelled() && !run.cancelled()) from.error("The setup was cancelled.", "setupCancelled");
                    return;
                }
                from.session.forget("draft");
                JsonObject done = Limited.eventJson(storeKind, made.getName());
                done.addProperty("new", true);
                from.send(done);
                from.send(Limited.listJson());
            } catch (Exception e) {
                System.err.println("Could not make the limited event:");
                e.printStackTrace();
                from.error("Could not make the event: " + e.getMessage(), "setupFailed");
            } finally {
                host.askThrough(null);
                if (draftRun == run) draftRun = null;
                from.session.forget("draft");
            }
        });
    }

    /**
     * Starts the run's current round: the event's deck in the first seat against the round's AI deck,
     * as Forge's GauntletMini starts each round (Forge's Draft, Sealed or Winston rules; a commander
     * draft's deck plays as Commander). Without allowIllegal, a deck Forge's limited rules refuse
     * (fewer than 40 cards) gets illegalDeck.
     */
    private void playLimitedRound(LimitedRun run, boolean allowIllegal, Request from) {
        var g = Limited.event(run.kind, run.event);
        forge.deck.Deck mine = g.getHumanDeck();
        forge.deck.Deck ai = g.getAiDecks().get(run.opponent());
        GameType base = Limited.gameType(run.kind, mine);
        if (!allowIllegal) {
            String p = base.getDeckFormat().getDeckConformanceProblem(mine);
            if (p != null) throw new IllegalDeck("Not legal for " + base.name() + ". " + mine.getName() + ": " + p);
        }
        EnumSet<GameType> variants = base == GameType.CommanderDraft ? EnumSet.of(GameType.Commander) : EnumSet.noneOf(GameType.class);
        JsonObject seats = new JsonObject();
        seats.addProperty("deck", "limited:" + run.kind + "/" + run.event);
        com.google.gson.JsonArray opps = new com.google.gson.JsonArray();
        opps.add("limited:" + run.kind + "/" + run.event + "#" + run.opponent());
        seats.add("opponents", opps);
        MatchSetup how = new MatchSetup(variants, null, true, null, -1, null, base);
        host.setupAsker().cancel();
        for (Session x : host.mainTable().sessions) x.send(run.toJson());
        host.onSetupThread(from, () -> {
            try {
                host.replaceGame(SeatPlan.from(seats), List.of(mine, ai), how);
                run.gameNo = host.gameNo();
            } catch (Exception e) {
                System.err.println("Could not start the round:");
                e.printStackTrace();
                from.error("Could not start the game: " + e.getMessage(), "setupFailed");
            }
        });
    }
    /** Ends the limited run, if one is being played: another game replaces it. */
    public void endLimitedRun() {
        limitedRun = null;
        for (Session x : host.mainTable().sessions) x.forget("limitedRun");
    }

    /** Counts a finished game for the limited run it was a round of, and tells every page. */
    public void limitedResult(int gameNo, String firstSeat, GameView view) {
        LimitedRun run = limitedRun;
        if (run == null || run.gameNo != gameNo) return;
        Boolean won = null;
        try {
            forge.game.GameOutcome o = view.getOutcome();
            if (o != null && !o.isDraw()) won = firstSeat != null && firstSeat.equals(view.getWinningPlayerName());
        } catch (RuntimeException e) { /* no outcome: neither a win nor a loss */ }
        run.record(won);
        for (Session x : host.mainTable().sessions) x.send(run.toJson());
    }

    public void register(Messages messages) {
        messages.on(List.of("limitedEvents", "getLimited", "saveLimited", "deleteLimited", "startLimited", "draftPick", "playLimited",
            "limitedNext", "limitedQuit"),
            Role.ADMIN, this::message);
    }

    /** The messages for Forge's limited events (Messages, after the host's checks of who may send them). */
    void message(Request r) {
        JsonObject m = r.message;
        switch (r.type) {
            case "limitedEvents" -> r.send(Limited.listJson());
            case "getLimited" -> {
                try { r.send(Limited.eventJson(Json.text(m, "kind"), Json.text(m, "name"))); }
                catch (IllegalArgumentException e) { r.error(e.getMessage(), "limitedFailed"); }
            }
            case "saveLimited" -> {
                try {
                    Limited.saveDeck(Json.text(m, "kind"), Json.text(m, "name"), m.has("main") ? m.getAsJsonArray("main") : null, m.has("commander") ? m.getAsJsonArray("commander") : null);
                    JsonObject ev = Limited.eventJson(Json.text(m, "kind"), Json.text(m, "name"));
                    r.send(ev);
                    r.send(Limited.listJson());
                } catch (IllegalArgumentException e) { r.error(e.getMessage(), "limitedFailed"); }
            }
            case "deleteLimited" -> {
                try { Limited.delete(Json.text(m, "kind"), Json.text(m, "name")); r.send(Limited.listJson()); }
                catch (IllegalArgumentException e) { r.error(e.getMessage(), "limitedFailed"); }
            }
            case "startLimited" -> {
                if (!host.mayStart(r)) return;
                startLimited(m, r);
            }
            case "draftPick" -> { Limited.DraftRun d = draftRun; if (d != null) d.answer(m); }
            case "playLimited" -> {
                if (!host.mayStart(r)) return;
                try {
                    String kind = Json.text(m, "kind"), name = Json.text(m, "name");
                    var g = Limited.event(kind, name);
                    int rounds = m.has("rounds") ? m.get("rounds").getAsInt() : 1;
                    int opponent = m.has("opponent") ? m.get("opponent").getAsInt() : -1;
                    LimitedRun run = new LimitedRun(kind, g.getName(), rounds, g.getAiDecks().size(), opponent, new java.util.Random());
                    limitedRun = run;
                    playLimitedRound(run, m.has("allowIllegal") && m.get("allowIllegal").getAsBoolean(), r);
                } catch (IllegalArgumentException e) { r.error(e.getMessage(), e instanceof IllegalDeck ? "illegalDeck" : "limitedFailed"); }
            }
            case "limitedNext" -> {
                LimitedRun run = limitedRun;
                if (run == null || !run.next()) { r.error("There is no next round to play.", "limitedFailed"); return; }
                try { playLimitedRound(run, true, r); }
                catch (IllegalArgumentException e) { r.error(e.getMessage(), "limitedFailed"); }
            }
            case "limitedQuit" -> endLimitedRun();
            default -> throw new IllegalArgumentException("Not a message for LimitedRunner: " + r.type);
        }
    }

    /** cancelSetup: Forge's draft in progress stops. */
    public void cancelDraft() {
        Limited.DraftRun d = draftRun;
        if (d != null) d.cancel();
    }
}
