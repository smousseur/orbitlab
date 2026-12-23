package com.smousseur.orbitlab.ui;

import com.simsilica.lemur.GuiGlobals;
import com.simsilica.lemur.TextField;
import com.smousseur.orbitlab.app.HudSurfaces;

/**
 * When the keys that act on the clock and on the view have to be left alone.
 *
 * <p>A text field does not keep what is typed in it to itself. A key comes in two events, the key
 * and then what it writes, and the field only consumes the second: without this rule a space in the
 * name of a mission also starts the clock, and an "r" also leaves the planet in view.
 *
 * <p>A modal keeps the mouse from what lies behind it, and the keyboard is held to the same.
 * Escape, Shift and Alt are not concerned: the windows themselves answer to them.
 */
public final class Shortcuts {

  private Shortcuts() {}

  /**
   * @param surfaces the surfaces on screen, the modal ones among them
   * @return {@code true} while a text field has the focus, or while a modal or a dialog is open
   */
  public static boolean areMuted(HudSurfaces surfaces) {
    return isTyping() || isBehindAModal(surfaces);
  }

  private static boolean isTyping() {
    return GuiGlobals.getInstance().getFocusManagerState().getFocus() instanceof TextField;
  }

  private static boolean isBehindAModal(HudSurfaces surfaces) {
    return surfaces.topmostOpen().filter(top -> top.layer() >= UiLayers.MODAL).isPresent();
  }
}
