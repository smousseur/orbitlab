package com.smousseur.orbitlab.ui.mission.display;

import com.jme3.math.Vector3f;
import com.simsilica.lemur.Axis;
import com.simsilica.lemur.Container;
import com.simsilica.lemur.FillMode;
import com.simsilica.lemur.Insets3f;
import com.simsilica.lemur.component.BoxLayout;
import com.simsilica.lemur.component.QuadBackgroundComponent;
import com.smousseur.orbitlab.ui.UiKit;
import com.smousseur.orbitlab.ui.component.Hover;
import com.smousseur.orbitlab.ui.component.Tooltip;
import com.smousseur.orbitlab.ui.form.FormStyles;

final class DisplayRowIcons {

  static final float ICON_SIZE = 20f;

  private DisplayRowIcons() {}

  static Container vCenter(Container child, float containerHeight) {
    float vPad = Math.max(0f, (containerHeight - child.getPreferredSize().y) * 0.5f);
    Container wrap = new Container(new BoxLayout(Axis.Y, FillMode.None));
    wrap.setBackground(null);
    wrap.setInsets(new Insets3f(0, 2, 0, 0));
    wrap.setPreferredSize(new Vector3f(child.getPreferredSize().x, containerHeight, 0));
    wrap.addChild(UiKit.vSpacer(vPad));
    wrap.addChild(child);
    wrap.addChild(UiKit.vSpacer(vPad));
    return wrap;
  }

  static Container telemetryIconButton(boolean on, Runnable onClick) {
    return toggleIcon(on, "telemetry", on ? "Hide telemetry" : "Show telemetry", onClick);
  }

  static Container visibilityIconButton(boolean on, Runnable onClick) {
    return toggleIcon(on, "view", on ? "Hide from scene" : "Show in scene", onClick);
  }

  /**
   * A switch that shows whether it is on, under the pointer too: in colour when it is, from grey to
   * white when it is not.
   *
   * @param name the drawing's name after {@code icon-action-}
   * @param action what its tooltip says: what a click does, rather than whether it is on
   */
  private static Container toggleIcon(boolean on, String name, String action, Runnable onClick) {
    Container icon = new Container();
    icon.setPreferredSize(new Vector3f(ICON_SIZE, ICON_SIZE, 0));

    Tooltip.on(icon, action);
    Hover.on(icon, state -> icon.setBackground(drawing(on, name, state)), onClick);
    return icon;
  }

  private static QuadBackgroundComponent drawing(boolean on, String name, Hover.State state) {
    String texture = "icon-action-" + name;
    boolean hovered = state == Hover.State.HOVERED;
    if (on) {
      return UiKit.missionsFlat(hovered ? texture + "-hover" : texture);
    }
    QuadBackgroundComponent drawing = UiKit.missionsFlat(texture + "-white");
    drawing.setColor(hovered ? FormStyles.TEXT_PRIMARY : FormStyles.TEXT_LO);
    return drawing;
  }
}
