package com.smousseur.orbitlab.ui;

import com.jme3.bounding.BoundingBox;
import com.jme3.bounding.BoundingVolume;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.event.CursorEventControl;
import com.smousseur.orbitlab.app.ScreenRect;
import com.smousseur.orbitlab.app.WindowPlaces;
import com.smousseur.orbitlab.ui.form.WindowDragHandler;
import com.smousseur.orbitlab.ui.form.WindowDragHandler.TopBound;
import java.util.Objects;
import java.util.Optional;

/**
 * What makes a root a free window: a mark that says it is one, the drag that moves it, the place it
 * opens at, the depth it is drawn at, and the area it covers.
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
   * @param places where the window is kept each time the user moves it
   */
  public static void mark(Spatial root, String name, float headerHeight, WindowPlaces places) {
    Objects.requireNonNull(root, "root");
    Objects.requireNonNull(name, "name");
    Objects.requireNonNull(places, "places");
    root.setUserData(NAME_KEY, name);
    root.setUserData(HEADER_KEY, headerHeight);
    CursorEventControl.addListenersToSpatial(
        root,
        new WindowDragHandler(root, headerHeight, TopBound.FREE_WINDOW, () -> keep(root, places)));
  }

  /**
   * Keeps the place the user has just given to a window.
   *
   * @param root a marked root
   * @param places where it is kept
   */
  static void keep(Spatial root, WindowPlaces places) {
    Vector3f at = root.getLocalTranslation();
    places.keep(nameOf(root), at.x, at.y);
  }

  /**
   * Puts a window where the user left it, or where it first opens when it was never moved.
   *
   * <p>Its header is kept on screen either way. The user may have left it on a larger screen; and
   * where it first opens can be out of bounds on a small one, from which the first drag would make
   * it jump away from the cursor.
   *
   * @param root a marked root
   * @param places the places the user has given
   * @param first where the window first opens
   * @param screenWidth width of the render surface in pixels
   * @param screenHeight height of the render surface in pixels
   */
  public static void place(
      Spatial root, WindowPlaces places, Vector2f first, int screenWidth, int screenHeight) {
    WindowPlaces.Place at =
        places.of(nameOf(root)).orElseGet(() -> new WindowPlaces.Place(first.x, first.y));
    root.setLocalTranslation(at.x(), at.y(), root.getLocalTranslation().z);
    WindowDragHandler.clamp(root, screenWidth, screenHeight, headerHeightOf(root));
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
