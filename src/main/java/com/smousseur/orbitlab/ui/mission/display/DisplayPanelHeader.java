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
import com.smousseur.orbitlab.ui.form.CloseCross;
import com.smousseur.orbitlab.ui.form.FormStyles;

final class DisplayPanelHeader {

  static final float HEIGHT = 36f;

  private static final float PAD_X = 5f;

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
    float titleWidth = rowWidth - DisplayRowIcons.ICON_SIZE - 6 - manageLabelWidth() - CLOSE_ROOM;
    title.setPreferredSize(new Vector3f(titleWidth, HEIGHT, 0));

    root.addChild(DisplayRowIcons.vCenter(DisplayRowIcons.manageIconButton(onManage), HEIGHT));
    root.addChild(UiKit.hSpacer(6));

    Label manageLabel = root.addChild(new Label("Manage", FormStyles.STYLE));
    manageLabel.setFont(UiKit.sora(10));
    manageLabel.setColor(FormStyles.TEXT_SECONDARY);
    manageLabel.setTextHAlignment(HAlignment.Left);
    manageLabel.setTextVAlignment(VAlignment.Center);
    manageLabel.setPreferredSize(new Vector3f(manageLabelWidth(), HEIGHT, 0));

    CloseCross.attach(
        root, PAD_X + rowWidth - CLOSE_ROOM, -(HEIGHT - CloseCross.ICON_SIZE) / 2f, 1f, onClose);
  }

  private static float manageLabelWidth() {
    return 56f;
  }

  Container getNode() {
    return root;
  }
}
