package socketforge.play;

import com.google.gson.JsonObject;
import forge.game.GameView;
import forge.game.card.CardView;
import forge.game.player.PlayerView;
import forge.game.spellability.StackItemView;
import forge.game.zone.ZoneType;
import forge.interfaces.IGameController;
import forge.util.ITriggerEvent;
import socketforge.forge.SetupAsker;
import socketforge.forge.UiThread;
import socketforge.game.Tables;
import socketforge.protocol.Messages;
import socketforge.protocol.Role;


/**
 * A player's actions in a game: each one a click in Forge's own client (docs/protocol.md, Actions).
 */
public final class PlayerActions {
    private final Tables tables;
    /** Whether Adventure runs this process, whose UI thread mustn't wait on a question (ActionThread). */
    private final boolean adventure;
    private final SetupAsker setupAsker;

    public PlayerActions(Tables tables, SetupAsker setupAsker, boolean adventure) {
        this.tables = tables;
        this.setupAsker = setupAsker;
        this.adventure = adventure;
    }

    private static final ITriggerEvent CLICK = new ITriggerEvent() {
        @Override public int getButton() { return 1; }
        @Override public int getX() { return 0; }
        @Override public int getY() { return 0; }
    };

    /**
     * The actions that name the prompt they were pressed on (`decision`) and are dropped when it has
     * gone. A pass-the-turn press that lands on the next turn would give that whole turn away.
     */
    public static final java.util.Set<String> PRESSES = java.util.Set.of("ok", "cancel", "passUntilEndOfTurn");

    public void register(Messages messages) {
        messages.on("act", Role.PLAYER, r -> {
            WebGuiGame game = tables.gameFor(r.session);
            if (game == null) r.error("You have no seat in a running game.", "noGame");
            else post(game, r.message.get("action").getAsString(), r.message);
        });
        messages.on("answer", Role.PLAYER, r -> {
            // Answers complete a waiting call directly, never through the UI thread.
            WebGuiGame game = tables.gameFor(r.session);
            int id = r.message.get("id").getAsInt();
            // Forge's questions before a game are the admin's, and have ids below 0.
            if (id < 0 && r.admin()) setupAsker.answer(id, r.message.get("value"));
            else if (id >= 0 && game != null) game.answer(id, r.message.get("value"));
        });
        messages.on("personal", Role.PLAYER, r -> {
            try { r.from.player.personal = Personal.from(r.message); }
            catch (IllegalArgumentException e) { r.error(e.getMessage(), "badMessage"); return; }
            if (r.session.table != null) tables.prefer(r.from.player, r.session);
        });
    }

    /** Runs a player action on the thread Forge's own client runs that click on (ActionThread). */
    private void post(WebGuiGame game, String t, JsonObject m) {
        if (ActionThread.gameThread(t, adventure)) forge.util.ThreadUtil.invokeInGameThread(() -> act(game, t, m));
        else UiThread.post(() -> act(game, t, m));
    }

    /** Runs a player action, on the thread postAct chose. */
    private void act(WebGuiGame game, String t, JsonObject m) {
        IGameController c = game.getGameController();
        if (c == null) return;
        // A button press says which decision it answers. One for an earlier prompt is dropped.
        if (PRESSES.contains(t) && !game.isCurrent(m.has("decision") && !m.get("decision").isJsonNull() ? m.get("decision").getAsInt() : null)) {
            System.out.println("Dropped \"" + t + "\" for an earlier prompt.");
            return;
        }
        switch (t) {
            case "ok" -> c.selectButtonOk();
            case "cancel" -> c.selectButtonCancel();
            case "card", "player", "stack" -> click(game, c, t, m.get("id").getAsInt());
            case "mana" -> {
                // Pays with floating mana of one type, as clicking the mana pool does in Forge's own
                // client: one point per click. Forge's controller does it only while a cost is
                // being paid (PlayerControllerHuman.useMana), and only if the cost can use that
                // mana (InputPayMana.useManaFromPool, ManaPool.tryPayCostWithColor).
                Byte type = m.has("color") && m.get("color").isJsonPrimitive() ? ViewJson.manaType(m.get("color").getAsString()) : null;
                if (type != null) c.useMana(type);
            }
            case "alphaStrike" -> c.alphaStrike();
            case "undo" -> c.undoLastAction();
            case "concede" -> c.concede();
            case "passUntilEndOfTurn" -> {
                if (c instanceof forge.player.PlayerControllerHuman h) {
                    // As Forge's own "end turn": set the yield, then pass the priority we're holding.
                    // Setting the yield alone leaves the current priority prompt waiting.
                    h.autoPassUntilEndOfTurn();
                    if (h.getInputProxy().getInput() instanceof forge.gamemodes.match.input.InputPassPriority) c.selectButtonOk();
                }
            }
            case "yield" -> yieldAction(game, c, m);
            case "autoYield" -> {
                // Forge's "always pass on this ability" (Auto-Yield in its stack menu): Forge passes
                // for the seat whenever an ability with this key is on top of the stack
                // (PlayerControllerHuman.skipsPromptForStackOrPhase), and passes now if one is. The
                // scope, this card or every copy of the ability, is Forge's preference
                // (UI_AUTO_DECISION_MODE, YieldController.isAbilityScope).
                if (c instanceof forge.player.PlayerControllerHuman h && m.has("key") && m.get("key").isJsonPrimitive()) {
                    boolean on = !m.has("on") || m.get("on").getAsBoolean();
                    h.setShouldAutoYield(m.get("key").getAsString(), on, h.getYieldController().isAbilityScope());
                    game.markDirty();
                }
            }
            default -> System.err.println("Unknown action: " + t);
        }
    }

    /** Clicks what a reference like `card:12` names (ViewJson.entityRef). */
    static void click(WebGuiGame game, IGameController c, String ref) {
        int colon = ref.indexOf(':');
        click(game, c, ref.substring(0, colon), Integer.parseInt(ref.substring(colon + 1)));
    }

    /** Clicks a card, a player or something on the stack, if it is still there. */
    private static void click(WebGuiGame game, IGameController c, String kind, int id) {
        switch (kind) {
            case "card" -> {
                CardView card = findCard(game, id);
                if (card != null) c.selectCard(card, null, CLICK);
            }
            case "player" -> {
                PlayerView p = findPlayer(game, id);
                if (p != null) c.selectPlayer(p, CLICK);
            }
            case "stack" -> {
                StackItemView s = findStackItem(game, id);
                if (s != null) c.selectStackItem(s);
            }
            default -> { }
        }
    }

    /**
     * Sets or ends one of Forge's yields for the seat (Yields): until the stack is empty, until a step
     * of a player's turn, or none. Then, as Forge's own buttons do, passes the priority the seat holds,
     * through "ok" so that a stale press and shared team priority are handled as for any pass.
     * Depends on Forge's YieldController (setAutoPassUntilStackEmpty, setMarker,
     * clearActiveYieldAndDispatch); recheck on an upgrade.
     */
    private void yieldAction(WebGuiGame game, IGameController c, JsonObject m) {
        if (!(c instanceof forge.player.PlayerControllerHuman h)) return;
        Yields.Request r;
        try { r = Yields.parse(m); }
        catch (IllegalArgumentException e) { System.err.println("yield: " + e.getMessage()); return; }
        forge.gamemodes.match.YieldController yc = h.getYieldController();
        switch (r.until()) {
            case NONE -> {
                yc.clearActiveYieldAndDispatch();
                game.markDirty();
                return;
            }
            // Not stopped by what opponents add, so it passes until the stack is really empty.
            case STACK -> yc.setAutoPassUntilStackEmpty(true, false);
            case STEP -> {
                PlayerView owner = findPlayer(game, r.player());
                if (owner == null) return;
                forge.game.phase.PhaseType phase = forge.game.phase.PhaseType.valueOf(r.phase());
                yc.setMarker(owner, phase, forge.gamemodes.match.YieldController.isPriorityAtOrPastMarker(game.getGameView(), owner, phase));
            }
        }
        game.updateAutoPassPrompt();
        game.markDirty();
        if (h.getInputProxy().getInput() instanceof forge.gamemodes.match.input.InputPassPriority) act(game, "ok", m);
    }

    private static CardView findCard(WebGuiGame game, int id) {
        GameView g = game.getGameView();
        for (PlayerView p : g.getPlayers()) for (ZoneType z : ZoneType.values()) {
            var cards = p.getCards(z);
            if (cards != null) for (CardView c : cards) if (c.getId() == id) return c;
        }
        for (StackItemView s : g.getStack()) if (s.getSourceCard() != null && s.getSourceCard().getId() == id) return s.getSourceCard();
        return null;
    }

    private static PlayerView findPlayer(WebGuiGame game, int id) {
        for (PlayerView p : game.getGameView().getPlayers()) if (p.getId() == id) return p;
        return null;
    }

    private static StackItemView findStackItem(WebGuiGame game, int id) {
        for (StackItemView s : game.getGameView().getStack()) if (s.getId() == id) return s;
        return null;
    }
}
