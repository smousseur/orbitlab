package com.smousseur.orbitlab.ui.timeline.mission;

import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import com.simsilica.lemur.HAlignment;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.Panel;
import com.simsilica.lemur.VAlignment;
import com.simsilica.lemur.component.IconComponent;
import com.simsilica.lemur.component.QuadBackgroundComponent;
import com.smousseur.orbitlab.ui.form.FormStyles;
import com.smousseur.orbitlab.ui.timeline.TimelineStyles;

/**
 * What stands at an end of the track when the date of the clock is not on it: an outward chevron,
 * and by how much when the clock is out of the flight altogether.
 *
 * <p>It is a frankly different shape from the solid playhead: an indicator pinned to a bound and
 * one sitting exactly on it must be tellable apart, or the widget lies. It carries its own opaque
 * plate because a text laid straight over a light phase, which can cover nearly all of the track,
 * is unreadable; and it is anchored on the bound with its width following its text, because a plate
 * sized by eye on the text length runs off the end of the capsule.
 */
final class EdgeBadge {

  private static final float HEIGHT = 16f;
  private static final float CHEVRON_WIDTH = 10f;
  private static final float CHEVRON_HEIGHT = 12f;
  private static final float PAD_X = 5f;
  private static final float TEXT_GAP = 3f;

  /**
   * Opaque: the edge of the badge is a plain quad that lies under all of its inside, and would tint
   * anything less, taking contrast from the text.
   */
  private static final ColorRGBA INSIDE = new ColorRGBA(0.016f, 0.039f, 0.071f, 1f);

  /** What the badge tells. */
  private enum Told {
    NOTHING,
    OUT_OF_FLIGHT_BEFORE,
    OUT_OF_FLIGHT_AFTER,
    OUT_OF_VIEW_BEFORE,
    OUT_OF_VIEW_AFTER
  }

  private final Node parent;
  private final Node badge = new Node("edgeBadge");
  private final Panel frame = new Panel(40f, HEIGHT, TimelineStyles.STYLE);
  private final Panel inside = new Panel(38f, HEIGHT - 2f, TimelineStyles.STYLE);
  private final Label chevron = new Label("", TimelineStyles.STYLE);
  private final Label text = new Label("", TimelineStyles.STYLE);
  private final float top;
  private final float z;

  private Told told = Told.NOTHING;

  /**
   * @param parent the widget root
   * @param top distance in pixels from the top edge of the capsule to the top of the badge
   * @param z local z of the badge
   */
  EdgeBadge(Node parent, float top, float z) {
    this.parent = parent;
    this.top = top;
    this.z = z;
    inside.setBackground(new QuadBackgroundComponent(INSIDE));
    chevron.setBackground(null);
    text.setFont(TimelineStyles.mono(12));
    text.setFontSize(12f);
    text.setColor(FormStyles.WARNING);
    text.setBackground(null);
    text.setTextVAlignment(VAlignment.Center);
    badge.attachChild(frame);
    badge.attachChild(inside);
    badge.attachChild(chevron);
  }

  /**
   * The clock is out of the flight.
   *
   * @param after whether it is past the end, as opposed to before the start
   * @param gapSeconds how far from that bound
   */
  void outOfFlight(boolean after, double gapSeconds) {
    // ASCII hyphen, not U+2212 MINUS SIGN: share-tech-mono carries no glyph for 8722 (45 and 43
    // are there), so the typographic minus would render as a hole and the badge would read
    // "T 4.2 s".
    String gap = (after ? "T+" : "T-") + TimeAxis.formatGap(gapSeconds);
    text.setText(gap);
    float textWidth = TimelineStyles.mono(12).getLineWidth(gap);
    resize(text, textWidth, HEIGHT - 2f);
    text.setLocalTranslation(PAD_X + CHEVRON_WIDTH + TEXT_GAP, -1f, 0.2f);
    badge.attachChild(text);
    wear(after ? Told.OUT_OF_FLIGHT_AFTER : Told.OUT_OF_FLIGHT_BEFORE, after, FormStyles.WARNING);
    place(after, 2 * PAD_X + CHEVRON_WIDTH + TEXT_GAP + textWidth);
  }

  /**
   * The clock is in the flight, out of the part of it shown.
   *
   * @param after whether it is later than that part
   */
  void outOfView(boolean after) {
    text.removeFromParent();
    wear(after ? Told.OUT_OF_VIEW_AFTER : Told.OUT_OF_VIEW_BEFORE, after, FormStyles.CYAN);
    place(after, 2 * PAD_X + CHEVRON_WIDTH);
  }

  void hide() {
    badge.removeFromParent();
  }

  /** Built only when it changes: this runs every frame, and an icon allocates a material. */
  private void wear(Told next, boolean after, ColorRGBA color) {
    if (told == next) {
      return;
    }
    told = next;
    frame.setBackground(new QuadBackgroundComponent(color));
    String texture = "glyph-" + (after ? "after" : "before") + ".png";
    if (told == Told.OUT_OF_VIEW_AFTER) {
      texture = "glyph-phase-next.png";
    } else if (told == Told.OUT_OF_VIEW_BEFORE) {
      texture = "glyph-phase-previous.png";
    }
    if (TimelineStyles.tex(texture) != null) {
      IconComponent icon = new IconComponent("interface/timeline/" + texture);
      icon.setIconSize(new Vector2f(CHEVRON_WIDTH, CHEVRON_HEIGHT));
      icon.setHAlignment(HAlignment.Center);
      icon.setVAlignment(VAlignment.Center);
      icon.setColor(color);
      chevron.setIcon(icon);
    }
    // Lemur places an icon when its label is sized: one set afterwards is never drawn.
    resize(chevron, CHEVRON_WIDTH, CHEVRON_HEIGHT);
  }

  private void place(boolean after, float width) {
    resize(frame, width, HEIGHT);
    resize(inside, width - 2f, HEIGHT - 2f);
    inside.setLocalTranslation(1f, -1f, 0.1f);
    chevron.setLocalTranslation(PAD_X, -(HEIGHT - CHEVRON_HEIGHT) / 2f, 0.2f);
    float bound = MissionTimelineWidget.PAD_X;
    badge.setLocalTranslation(
        after ? bound + MissionTimelineWidget.TRACK_WIDTH - width : bound, -top, z);
    if (badge.getParent() == null) {
      parent.attachChild(badge);
    }
  }

  private static void resize(Panel panel, float width, float height) {
    Vector3f size = new Vector3f(width, height, 0f);
    panel.setPreferredSize(size);
    panel.setSize(size);
  }
}
