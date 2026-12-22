package com.smousseur.orbitlab.ui.timeline.mission;

import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import com.simsilica.lemur.Panel;
import com.simsilica.lemur.component.QuadBackgroundComponent;
import com.smousseur.orbitlab.simulation.mission.ephemeris.PhaseRun;
import com.smousseur.orbitlab.simulation.mission.ephemeris.TrajectoryPolyline;
import com.smousseur.orbitlab.ui.form.FormStyles;
import com.smousseur.orbitlab.ui.timeline.TimelineStyles;
import java.util.List;

/**
 * The thin line over the track that shows the whole flight while the track shows a part of it, with
 * a frame around that part. It is only there to be read: a pixel of it is worth minutes.
 */
final class OverviewStrip {

  private static final float HEIGHT = 2f;
  private static final float EDGE = 1f;

  /** The least width of the frame: an ascent would be a fraction of a pixel wide. */
  static final float LEAST_FRAME_WIDTH = 6f;

  private static final float DIMMED = 0.45f;
  private static final float EDGE_ABOVE = 0.1f;

  private final Node parent;
  private final Node strip = new Node("overview");
  private final Node phases = new Node("phases");
  private final Panel top = edge();
  private final Panel bottom = edge();
  private final Panel left = edge();
  private final Panel right = edge();

  /**
   * @param parent the widget root
   * @param stripTop distance in pixels from the top edge of the capsule to the top of the line
   * @param z local z of the line
   */
  OverviewStrip(Node parent, float stripTop, float z) {
    this.parent = parent;
    strip.setLocalTranslation(0f, -stripTop, z);
    strip.attachChild(phases);
    for (Panel edge : List.of(top, bottom, left, right)) {
      strip.attachChild(edge);
    }
  }

  /**
   * Draws another flight.
   *
   * @param trail the mission's display polyline
   * @param whole the projection of the whole flight
   * @param shades one colour per run of the trajectory
   */
  void rebuild(TrajectoryPolyline trail, TimeAxis whole, ColorRGBA[] shades) {
    phases.detachAllChildren();
    List<PhaseRun> runs = trail.runs();
    for (int i = 0; i < runs.size(); i++) {
      float from = whole.timeToX(trail.timeAt(runs.get(i).firstVertex()));
      float to =
          i + 1 < runs.size()
              ? whole.timeToX(trail.timeAt(runs.get(i + 1).firstVertex()))
              : whole.x0() + whole.width();
      if (to - from >= 1f) {
        Panel phase = plain(FormStyles.withAlpha(shades[i], DIMMED));
        place(phase, from, 0f, to - from, HEIGHT);
        phases.attachChild(phase);
      }
    }
  }

  /**
   * Frames the part shown, or takes the line away when that is the whole flight.
   *
   * @param axis the projection of the part shown
   */
  void show(TimeAxis axis) {
    TimeView view = axis.view();
    if (view.isWhole()) {
      strip.removeFromParent();
      return;
    }
    double pixelsPerSecond = axis.width() / view.flight();
    float width = Math.max(LEAST_FRAME_WIDTH, (float) (view.length() * pixelsPerSecond));
    float centre = (float) ((view.from() + view.length() / 2.0) * pixelsPerSecond);
    float x = axis.x0() + Math.clamp(centre - width / 2f, 0f, axis.width() - width);
    place(top, x, -EDGE, width, EDGE);
    place(bottom, x, HEIGHT, width, EDGE);
    place(left, x, -EDGE, EDGE, HEIGHT + 2 * EDGE);
    place(right, x + width - EDGE, -EDGE, EDGE, HEIGHT + 2 * EDGE);
    if (strip.getParent() == null) {
      parent.attachChild(strip);
    }
  }

  private static Panel edge() {
    Panel panel = plain(FormStyles.WARNING);
    panel.setLocalTranslation(0f, 0f, EDGE_ABOVE);
    return panel;
  }

  private static Panel plain(ColorRGBA color) {
    Panel panel = new Panel(1f, 1f, TimelineStyles.STYLE);
    panel.setBackground(new QuadBackgroundComponent(color));
    return panel;
  }

  private static void place(Panel panel, float x, float down, float width, float height) {
    Vector3f size = new Vector3f(width, height, 0f);
    panel.setPreferredSize(size);
    panel.setSize(size);
    panel.setLocalTranslation(x, -down, panel.getLocalTranslation().z);
  }
}
