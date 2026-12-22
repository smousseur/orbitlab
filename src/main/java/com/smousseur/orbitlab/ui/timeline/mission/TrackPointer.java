package com.smousseur.orbitlab.ui.timeline.mission;

import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector2f;
import com.jme3.renderer.Camera;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.Panel;
import com.simsilica.lemur.component.QuadBackgroundComponent;
import com.simsilica.lemur.event.CursorButtonEvent;
import com.simsilica.lemur.event.CursorEventControl;
import com.simsilica.lemur.event.CursorMotionEvent;
import com.simsilica.lemur.event.DefaultCursorListener;
import com.smousseur.orbitlab.app.ScreenRect;
import com.smousseur.orbitlab.app.SimulationClock;
import com.smousseur.orbitlab.app.converters.TimeConverter;
import com.smousseur.orbitlab.simulation.mission.ephemeris.PhaseRun;
import com.smousseur.orbitlab.simulation.mission.ephemeris.TrajectoryPolyline;
import com.smousseur.orbitlab.ui.timeline.TimelineStyles;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import org.orekit.time.AbsoluteDate;

/**
 * What the pointer does on the mission track: read it by hovering, go to a date or a transition by
 * a click, open the list of a group of transitions, scrub by a drag.
 *
 * <p>One transparent capture panel over the whole track carries every gesture. Markers are
 * hit-tested analytically against the cluster positions rather than each carrying its own listener:
 * that is what makes "a marker's content takes precedence over the bar's" a single branch instead
 * of a z-order argument, and it costs one pass over a handful of clusters per cursor move.
 *
 * <p><b>All the intents share one press, and {@link ScrubGesture} is what tells them apart.</b> A
 * rail click, a cluster click and a drag are indistinguishable at button-down — every one of them
 * is a press at some x — so nothing can be decided there and the seek moves to the release. The
 * listener is therefore a pure translation layer: it turns Lemur events into gesture calls, and
 * gesture verdicts into clock and playhead operations. It holds no state of its own, which is
 * exactly what makes the state machine unit-testable without a render loop.
 */
final class TrackPointer {

  private static final float CAPTURE_TOP = 24f;
  private static final float CAPTURE_HEIGHT = 28f;

  /** How close to the right bound a cursor must be to hit the truncated-flight terminator. */
  private static final float TERMINATOR_HIT_PX = 6f;

  /** Puts the now indicator at a position of the track, given in the widget's local space. */
  @FunctionalInterface
  interface Indicator {
    void moveTo(float trackX);
  }

  private final SimulationClock clock;
  private final PhaseMarkers markers;
  private final TimelineTooltip tooltip;
  private final PhaseTransitionList list;
  private final Indicator indicator;
  private final Supplier<ScreenRect> window;
  private final Panel capture;

  /** What the list writes, one row per run; the first run opens the mission and is never listed. */
  private List<PhaseTransitionList.Row> transitions = List.of();

  private TimeAxis axis;
  private TrajectoryPolyline trail;
  private boolean truncated;

  /**
   * The click-vs-drag decision for the capture panel's three intents: a click on the rail, a click
   * on a cluster of markers, and a drag.
   */
  private final ScrubGesture gesture = new ScrubGesture();

  /**
   * Where the drag has put the indicator, in the widget's local track space. A plain {@code float}
   * paired with {@link ScrubGesture#isDragging()} rather than a nullable {@code Float}: the gesture
   * already owns the "is there a drag" bit, and a second, weaker encoding of it would be one more
   * thing to keep in agreement. Meaningless while no drag is in progress, and never read then.
   */
  private float dragX;

  /**
   * The clock's play state captured when the drag began, to be restored when it ends.
   *
   * <p><b>The speed is deliberately not captured with it.</b> START resets the speed to ×1 because
   * it is a "go back to the beginning and look at the launch" command; a scrub is not, and
   * resetting the speed on every drag would silently overwrite a setting the user made — many times
   * per session, since dragging is the cheapest gesture on this widget.
   */
  private boolean resumePlaying;

  /**
   * Lays the capture panel over the track. It answers nothing until {@link #bind} is called.
   *
   * @param root the widget root the capture panel is attached to
   * @param z local z of the capture panel, in front of all the track draws
   * @param clock the clock the gestures act on
   * @param markers the markers of the track
   * @param tooltip the tooltip of the track
   * @param list the list a click on a group opens
   * @param indicator what a drag moves
   * @param window gives the window's rectangle on screen
   */
  TrackPointer(
      Node root,
      float z,
      SimulationClock clock,
      PhaseMarkers markers,
      TimelineTooltip tooltip,
      PhaseTransitionList list,
      Indicator indicator,
      Supplier<ScreenRect> window) {
    this.clock = clock;
    this.markers = markers;
    this.tooltip = tooltip;
    this.list = list;
    this.indicator = indicator;
    this.window = window;

    capture = new Panel(MissionTimelineWidget.TRACK_WIDTH, CAPTURE_HEIGHT, TimelineStyles.STYLE);
    capture.setBackground(new QuadBackgroundComponent(new ColorRGBA(0f, 0f, 0f, 0f)));
    capture.setSize(capture.getPreferredSize());
    capture.setLocalTranslation(MissionTimelineWidget.PAD_X, -CAPTURE_TOP, z);
    root.attachChild(capture);
    CursorEventControl.addListenersToSpatial(capture, new Listener());
  }

  /**
   * Follows another trajectory.
   *
   * @param trail the mission's display polyline
   * @param axis the projection of the mission's window
   * @param shades one colour per run of the trajectory
   * @param truncated whether the flight stopped before its scheduled end
   */
  void bind(TrajectoryPolyline trail, TimeAxis axis, ColorRGBA[] shades, boolean truncated) {
    this.trail = trail;
    this.axis = axis;
    this.truncated = truncated;
    List<PhaseTransitionList.Row> rows = new ArrayList<>();
    for (int i = 0; i < shades.length; i++) {
      PhaseRun run = trail.runs().get(i);
      AbsoluteDate date = trail.timeAt(run.firstVertex());
      String offset = TimeAxis.formatOffsetToTheSecond(date.durationFrom(axis.start()));
      rows.add(new PhaseTransitionList.Row(shades[i], run.stageName(), offset, date));
    }
    transitions = List.copyOf(rows);
  }

  /** Reads the same trajectory through another projection, the part shown having changed. */
  void look(TimeAxis axis) {
    this.axis = axis;
  }

  /** The panel that covers the track, for the gestures that are not this class's. */
  Panel track() {
    return capture;
  }

  /**
   * @return {@code true} while a drag owns the now indicator
   */
  boolean isDragging() {
    return gesture.isDragging();
  }

  /**
   * @return where the drag has put the indicator; meaningless while there is none
   */
  float dragX() {
    return dragX;
  }

  /**
   * Drops any gesture in progress and undoes the one side effect a drag has on the application: the
   * pause it took to scrub.
   *
   * <p>This is the only exit from a drag that is not a release, and it is not a nicety. The widget
   * leaves the screen whenever the followed mission stops being available — a recompute clears the
   * ephemeris, the focus disarms — and if that lands mid-drag, a clock left paused would be paused
   * by a widget that is no longer on screen to explain it. The user would be left with a frozen
   * simulation and nothing to click to unfreeze it but the transport controls of another capsule.
   */
  void abandonScrub() {
    if (gesture.cancel()) {
      clock.setPlaying(resumePlaying);
    }
  }

  /**
   * The discrete click, a press that never became a drag. A lone marker under the cursor seeks to
   * its transition rather than to the clicked pixel, a group opens the list of its transitions, and
   * elsewhere the pixel is the date.
   *
   * @param trackX the released position in the widget's local track space
   * @param screen the size of the render surface in pixels
   */
  private void answerClick(float trackX, Vector2f screen) {
    PhaseMarkerCluster cluster = markers.clusterAt(trackX);
    if (cluster == null) {
      clock.seek(axis.xToTime(trackX));
    } else if (cluster.isGroup()) {
      tooltip.hide();
      ScreenRect area = window.get();
      list.open(
          cluster.runIndices().stream().map(transitions::get).toList(),
          area.left() + cluster.x(),
          area,
          screen);
    } else {
      clock.seek(transitions.get(cluster.firstRunIndex()).date());
    }
  }

  /**
   * Records the drag position and moves the indicator onto it, so the widget keeps drawing it there
   * on the frames that carry no cursor motion.
   *
   * @param trackX the cursor position in the widget's local track space
   */
  private void dragTo(float trackX) {
    dragX = trackX;
    indicator.moveTo(trackX);
  }

  /** Converts a screen x into the widget's local track space. */
  private float toTrackX(float screenX) {
    return MissionTimelineWidget.PAD_X + (screenX - capture.getWorldTranslation().x);
  }

  /**
   * What the tooltip says at a given track position: the group's whole list over a cluster, the
   * stage under the cursor otherwise, plus a truncation notice at the right bound of a partial
   * flight.
   */
  private List<String> tooltipLines(float trackX) {
    List<String> lines = new ArrayList<>();
    PhaseMarkerCluster cluster = markers.clusterAt(trackX);
    if (cluster != null) {
      lines.add(cluster.isGroup() ? cluster.size() + " transitions" : "Transition");
      for (int runIndex : cluster.runIndices()) {
        PhaseRun run = trail.runs().get(runIndex);
        AbsoluteDate date = trail.timeAt(run.firstVertex());
        lines.add(
            run.stageName()
                + "  "
                + TimeConverter.formatDate(date)
                + "  "
                + TimeAxis.formatOffset(date.durationFrom(axis.start())));
      }
      return lines;
    }

    AbsoluteDate date = axis.xToTime(trackX);
    PhaseRun run = trail.runs().get(trail.runOf(trail.indexUpTo(date)));
    lines.add(run.stageName());
    lines.add(TimeConverter.formatDate(date));
    lines.add(TimeAxis.formatOffset(date.durationFrom(axis.start())));
    float rightBound = MissionTimelineWidget.PAD_X + MissionTimelineWidget.TRACK_WIDTH;
    boolean endShown = axis.shows(axis.end());
    if (truncated && endShown && trackX >= rightBound - TERMINATOR_HIT_PX) {
      lines.add("Flight truncated before the scheduled end");
    }
    return lines;
  }

  private static Vector2f sizeOf(Camera screen) {
    return new Vector2f(screen.getWidth(), screen.getHeight());
  }

  private final class Listener extends DefaultCursorListener {

    @Override
    public void cursorMoved(CursorMotionEvent event, Spatial target, Spatial captured) {
      if (axis == null) {
        return;
      }
      float trackX = toTrackX(event.getX());
      switch (gesture.move(trackX, System.currentTimeMillis())) {
        case BEGIN_DRAG -> {
          // Taking the play state here, and only here, is what makes the capture a single event:
          // move() promotes the gesture to a drag exactly once.
          resumePlaying = clock.isPlaying();
          clock.pause();
          dragTo(trackX);
          clock.seek(axis.xToTime(trackX));
          event.setConsumed();
        }
        case EMIT -> {
          dragTo(trackX);
          clock.seek(axis.xToTime(trackX));
          event.setConsumed();
        }
        case TRACK_ONLY -> {
          // Between two emissions the playhead still follows the cursor at frame rate: the throttle
          // bounds the seeks, not the feedback.
          dragTo(trackX);
          event.setConsumed();
        }
        case NONE -> {
          // Plain hover, or a press that has not cleared the drag threshold yet.
        }
      }
      // The card clears the WHOLE window, and the gap this leaves is not slack, so do not tighten
      // it back down onto the band. Clearing only the capture band would be nearer the cursor but
      // would cover this widget's own header — mission name, duration, phase count, START — which
      // is the identity of the very thing the tooltip is describing, and the context a reader wants
      // precisely while reading a phase name and a date off it. The extra distance costs nothing:
      // the card is anchored to the window, not chasing the pointer vertically.
      //
      // Shown on every branch, drag included: a scrub is the moment one most wants to read the
      // phase and the date being scrubbed to, and the content rules are the hover ones.
      tooltip.show(
          tooltipLines(trackX),
          event.getX(),
          window.get(),
          sizeOf(event.getViewPort().getCamera()));
    }

    /**
     * Leaving the 28 px capture band is a normal part of a drag — the pointer is being swept along
     * a rail, not kept inside a box — and Lemur keeps delivering motion to the capture spatial for
     * the whole press, which is what {@code ScrubberTrack}'s own drag already relies on. So the
     * exit only takes the tooltip down when nothing is being dragged; otherwise it would blink off
     * the moment the gesture became interesting.
     */
    @Override
    public void cursorExited(CursorMotionEvent event, Spatial target, Spatial captured) {
      if (!gesture.isDragging()) {
        tooltip.hide();
      }
    }

    @Override
    public void cursorButtonEvent(CursorButtonEvent event, Spatial target, Spatial captured) {
      if (axis == null || event.getButtonIndex() != 0) {
        return;
      }
      float trackX = toTrackX(event.getX());
      if (event.isPressed()) {
        // ScrubGesture.press() documents that it restarts from a drag as readily as from idle,
        // which means a press can legitimately arrive while a drag is still on the books — a
        // button-up dropped because the window lost focus mid-sweep, say. The state machine drops
        // that drag silently; the pause it took is this class's to undo, and undoing it here is
        // what keeps "paused" and "dragging" from ever coming apart. A no-op in the nominal case,
        // where no gesture is in progress.
        abandonScrub();
        gesture.press(trackX, System.currentTimeMillis());
        event.setConsumed();
        return;
      }
      switch (gesture.release()) {
        case CLICK -> {
          answerClick(trackX, sizeOf(event.getViewPort().getCamera()));
          event.setConsumed();
        }
        case COMMIT -> {
          // The released x, not the last emitted one: the landing must be where the user let go, to
          // the pixel, however recently the throttle happened to fire.
          clock.seek(axis.xToTime(trackX));
          clock.setPlaying(resumePlaying);
          event.setConsumed();
        }
        case NONE -> {
          // A release with no gesture behind it — a press that started elsewhere, or one this
          // widget has already abandoned.
        }
      }
    }
  }
}
