package socketforge.play;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import forge.game.GameView;
import forge.game.card.CardView;
import forge.game.player.PlayerView;
import forge.game.zone.ZoneType;
import forge.interfaces.IGameController;

import java.util.ArrayList;
import java.util.List;

/**
 * Keeps a seat to its game's time limits (TimeLimits). When its time is up, it makes the smallest move
 * for it: a question gets Forge's default answer; a prompt gets its first button, or its second when the
 * first is off, or a click on something it can choose. Then the game goes on. A prompt that needs several
 * clicks gets one at each look, a second apart.
 */
final class SeatTimer {
    static final long LOOK_MS = 1000;

    private final WebGuiGame gui;
    private final SeatClock clock;
    /** The last decision it made for the seat, to say so only once, and how many clicks that took. */
    private Object decided;
    private int clicks;

    SeatTimer(WebGuiGame gui, TimeLimits limits) {
        this.gui = gui;
        this.clock = new SeatClock(limits);
    }

    /** What is left of the seat's time (SeatClock), or null. */
    Long left(Object decision, long now) {
        GameView g = gui.getGameView();
        return g == null || g.isGameOver() ? null : clock.left(decision, g.getTurn(), now);
    }

    /** Looks at the clock, and decides for the seat when its time is up. */
    void look() {
        Object decision = gui.deciding();
        Long left = left(decision, System.currentTimeMillis());
        if (left == null || left > 0) return;
        if (decision != decided) {
            decided = decision;
            clicks = 0;
            gui.outOfTime();
        }
        if (gui.answerDefault()) return;
        // Forge's own client runs clicks on its UI thread.
        forge.gui.GuiBase.getInterface().invokeInEdtLater(() -> { if (gui.deciding() == decision) smallestMove(); });
    }

    private void smallestMove() {
        IGameController c = gui.getGameController();
        if (c == null) return;
        JsonObject prompt = gui.currentPrompt();
        if (on(prompt, "okEnabled")) { c.selectButtonOk(); return; }
        if (on(prompt, "cancelEnabled")) { c.selectButtonCancel(); return; }
        List<String> choices = choices();
        if (!choices.isEmpty()) PlayerActions.click(gui, c, choices.get(clicks++ % choices.size()));
    }

    private static boolean on(JsonObject prompt, String button) { return prompt.has(button) && prompt.get(button).getAsBoolean(); }

    /** What the prompt can choose: what Forge highlights, or without that the cards in hand, as when discarding. */
    private List<String> choices() {
        JsonObject selection = ViewJson.selection(gui.getSelection());
        List<String> out = new ArrayList<>();
        JsonArray chosen = selection.getAsJsonArray("chosen");
        for (var t : selection.getAsJsonArray("targets")) if (!chosen.contains(t)) out.add(t.getAsString());
        PlayerView me = gui.getCurrentPlayer();
        if (out.isEmpty() && me != null && me.getCards(ZoneType.Hand) != null) for (CardView card : me.getCards(ZoneType.Hand)) out.add("card:" + card.getId());
        return out;
    }
}
