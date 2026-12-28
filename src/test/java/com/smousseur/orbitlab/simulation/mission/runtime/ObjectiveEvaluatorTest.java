package com.smousseur.orbitlab.simulation.mission.runtime;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemeris;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemerisPoint;
import com.smousseur.orbitlab.simulation.mission.ephemeris.TrajectoryArc;
import com.smousseur.orbitlab.simulation.mission.objective.FlybyObjective;
import com.smousseur.orbitlab.simulation.mission.objective.OrbitInsertionObjective;
import java.util.ArrayList;
import java.util.List;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.orekit.time.AbsoluteDate;

/**
 * MIS-4 / L3 §5.1 — the flyby branch of {@link ObjectiveEvaluator}, on synthetic ephemerides, with
 * no propagation.
 *
 * <p><b>The pivot fixture flies three arcs, and the lunar demo does not.</b> At its 4.5 d horizon
 * the demo stops inside the lunar sphere, so the arc it ends in happens to be the one an objective
 * is about and the old predicate's selection falls right by accident. The round trip below is the
 * case that accident does not survive — the sequence L4 will produce at ~7 d — and until L4 exists
 * it is pinned here and nowhere else.
 *
 * <p>Altitudes are the ones L0 §4 measured on day 0 of the demo: 100.4 km at perilune and 67 348 km
 * at the lunar sphere boundary, so the fixture describes a flight that happened rather than one
 * that was invented.
 */
class ObjectiveEvaluatorTest {

  private static final double TOL = ObjectiveEvaluator.DEFAULT_TOLERANCE_RATIO;
  private static final double PERILUNE = 100_400.0;
  private static final double LUNAR_SPHERE_ALTITUDE = 67_348_000.0;
  private static final double BAND = 10_000.0;

  /**
   * The lunar arc of the fixture carries the Moon-centred frame the flight would really record, and
   * resolving it goes through {@code OrekitService}. Nothing here propagates; this is the archive
   * load and nothing else.
   */
  @BeforeAll
  static void initOrekit() {
    OrekitService.get().initialize();
  }

  /**
   * A round trip: geocentric outbound, a lunar arc down to {@code perilune} and back out, then a
   * geocentric return. Every sample is a coast, so the insertion predicate sees the same points the
   * flyby one does and the two can be contrasted on one flight.
   */
  private static MissionEphemeris roundTrip(double perilune) {
    List<MissionEphemerisPoint> points = new ArrayList<>();
    AbsoluteDate t = AbsoluteDate.J2000_EPOCH;
    TrajectoryArc earth = TrajectoryArc.earth();
    TrajectoryArc moon = TrajectoryArc.forBody(SolarSystemBody.MOON);
    points.add(coastPoint(t, 200_000.0, earth));
    points.add(coastPoint(t.shiftedBy(60), 320_000_000.0, earth));
    points.add(coastPoint(t.shiftedBy(120), LUNAR_SPHERE_ALTITUDE, moon));
    points.add(coastPoint(t.shiftedBy(180), perilune, moon));
    points.add(coastPoint(t.shiftedBy(240), LUNAR_SPHERE_ALTITUDE, moon));
    points.add(coastPoint(t.shiftedBy(300), 340_000_000.0, earth));
    points.add(coastPoint(t.shiftedBy(360), 210_000.0, earth));
    return new MissionEphemeris(points);
  }

  private static MissionEphemerisPoint coastPoint(
      AbsoluteDate date, double altitude, TrajectoryArc arc) {
    return point(date, altitude, arc, "Coasting");
  }

  private static MissionEphemerisPoint point(
      AbsoluteDate date, double altitude, TrajectoryArc arc, String stage) {
    return new MissionEphemerisPoint(
        date, Vector3D.ZERO, Vector3D.ZERO, stage, false, 1_000.0, altitude, arc);
  }

  @Test
  void flyby_isMeasuredOnTheTargetBodyWhereverItsArcFallsInTheSequence() {
    assertTrue(
        ObjectiveEvaluator.met(
            roundTrip(PERILUNE), new FlybyObjective(SolarSystemBody.MOON, 100_000.0, BAND), TOL),
        "the lunar arc is neither the first nor the last of the flight, and must still be the one"
            + " measured");
  }

  @Test
  void flyby_offTargetClosestApproach_false() {
    assertFalse(
        ObjectiveEvaluator.met(
            roundTrip(140_000.0), new FlybyObjective(SolarSystemBody.MOON, 100_000.0, BAND), TOL));
  }

  /**
   * The contrast, and the only executable trace of what L3 corrects: the same flight, judged by the
   * objective the lunar demo carried before this lot.
   *
   * <p>An insertion objective measures the arc the terminal coast <em>ends</em> in, which on a
   * round trip is the geocentric return. The lunar arrival is not looked at at all — so the flyby
   * is not scored loosely, it is not scored.
   */
  @Test
  void insertion_onTheSameFlight_neverLooksAtTheLunarArc() {
    MissionEphemeris flight = roundTrip(PERILUNE);
    assertFalse(
        ObjectiveEvaluator.met(
            flight, OrbitInsertionObjective.circular(SolarSystemBody.MOON, 100_000.0, 0.0), TOL),
        "a perfectly flown perilune must be reported as missed by the objective it replaces —"
            + " otherwise this lot corrects nothing");
  }

  @Test
  void flyby_bodyNeverReached_false() {
    assertFalse(
        ObjectiveEvaluator.met(
            roundTrip(PERILUNE), new FlybyObjective(SolarSystemBody.MARS, 100_000.0, BAND), TOL),
        "a flight that never reached the body must be distinguishable from one that flew past it");
  }

  /**
   * An impact is refused whatever band was declared. The band here is wide enough to swallow the
   * −53 km the first version of the translunar aim computed and flew, which is the point: the
   * property must not rest on the tolerance being smaller than the target.
   */
  @Test
  void flyby_impact_falseEvenUnderABandThatWouldCoverIt() {
    assertFalse(
        ObjectiveEvaluator.met(
            roundTrip(-53_000.0),
            new FlybyObjective(SolarSystemBody.MOON, 100_000.0, 200_000.0),
            TOL));
  }

  @Test
  void flyby_targetingTheBodyTheFlightStartsAt_throws() {
    IllegalArgumentException thrown =
        assertThrows(
            IllegalArgumentException.class,
            () ->
                ObjectiveEvaluator.met(
                    roundTrip(PERILUNE),
                    new FlybyObjective(SolarSystemBody.EARTH, 200_000.0, BAND),
                    TOL));
    assertTrue(
        thrown.getMessage().contains("starts at"),
        "the refusal must say what is wrong with the objective, got: " + thrown.getMessage());
  }

  @Test
  void insertion_isMeasuredOnBothEndsOfTheOrbit() {
    OrbitInsertionObjective circular =
        OrbitInsertionObjective.circular(SolarSystemBody.EARTH, 400_000, 0.0);
    assertTrue(ObjectiveEvaluator.met(earthCoast(399_000.0, 401_000.0), circular, TOL));
    assertTrue(
        ObjectiveEvaluator.met(earthCoast(400_000.0, 428_000.0), circular, TOL), "7 % is in");
    assertFalse(ObjectiveEvaluator.met(earthCoast(400_000.0, 432_000.0), circular, TOL), "apogee");
    assertFalse(ObjectiveEvaluator.met(earthCoast(360_000.0, 401_000.0), circular, TOL), "perigee");

    OrbitInsertionObjective elliptic =
        new OrbitInsertionObjective(SolarSystemBody.EARTH, 300_000, 600_000, 0.0);
    assertTrue(ObjectiveEvaluator.met(earthCoast(295_000.0, 610_000.0), elliptic, TOL));
    assertFalse(ObjectiveEvaluator.met(earthCoast(295_000.0, 550_000.0), elliptic, TOL));
  }

  /**
   * A terminal coast that crosses a sphere of influence spans two arcs, and only the one it ends in
   * is measured: the geocentric half of a lunar arrival is hundreds of thousands of kilometres up.
   */
  @Test
  void insertion_afterACrossing_isMeasuredOnTheArcItEndsIn() {
    AbsoluteDate t = AbsoluteDate.J2000_EPOCH;
    TrajectoryArc moon = TrajectoryArc.forBody(SolarSystemBody.MOON);
    MissionEphemeris arrival =
        new MissionEphemeris(
            List.of(
                coastPoint(t, 380_000_000.0, TrajectoryArc.earth()),
                coastPoint(t.shiftedBy(60), 102_000.0, moon),
                coastPoint(t.shiftedBy(120), 98_000.0, moon)));

    assertTrue(
        ObjectiveEvaluator.met(
            arrival, OrbitInsertionObjective.circular(SolarSystemBody.MOON, 100_000, 0.0), TOL));
    assertFalse(
        ObjectiveEvaluator.met(
            arrival,
            OrbitInsertionObjective.circular(SolarSystemBody.EARTH, 380_000_000, 0.0),
            TOL));
  }

  @Test
  void insertion_withoutATerminalCoast_isMissed() {
    AbsoluteDate t = AbsoluteDate.J2000_EPOCH;
    MissionEphemeris ascent =
        new MissionEphemeris(
            List.of(
                point(t, 400_000.0, TrajectoryArc.earth(), "Gravity turn"),
                point(t.shiftedBy(60), 400_000.0, TrajectoryArc.earth(), "Gravity turn")));

    assertFalse(
        ObjectiveEvaluator.met(
            ascent, OrbitInsertionObjective.circular(SolarSystemBody.EARTH, 400_000, 0.0), TOL));
  }

  /** A single-arc terminal coast at the given altitudes — the shape every Earth mission flies. */
  private static MissionEphemeris earthCoast(double... altitudes) {
    List<MissionEphemerisPoint> points = new ArrayList<>();
    AbsoluteDate t = AbsoluteDate.J2000_EPOCH;
    for (int i = 0; i < altitudes.length; i++) {
      points.add(coastPoint(t.shiftedBy(60L * i), altitudes[i], TrajectoryArc.earth()));
    }
    return new MissionEphemeris(points);
  }

  /** A flyby objective cannot describe a target below the surface in the first place. */
  @Test
  void flybyObjective_rejectsATargetUnderTheSurface() {
    assertThrows(
        IllegalArgumentException.class,
        () -> new FlybyObjective(SolarSystemBody.MOON, -1_000.0, BAND));
    assertThrows(
        IllegalArgumentException.class,
        () -> new FlybyObjective(SolarSystemBody.MOON, 100_000.0, 0.0));
  }

  /**
   * MIS-4 / L4 §3.4 — a flight cut off while still descending towards its perilune yields a
   * perfectly plausible minimum, and selecting by body cannot tell that apart from an approach
   * actually flown through. The truncated arc below stops one sample short of closest approach: its
   * minimum lands squarely inside the band, and it must still be refused.
   */
  @Test
  void flyby_minimumAtTheLastSampleOfTheArc_falseEvenInsideTheBand() {
    List<MissionEphemerisPoint> points = new ArrayList<>();
    AbsoluteDate t = AbsoluteDate.J2000_EPOCH;
    TrajectoryArc earth = TrajectoryArc.earth();
    TrajectoryArc moon = TrajectoryArc.forBody(SolarSystemBody.MOON);
    points.add(coastPoint(t, 200_000.0, earth));
    points.add(coastPoint(t.shiftedBy(60), 320_000_000.0, earth));
    points.add(coastPoint(t.shiftedBy(120), LUNAR_SPHERE_ALTITUDE, moon));
    points.add(coastPoint(t.shiftedBy(180), 400_000.0, moon));
    // The horizon runs out here: the approach was still coming down.
    points.add(coastPoint(t.shiftedBy(240), PERILUNE, moon));

    assertFalse(
        ObjectiveEvaluator.met(
            new MissionEphemeris(points),
            new FlybyObjective(SolarSystemBody.MOON, 100_000.0, BAND),
            TOL),
        "a minimum reached at the last sample of the arc is where the flight stopped, not how close"
            + " it came");
  }

  /**
   * The teeth of the test above: one more sample, climbing away, and the very same reading passes.
   * Without this the guard could be refusing for any reason at all.
   */
  @Test
  void flyby_oneSamplePastClosestApproach_true() {
    List<MissionEphemerisPoint> points = new ArrayList<>();
    AbsoluteDate t = AbsoluteDate.J2000_EPOCH;
    TrajectoryArc earth = TrajectoryArc.earth();
    TrajectoryArc moon = TrajectoryArc.forBody(SolarSystemBody.MOON);
    points.add(coastPoint(t, 200_000.0, earth));
    points.add(coastPoint(t.shiftedBy(60), 320_000_000.0, earth));
    points.add(coastPoint(t.shiftedBy(120), LUNAR_SPHERE_ALTITUDE, moon));
    points.add(coastPoint(t.shiftedBy(180), 400_000.0, moon));
    points.add(coastPoint(t.shiftedBy(240), PERILUNE, moon));
    points.add(coastPoint(t.shiftedBy(300), 400_000.0, moon));

    assertTrue(
        ObjectiveEvaluator.met(
            new MissionEphemeris(points),
            new FlybyObjective(SolarSystemBody.MOON, 100_000.0, BAND),
            TOL));
  }

  /**
   * The 4.5 d lunar demo must go on passing: it stops inside the sphere of influence, so its arc is
   * never closed — but perilune falls at ~4.0 d and half a day of climbing samples follow it. That
   * is exactly why the criterion is "the minimum is the last sample of the arc" and not "the arc
   * came back out".
   */
  @Test
  void flyby_arcNotClosedButClosestApproachPassed_true() {
    List<MissionEphemerisPoint> points = new ArrayList<>();
    AbsoluteDate t = AbsoluteDate.J2000_EPOCH;
    TrajectoryArc earth = TrajectoryArc.earth();
    TrajectoryArc moon = TrajectoryArc.forBody(SolarSystemBody.MOON);
    points.add(coastPoint(t, 200_000.0, earth));
    points.add(coastPoint(t.shiftedBy(60), 320_000_000.0, earth));
    points.add(coastPoint(t.shiftedBy(120), LUNAR_SPHERE_ALTITUDE, moon));
    points.add(coastPoint(t.shiftedBy(180), PERILUNE, moon));
    points.add(coastPoint(t.shiftedBy(240), 12_000_000.0, moon));

    assertTrue(
        ObjectiveEvaluator.met(
            new MissionEphemeris(points),
            new FlybyObjective(SolarSystemBody.MOON, 100_000.0, BAND),
            TOL),
        "the lunar demo stops inside the sphere and must keep passing");
  }
}
