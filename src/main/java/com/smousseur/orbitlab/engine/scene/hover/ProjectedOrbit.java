package com.smousseur.orbitlab.engine.scene.hover;

import java.util.Arrays;
import java.util.Objects;

/**
 * What passes by the cursor of one orbit, or of one mission's trace, as it lands on the screen: a
 * polyline in pixels, with the depth of its points.
 *
 * <p><b>An invalid point breaks the polyline.</b> It is stored as {@code NaN}, and no segment
 * touching it is ever measured: it stands where the line leaves the reach of the cursor, or the
 * camera's depth range.
 *
 * <p><b>Mutable, and reused.</b> {@link RibbonScan} refills the same instance on every call, so
 * that a frame costs no allocation once the array has grown to what passes by the cursor.
 */
public final class ProjectedOrbit {

  /** What a point takes in the array: its two screen coordinates and its depth. */
  private static final int STRIDE = 3;

  private final HoverSubject subject;
  private final boolean inFarView;
  private float[] points = new float[0];
  private int count;

  /**
   * @param subject what the line belongs to
   * @param inFarView whether it is drawn in the far view, and so lies behind all the near view
   *     shows whatever its own depth
   */
  ProjectedOrbit(HoverSubject subject, boolean inFarView) {
    this.subject = Objects.requireNonNull(subject, "subject");
    this.inFarView = inFarView;
  }

  /** Empties the polyline. */
  void reset() {
    count = 0;
  }

  /**
   * Makes room for more points, keeping those already there.
   *
   * @param more the number of points about to be added
   */
  void makeRoomFor(int more) {
    int needed = (count + more) * STRIDE;
    if (points.length < needed) {
      points = Arrays.copyOf(points, Math.max(needed, points.length * 2));
    }
  }

  /**
   * Appends a point, in pixels; {@code NaN} breaks the polyline.
   *
   * @param x horizontal screen coordinate
   * @param y vertical screen coordinate, from the bottom of the screen as in JME
   * @param depth its view depth
   */
  void add(float x, float y, float depth) {
    int offset = count * STRIDE;
    points[offset] = x;
    points[offset + 1] = y;
    points[offset + 2] = inFarView ? Float.POSITIVE_INFINITY : depth;
    count++;
  }

  /**
   * @return what this orbit belongs to
   */
  public HoverSubject subject() {
    return subject;
  }

  /**
   * @return whether nothing of it passes by the cursor
   */
  boolean isEmpty() {
    return count == 0;
  }

  /**
   * Distance from a screen point to what is seen of the polyline: the nearest of its segments that
   * is not hidden where it passes closest to that point. A segment touching an invalid point is
   * never measured.
   *
   * @param px horizontal screen coordinate
   * @param py vertical screen coordinate
   * @param limit the distance, in pixels, beyond which a segment does not count
   * @param cover what is drawn over the polyline
   * @return the distance in pixels, or {@link Float#POSITIVE_INFINITY} when nothing is seen of it
   *     within {@code limit}
   */
  public float distanceTo(float px, float py, float limit, ScreenCover cover) {
    float best = Math.nextUp(limit * limit);
    boolean found = false;
    for (int i = STRIDE; i < count * STRIDE; i += STRIDE) {
      float ax = points[i - STRIDE];
      float ay = points[i - STRIDE + 1];
      float dx = points[i] - ax;
      float dy = points[i + 1] - ay;
      float t = closest(px - ax, py - ay, dx, dy);
      float cx = ax + t * dx;
      float cy = ay + t * dy;
      float squared = (cx - px) * (cx - px) + (cy - py) * (cy - py);
      if (squared < best && depthAt(t, points[i - 1], points[i + 2]) <= cover.depthAt(cx, cy)) {
        best = squared;
        found = true;
      }
    }
    return found ? (float) Math.sqrt(best) : Float.POSITIVE_INFINITY;
  }

  /** Where along a segment, from 0 to 1, a point given from its start is closest to it. */
  private static float closest(float px, float py, float dx, float dy) {
    float lengthSquared = dx * dx + dy * dy;
    float t = lengthSquared > 0f ? (px * dx + py * dy) / lengthSquared : 0f;
    return Math.max(0f, Math.min(1f, t));
  }

  /** The depth of a point of a segment: in perspective, its inverse is what runs evenly. */
  private static float depthAt(float t, float from, float to) {
    return 1f / ((1f - t) / from + t / to);
  }
}
