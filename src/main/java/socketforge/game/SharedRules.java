package socketforge.game;

import com.google.common.eventbus.Subscribe;
import forge.game.Game;
import forge.game.GameStage;
import forge.game.event.GameEvent;
import forge.game.event.GameEventGameStarted;
import forge.game.event.GameEventMulligan;
import forge.game.event.GameEventPlayerPriority;
import forge.util.MyRandom;
import socketforge.settings.ForgeSettings;

import java.security.SecureRandom;

/**
 * Lets each game play by its own rules where Forge has one value for all of them: the mulligan rule,
 * filtered hands, the AI's sideboarding (ForgeSettings.applyShared) and undo (ForgeSettings.undoHere).
 * Forge reads these on the game's own thread, so the game puts its own in place on that thread:
 *
 * - At every event as it deals, for the opening hands and mulligans (GameAction.startGame,
 *   MulliganService). Between the last of these events and Forge's reading, the game still draws
 *   cards, so it keeps its rules in place a moment longer. Games with different rules deal one after
 *   the other that way. Forge has read them by the first mulligan.
 * - Whenever a player gets priority, for undo (PhaseHandler, then
 *   PlayerControllerHuman.chooseSpellAbilityToPlay). Forge first looks for everything the player could
 *   do, which can take a while, so this value is the thread's own and no other game can change it.
 *
 * The game's thread also gets random numbers of its own. Otherwise it has those of the thread that started
 * it, as every other game does, and Forge lets nobody undo past a random number (UndoManager.checkpoint):
 * another game's would count.
 *
 * Recheck these on an upgrade.
 */
final class SharedRules {
    /** Dealing goes on for a few milliseconds after its last event. */
    private static final OneAtATime<GameRulesChoice> RULES = new OneAtATime<>(ForgeSettings::applyShared, 100);

    private SharedRules() { }

    /** Has a game play by these rules. Call it before the game's thread starts. */
    static void keep(Game game, GameRulesChoice rules) {
        if (game == null) return;
        game.subscribeToEvents(new Object() {
            private boolean dealt;
            @Subscribe public void on(GameEvent e) {
                if (e instanceof GameEventGameStarted) {
                    dealt = false; // also when a card restarts the game
                    MyRandom.setRandom(new SecureRandom());
                }
                else if (e instanceof GameEventMulligan) dealt = true;
                boolean dealing = !dealt && (game.getAge() == GameStage.BeforeMulligan || game.getAge() == GameStage.Mulligan);
                if (dealing) RULES.put(rules, true);
                if (e instanceof GameEventPlayerPriority) ForgeSettings.undoHere(rules.undo());
            }
        });
    }

    /** Puts a game's rules in place as it is made. */
    static void apply(GameRulesChoice rules) { RULES.put(rules, false); }
}
