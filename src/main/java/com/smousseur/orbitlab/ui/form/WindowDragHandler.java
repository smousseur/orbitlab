package com.smousseur.orbitlab.ui.form;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.core.GuiControl;
import com.simsilica.lemur.event.CursorMotionEvent;
import com.simsilica.lemur.event.DragHandler;
import com.smousseur.orbitlab.ui.AppStyles;
import java.util.Objects;

/**
 * Drags a window and keeps its header on screen.
 *
 * <p>Lemur's {@link DragHandler} already does the moving, including the 1:1 mapping the GUI bucket
 * needs, and its draggable locator is what lets a grab on a part move the whole window. What it
 * does not do is bound the result: left alone it will happily drag a window off screen, out of
 * reach for good. This subclass clamps after every move.
 *
 * <p>Installed on a window's root, it takes every press that no part of the window handles itself:
 * Lemur delivers a button event to the nearest listener above the picked geometry, so a button, a
 * row or an icon keeps its own click and never starts a drag.
 *
 * <p>The header is what is guaranteed, because it carries the window's name and its closing cross.
 * The body may run off the bottom of the screen: see {@link #clamp}.
 */
public final class WindowDragHandler extends DragHandler {

  /** How high a window may go: under the band at the top of the screen, or in front of it. */
  public enum TopBound {
    /**
     * A free window stops under the band, where the menus are: the menu titles stand in front of
     * every window, and a window pushed into a top corner would otherwise have its header, and the
     * cross of a narrow one, hidden under them.
     */
    FREE_WINDOW(AppStyles.BREADCRUMB_BAND_HEIGHT_PX),

    /**
     * A modal passes in front of the band, which nothing can be clicked in while it is up, and
     * keeps only the HUD margin.
     */
    MODAL(AppStyles.HUD_MARGIN_PX);

    private final float reserve;

    TopBound(float reserve) {
      this.reserve = reserve;
    }

    /** Pixels kept free between the top of the screen and the top of the window. */
    public float reserve() {
      return reserve;
    }
  }

  private final Spatial window;
  private final float headerHeight;
  private final TopBound top;
  private final Runnable onMoved;

  /**
   * Drags a window whose place matters to nobody else.
   *
   * @param window the spatial actually moved — the window root, not the header grabbed
   * @param headerHeight height of the header, kept fully on screen at all times
   * @param top how high the window may go
   * @throws NullPointerException if {@code window} or {@code top} is null
   * @throws IllegalArgumentException if {@code headerHeight} is negative, which would let the
   *     header itself leave the bottom of the screen
   */
  public WindowDragHandler(Spatial window, float headerHeight, TopBound top) {
    this(window, headerHeight, top, () -> {});
  }

  /**
   * @param window the spatial actually moved — the window root, not the header grabbed
   * @param headerHeight height of the header, kept fully on screen at all times
   * @param top how high the window may go
   * @param onMoved run each time a drag has changed the place of the window, once within bounds
   * @throws NullPointerException if {@code window}, {@code top} or {@code onMoved} is null
   * @throws IllegalArgumentException if {@code headerHeight} is negative, which would let the
   *     header itself leave the bottom of the screen
   */
  public WindowDragHandler(Spatial window, float headerHeight, TopBound top, Runnable onMoved) {
    this.window = Objects.requireNonNull(window, "window");
    this.top = Objects.requireNonNull(top, "top");
    this.onMoved = Objects.requireNonNull(onMoved, "onMoved");
    if (headerHeight < 0f) {
      throw new IllegalArgumentException("headerHeight cannot be negative: " + headerHeight);
    }
    this.headerHeight = headerHeight;
    // Set here rather than through super(...): a locator passed to the constructor cannot read a
    // field, which is what pushes the null check into the drag itself, deep inside Lemur's
    // dispatch.
    setDraggableLocator(grabbed -> this.window);
  }

  @Override
  public void cursorMoved(CursorMotionEvent event, Spatial target, Spatial capture) {
    Vector3f before = window.getLocalTranslation().clone();
    super.cursorMoved(event, target, capture);
    if (!isDragging() || capture == null) {
      return;
    }
    clamp(
        findDraggable(capture),
        event.getViewPort().getCamera().getWidth(),
        event.getViewPort().getCamera().getHeight(),
        headerHeight,
        top);
    if (!before.equals(window.getLocalTranslation())) {
      onMoved.run();
    }
  }

  /**
   * Pulls a free window back inside its bounds: {@link #clamp(Spatial, int, int, float, TopBound)}
   * with {@link TopBound#FREE_WINDOW}.
   *
   * @param window the window root
   * @param screenWidth width of the render surface in pixels
   * @param screenHeight height of the render surface in pixels
   * @param headerHeight height of the header that must stay on screen
   */
  public static void clamp(Spatial window, int screenWidth, int screenHeight, float headerHeight) {
    clamp(window, screenWidth, screenHeight, headerHeight, TopBound.FREE_WINDOW);
  }

  /**
   * Pulls a window back inside its bounds. Shared with the window itself, which calls it when it is
   * placed and when the render surface is resized under a window already sitting near an edge.
   *
   * <p>Sideways the whole window stays on screen. Vertically only its header does, between the top
   * bound and the bottom of the screen: nothing stands in front of every window, so a header on
   * screen keeps the closing cross within reach. The height of the body plays no part, which leaves
   * even the tallest window room to move. A window with no body, the time capsule, passes its whole
   * height as its header and stays whole on screen.
   *
   * <p>Lemur's GUI convention puts the translation at the element's top-left corner, so {@code y}
   * is the top edge and grows upwards.
   *
   * @param window the window root
   * @param screenWidth width of the render surface in pixels
   * @param screenHeight height of the render surface in pixels
   * @param headerHeight height of the header that must stay on screen
   * @param top how high the window may go
   */
  public static void clamp(
      Spatial window, int screenWidth, int screenHeight, float headerHeight, TopBound top) {
    GuiControl control = window.getControl(GuiControl.class);
    // The rendered size, except on the very first frame of a window: Lemur lays out during the GUI
    // node's logical-state update, which runs after the app states, so a window placed on the frame
    // it is attached still reports a zero size. The preferred size is what that layout will resolve
    // to; falling back to it keeps the first placement bounded without hard-coding this window's
    // dimensions.
    Vector3f size = control.getSize();
    if (size.x <= 0f || size.y <= 0f) {
      size = control.getPreferredSize();
    }
    Vector3f position = window.getLocalTranslation();

    float maxX = Math.max(0f, screenWidth - size.x);

    float maxY = Math.max(headerHeight, screenHeight - top.reserve());
    float minY = Math.min(headerHeight, maxY);

    window.setLocalTranslation(
        FastMath.clamp(position.x, 0f, maxX), FastMath.clamp(position.y, minY, maxY), position.z);
  }
}
