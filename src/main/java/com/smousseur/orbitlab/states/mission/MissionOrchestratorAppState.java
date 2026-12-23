package com.smousseur.orbitlab.states.mission;

import com.jme3.app.Application;
import com.jme3.app.state.BaseAppState;
import com.jme3.math.ColorRGBA;
import com.jme3.renderer.Camera;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.view.RenderContext;
import com.smousseur.orbitlab.engine.events.EventBus;
import com.smousseur.orbitlab.simulation.StopSignal;
import com.smousseur.orbitlab.simulation.mission.Mission;
import com.smousseur.orbitlab.simulation.mission.MissionId;
import com.smousseur.orbitlab.simulation.mission.MissionStatus;
import com.smousseur.orbitlab.simulation.mission.context.MissionContext;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemeris;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemerisPoint;
import com.smousseur.orbitlab.simulation.mission.ephemeris.TrajectoryPolyline;
import com.smousseur.orbitlab.simulation.mission.planner.MissionPlan;
import com.smousseur.orbitlab.simulation.mission.planner.MissionPlanOptimizer;
import com.smousseur.orbitlab.simulation.mission.planner.PropellantSizing;
import com.smousseur.orbitlab.simulation.mission.progress.MissionProgress;
import com.smousseur.orbitlab.simulation.mission.progress.MissionProgressListener;
import com.smousseur.orbitlab.simulation.mission.runtime.MissionComputeResult;
import com.smousseur.orbitlab.simulation.mission.runtime.MissionSolutions;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.orekit.time.AbsoluteDate;

/**
 * Application state that orchestrates the lifecycle and rendering of all missions in the {@link
 * MissionContext}. For each mission, this state manages: computation submission, ephemeris-based
 * rendering with visibility rules, and cleanup.
 */
public final class MissionOrchestratorAppState extends BaseAppState {
  private static final Logger logger = LogManager.getLogger(MissionOrchestratorAppState.class);

  private final ApplicationContext context;

  /** The computations under way or waiting their turn, each one removed by whoever ends it. */
  private final Set<Computation> computations = ConcurrentHashMap.newKeySet();

  private ExecutorService optimizationExecutor;

  public MissionOrchestratorAppState(ApplicationContext context) {
    this.context = Objects.requireNonNull(context, "context");
  }

  @Override
  protected void initialize(Application app) {
    optimizationExecutor =
        Executors.newSingleThreadExecutor(
            r -> {
              Thread t = new Thread(r, "mission-optimizer");
              t.setDaemon(true);
              return t;
            });
  }

  @Override
  public void update(float tpf) {
    pollMissionActions();

    AbsoluteDate now = context.clock().now();
    Camera cam = context.nearCamera();
    Set<MissionId> activeMissionIds = new HashSet<>();

    for (MissionEntry entry : context.missionContext().getMissions()) {
      MissionId id = entry.id();
      activeMissionIds.add(id);

      MissionRenderer renderer = context.getMissionRenderer(id);

      // Only render if READY + visible
      if (entry.mission().getStatus() != MissionStatus.READY || !entry.isVisible()) {
        if (renderer != null) renderer.setVisible(false);
        continue;
      }

      MissionEphemeris eph = entry.getEphemeris().orElse(null);
      if (eph == null) {
        if (renderer != null) renderer.setVisible(false);
        continue;
      }

      // A wizard edit can swap the launcher, and the 3D mesh is baked into the renderer at
      // initialize(). The entry keeps its identity through such an edit, so nothing else would
      // rebuild the renderer and the mission would keep flying the previous vehicle's shape.
      if (renderer != null && !renderer.modelPath().equals(MissionRenderer.modelPathFor(entry))) {
        disposeRenderer(id);
        renderer = null;
      }

      // Lazy-create renderer on the first visible frame
      if (renderer == null) {
        renderer = createRenderer(entry, eph);
      }

      // Within the ephemeris the point is interpolated and the trail stops at the current instant;
      // before its start the rocket waits on its pad and the renderer draws no trail; past its end
      // the mission is over, so both settle on the last sample. The trail itself is the same
      // shared, pre-decimated polyline in every case — nothing is allocated here, where the
      // previous code built a fresh list of up to 86 400 positions per frame and per mission.
      TrajectoryPolyline trail = eph.displayTrail();

      // A mission can be drawn about any body one of its arcs is centred on — L5 converts its
      // vertices into whichever of them is being looked at — but about no other: not in the solar
      // view, and not while focusing a body its trajectory never visits. Asking the trail rather
      // than the objective is what keeps a lunar transfer on screen during its terrestrial ascent
      // . Deciding it here rather than inside the
      // renderer is what makes the rule cover the trajectory line as well: setVisible() hides both,
      // whereas the mode test that used to live in updateFromEphemeris() hid the spacecraft alone
      // and left the line drawn.
      if (!context.focusView().isMissionVisible(trail.arcBodies())) {
        renderer.setVisible(false);
        continue;
      }

      // Past its end a mission rests on its last sample; one that ended on the ground rests there
      // co-rotated with the globe, not at the frozen inertial point the Earth turns out from under.
      boolean within = now.compareTo(eph.endDate()) <= 0;
      MissionEphemerisPoint pt = MissionRenderer.renderedPointOf(eph, now);
      int upTo = within ? trail.indexUpTo(now) : trail.size() - 1;

      renderer.setVisible(true);
      renderer.updateFromEphemeris(eph, pt, upTo, now, cam, tpf);
    }

    cleanupRemovedMissions(activeMissionIds);

    // After the focus-drop on deletion above, so a mission removed this frame is never handed back
    // its now-gone primary: this returns the focus of a live mission whose followed debris lost its
    // icon (SEL-1 / L3).
    context.focusController().returnToPrimaryIfDetached();
  }

  private void pollMissionActions() {
    EventBus bus = context.eventBus();
    EventBus.MissionActionRequest request = bus.pollMissionAction();
    while (request != null) {
      MissionId id = request.missionId();
      switch (request.action()) {
        case OPTIMIZE ->
            context.missionContext().findMission(id).ifPresent(this::submitForComputation);
        case STOP -> context.missionContext().findMission(id).ifPresent(this::stopComputationsOf);
        case TOGGLE_VISIBLE ->
            context
                .missionContext()
                .findMission(id)
                .ifPresent(
                    entry -> {
                      if (entry.mission().getStatus() != MissionStatus.READY) {
                        return;
                      }
                      boolean turningOn = !entry.isVisible();
                      entry.setVisible(turningOn);
                      if (!turningOn
                          && id.equals(context.missionContext().getTelemetryFocusMissionId())) {
                        context.missionContext().setTelemetryFocusMissionId(null);
                      }
                    });
        case DELETE -> {
          disposeRenderer(id);
          context.missionContext().removeMission(id);
          resetFocusIfFollowing(id);
          logger.info("Mission [{}] deleted", id.shortForm());
        }
      }
      request = bus.pollMissionAction();
    }
  }

  private void resetFocusIfFollowing(MissionId missionId) {
    // A camera transition still on its way to that spacecraft has not applied its target yet, so
    // the focus test below cannot see it: it has to be dropped explicitly or it would focus a
    // deleted mission on its last frame.
    context.cameraTransition().cancelIfTargeting(missionId);
    // Deliberately not a transition: this is not a navigation the user asked for, and it must not
    // be droppable by the guards a request goes through.
    if (missionId.equals(context.focusView().getFocusedMission())) {
      context.focusView().reset();
    }
  }

  private void submitForComputation(MissionEntry entry) {
    if (!entry.prepareComputation()) {
      return;
    }
    // Read after the preparation, which may have composed another one.
    Mission mission = entry.mission();
    mission.setStatus(MissionStatus.COMPUTING);

    // Attached here, on the render thread, and QUEUED until the task actually starts: the executor
    // is single-threaded, so a mission submitted while another computes waits its turn. Without
    // this distinction it would display a spinner turning over nothing.
    MissionProgress progress = new MissionProgress();
    entry.setProgress(progress);

    Computation computation = new Computation(entry);
    computations.add(computation);
    optimizationExecutor.submit(
        () -> {
          if (!computation.take()) {
            return;
          }
          try {
            progress.start();
            logger.info(
                "Starting computation for mission '{}' [{}]",
                mission.getName(),
                entry.id().shortForm());
            AbsoluteDate launchDate = entry.getScheduledDate().orElseGet(context.clock()::now);
            entry.setScheduledDate(launchDate);

            // The planner is selected from the entry's optimization mode; FAST reproduces the
            // legacy fixed-load path (analytic composition, single CMA-ES pass at budgeted loads).
            StopSignal signal = computation.signal;
            MissionProgressListener listener = MissionProgressListener.stoppedBy(signal, progress);
            MissionPlan plan =
                signal.watchOver(new MissionPlanOptimizer(entry, launchDate, listener)::compute);
            MissionComputeResult result = plan.computation();
            // In PRECISE the loads were searched, not derived, and the sizing is the only place
            // they exist as such: kept here as absolute kilograms so a workspace saves the vehicle
            // that flew rather than one today's budget would rebuild.
            entry.setFlownLauncherLoads(flownLoads(entry, plan.sizing()));

            // Adopt the mission actually flown: for a fixed-load run it is the entry's own mission;
            // for PRECISE it is the sizing sweep's winning internal mission (scaled loads, solved
            // stages), already optimized and marked READY by the optimizer.
            entry.setMission(result.mission());
            entry.setOptimizerResult(result.optimizerResult());
            entry.setEphemeris(result.ephemeris());
            entry.setDebris(result.debris());
            // Reporting-only, but the reason MissionComputeResult carries them rather than merely
            // logging them: the panel displays both without recomputing anything.
            entry.setAchievedOrbit(result.achievedOrbit());
            entry.setPerformanceReport(result.performanceReport());
            logger.info(
                "Computation completed for mission '{}' [{}]",
                mission.getName(),
                entry.id().shortForm());
          } catch (Exception e) {
            if (computation.signal.isRaised()) {
              giveUp(computation);
              return;
            }
            entry.computationFailed(e);
            logger.error(
                "Computation failed for mission '{}' [{}]",
                mission.getName(),
                entry.id().shortForm(),
                e);
          } finally {
            computations.remove(computation);
            // Last, after the terminal status and after the error: the display reads the progress
            // only while the status says COMPUTING, so clearing it early would leave a window
            // showing a stale phase under a status that has already moved on. A stopped mission may
            // already carry the progress of its next computation, which is not this one's to clear.
            if (entry.getProgress().orElse(null) == progress) {
              entry.setProgress(null);
            }
          }
        });
  }

  /** Stops the computations of a mission, the one under way as well as the one waiting its turn. */
  private void stopComputationsOf(MissionEntry entry) {
    computations.stream().filter(c -> c.entry == entry).forEach(this::stop);
  }

  /**
   * Asks a computation to stop. The one under way ends on its own thread, a moment later; the one
   * waiting its turn ends here, since the executor may not reach it for minutes.
   */
  private void stop(Computation computation) {
    computation.signal.raise();
    if (computation.take()) {
      computations.remove(computation);
      giveUp(computation);
    }
  }

  /**
   * Gives a mission back once its computation is stopped. The progress goes first: as soon as the
   * mission is a draft, the user can launch it again and attach another one.
   */
  private static void giveUp(Computation computation) {
    MissionEntry entry = computation.entry;
    entry.setProgress(null);
    entry.computationStopped();
    logger.info(
        "Computation stopped for mission '{}' [{}]",
        entry.mission().getName(),
        entry.id().shortForm());
  }

  /**
   * One computation the user asked for, until it ends.
   *
   * <p>Either the computation thread takes it, to run it, or a stop does while it is still waiting:
   * the first one there keeps it, so that a mission stopped before its turn is never computed.
   */
  private static final class Computation {
    private final MissionEntry entry;
    private final StopSignal signal = new StopSignal();
    private final AtomicBoolean taken = new AtomicBoolean();

    private Computation(MissionEntry entry) {
      this.entry = entry;
    }

    private boolean take() {
      return taken.compareAndSet(false, true);
    }
  }

  /**
   * The launcher loads a plan actually flew, or an empty array when they were the budgeted ones.
   *
   * <p>A plan without a sizing flew the budgeted loads, or those of the solutions it replayed: a
   * workspace saved after the replay has to carry them as the first one did.
   *
   * <p>A sizing is attached by the two planners that resolve loads rather than take them: {@code
   * MinimizedLoadPlanner} ({@code PRECISE}, searched by sweep) and {@code MeasuredLoadPlanner} (an
   * Earth-orbit mission in any other mode, measured in flight — PHY-2 / L4). Both cases follow the
   * same rule the workspace format applies: loads that were merely derived from the budget are
   * recomputed on load, loads that were resolved against a flight are remembered. The product is
   * taken here, while the λ and the base it scales are both unambiguously in hand.
   */
  static double[] flownLoads(MissionEntry entry, PropellantSizing sizing) {
    if (sizing == null) {
      return entry
          .getPendingSolutions()
          .map(MissionSolutions::launcherLoads)
          .orElseGet(() -> new double[0]);
    }
    return entry
        .spec()
        .map(spec -> sizing.applyTo(spec.configuration().propellantLoads()))
        .orElseGet(() -> new double[0]);
  }

  /**
   * Builds the renderer for a mission, in the context of the arc it <b>starts</b> in.
   *
   * <p>That construction-time context serves the <b>scale</b> the spacecraft mesh is sized with,
   * and nothing else — L5 took the second use away, a click now framing the arc the spacecraft is
   * actually in. Since the scale is the same for every planet-scale context whatever the body, the
   * first sample's arc is a good enough answer and stays one.
   */
  private MissionRenderer createRenderer(MissionEntry entry, MissionEphemeris ephemeris) {
    RenderContext renderContext = RenderContext.planet(ephemeris.firstPoint().arc().body());
    ColorRGBA color = entry.getColor();
    if (color == null) color = ColorRGBA.Cyan;

    MissionRenderer renderer = new MissionRenderer(entry, context, renderContext, color);
    renderer.initialize();
    // The context registry is the single source of truth for live renderers: register here, right
    // after creation, and deregister in disposeRenderer(). Nothing else writes to it.
    context.addMissionRenderer(entry.id(), renderer);
    logger.info(
        "Renderer created for mission '{}' [{}]",
        entry.mission().getName(),
        entry.id().shortForm());
    return renderer;
  }

  /**
   * Deregisters the renderer bound to a mission id and detaches its visuals. No-op if no renderer
   * was created for that mission.
   *
   * @param missionId the mission whose renderer must be disposed
   */
  private void disposeRenderer(MissionId missionId) {
    MissionRenderer renderer = context.removeMissionRenderer(missionId);
    if (renderer != null) renderer.cleanup();
  }

  private void cleanupRemovedMissions(Set<MissionId> activeMissionIds) {
    computations.stream()
        .filter(computation -> !activeMissionIds.contains(computation.entry.id()))
        .forEach(this::stop);
    // Snapshot the ids: disposeRenderer() mutates the registry we are walking.
    List<MissionId> staleIds =
        context.missionRenderers().keySet().stream()
            .filter(id -> !activeMissionIds.contains(id))
            .toList();
    for (MissionId id : staleIds) {
      disposeRenderer(id);
      resetFocusIfFollowing(id);
    }
  }

  @Override
  protected void cleanup(Application app) {
    List.copyOf(context.missionRenderers().keySet()).forEach(this::disposeRenderer);
    computations.forEach(this::stop);
    if (optimizationExecutor != null) {
      optimizationExecutor.shutdownNow();
    }
  }

  @Override
  protected void onEnable() {}

  @Override
  protected void onDisable() {}
}
