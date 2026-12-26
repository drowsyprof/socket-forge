package socketforge.solo.conquest;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import forge.deck.Deck;
import forge.deck.DeckFormat;
import forge.game.GameView;
import forge.gamemodes.planarconquest.ConquestBattle;
import forge.gamemodes.planarconquest.ConquestChaosBattle;
import forge.gamemodes.planarconquest.ConquestCommander;
import forge.gamemodes.planarconquest.ConquestController;
import forge.gamemodes.planarconquest.ConquestData;
import forge.gamemodes.planarconquest.ConquestLocation;
import forge.model.FModel;
import forge.util.Localizer;
import socketforge.protocol.Json;

import java.util.function.Consumer;

/**
 * Forge's Planar Conquest, on Forge's own model (FModel.getConquest(): ConquestController and its
 * ConquestData), so a conquest started here shows in Forge and the other way round: the saves are
 * Forge's, in its conquest saves folder. What Forge's mobile screens do on top of the model
 * (forge.screens.planarconquest: the map, the rewards after a battle, the Aether, the collection) is
 * done in this package, with the parts that need no Forge objects in ConquestRules.
 *
 * <p>This has the messages and the battles. Each of Forge's screens is a class of its own beside it.
 *
 * <p>Every method runs on the host's setup thread, one at a time: Forge's dialogs (the conquest's
 * name, the exile and retrieve confirmations) wait there for the browser's answer (SetupAsker).
 * Battles are Forge's: ConquestController.startBattle sets the game up with the event's variants, and
 * its showGameOutcome and finishEvent, the calls Forge's own ConquestWinLose makes, record the result.
 */
final class Conquest {
    /** What the host does for a battle: the table, the game, and a match's next game. */
    interface Table {
        /**
         * Starts a battle's game: Forge's startBattle, with this seat's view as the game's GUI, the
         * player's deck and the opponent's for the game record. ended gets the game's view after each
         * game, failed is told when the game could not start.
         */
        void startBattle(ConquestBattle battle, Deck mine, Deck theirs, Consumer<GameView> ended, Runnable failed);
        /** Starts the match's next game (a chaos battle is the best of three). */
        void continueMatch();
    }

    private final Table table;
    /** The battle Forge is playing (ConquestController's active battle), or null. */
    private ConquestBattle battle;
    /** Its win/lose buttons once its game is over and Forge has shown the outcome; null while it is played. */
    private ConquestWinLose view;
    /** A chaos battle the Chaos Wheel brought, waiting to be fought (Forge launches it straight away). */
    private boolean pendingChaos;

    Conquest(Table table) { this.table = table; }

    /** Handles one conquest message; out is the asking seat. */
    void handle(String t, JsonObject m, Consumer<JsonObject> out) {
        try {
            switch (t) {
                case "conquests" -> out.accept(ConquestSaves.list());
                case "conquest" -> { settle(out); out.accept(state()); }
                case "loadConquest" -> { settle(out); ConquestSaves.load(ConquestJson.str(m, "name")); out.accept(state()); }
                case "deleteConquest" -> { ConquestSaves.delete(ConquestJson.str(m, "name"), battle != null); out.accept(ConquestSaves.list()); }
                case "conquestPlanes" -> out.accept(ConquestPlanes.list());
                case "conquestStartCommanders" -> out.accept(NewConquest.commanders(ConquestJson.str(m, "plane")));
                case "conquestStartPlaneswalkers" -> out.accept(NewConquest.planeswalkers(ConquestJson.str(m, "plane"), ConquestJson.str(m, "commander"), ConquestJson.str(m, "set")));
                case "newConquest" -> { settle(out); create(m, out); }
                case "conquestMove" -> { settle(out); move(m, out); }
                case "conquestBattle" -> battle(m, out);
                case "conquestEnd" -> end(ConquestJson.str(m, "action"), out);
                case "conquestCommander" -> { settle(out); notBattling(); ConquestCommanders.select(ConquestJson.str(m, "name"), ConquestJson.str(m, "set")); out.accept(state()); }
                case "conquestPlaneswalker" -> { settle(out); ConquestCommanders.selectPlaneswalker(ConquestJson.str(m, "name"), ConquestJson.str(m, "set")); out.accept(state()); }
                case "conquestPlaneswalk" -> { settle(out); notBattling(); ConquestPlanes.planeswalk(ConquestJson.str(m, "plane")); out.accept(state()); out.accept(ConquestPlanes.list()); }
                case "conquestAether" -> out.accept(ConquestAether.open(m.has("filters") && m.get("filters").isJsonObject() ? m.getAsJsonObject("filters") : null, false));
                case "conquestPull" -> { settle(out); out.accept(ConquestAether.open(m.getAsJsonObject("filters"), true)); out.accept(state()); }
                case "conquestCollection" -> out.accept(ConquestCollection.list());
                case "conquestExile", "conquestRetrieve" -> {
                    settle(out);
                    notBattling();
                    ConquestCollection.exileOrRetrieve(t.equals("conquestExile"), m.getAsJsonArray("cards"));
                    out.accept(ConquestCollection.list());
                    out.accept(state());
                }
                case "conquestDeck" -> out.accept(ConquestDecks.deck(ConquestCommanders.get(ConquestJson.str(m, "commander"), ConquestJson.str(m, "set"))));
                case "saveConquestDeck" -> {
                    ConquestCommander c = ConquestCommanders.get(ConquestJson.str(m, "commander"), ConquestJson.str(m, "set"));
                    notBattling();
                    ConquestDecks.save(c, m.getAsJsonArray("main"));
                    out.accept(ConquestDecks.deck(c));
                    out.accept(state());
                }
                case "conquestStats" -> out.accept(ConquestStats.all());
                default -> { }
            }
        } catch (IllegalArgumentException | IllegalStateException e) {
            out.accept(Json.error(e.getMessage(), "conquestFailed"));
        }
    }

    private void notBattling() {
        if (battle != null) throw new IllegalStateException("Finish the battle first.");
    }

    /** The open conquest and its map (ConquestMap), with the battle being played. */
    JsonObject state() {
        JsonObject b = null;
        if (battle != null) {
            b = new JsonObject();
            b.addProperty("event", battle.getEventName());
            b.addProperty("opponent", battle.getOpponentName());
            b.addProperty("chaos", battle instanceof ConquestChaosBattle);
            b.addProperty("over", view != null);
        }
        return ConquestMap.state(pendingChaos, b);
    }

    private void create(JsonObject m, Consumer<JsonObject> out) {
        if (!NewConquest.create(m)) { out.accept(Json.error("The new conquest was cancelled.", "setupCancelled")); return; }
        pendingChaos = false;
        JsonObject s = state();
        s.addProperty("new", true);
        out.accept(s);
    }

    private void move(JsonObject m, Consumer<JsonObject> out) {
        notBattling();
        JsonArray path = ConquestMap.move(m.get("region").getAsInt(), m.get("row").getAsInt(), m.get("col").getAsInt());
        JsonObject s = state();
        s.add("path", path);
        out.accept(s);
    }

    // ---------- Battles ----------

    /**
     * Battles the event at the planeswalker's square (ConquestMultiverseScreen.launchEvent), or the
     * chaos battle the Chaos Wheel brought (launchChaosBattle). Forge's ConquestController starts it.
     */
    private void battle(JsonObject m, Consumer<JsonObject> out) {
        boolean chaos = m.has("chaos") && m.get("chaos").getAsBoolean();
        if (battle != null && view == null) throw new IllegalStateException("A battle is being played. Go back to it, or end its game first.");
        settle(out);
        ConquestData model = ConquestSaves.need();
        String problem = DeckFormat.PlanarConquest.getDeckConformanceProblem(model.getSelectedCommander().getDeck());
        if (problem != null) {
            throw new IllegalArgumentException(Localizer.getInstance().getMessage("lblCantSelectDeckBecause", model.getSelectedCommander().getName(), problem));
        }
        ConquestBattle b;
        if (chaos) {
            if (!pendingChaos) throw new IllegalArgumentException("No chaos battle is waiting.");
            b = new ConquestChaosBattle();
            pendingChaos = false;
        } else {
            ConquestLocation loc = model.getCurrentLocation();
            b = loc.getEvent().createBattle(loc, 0);
        }
        start(b, model, out);
    }

    private void start(ConquestBattle b, ConquestData model, Consumer<JsonObject> out) {
        Deck theirs = b.getOpponentDeck();
        battle = b;
        view = null;
        table.startBattle(b, model.getSelectedCommander().getDeck(), theirs,
            gv -> gameEnded(b, gv, out),
            () -> { if (battle == b) { battle = null; } out.accept(state()); });
    }

    /**
     * A battle's game is over: Forge's conquest result handling, as its ConquestWinLose shows the
     * rewards (ConquestController.showGameOutcome: the win or loss recorded, a secret plane opened).
     * The seat gets the buttons Forge's win/lose screen would show.
     */
    private void gameEnded(ConquestBattle b, GameView gv, Consumer<JsonObject> out) {
        if (battle != b || gv == null) return;
        ConquestWinLose v = new ConquestWinLose();
        try { ConquestSaves.controller().showGameOutcome(gv, v); }
        catch (RuntimeException e) { System.err.println("Forge could not record the battle's outcome: " + e); }
        view = v;
        out.accept(result(b, gv, v));
        out.accept(state());
    }

    private static JsonObject result(ConquestBattle b, GameView gv, ConquestWinLose v) {
        JsonObject m = new JsonObject();
        m.addProperty("type", "conquestResult");
        m.addProperty("key", "conquestResult");
        boolean won = false, over = true;
        try { over = gv.isMatchOver(); } catch (RuntimeException e) { /* a single game */ }
        try { won = over ? b.wasConquered() : gv.isWinner(forge.player.GamePlayerUtil.getGuiPlayer()); } catch (RuntimeException e) { /* a loss */ }
        m.addProperty("won", won);
        m.addProperty("matchOver", over);
        m.addProperty("chaos", b instanceof ConquestChaosBattle);
        m.addProperty("event", b.getEventName());
        JsonArray actions = new JsonArray();
        if (v.cont.isVisible()) actions.add(action("continue", v.cont.getText()));
        if (v.restart.isVisible()) actions.add(action("retry", v.restart.getText()));
        actions.add(action("quit", v.quit.getText()));
        m.add("actions", actions);
        return m;
    }

    private static JsonObject action(String code, String label) {
        JsonObject o = new JsonObject();
        o.addProperty("code", code);
        o.addProperty("label", label == null ? "" : label);
        return o;
    }

    /**
     * A button of Forge's win/lose screen: continue a chaos battle's match, retry a lost event
     * (Forge restarts the match; here the event is battled again), or quit back to the map, which
     * gives the rewards.
     */
    private void end(String action, Consumer<JsonObject> out) {
        ConquestBattle b = battle;
        ConquestWinLose v = view;
        if (b == null || v == null) { out.accept(state()); return; }
        switch (action == null ? "quit" : action) {
            case "continue" -> {
                if (!v.cont.isVisible()) throw new IllegalArgumentException("The match is over.");
                view = null;
                table.continueMatch();
            }
            case "retry" -> {
                if (!v.restart.isVisible()) throw new IllegalArgumentException("There is nothing to retry.");
                settle(out);
                ConquestData model = ConquestSaves.need();
                start(b.getLocation().getEvent().createBattle(b.getLocation(), b.getTier()), model, out);
            }
            default -> { settle(out); out.accept(state()); }
        }
    }

    /**
     * Ends a battle whose game is over, as quitting Forge's win/lose screen does
     * (ConquestController.finishEvent), then gives what the map screen gives when it opens again
     * (ConquestMultiverseScreen.onActivate). A battle still being played is left alone.
     */
    private void settle(Consumer<JsonObject> out) {
        ConquestBattle b = battle;
        ConquestWinLose v = view;
        if (b == null || v == null) return;
        ConquestSaves.controller().finishEvent(v);
        battle = null;
        view = null;
        ConquestRewards rewards = ConquestRewards.of(b);
        if (rewards.chaosBattle) pendingChaos = true;
        JsonObject m = new JsonObject();
        m.addProperty("type", "conquestRewards");
        m.addProperty("event", b.getEventName());
        m.add("steps", rewards.steps);
        out.accept(m);
        JsonObject clear = new JsonObject();
        clear.addProperty("type", "conquestResult");
        clear.addProperty("key", "conquestResult");
        clear.addProperty("done", true);
        out.accept(clear);
    }
}
