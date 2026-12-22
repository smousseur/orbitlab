package com.smousseur.orbitlab.ui.form;

import com.jme3.math.Vector3f;
import com.simsilica.lemur.Container;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.VAlignment;
import com.smousseur.orbitlab.ui.UiKit;
import com.smousseur.orbitlab.ui.component.ActionButton;
import com.smousseur.orbitlab.ui.component.ActionButton.Look;

/**
 * The single-line header of a window, free or modal: its title on the left, its closing cross on
 * the right, and between them the action a window may offer. The mission timeline alone goes
 * without one: it keeps the shape of the time capsule, and the band would take half of its height.
 *
 * <p>It covers the top of the window, edge included, so the window it goes into has no margin of
 * its own there: see {@link FormStyles#clearMargin}.
 */
public final class WindowHeader {

  /** Height of the header band, also the part of the window that never leaves the screen. */
  public static final float HEIGHT = 36f;

  /** Space left of the title and right of the cross. */
  public static final float PAD_X = 16f;

  private static final float ACTION_WIDTH = 60f;

  /** Gap between the action and the drawing of the cross, whose click zone takes half of it. */
  private static final float ACTION_GAP = 6f;

  /** From the "?" to the cross, one left edge to the other: their click zones stay apart. */
  private static final float HELP_STEP = 24f;

  private final Container root;
  private final float width;

  /**
   * @param text the window's title
   * @param width the window's width, which the header spans
   * @param onClose run by a click on the cross
   */
  public WindowHeader(String text, float width, Runnable onClose) {
    this.width = width;
    root = new Container();
    root.setBackground(FormStyles.windowHeaderBg());
    root.setPreferredSize(new Vector3f(width, HEIGHT, 0));

    Label title = new Label(text, FormStyles.STYLE);
    title.setFont(UiKit.sora(13));
    title.setColor(FormStyles.TEXT_PRIMARY);
    title.setTextVAlignment(VAlignment.Center);
    title.setPreferredSize(new Vector3f(title.getPreferredSize().x, HEIGHT, 0));
    title.setSize(title.getPreferredSize());
    title.setLocalTranslation(PAD_X, 0f, 1f);
    root.attachChild(title);

    CloseCross.attach(
        root,
        width - PAD_X - CloseCross.ICON_SIZE,
        -(HEIGHT - CloseCross.ICON_SIZE) / 2f,
        1f,
        onClose);
  }

  /**
   * Offers an action before the cross, written as a word without a box.
   *
   * @param text what the action does, as a verb
   * @param onClick run by a click, which does not move the window
   */
  public void addAction(String text, Runnable onClick) {
    ActionButton action = new ActionButton(text, Look.TEXT, ACTION_WIDTH, HEIGHT);
    action.addClickCommands(source -> onClick.run());
    action.setSize(action.getPreferredSize());
    action.setLocalTranslation(
        width - PAD_X - CloseCross.ICON_SIZE - ACTION_GAP - ACTION_WIDTH, 0f, 1f);
    root.attachChild(action);
  }

  /**
   * Puts a "?" before the cross. Only the modals there is something to explain about wear one: they
   * cover the menu bar, which opens the help on every other window. It takes the place of an
   * action, so a header offers one or the other.
   *
   * @param onHelp run by a click, which does not move the window
   */
  public void addHelp(Runnable onHelp) {
    HelpMark.attach(
        root,
        width - PAD_X - CloseCross.ICON_SIZE - HELP_STEP,
        -(HEIGHT - HelpMark.SIZE) / 2f,
        1f,
        onHelp);
  }

  public Container getNode() {
    return root;
  }
}
