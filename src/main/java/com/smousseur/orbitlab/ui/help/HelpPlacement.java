package com.smousseur.orbitlab.ui.help;

import com.jme3.math.Vector2f;
import com.smousseur.orbitlab.app.ScreenRect;
import com.smousseur.orbitlab.ui.AppStyles;

/**
 * Where the help stands when nobody has moved it: against the right or the left edge of the screen,
 * under the band, on the side where it hides the least of the window it explains.
 *
 * <p>When it hides some of it on both sides, it goes down under the window's title bar, whose cross
 * and "?" stay within reach. It only does so where it still fits on the screen: a window at the
 * bottom has no room under its title bar for a panel several times its height.
 */
public final class HelpPlacement {

  private HelpPlacement() {}

  /**
   * Chooses a place.
   *
   * @param explained the area of the window explained, {@link ScreenRect#EMPTY} when there is none
   * @param headerHeight height of the title bar of that window, in pixels
   * @param width width of the help, in pixels
   * @param height height of the help, in pixels
   * @param screenWidth width of the render surface in pixels
   * @param screenHeight height of the render surface in pixels
   * @return the top left corner of the help
   */
  public static Vector2f choose(
      ScreenRect explained,
      float headerHeight,
      float width,
      float height,
      int screenWidth,
      int screenHeight) {
    float right = Math.max(0f, screenWidth - AppStyles.HUD_MARGIN_PX - width);
    float left = AppStyles.HUD_MARGIN_PX;
    float top = screenHeight - AppStyles.HUD_TOP_OFFSET_PX;

    float hiddenOnTheRight = hidden(explained, at(right, top, width, height));
    float hiddenOnTheLeft = hidden(explained, at(left, top, width, height));
    float x = hiddenOnTheRight <= hiddenOnTheLeft ? right : left;
    float underTheTitle = explained.top() - headerHeight;
    if (Math.min(hiddenOnTheRight, hiddenOnTheLeft) > 0f
        && underTheTitle < top
        && underTheTitle >= height) {
      top = underTheTitle;
    }
    return new Vector2f(Math.round(x), Math.round(top));
  }

  private static ScreenRect at(float x, float top, float width, float height) {
    return new ScreenRect(x, top - height, x + width, top);
  }

  /** The area two rectangles share, in square pixels. */
  private static float hidden(ScreenRect window, ScreenRect help) {
    if (!window.intersects(help)) {
      return 0f;
    }
    return (Math.min(window.right(), help.right()) - Math.max(window.left(), help.left()))
        * (Math.min(window.top(), help.top()) - Math.max(window.bottom(), help.bottom()));
  }
}
