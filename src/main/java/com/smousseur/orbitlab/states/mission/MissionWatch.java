package com.smousseur.orbitlab.states.mission;

import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.HudWindow;
import com.smousseur.orbitlab.app.SimulationClock;
import com.smousseur.orbitlab.simulation.mission.FollowedObject;
import com.smousseur.orbitlab.simulation.mission.MissionId;
import com.smousseur.orbitlab.simulation.mission.MissionStatus;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemeris;
import com.smousseur.orbitlab.states.camera.CameraTransitionAppState;
import com.smousseur.orbitlab.ui.timeline.mission.MissionTimelineWidget;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.orekit.time.AbsoluteDate;

/**
 * What "Watch" does: from wherever the user is, show a computed mission flying.
 *
 * <p>{@link #start} does at once everything that does not move the camera: it sets the clock, shows
 * and follows the mission, reopens the two windows about it and closes the mission management
 * window. {@link #update}, called once a frame, then sends the camera to the rocket — never on the
 * frame of the request, and only once the mission has a renderer.
 *
 * <p>The camera waits for the renderer because the distance it settles at is decided when its
 * flight starts, from what the renderer will draw at the clock's date — a payload alone is looked
 * at from closer than a launcher — and a mission with no renderer yet is always framed as a
 * launcher. The renderer is built on the first frame the mission is visible with its trajectory,
 * whatever the view; the 3D model it loads does not have to be there, since the camera reads its
 * pivot again on every frame of the flight.
 *
 * <p>Runs on the render thread only.
 */
final class MissionWatch {

  private static final Logger LOGGER = LogManager.getLogger(MissionWatch.class);

  private final ApplicationContext context;
  private final Predicate<MissionId> drawn;
  private final BooleanSupplier cameraBusy;
  private final Consumer<FollowedObject> fly;

  /** The mission whose rocket the camera has yet to be sent to, or {@code null}. */
  private MissionId awaitingCamera;

  /**
   * @param context the application context
   */
  MissionWatch(ApplicationContext context) {
    this(
        context,
        id -> context.getMissionRenderer(id) != null,
        () -> isFlying(context.cameraTransition()),
        object -> context.focusController().select(object));
  }

  /**
   * @param context the application context
   * @param drawn tells whether a mission has a renderer
   * @param cameraBusy tells whether a camera flight is under way, which would ignore a new one
   * @param fly sends the camera to an object and follows it in telemetry
   */
  MissionWatch(
      ApplicationContext context,
      Predicate<MissionId> drawn,
      BooleanSupplier cameraBusy,
      Consumer<FollowedObject> fly) {
    this.context = Objects.requireNonNull(context, "context");
    this.drawn = Objects.requireNonNull(drawn, "drawn");
    this.cameraBusy = Objects.requireNonNull(cameraBusy, "cameraBusy");
    this.fly = Objects.requireNonNull(fly, "fly");
  }

  /**
   * Watches a mission, in place of any other still waiting for the camera. A mission that is not
   * ready with its trajectory is ignored, and the watch waiting for the camera is then kept.
   *
   * @param missionId the mission to watch
   */
  void start(MissionId missionId) {
    Optional<MissionEphemeris> ephemeris = watchable(missionId);
    if (ephemeris.isEmpty()) {
      LOGGER.debug("Watch of mission {} ignored: it is not ready with a trajectory", missionId);
      return;
    }
    setClock(ephemeris.get());
    MissionDisplayPanelRules.applyTelemetryFocus(context.missionContext(), missionId);
    context.displaySettings().setTelemetryVisible(true);
    context.displaySettings().setMissionTimelineVisible(true);
    context.hudWindows().bringToFront(HudWindow.TELEMETRY);
    context.hudWindows().close(HudWindow.MISSION_MANAGEMENT);
    awaitingCamera = missionId;
  }

  /** Sends the camera to the watched rocket once that is possible. Called once a frame. */
  void update() {
    if (awaitingCamera == null) {
      return;
    }
    if (watchable(awaitingCamera).isEmpty()) {
      LOGGER.debug("Watch of mission {} given up: it is no longer ready", awaitingCamera);
      awaitingCamera = null;
      return;
    }
    if (!drawn.test(awaitingCamera) || cameraBusy.getAsBoolean()) {
      return;
    }
    fly.accept(new FollowedObject.Primary(awaitingCamera));
    awaitingCamera = null;
  }

  /**
   * Leaves the clock alone while the mission is in flight; otherwise plays it from just before the
   * departure, at real speed, so the rocket is seen on its pad and then leaving it.
   */
  private void setClock(MissionEphemeris ephemeris) {
    SimulationClock clock = context.clock();
    AbsoluteDate now = clock.now();
    boolean inFlight =
        now.compareTo(ephemeris.startDate()) >= 0 && now.compareTo(ephemeris.endDate()) <= 0;
    if (inFlight) {
      return;
    }
    clock.seek(ephemeris.startDate().shiftedBy(-MissionTimelineWidget.PRE_ROLL_SECONDS));
    clock.setSpeed(1.0);
    clock.play();
  }

  private Optional<MissionEphemeris> watchable(MissionId missionId) {
    return context
        .missionContext()
        .findMission(missionId)
        .filter(entry -> entry.mission().getStatus() == MissionStatus.READY)
        .flatMap(MissionEntry::getEphemeris);
  }

  private static boolean isFlying(CameraTransitionAppState transition) {
    return transition != null && transition.isActive();
  }
}
