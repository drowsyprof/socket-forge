package socketforge.solo.conquest;

import forge.deck.DeckFormat;
import forge.gamemodes.planarconquest.ConquestCommander;
import forge.gamemodes.planarconquest.ConquestData;
import forge.item.PaperCard;
import forge.util.Localizer;

/**
 * The commanders and planeswalkers a conquest has won, and choosing the ones to battle with.
 */
final class ConquestCommanders {
    private ConquestCommanders() { }

    /** The commander by that name, the printing from that set when there is more than one. */
    static ConquestCommander get(String name, String set) {
        ConquestCommander any = null;
        for (ConquestCommander c : ConquestSaves.need().getCommanders()) {
            if (!c.getName().equals(name)) continue;
            if (set == null || c.getCard().getEdition().equals(set)) return c;
            any = c;
        }
        if (any == null) throw new IllegalArgumentException("You have no commander named " + name + ".");
        return any;
    }

    /** Chooses the commander to battle with, refusing one whose deck Forge finds unfit (ConquestCommandersScreen.onClose). */
    static void select(String name, String set) {
        ConquestData model = ConquestSaves.need();
        ConquestCommander c = get(name, set);
        String problem = DeckFormat.PlanarConquest.getDeckConformanceProblem(c.getDeck());
        if (problem != null) throw new IllegalArgumentException(Localizer.getInstance().getMessage("lblCantSelectDeckBecause", c.getName(), problem));
        if (model.getSelectedCommander() != c) { model.setSelectedCommander(c); model.saveData(); }
    }

    /** Chooses the planeswalker (ConquestPlaneswalkersScreen.onClose). */
    static void selectPlaneswalker(String name, String set) {
        ConquestData model = ConquestSaves.need();
        PaperCard any = null;
        for (PaperCard pw : model.getSortedPlaneswalkers()) {
            if (!pw.getName().equals(name)) continue;
            if (set == null || pw.getEdition().equals(set)) { any = pw; break; }
            if (any == null) any = pw;
        }
        if (any == null) throw new IllegalArgumentException("You have no planeswalker named " + name + ".");
        if (model.getPlaneswalker() != any) { model.setPlaneswalker(any); model.saveData(); }
    }
}
