package com.smousseur.orbitlab.ui.form;

import com.jme3.input.event.MouseButtonEvent;
import com.jme3.input.event.MouseMotionEvent;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.Container;
import com.simsilica.lemur.component.QuadBackgroundComponent;
import com.simsilica.lemur.event.DefaultMouseListener;
import com.simsilica.lemur.event.MouseEventControl;
import com.smousseur.orbitlab.ui.UiKit;
import java.util.Objects;

/**
 * The cross that closes a window, the same one in every header: grey at rest, red under the cursor,
 * in a click zone a little wider than the drawing.
 *
 * <p>It is attached to its header, not added to it: the headers it goes into do not share a layout,
 * and a layout would stretch the icon to the height of its row.
 */
public final class CloseCross {

  /** Side of the icon, the size of its texture. */
  public static final float ICON_SIZE = 14f;

  private static final float ZONE_SIZE = 20f;
  private static final float ZONE_MARGIN = (ZONE_SIZE - ICON_SIZE) / 2f;

  private static final String IDLE_ICON = "icon-close-lo";
  private static final String HOVER_ICON = "icon-close-red";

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

    Container icon = square(ICON_SIZE);
    paint(icon, UiKit.wizardFlat(IDLE_ICON));
    icon.setLocalTranslation(ZONE_MARGIN, -ZONE_MARGIN, 1f);

    // A transparent background is still a geometry, which is what makes the margin pickable.
    Container zone = square(ZONE_SIZE);
    paint(zone, new QuadBackgroundComponent(new ColorRGBA(0f, 0f, 0f, 0f)));
    zone.setLocalTranslation(iconLeft - ZONE_MARGIN, iconTop + ZONE_MARGIN, z);
    zone.attachChild(icon);
    MouseEventControl.addListenersToSpatial(
        zone,
        new DefaultMouseListener() {
          @Override
          public void mouseEntered(MouseMotionEvent event, Spatial target, Spatial capture) {
            paint(icon, UiKit.wizardFlat(HOVER_ICON));
          }

          @Override
          public void mouseExited(MouseMotionEvent event, Spatial target, Spatial capture) {
            paint(icon, UiKit.wizardFlat(IDLE_ICON));
          }

          @Override
          public void click(MouseButtonEvent event, Spatial target, Spatial capture) {
            onClose.run();
            event.setConsumed();
          }
        });
    parent.attachChild(zone);
  }

  private static Container square(float side) {
    Container square = new Container();
    square.setPreferredSize(new Vector3f(side, side, 0f));
    return square;
  }

  /**
   * Gives a background to an element that no layout sizes. Lemur builds the quad of a background
   * when the element is sized, and leaves that to the parent's layout, which does not know an
   * attached child: without the second line a swapped icon disappears.
   */
  private static void paint(Container element, QuadBackgroundComponent background) {
    element.setBackground(background);
    element.setSize(element.getPreferredSize());
  }
}
