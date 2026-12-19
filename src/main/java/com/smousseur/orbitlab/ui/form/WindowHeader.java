package com.smousseur.orbitlab.ui.form;

import com.jme3.math.Vector3f;
import com.simsilica.lemur.Container;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.VAlignment;
import com.smousseur.orbitlab.ui.UiKit;

/**
 * The single-line header of a large window, free or modal: its title on the left, its closing cross
 * on the right.
 */
public final class WindowHeader {

  /** Height of the header band, also the part of the window that never leaves the screen. */
  public static final float HEIGHT = 36f;

  private static final float PAD_X = 16f;

  private final Container root;

  /**
   * @param text the window's title
   * @param width the window's width, which the header spans
   * @param onClose run by a click on the cross
   */
  public WindowHeader(String text, float width, Runnable onClose) {
    root = new Container();
    root.setBackground(FormStyles.headerBg());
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

  public Container getNode() {
    return root;
  }
}
