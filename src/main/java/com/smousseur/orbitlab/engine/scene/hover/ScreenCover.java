package com.smousseur.orbitlab.engine.scene.hover;

/**
 * What is drawn over the lines the cursor is looking for: the depth from which on each place of the
 * screen hides them. A line is only designated where it is seen.
 */
@FunctionalInterface
public interface ScreenCover {

  /** Nothing is drawn over the lines. */
  ScreenCover NONE = (x, y) -> Float.POSITIVE_INFINITY;

  /**
   * The depth hiding starts at.
   *
   * @param x horizontal screen coordinate, in pixels
   * @param y vertical screen coordinate, in pixels, from the bottom of the screen
   * @return the view depth beyond which nothing is seen there, in the units of the near view, or
   *     {@link Float#POSITIVE_INFINITY} where nothing is hidden
   */
  float depthAt(float x, float y);
}
