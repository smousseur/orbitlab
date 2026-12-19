package com.smousseur.orbitlab.ui.mission.panel;

import com.jme3.math.Vector3f;
import com.simsilica.lemur.Container;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.VAlignment;
import com.smousseur.orbitlab.ui.UiKit;
import com.smousseur.orbitlab.ui.form.CloseCross;
import com.smousseur.orbitlab.ui.form.FormStyles;

/** The single-line header of the mission management window: its title and its closing cross. */
public class PanelHeader {

  /** Height of the header band, also the part of the window that never leaves the screen. */
  public static final float HEIGHT = 36f;

  private static final float PAD_X = 16f;

  private final Container root;
  private Runnable onClose = () -> {};

  public PanelHeader(float width) {
    root = new Container();
    root.setBackground(FormStyles.headerBg());
    root.setPreferredSize(new Vector3f(width, HEIGHT, 0));

    Label title = new Label("MISSION MANAGEMENT", FormStyles.STYLE);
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
        () -> onClose.run());
  }

  public Container getNode() {
    return root;
  }

  public void setOnClose(Runnable action) {
    this.onClose = action != null ? action : () -> {};
  }
}
