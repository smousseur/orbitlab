package com.smousseur.orbitlab.simulation.mission.runtime;

import static org.junit.jupiter.api.Assertions.*;

import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.StopSignal;
import com.smousseur.orbitlab.simulation.mission.OptimizationType;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemeris;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemerisPoint;
import com.smousseur.orbitlab.simulation.mission.ephemeris.TrajectoryArc;
import com.smousseur.orbitlab.simulation.mission.objective.FlybyObjective;
import com.smousseur.orbitlab.simulation.mission.objective.OrbitInsertionObjective;
import com.smousseur.orbitlab.simulation.mission.operation.MissionComposer;
import com.smousseur.orbitlab.simulation.mission.operation.MissionSpec;
import com.smousseur.orbitlab.simulation.mission.progress.MissionProgress;
import com.smousseur.orbitlab.simulation.mission.progress.MissionProgressListener;
import com.smousseur.orbitlab.simulation.mission.vehicle.LaunchConfiguration;
import com.smousseur.orbitlab.simulation.mission.vehicle.Spacecraft;
import com.smousseur.orbitlab.simulation.mission.vehicle.StagePropellant;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Launchers;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.orekit.time.AbsoluteDate;

/**
 * Fast unit test of the I7 feasibility predicate — the {@code objectiveMet} and {@code
 * residualSufficient} decisions — exercised on synthetic ephemerides and performance reports, with
 * no propagation.
 */
class MissionLoadEvaluatorTest {

  private static final double TOL = MissionLoadEvaluator.DEFAULT_OBJECTIVE_TOLERANCE_RATIO; // 0.07

  @BeforeAll
  static void initOrekit() {
    OrekitService.get().initialize();
  }

  /** Builds a two-plus-point ephemeris from (stageName, altitude) pairs; positions are dummy. */
  private static MissionEphemeris ephemerisOf(List<String> stages, List<Double> altitudes) {
    List<MissionEphemerisPoint> points = new ArrayList<>();
    AbsoluteDate t = AbsoluteDate.J2000_EPOCH;
    for (int i = 0; i < stages.size(); i++) {
      points.add(
          new MissionEphemerisPoint(
              t.shiftedBy(i),
              Vector3D.ZERO,
              Vector3D.ZERO,
              stages.get(i),
              false,
              1_000.0,
              altitudes.get(i),
              TrajectoryArc.earth()));
    }
    return new MissionEphemeris(points);
  }

  private static MissionEphemeris coastEphemeris(double... coastAltitudes) {
    List<String> stages = new ArrayList<>();
    List<Double> alts = new ArrayList<>();
    // A couple of non-terminal points that must be ignored by the measurement.
    stages.add("Gravity turn");
    alts.add(50_000.0);
    stages.add("Transfert");
    alts.add(120_000.0);
    for (double a : coastAltitudes) {
      stages.add("Coasting");
      alts.add(a);
    }
    return ephemerisOf(stages, alts);
  }

  // ── evaluate ────────────────────────────────────────────────────────────

  /** A load whose flight fails is refused and the sweep goes on; a stop is not such a failure. */
  @Test
  void aStoppedComputationIsNotAnInfeasibleLoad() {
    MissionSpec spec =
        MissionSpec.EarthOrbit.dueEast(
            "Swept",
            LaunchConfiguration.fullyLoaded(Launchers.FALCON_HEAVY, Spacecraft.LEGACY),
            400_000.0,
            400_000.0,
            "Kourou",
            5.23,
            -52.77,
            0.0,
            null);
    double[] loads = spec.configuration().propellantLoads();
    StopSignal signal = new StopSignal();
    signal.raise();
    MissionLoadEvaluator evaluator =
        new MissionLoadEvaluator(
            scaled -> MissionComposer.compose(spec, OptimizationType.PRECISE),
            loads,
            new boolean[loads.length],
            AbsoluteDate.J2000_EPOCH,
            MissionLoadEvaluator.DEFAULT_SIZING_MAX_EVALUATIONS,
            42L,
            TOL,
            MissionLoadEvaluator.DEFAULT_RESIDUAL_FLOOR_RATIO,
            null,
            MissionProgressListener.stoppedBy(signal, new MissionProgress()));

    assertThrows(CancellationException.class, () -> evaluator.evaluate(1.0, null));
  }

  // ── objectiveMet ────────────────────────────────────────────────────────

  @Test
  void objectiveMet_circularOnTarget_true() {
    OrbitInsertionObjective target =
        OrbitInsertionObjective.circular(SolarSystemBody.EARTH, 400_000, 0.0);
    MissionEphemeris ephemeris = coastEphemeris(399_000, 401_000);
    assertTrue(MissionLoadEvaluator.objectiveMet(ephemeris, target, TOL));
  }

  @Test
  void objectiveMet_apogeeAtToleranceEdge_true_butBeyond_false() {
    OrbitInsertionObjective target =
        OrbitInsertionObjective.circular(SolarSystemBody.EARTH, 400_000, 0.0);
    // Max altitude exactly +7 %: within tolerance.
    assertTrue(MissionLoadEvaluator.objectiveMet(coastEphemeris(400_000, 428_000), target, TOL));
    // Max altitude +8 %: out of tolerance.
    assertFalse(MissionLoadEvaluator.objectiveMet(coastEphemeris(400_000, 432_000), target, TOL));
  }

  @Test
  void objectiveMet_perigeeTooLow_false() {
    OrbitInsertionObjective target =
        OrbitInsertionObjective.circular(SolarSystemBody.EARTH, 400_000, 0.0);
    // Min altitude −10 % (360 km) breaks the perigee band even though the apogee is fine.
    assertFalse(MissionLoadEvaluator.objectiveMet(coastEphemeris(360_000, 401_000), target, TOL));
  }

  @Test
  void objectiveMet_ellipticTarget_usesPerigeeAndApogeeSeparately() {
    OrbitInsertionObjective target =
        new OrbitInsertionObjective(SolarSystemBody.EARTH, 300_000, 600_000, 0.0);
    assertTrue(MissionLoadEvaluator.objectiveMet(coastEphemeris(295_000, 610_000), target, TOL));
    // Apogee undershoots by more than 7 %.
    assertFalse(MissionLoadEvaluator.objectiveMet(coastEphemeris(295_000, 550_000), target, TOL));
  }

  /**
   * PHY-4 / L6 §5.2 — a terminal coast that crosses a sphere of influence spans two arcs, and only
   * the one it ends in is measured.
   *
   * <p>The geocentric half of a translunar coast sits around 380 000 km and its selenocentric half
   * around 1 000 km. Scanning both together would not make the predicate approximate: it would put
   * {@code min = 1 000 km} beside {@code max = 380 000 km} and judge a perfectly flown lunar
   * arrival against a target it never described. The single-arc case is unchanged by construction —
   * the last point's arc body is then the only body there is — and the tests above are what pin
   * that.
   */
  @Test
  void objectiveMet_twoArcCoast_measuresOnlyTheArcItEndsIn() {
    // A lunar arrival: 380 000 km of geocentric coast, then a selenocentric arc at 100 km.
    List<MissionEphemerisPoint> points = new ArrayList<>();
    AbsoluteDate t = AbsoluteDate.J2000_EPOCH;
    points.add(coastPoint(t, 380_000_000.0, TrajectoryArc.earth()));
    points.add(coastPoint(t.shiftedBy(60), 320_000_000.0, TrajectoryArc.earth()));
    points.add(
        coastPoint(t.shiftedBy(120), 102_000.0, TrajectoryArc.forBody(SolarSystemBody.MOON)));
    points.add(coastPoint(t.shiftedBy(180), 98_000.0, TrajectoryArc.forBody(SolarSystemBody.MOON)));
    MissionEphemeris translunar = new MissionEphemeris(points);

    OrbitInsertionObjective perilune =
        OrbitInsertionObjective.circular(SolarSystemBody.MOON, 100_000, 0.0);
    assertTrue(
        MissionLoadEvaluator.objectiveMet(translunar, perilune, TOL),
        "the lunar arc alone must be measured; including the geocentric one makes the predicate"
            + " meaningless rather than merely loose");

    // And the geocentric half is genuinely ignored rather than accidentally in tolerance: an
    // objective describing it is refused.
    assertFalse(
        MissionLoadEvaluator.objectiveMet(
            translunar,
            OrbitInsertionObjective.circular(SolarSystemBody.EARTH, 380_000_000, 0.0),
            TOL));
  }

  /** A terminal-coast point at the given altitude, on the given arc. */
  private static MissionEphemerisPoint coastPoint(
      AbsoluteDate date, double altitude, TrajectoryArc arc) {
    return new MissionEphemerisPoint(
        date, Vector3D.ZERO, Vector3D.ZERO, "Coasting", false, 1_000.0, altitude, arc);
  }

  @Test
  void objectiveMet_noTerminalCoastSamples_false() {
    OrbitInsertionObjective target =
        OrbitInsertionObjective.circular(SolarSystemBody.EARTH, 400_000, 0.0);
    MissionEphemeris ephemeris =
        ephemerisOf(List.of("Gravity turn", "Transfert"), List.of(50_000.0, 120_000.0));
    assertFalse(MissionLoadEvaluator.objectiveMet(ephemeris, target, TOL));
  }

  // ── ephemeris completeness ─────────────────────

  @Test
  void ephemeris_defaultsToComplete() {
    // The single-arg constructor every existing caller uses must keep meaning "flew to the end".
    assertTrue(coastEphemeris(399_000, 401_000).isComplete());
  }

  @Test
  void ephemeris_incompleteFlagIsCarried() {
    // A truncated flight (a burn depleted mid-mission) keeps its samples for a partial trail but
    // reports incomplete, so the evaluator's feasibility AND rejects it even if the coast looks
    // on-target.
    MissionEphemeris onTargetButTruncated =
        new MissionEphemeris(coastEphemeris(399_000, 401_000).allPoints(), /* complete= */ false);
    assertFalse(onTargetButTruncated.isComplete());
    // The objective check alone would still pass — which is exactly why completeness is a separate,
    // dominating condition.
    assertTrue(
        MissionLoadEvaluator.objectiveMet(
            onTargetButTruncated,
            OrbitInsertionObjective.circular(SolarSystemBody.EARTH, 400_000, 0.0),
            TOL));
  }

  // ── residualSufficient (floor vs the SIZED stage's own load) ──────────────

  /** Report for an FH-like stack: S1 burnt out, S2 sized, payload dry. */
  private static MissionPerformanceReport reportOf(
      double s2Loaded, double s2Residual, double payloadLoaded, double payloadResidual) {
    List<StagePropellant> perStage =
        List.of(
            new StagePropellant(0, 1_233_000.0, 0.0),
            new StagePropellant(1, s2Loaded, s2Residual),
            new StagePropellant(2, payloadLoaded, payloadResidual));
    double loaded = 1_233_000.0 + s2Loaded + payloadLoaded;
    return new MissionPerformanceReport(
        List.of(), 8_000.0, loaded, s2Residual + payloadResidual, perStage);
  }

  @Test
  void residualSufficient_marginAboveFloorOfSizedStageLoad_true() {
    // Heuristic-like point: 284 kg residual on a 2844 kg sized-stage load = 10 % ≥ 1 %.
    assertTrue(
        MissionLoadEvaluator.residualSufficient(reportOf(2_844.0, 284.0, 0.0, 0.0), 1, 0.01));
  }

  @Test
  void residualSufficient_flameOut_false() {
    // Knife-edge point: the sized stage is emptied (residual 0) → below any positive floor.
    assertFalse(MissionLoadEvaluator.residualSufficient(reportOf(1_040.0, 0.0, 0.0, 0.0), 1, 0.01));
  }

  @Test
  void residualSufficient_dividesBySizedStageNotWholeStack() {
    // 284 kg over the whole 1.24 M stack is 0.02 % (would fail a stack-wide 1 % floor), but over
    // the
    // 2844 kg sized stage it is 10 % — the floor must use the sized-stage denominator.
    MissionPerformanceReport report = reportOf(2_844.0, 284.0, 0.0, 0.0);
    assertTrue(MissionLoadEvaluator.residualSufficient(report, 1, 0.01));
    assertFalse(MissionLoadEvaluator.residualSufficient(report, 0, 0.01)); // S1 burnt out
  }

  @Test
  void residualSufficient_ignoresPropellantOfStagesAboveTheSizedOne() {
    // bilan 10 §6: the sized stage is emptied but a loaded payload kick motor sits above it. The
    // stack-wide total (500 kg) would clear a 1 % floor on the 1040 kg sized load and wrongly
    // report the flame-out as feasible; the sized stage's own entry rejects it.
    MissionPerformanceReport report = reportOf(1_040.0, 0.0, 500.0, 500.0);
    assertTrue(report.totalPropellantResidual() >= 0.01 * 1_040.0); // the old, masking comparison
    assertFalse(MissionLoadEvaluator.residualSufficient(report, 1, 0.01));
    assertTrue(MissionLoadEvaluator.residualSufficient(report, 2, 0.01)); // the AKM is untouched
  }

  @Test
  void residualSufficient_noSizedStage_disablesFloor() {
    assertTrue(MissionLoadEvaluator.residualSufficient(reportOf(0.0, 0.0, 0.0, 0.0), -1, 0.01));
  }

  @Test
  void residualSufficient_reportWithoutPerStageSplit_fallsBackToStackTotal() {
    MissionPerformanceReport legacy =
        new MissionPerformanceReport(List.of(), 8_000.0, 1_235_844.0, 284.0);
    assertFalse(MissionLoadEvaluator.residualSufficient(legacy, 1, 0.01)); // 284 / 1.24 M < 1 %
  }

  /**
   * MIS-4 / L4 §5 — the feasibility objective is a {@code MissionObjective} and no longer an
   * insertion, which is what opens {@code PRECISE} to a lunar mission instead of throwing on the
   * optimizer thread, outside the try that absorbs optimization failures, after a full ascent and a
   * seven-day flight had already been paid for.
   *
   * <p>What is asserted here is the seam and not the flight: that a flyby travels through the
   * constructor, and that the scoring the evaluator now performs is exactly {@link
   * ObjectiveEvaluator}'s. The flown routing is the closure flight of §8.3.
   */
  @Test
  void feasibilityObjective_takesAFlybyAndScoresItThroughTheEvaluator() {
    FlybyObjective flyby = new FlybyObjective(SolarSystemBody.MOON, 100_000.0, 10_000.0);

    assertDoesNotThrow(
        () ->
            new MissionLoadEvaluator(
                loads -> {
                  throw new UnsupportedOperationException("nothing is flown here");
                },
                new double[] {1_000.0},
                new boolean[] {true},
                AbsoluteDate.J2000_EPOCH,
                MissionLoadEvaluator.DEFAULT_SIZING_MAX_EVALUATIONS,
                42L,
                TOL,
                MissionLoadEvaluator.DEFAULT_RESIDUAL_FLOOR_RATIO,
                flyby),
        "a flyby must be a usable feasibility objective since L4");

    // The two-arc fixture above, read as a flyby: the lunar arc is measured on its own terms, where
    // objectiveMet would have judged it against a geocentric target.
    List<MissionEphemerisPoint> points = new ArrayList<>();
    AbsoluteDate t = AbsoluteDate.J2000_EPOCH;
    points.add(coastPoint(t, 380_000_000.0, TrajectoryArc.earth()));
    points.add(coastPoint(t.shiftedBy(60), 320_000_000.0, TrajectoryArc.earth()));
    points.add(
        coastPoint(t.shiftedBy(120), 102_000.0, TrajectoryArc.forBody(SolarSystemBody.MOON)));
    points.add(coastPoint(t.shiftedBy(180), 98_000.0, TrajectoryArc.forBody(SolarSystemBody.MOON)));
    points.add(
        coastPoint(t.shiftedBy(240), 140_000.0, TrajectoryArc.forBody(SolarSystemBody.MOON)));
    assertTrue(ObjectiveEvaluator.met(new MissionEphemeris(points), flyby, TOL));
  }
}
