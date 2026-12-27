package com.smousseur.orbitlab.simulation.mission.planner;

import com.smousseur.orbitlab.simulation.mission.Mission;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.disposal.DeorbitSequence;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemeris;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemerisGenerator;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemerisPoint;
import com.smousseur.orbitlab.simulation.mission.ephemeris.ReentryFall;
import com.smousseur.orbitlab.simulation.mission.progress.MissionProgressListener;
import com.smousseur.orbitlab.simulation.mission.runtime.MissionComputeResult;
import com.smousseur.orbitlab.simulation.mission.runtime.MissionOptimizer;
import com.smousseur.orbitlab.simulation.mission.runtime.MissionSolutions;
import com.smousseur.orbitlab.simulation.mission.stage.StageNames;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.orekit.propagation.SpacecraftState;
import org.orekit.time.AbsoluteDate;

/**
 * Computes the mission of a {@link MissionEntry}: the search of its stages by {@link
 * MissionOptimizer}, or the replay of the solutions the entry came with, then the deorbiting of its
 * payload when it carries one.
 *
 * <p>The stages are already composed when it gets the entry, and the launcher leaves full.
 */
public class MissionPlanOptimizer {
  private static final Logger logger = LogManager.getLogger(MissionPlanOptimizer.class);

  private final MissionEntry entry;
  private final AbsoluteDate launchEpoch;

  /** Progress sink carried down to the search, or {@code null}. */
  private final MissionProgressListener progress;

  /**
   * @param entry the mission entry to compute
   * @param launchEpoch the launch date the mission's initial state is built at
   */
  public MissionPlanOptimizer(MissionEntry entry, AbsoluteDate launchEpoch) {
    this(entry, launchEpoch, null);
  }

  /**
   * @param entry the mission entry to compute
   * @param launchEpoch the launch date the mission's initial state is built at
   * @param progress the sink the computation reports its advancement to, or {@code null}
   */
  public MissionPlanOptimizer(
      MissionEntry entry, AbsoluteDate launchEpoch, MissionProgressListener progress) {
    this.entry = Objects.requireNonNull(entry, "entry");
    this.launchEpoch = Objects.requireNonNull(launchEpoch, "launchEpoch");
    this.progress = progress;
  }

  /**
   * Computes the mission, then flies its disposal tail past its horizon, if it carries one.
   *
   * @return the computation
   */
  public MissionComputeResult compute() {
    Mission mission = entry.mission();
    // MissionOptimizer reads the current state of the mission as its lift-off, and its date as the
    // launch date.
    mission.setCurrentState(mission.getInitialState(launchEpoch));
    return withDisposalTail(
        new MissionOptimizer(mission, progress, solutionsToReplay()).optimize());
  }

  /**
   * Flies the disposal tail of a computed mission from the state its restitution pass left it on —
   * then, when the tail leaves the payload falling, its fall to the ground — and appends both to
   * the ephemeris.
   *
   * <p><b>After the search, and once.</b> The stages are solved by now, so neither the tail nor the
   * fall can move the search or fail the mission: a truncated one only marks the ephemeris
   * incomplete. Everything else in the result is kept as is; in particular the performance report,
   * built by the optimize pass, does not account for the propellant the tail burns.
   *
   * <p><b>The fall leaves from where the drawn tail ends</b>, not from the planned sequence's final
   * state. The two are the same stages flown from the same states and agree to the bit as long as
   * nothing the JVM shares between flights moves in between; in a shared test JVM they were once
   * measured 1.5e-10 s apart, which opened the fall a hair away from the last drawn sample — after
   * it that time, before it just as well. Leaving from the flown state makes the seam a single
   * instant by construction.
   *
   * <p>The mission's current state is put back on the horizon afterwards: planning and flying the
   * tail move it, and the tail is meant to leave no trace on the mission beyond its trajectory.
   *
   * @param computation the computation of the mission up to its horizon
   * @return {@code computation} itself when there is nothing to fly, else a copy with the tail and
   *     the fall appended
   */
  static MissionComputeResult withDisposalTail(MissionComputeResult computation) {
    Mission mission = computation.mission();
    if (!mission.hasDisposalTail()) {
      return computation;
    }
    SpacecraftState horizon = mission.getCurrentState();
    DeorbitSequence sequence = mission.getDisposalTail().plan(horizon, mission);
    boolean falls = sequence.end().leadsToReentry();
    if (sequence.stages().isEmpty() && !falls) {
      mission.setCurrentState(horizon);
      return computation;
    }

    MissionEphemeris flown = computation.ephemeris();
    List<MissionEphemerisPoint> points = new ArrayList<>(flown.allPoints());
    boolean complete = flown.isComplete();
    SpacecraftState fallStart = sequence.finalState();
    if (!sequence.stages().isEmpty()) {
      MissionEphemeris tail =
          new MissionEphemerisGenerator().generateChain(mission, sequence.stages(), horizon);
      points.addAll(tail.allPoints());
      complete &= tail.isComplete();
      // The chain runner leaves the mission on the state its last stage ended on.
      fallStart = mission.getCurrentState();
    }
    mission.setCurrentState(horizon);
    int fallPoints = 0;
    if (falls) {
      MissionEphemeris fall = fallOf(fallStart, mission);
      points.addAll(fall.allPoints());
      complete &= fall.isComplete();
      fallPoints = fall.size();
    }
    logger.info(
        "Mission '{}': disposal tail of {} burn(s) ended {}, {} points appended past the horizon"
            + " ({} of them the fall)",
        mission.getName(),
        sequence.burns().size(),
        sequence.end(),
        points.size() - flown.size(),
        fallPoints);
    return new MissionComputeResult(
        computation.optimizerResult(),
        new MissionEphemeris(points, complete),
        computation.performanceReport(),
        mission,
        computation.achievedOrbit(),
        computation.debris());
  }

  /**
   * The payload's fall from where its tail left it, bounded by one revolution of that orbit: every
   * measured fall reached the ground within 33 to 49 % of it, so a payload still aloft after a
   * whole revolution is outside what was measured, and flying it further would only pile up
   * samples.
   */
  private static MissionEphemeris fallOf(SpacecraftState start, Mission mission) {
    double bound = start.getOrbit().getKeplerianPeriod();
    MissionEphemeris fall =
        ReentryFall.fly(
            start,
            mission.getVehicle().resolveActiveStage(start.getMass()).aerodynamics(),
            mission.getAtmosphere(),
            bound,
            StageNames.REENTRY);
    if (fall.endDate().durationFrom(start.getDate()) >= bound) {
      logger.warn(
          "Mission '{}': the payload did not reach the ground within one revolution ({} s) of its"
              + " disposal tail's end; its trajectory ends aloft",
          mission.getName(),
          String.format(Locale.ROOT, "%.0f", bound));
    }
    return fall;
  }

  /**
   * The solutions to fly the stages at, or {@code null} to search for them.
   *
   * <p>The replay is all or nothing: solutions that do not describe exactly this composition are
   * dropped whole rather than applied to the stages that still match. Falling back is not a silent
   * degradation: it is the same computation, merely paid for in full.
   */
  MissionSolutions solutionsToReplay() {
    Mission mission = entry.mission();
    MissionSolutions solutions = entry.getPendingSolutions().orElse(null);
    if (solutions != null && !solutions.covers(mission)) {
      logger.warn(
          "Mission '{}' carries solutions that do not match its composition; optimizing instead of"
              + " replaying",
          mission.getName());
      return null;
    }
    return solutions;
  }
}
