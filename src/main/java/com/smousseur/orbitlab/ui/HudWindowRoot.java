package com.smousseur.orbitlab.ui;

import com.jme3.bounding.BoundingBox;
import com.jme3.bounding.BoundingVolume;
import com.jme3.math.Vector3f;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.event.CursorEventControl;
import com.smousseur.orbitlab.app.ScreenRect;
import com.smousseur.orbitlab.ui.form.WindowDragHandler;
import java.util.Objects;
import java.util.Optional;

/**
 * What makes a root a free window: a mark that says it is one, the drag that moves it, the depth it
 * is drawn at, and the area it covers.
 *
 * <p>The mark is user data on the root, so the relay finds the window under a geometry by walking
 * up its parents, without knowing the widget that built it.
 */
public final class HudWindowRoot {

  private static final String NAME_KEY = "hudWindow.name";
  private static final String HEADER_KEY = "hudWindow.header";

  private HudWindowRoot() {}

  /**
   * Marks a root as a free window and lets it be dragged by any spot of it that does nothing else:
   * its background and its texts, not its buttons, its rows or its track.
   *
   * @param root the window's root, the spatial that is moved
   * @param name the window's name in {@code HudWindows}
   * @param headerHeight height of the header, kept on screen when the window is moved
   */
  public static void mark(Spatial root, String name, float headerHeight) {
    Objects.requireNonNull(root, "root");
    Objects.requireNonNull(name, "name");
    root.setUserData(NAME_KEY, name);
    root.setUserData(HEADER_KEY, headerHeight);
    CursorEventControl.addListenersToSpatial(root, new WindowDragHandler(root, headerHeight));
  }

  /**
   * Finds the marked root a spatial belongs to.
   *
   * @param spatial a spatial, typically a picked geometry
   * @return the spatial itself or its nearest marked ancestor, or empty when there is none
   */
  public static Optional<Spatial> containing(Spatial spatial) {
    for (Spatial current = spatial; current != null; current = current.getParent()) {
      if (current.getUserData(NAME_KEY) != null) {
        return Optional.of(current);
      }
    }
    return Optional.empty();
  }

  /**
   * @param root a marked root
   * @return the name it was marked with
   */
  public static String nameOf(Spatial root) {
    return root.getUserData(NAME_KEY);
  }

  static float headerHeightOf(Spatial root) {
    Float height = root.getUserData(HEADER_KEY);
    return height == null ? 0f : height;
  }

  /**
   * Moves a root along the depth axis only.
   *
   * @param root the window's root
   * @param z the depth to draw it at
   */
  public static void setDepth(Spatial root, float z) {
    Vector3f at = root.getLocalTranslation();
    root.setLocalTranslation(at.x, at.y, z);
  }

  /**
   * The area a window covers on screen, from its world bound, which the render loop keeps up to
   * date; the bound spans the root and everything under it.
   *
   * @param root the window's root
   * @return the rectangle, or {@link ScreenRect#EMPTY} when the root has no bound yet
   */
  public static ScreenRect drawnArea(Spatial root) {
    BoundingVolume bound = root.getWorldBound();
    if (!(bound instanceof BoundingBox box)) {
      return ScreenRect.EMPTY;
    }
    Vector3f center = box.getCenter();
    return new ScreenRect(
        center.x - box.getXExtent(),
        center.y - box.getYExtent(),
        center.x + box.getXExtent(),
        center.y + box.getYExtent());
  }
}
