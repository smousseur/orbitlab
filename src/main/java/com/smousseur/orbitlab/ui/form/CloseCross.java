package com.smousseur.orbitlab.ui.form;

import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import com.simsilica.lemur.Container;
import com.simsilica.lemur.component.QuadBackgroundComponent;
import com.smousseur.orbitlab.ui.UiKit;
import com.smousseur.orbitlab.ui.component.Hover;
import java.util.Objects;

/**
 * The cross that closes a window, the same one in every header: grey at rest, white under the
 * pointer, in a click zone a little wider than the drawing. Never red, which the interface keeps
 * for what loses something.
 *
 * <p>It is attached to its header, not added to it: the headers it goes into do not share a layout,
 * and a layout would stretch the icon to the height of its row.
 */
public final class CloseCross {

  /** Side of the icon, the size of its texture. */
  public static final float ICON_SIZE = 14f;

  private static final float ZONE_SIZE = 20f;

  /** Between the edge of the click zone and the icon. */
  static final float ZONE_MARGIN = (ZONE_SIZE - ICON_SIZE) / 2f;

  private CloseCross() {}

  /**
   * Puts a cross in a header.
   *
   * @param parent the spatial the cross belongs to, whose local space the position is given in
   * @param iconLeft x of the icon's left edge
   * @param iconTop y of the icon's top edge
   * @param z depth of the click zone, in front of what the header draws
   * @param onClose run by a click, which it consumes
   */
  public static void attach(Node parent, float iconLeft, float iconTop, float z, Runnable onClose) {
    Objects.requireNonNull(parent, "parent");
    Objects.requireNonNull(onClose, "onClose");

    QuadBackgroundComponent cross = UiKit.flat("icon-close");
    Container icon = square(ICON_SIZE, cross);
    icon.setLocalTranslation(ZONE_MARGIN, -ZONE_MARGIN, 1f);

    Container zone = clickZone(iconLeft, iconTop, z);
    zone.attachChild(icon);
    Hover.on(
        zone,
        state ->
            cross.setColor(
                state == Hover.State.HOVERED ? FormStyles.TEXT_PRIMARY : FormStyles.TEXT_LO),
        onClose);
    parent.attachChild(zone);
  }

  /**
   * Builds the invisible square the pointer is looked for on, around an icon of {@link #ICON_SIZE}.
   *
   * @param iconLeft x of the icon's left edge
   * @param iconTop y of the icon's top edge
   * @param z depth of the zone
   */
  static Container clickZone(float iconLeft, float iconTop, float z) {
    // A transparent background is still a geometry, which is what makes the margin pickable.
    Container zone = square(ZONE_SIZE, new QuadBackgroundComponent(new ColorRGBA(0f, 0f, 0f, 0f)));
    zone.setLocalTranslation(iconLeft - ZONE_MARGIN, iconTop + ZONE_MARGIN, z);
    return zone;
  }

  /**
   * Builds an element that no layout sizes. Lemur makes the quad of a background when the element
   * is sized, and leaves that to the parent's layout, which does not know an attached child.
   */
  private static Container square(float side, QuadBackgroundComponent background) {
    Container square = new Container();
    square.setPreferredSize(new Vector3f(side, side, 0f));
    square.setBackground(background);
    square.setSize(square.getPreferredSize());
    return square;
  }
}
