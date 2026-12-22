package com.smousseur.orbitlab.app;

/**
 * A rectangle on the screen, in pixels, origin at the bottom-left like the GUI viewport.
 *
 * <p>Kept free of any rendering type so the window list can reason about overlap without Lemur or
 * jME.
 *
 * @param left x of the left edge
 * @param bottom y of the bottom edge
 * @param right x of the right edge
 * @param top y of the top edge
 */
public record ScreenRect(float left, float bottom, float right, float top) {

  /** The rectangle of a window that draws nothing; it intersects nothing. */
  public static final ScreenRect EMPTY = new ScreenRect(0f, 0f, 0f, 0f);

  /**
   * Tells whether two rectangles share some area. Rectangles that merely touch along an edge do not
   * intersect, and a rectangle without area never does, wherever it sits.
   *
   * @param other the other rectangle
   * @return {@code true} if the two overlap
   */
  public boolean intersects(ScreenRect other) {
    if (hasNoArea() || other.hasNoArea()) {
      return false;
    }
    return left < other.right && other.left < right && bottom < other.top && other.bottom < top;
  }

  /**
   * @param x x of a point
   * @param y y of the point
   * @return {@code true} if the point is in the rectangle, its edges included
   */
  public boolean contains(float x, float y) {
    return !hasNoArea() && left <= x && x <= right && bottom <= y && y <= top;
  }

  private boolean hasNoArea() {
    return right <= left || top <= bottom;
  }
}
