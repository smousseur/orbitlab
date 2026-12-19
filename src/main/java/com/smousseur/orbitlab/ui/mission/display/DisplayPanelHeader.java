package com.smousseur.orbitlab.ui.mission.display;

import com.jme3.math.Vector3f;
import com.simsilica.lemur.Axis;
import com.simsilica.lemur.Container;
import com.simsilica.lemur.FillMode;
import com.simsilica.lemur.HAlignment;
import com.simsilica.lemur.Insets3f;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.VAlignment;
import com.simsilica.lemur.component.BoxLayout;
import com.simsilica.lemur.component.InsetsComponent;
import com.smousseur.orbitlab.ui.UiKit;
import com.smousseur.orbitlab.ui.component.ActionButton;
import com.smousseur.orbitlab.ui.component.ActionButton.Look;
import com.smousseur.orbitlab.ui.form.CloseCross;
import com.smousseur.orbitlab.ui.form.FormStyles;

final class DisplayPanelHeader {

  static final float HEIGHT = 36f;

  private static final float PAD_X = 5f;
  private static final float MANAGE_WIDTH = 60f;
  private static final float MANAGE_GAP = 6f;

  /** What the closing cross takes at the end of the row: its icon and the gap before it. */
  private static final float CLOSE_ROOM = CloseCross.ICON_SIZE + 8f;

  private final Container root;

  DisplayPanelHeader(float totalWidth, Runnable onManage, Runnable onClose) {
    root = new Container(new BoxLayout(Axis.X, FillMode.None), FormStyles.STYLE);
    root.setPreferredSize(new Vector3f(totalWidth, HEIGHT, 0));
    root.setInsetsComponent(new InsetsComponent(new Insets3f(0, PAD_X, 0, PAD_X)));
    root.setBackground(null);

    Label title = root.addChild(new Label("MISSIONS", FormStyles.STYLE));
    title.setFont(UiKit.sora(13));
    title.setColor(FormStyles.TEXT_PRIMARY);
    title.setTextHAlignment(HAlignment.Left);
    title.setTextVAlignment(VAlignment.Center);
    float rowWidth = totalWidth - 12 - 10;
    float titleWidth = rowWidth - MANAGE_WIDTH - MANAGE_GAP - CLOSE_ROOM;
    title.setPreferredSize(new Vector3f(titleWidth, HEIGHT, 0));

    ActionButton manage = new ActionButton("Manage", Look.TEXT, MANAGE_WIDTH, HEIGHT);
    manage.addClickCommands(src -> onManage.run());
    root.addChild(manage);

    CloseCross.attach(
        root, PAD_X + rowWidth - CLOSE_ROOM, -(HEIGHT - CloseCross.ICON_SIZE) / 2f, 1f, onClose);
  }

  Container getNode() {
    return root;
  }
}
