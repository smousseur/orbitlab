package com.smousseur.orbitlab.ui.mission.panel;

import com.jme3.math.ColorRGBA;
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
import java.util.function.Consumer;
import java.util.function.Function;

final class RowActionIcons {

  static final float ICON_SIZE = 20f;
  static final float ICON_GAP = 8f;

  /** What the image of the pencil leaves empty on its left: 10 pixels of its 64. */
  static final float PENCIL_MARGIN = ICON_SIZE * 10f / 64f;

  private RowActionIcons() {}

  static Container vCenter(Container child, float containerHeight) {
    float vPad = Math.max(0f, (containerHeight - child.getPreferredSize().y) * 0.5f - 5);
    Container wrap = new Container(new BoxLayout(Axis.Y, FillMode.None));
    wrap.setBackground(null);
    wrap.setInsets(new Insets3f(0, 0, 20, 0));
    wrap.setPreferredSize(new Vector3f(child.getPreferredSize().x, containerHeight, 0));
    wrap.addChild(UiKit.vSpacer(vPad));
    wrap.addChild(child);
    wrap.addChild(UiKit.vSpacer(vPad));
    return wrap;
  }

  /**
   * An icon that runs an action of the mission it stands beside.
   *
   * @param name the drawing's name after {@code icon-action-}
   * @param action what its tooltip says
   * @param pointedTint the colour it takes under the pointer
   * @param enabled whether it can be used; if not, it has no tooltip and leaves the pointer to the
   *     row
   * @param onClick run by a click
   */
  static Container actionIcon(
      String name, String action, ColorRGBA pointedTint, boolean enabled, Runnable onClick) {
    return icon(name, action, state -> tint(state, pointedTint), enabled, onClick);
  }

  /**
   * The square that stops the computation of the mission it stands beside. It is red without the
   * pointer too, unlike the other drawings of a row: it has to be found at a glance.
   *
   * @param onClick run by a click
   */
  static Container stopIcon(Runnable onClick) {
    return icon(
        "stop",
        "Stop",
        state -> state == Hover.State.REST ? FormStyles.STOP : tint(state, FormStyles.DANGER),
        true,
        onClick);
  }

  private static Container icon(
      String name,
      String action,
      Function<Hover.State, ColorRGBA> tint,
      boolean enabled,
      Runnable onClick) {
    QuadBackgroundComponent drawing = UiKit.rosterFlat("icon-action-" + name + "-white");
    Container icon = new Container();
    icon.setPreferredSize(new Vector3f(ICON_SIZE, ICON_SIZE, 0));
    icon.setBackground(drawing);

    Consumer<Hover.State> painter = state -> drawing.setColor(tint.apply(state));
    if (enabled) {
      Tooltip.on(icon, action);
      Hover.on(icon, painter, onClick);
    } else {
      Hover.inert(painter);
    }
    return icon;
  }

  /** The colour of a white drawing of a row, for how it stands to the pointer. */
  static ColorRGBA tint(Hover.State state, ColorRGBA pointedTint) {
    return switch (state) {
      case REST -> FormStyles.TEXT_SECONDARY;
      case HOVERED -> pointedTint;
      case DISABLED -> FormStyles.DISABLED_ICON;
    };
  }
}
