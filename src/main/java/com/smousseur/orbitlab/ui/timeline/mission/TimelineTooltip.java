package com.smousseur.orbitlab.ui.timeline.mission;

import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import com.simsilica.lemur.Axis;
import com.simsilica.lemur.Container;
import com.simsilica.lemur.FillMode;
import com.simsilica.lemur.Insets3f;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.component.BoxLayout;
import com.simsilica.lemur.component.QuadBackgroundComponent;
import com.smousseur.orbitlab.app.ScreenRect;
import com.smousseur.orbitlab.ui.AppStyles;
import com.smousseur.orbitlab.ui.timeline.TimelineStyles;
import java.util.List;

/**
 * The hover tooltip of the mission track: a small opaque card that follows the cursor and lists the
 * stage name, the absolute UTC date and the {@code T+} offset under it — or, over a group of
 * markers, every transition the group stands for.
 *
 * <p>Rebuilt only when its text actually changes. A cursor sweeping the track changes the date on
 * every motion event, so the lines are compared before any Lemur element is touched; without that,
 * a hover would allocate a handful of labels per frame.
 */
final class TimelineTooltip {

  private static final float PAD_X = 8f;
  private static final float PAD_Y = 5f;
  private static final float LINE_HEIGHT = 12f;
  private static final float CHAR_WIDTH = 5.4f;
  private static final float CURSOR_OFFSET_X = 12f;
  private static final float CURSOR_OFFSET_Y = 10f;

  private static final ColorRGBA BACKGROUND = new ColorRGBA(0.016f, 0.039f, 0.071f, 0.94f);

  private final Node parent;
  private final float z;
  private final Container root;

  private List<String> current = List.of();
  private boolean shown;

  /**
   * @param parent the widget root the tooltip is attached to while visible
   * @param z local z of the tooltip, above everything else in the widget
   */
  TimelineTooltip(Node parent, float z) {
    this.parent = parent;
    this.z = z;
    this.root = new Container(new BoxLayout(Axis.Y, FillMode.None), TimelineStyles.STYLE);
    root.setBackground(new QuadBackgroundComponent(BACKGROUND));
    root.setInsets(new Insets3f(PAD_Y, PAD_X, PAD_Y, PAD_X));
  }

  /**
   * Shows the tooltip with the given lines, beside the cursor and clear of the track's window.
   *
   * <p>The placement is computed here rather than by the caller because the card's height follows
   * its line count, and that count is only resolved by {@link #rebuild()} below — a caller would
   * have to position the card after showing it, or predict the height it is about to get.
   *
   * @param lines the lines to display, first one being the title; never empty
   * @param cursorX cursor x on screen
   * @param window the track's window on screen
   * @param screen the size of the render surface in pixels
   */
  void show(List<String> lines, float cursorX, ScreenRect window, Vector2f screen) {
    if (lines.isEmpty()) {
      hide();
      return;
    }
    if (!lines.equals(current)) {
      current = List.copyOf(lines);
      rebuild();
    }
    if (!shown) {
      parent.attachChild(root);
      shown = true;
    }
    Vector3f card = root.getPreferredSize();
    Vector2f at = place(cursorX, window, new Vector2f(card.x, card.y), screen);
    Vector3f origin = parent.getWorldTranslation();
    root.setLocalTranslation(at.x - origin.x, at.y - origin.y, z);
  }

  /**
   * Where the card goes on screen, so that it never leaves it however close to an edge the track
   * has been moved.
   *
   * <p><b>Upward first, and that is not a preference.</b> At its default place the track is the
   * bottom-most HUD surface but one: the time capsule sits 8 px below it, and a card hung downward
   * would land on it, two surfaces showing different information. Above there is only the 3D scene.
   * The card opens below only when the room above is too small for it, which is when the track is
   * high enough for the capsule to be far away.
   *
   * <p>Against the right edge the card slides left rather than flipping to the other side of the
   * cursor: it is clear of the track vertically, so it never covers what is being pointed at.
   *
   * @param cursorX cursor x on screen
   * @param window the track's window on screen
   * @param card width and height of the card
   * @param screen width and height of the screen
   * @return the top-left corner of the card, which is what a Lemur panel's translation is
   */
  static Vector2f place(float cursorX, ScreenRect window, Vector2f card, Vector2f screen) {
    float above = window.top() + CURSOR_OFFSET_Y + card.y;
    float top = above <= screen.y ? above : window.bottom() - CURSOR_OFFSET_Y;
    float left = Math.max(0f, Math.min(cursorX + CURSOR_OFFSET_X, screen.x - card.x));
    return new Vector2f(left, top);
  }

  /** Sends the tooltip away. */
  void hide() {
    if (shown) {
      root.removeFromParent();
      shown = false;
    }
  }

  /** Detaches the tooltip for good. */
  void close() {
    hide();
  }

  private void rebuild() {
    root.clearChildren();
    int widest = 0;
    for (String line : current) {
      widest = Math.max(widest, line.length());
    }
    for (int i = 0; i < current.size(); i++) {
      Label label = new Label(current.get(i), TimelineStyles.STYLE);
      label.setFont(TimelineStyles.mono(10));
      label.setFontSize(10f);
      label.setColor(i == 0 ? AppStyles.TL_TEXT_MAIN : AppStyles.TL_TEXT_DIM);
      label.setBackground(null);
      root.addChild(label);
    }
    // Sized from the character count rather than from Lemur's measurement: the bitmap font is
    // monospaced, so the estimate is exact to within a pixel, and it avoids a layout pass per
    // cursor move.
    root.setPreferredSize(
        new Vector3f(
            widest * CHAR_WIDTH + 2 * PAD_X, current.size() * LINE_HEIGHT + 2 * PAD_Y, 0f));
    root.setSize(root.getPreferredSize());
  }
}
