package com.smousseur.orbitlab.ui.form;

import com.jme3.math.Vector3f;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.core.GuiControl;
import com.simsilica.lemur.event.CursorEventControl;
import com.simsilica.lemur.event.DefaultMouseListener;
import com.simsilica.lemur.event.MouseEventControl;
import com.smousseur.orbitlab.ui.UiLayers;
import java.util.Objects;

/**
 * Places a modal window: centred in front of its backdrop when it opens, then wherever the user
 * drags it.
 *
 * <p>A modal is dragged the way a free window is, by any spot of it that does nothing else, and
 * within the same bounds but one: it may go up in front of the band at the top of the screen. It is
 * nonetheless not a free window and must not be marked as one: the input relay would then raise it
 * among them, and drag it under ALT through its own controls.
 *
 * <p>The position is not kept from one opening to the next. A modal is opened to be dealt with at
 * once, and one left low would come back with its buttons off screen.
 */
public final class ModalPlacement {

  private final Spatial root;
  private final float depth;

  private boolean placed;
  private int lastWidth;
  private int lastHeight;

  /**
   * Makes a modal draggable by its whole surface, and lets no button pressed on it reach what is
   * behind.
   *
   * @param root the modal's root, with its preferred size already set
   * @param headerHeight height of the header, kept on screen when the modal is moved
   */
  public ModalPlacement(Spatial root, float headerHeight) {
    this(root, headerHeight, UiLayers.MODAL);
  }

  /**
   * The same at another depth than the usual one, for a modal opened while another one is up.
   *
   * @param root the modal's root, with its preferred size already set
   * @param headerHeight height of the header, kept on screen when the modal is moved
   * @param depth depth of the modal, one of the constants of {@link UiLayers}
   */
  public ModalPlacement(Spatial root, float headerHeight, float depth) {
    this.root = Objects.requireNonNull(root, "root");
    this.depth = depth;
    CursorEventControl.addListenersToSpatial(
        root, new WindowDragHandler(root, headerHeight, WindowDragHandler.TopBound.MODAL));
    // Lemur's default listener consumes every button, which is all that is asked of it here.
    MouseEventControl.addListenersToSpatial(root, new DefaultMouseListener());
  }

  /**
   * Centres the modal on the first frame and whenever the render surface changes size; leaves it
   * where it is otherwise. To be called on every frame the modal is up.
   *
   * @param screenWidth width of the render surface in pixels
   * @param screenHeight height of the render surface in pixels
   */
  public void update(int screenWidth, int screenHeight) {
    if (placed && screenWidth == lastWidth && screenHeight == lastHeight) {
      return;
    }
    placed = true;
    lastWidth = screenWidth;
    lastHeight = screenHeight;
    // The preferred size: the layout that resolves the rendered one has not run on the first frame.
    Vector3f size = root.getControl(GuiControl.class).getPreferredSize();
    root.setLocalTranslation(
        Math.round((screenWidth - size.x) / 2f), Math.round((screenHeight + size.y) / 2f), depth);
  }
}
