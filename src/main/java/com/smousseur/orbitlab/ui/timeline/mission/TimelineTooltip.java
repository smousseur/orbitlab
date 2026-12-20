package com.smousseur.orbitlab.ui.timeline.mission;

import com.jme3.font.BitmapFont;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import com.smousseur.orbitlab.app.ScreenRect;
import com.smousseur.orbitlab.ui.UiLayers;
import com.smousseur.orbitlab.ui.component.TooltipCard;
import com.smousseur.orbitlab.ui.component.TooltipCard.Line;
import com.smousseur.orbitlab.ui.form.FormStyles;
import com.smousseur.orbitlab.ui.timeline.TimelineStyles;
import java.util.ArrayList;
import java.util.List;

/**
 * The hover tooltip of the mission track: a small opaque card that follows the cursor and lists the
 * stage name, the absolute UTC date and the {@code T+} offset under it — or, over a group of
 * markers, every transition the group stands for.
 *
 * <p>It opens without the wait of the other tooltips: the track is read by sweeping it, and this
 * card is the reading.
 */
final class TimelineTooltip {

  private static final float CURSOR_OFFSET_X = 12f;
  private static final float CURSOR_OFFSET_Y = 10f;

  private final Node parent;
  private final TooltipCard card = new TooltipCard();

  /**
   * @param parent the widget root the tooltip is attached to while visible
   */
  TimelineTooltip(Node parent) {
    this.parent = parent;
  }

  /**
   * Shows the tooltip with the given lines, beside the cursor and clear of the track's window.
   *
   * <p>The placement is computed here rather than by the caller because the card's height follows
   * its line count, and that count is only resolved once the lines are written — a caller would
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
    card.write(styled(lines));
    if (card.getParent() == null) {
      parent.attachChild(card);
    }
    Vector3f size = card.getSize();
    Vector2f at = place(cursorX, window, new Vector2f(size.x, size.y), screen);
    Vector3f origin = parent.getWorldTranslation();
    card.setLocalTranslation(at.x - origin.x, at.y - origin.y, UiLayers.TOOLTIP - origin.z);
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
    card.removeFromParent();
  }

  /** Detaches the tooltip for good. */
  void close() {
    hide();
  }

  private static List<Line> styled(List<String> texts) {
    BitmapFont font = TimelineStyles.mono(12);
    List<Line> lines = new ArrayList<>();
    for (String text : texts) {
      lines.add(
          new Line(
              text, font, lines.isEmpty() ? FormStyles.TEXT_PRIMARY : FormStyles.TEXT_SECONDARY));
    }
    return lines;
  }
}
