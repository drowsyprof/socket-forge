package socketforge.solo.conquest;

import forge.gui.UiCommand;
import forge.gui.interfaces.IButton;
import forge.gui.interfaces.IWinLoseView;
import forge.item.PaperCard;
import forge.localinstance.skin.FSkinProp;
import forge.util.Localizer;

import java.util.List;

/**
 * Forge's win/lose screen for a conquest battle, without the screen. Forge's own ConquestWinLose hides
 * Continue and Restart, then Forge's showGameOutcome sets what each button says and shows.
 */
final class ConquestWinLose implements IWinLoseView<ConquestWinLose.Button> {
    final Button cont = new Button(), restart = new Button(), quit = new Button();
    ConquestWinLose() {
        cont.setVisible(false);
        restart.setVisible(false);
        quit.setText(Localizer.getInstance().getMessage("btnQuit"));
    }
    @Override public Button getBtnContinue() { return cont; }
    @Override public Button getBtnRestart() { return restart; }
    @Override public Button getBtnQuit() { return quit; }
    @Override public void hide() { }
    @Override public void showRewards(Runnable runnable) { runnable.run(); }
    @Override public void showCards(String title, List<PaperCard> cards) { }
    @Override public void showMessage(String message, String title, FSkinProp icon) { }

    /** A button or label of Forge's win/lose screen and stats screen, which the host doesn't draw. */
    static final class Button implements IButton {
        private String text = "", tip;
        private boolean visible = true, enabled = true, selected;
        @Override public boolean isEnabled() { return enabled; }
        @Override public void setEnabled(boolean b0) { enabled = b0; }
        @Override public boolean isVisible() { return visible; }
        @Override public void setVisible(boolean b0) { visible = b0; }
        @Override public String getToolTipText() { return tip; }
        @Override public void setToolTipText(String s0) { tip = s0; }
        @Override public String getText() { return text; }
        @Override public void setText(String text0) { text = text0; }
        @Override public boolean isSelected() { return selected; }
        @Override public void setSelected(boolean b0) { selected = b0; }
        @Override public boolean requestFocusInWindow() { return false; }
        @Override public void setCommand(UiCommand command0) { }
        @Override public void setImage(FSkinProp color) { }
        @Override public void setTextColor(int r, int g, int b) { }
    }
}
