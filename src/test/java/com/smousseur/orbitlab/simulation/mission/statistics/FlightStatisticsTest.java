package com.smousseur.orbitlab.simulation.mission.statistics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.gravity.GravitationalContext;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemeris;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemerisPoint;
import com.smousseur.orbitlab.simulation.mission.ephemeris.TrajectoryArc;
import com.smousseur.orbitlab.simulation.mission.vehicle.LaunchVehicle;
import com.smousseur.orbitlab.simulation.mission.vehicle.PropulsionSystem;
import com.smousseur.orbitlab.simulation.mission.vehicle.Spacecraft;
import com.smousseur.orbitlab.simulation.mission.vehicle.StagingPlan;
import com.smousseur.orbitlab.simulation.mission.vehicle.Vehicle;
import com.smousseur.orbitlab.simulation.mission.vehicle.VehicleStack;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.ThrottleProgram;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.stage.StageRole;
import java.util.ArrayList;
import java.util.List;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.orekit.frames.FramesFactory;
import org.orekit.models.earth.atmosphere.Atmosphere;
import org.orekit.models.earth.atmosphere.SimpleExponentialAtmosphere;
import org.orekit.time.AbsoluteDate;
import org.orekit.time.TimeScalesFactory;
import org.orekit.utils.Constants;

/**
 * The figures of a flight, on small trajectories worked out by hand.
 *
 * <p>The vehicle is a two-stage stack sized for round mass flows: the lower stage weighs 1 000 kg
 * dry, holds 4 000 kg and burns 10 kg/s at 300 s; the upper one weighs 200 kg dry, holds 800 kg and
 * burns 2 kg/s at 400 s.
 */
class FlightStatisticsTest {

  private static final double G0 = 9.80665;

  private static final Vehicle STACK =
      new VehicleStack(
          List.of(stage(1_000.0, 4_000.0, 300.0, 10.0), stage(200.0, 800.0, 400.0, 2.0)),
          new StagingPlan(List.of(StageRole.CORE, StageRole.UPPER), null));

  private static final Vector3D POSITION = new Vector3D(7_000_000.0, 0.0, 0.0);
  private static final Vector3D VELOCITY = new Vector3D(0.0, 7_500.0, 0.0);

  private static AbsoluteDate epoch;

  @BeforeAll
  static void init() {
    OrekitService.get().initialize();
    epoch = new AbsoluteDate(2026, 1, 1, 12, 0, 0.0, TimeScalesFactory.getUTC());
  }

  @Test
  void aJettisonTakesTheDryStageAndWhatItsTanksStillHold() {
    FlightStatistics flight =
        read(
            at(0, "S1", true, 6_000),
            at(100, "S1", true, 5_000),
            at(100, "Separation", false, 1_000),
            at(102, "Separation", false, 1_000),
            at(102, "S2", true, 1_000),
            at(112, "S2", true, 980),
            at(200, "Coasting", false, 980));

    FlightJettison jettison = flight.jettisons().get(0);
    assertEquals(1, flight.jettisons().size());
    assertEquals(100.0, jettison.seconds(), 1e-9);
    assertEquals(StageRole.CORE, jettison.role());
    assertEquals(4_000.0, jettison.mass(), 1e-9);
    assertEquals(1_000.0, jettison.dryMass(), 1e-9);
    assertEquals(3_000.0, jettison.propellantLeft(), 1e-9);
    assertEquals(0.0, jettison.unaccounted(), 1e-9);

    MassBalance mass = flight.mass();
    assertEquals(6_000.0, mass.liftoff(), 1e-9);
    assertEquals(1_020.0, mass.burnt(), 1e-9);
    assertEquals(4_000.0, mass.dropped(), 1e-9);
    assertEquals(980.0, mass.remaining(), 1e-9);
    assertEquals(0.0, mass.unaccounted(), 1e-9);
  }

  @Test
  void theLoadIsBurntOrDroppedWithItsStageOrStillAboard() {
    FlightStatistics flight =
        read(
            at(0, "S1", true, 6_000),
            at(100, "S1", true, 5_000),
            at(100, "Separation", false, 1_000),
            at(102, "Separation", false, 1_000),
            at(102, "S2", true, 1_000),
            at(112, "S2", true, 980),
            at(200, "Coasting", false, 980));

    assertEquals(4_800.0, flight.propellantLoaded(), 1e-9);
    assertEquals(3_000.0, flight.propellantDropped(), 1e-9);
    assertEquals(780.0, flight.propellantAboard(), 1e-9);
    assertEquals(
        G0 * (300.0 * Math.log(6_000.0 / 5_000.0) + 400.0 * Math.log(1_000.0 / 980.0)),
        flight.deltaV(),
        1e-9);
  }

  @Test
  void aJettisonThatTakesTooMuchSaysByHowMuch() {
    FlightStatistics flight =
        read(
            at(0, "S1", true, 6_000),
            at(100, "S1", true, 5_000),
            at(100, "Separation", false, 900),
            at(102, "Separation", false, 900));

    assertEquals(100.0, flight.jettisons().get(0).unaccounted(), 1e-9);
  }

  @Test
  void massLostWhileNothingFiresIsUnaccounted() {
    FlightStatistics flight =
        read(at(0, "Coasting", false, 6_000), at(60, "Coasting", false, 5_990));

    assertTrue(flight.burns().isEmpty());
    assertEquals(10.0, flight.mass().unaccounted(), 1e-9);
  }

  @Test
  void aPhaseFlownTwiceCountsTwiceAndCarriesItsOwnBurns() {
    FlightStatistics flight =
        read(
            at(0, "Coast", false, 6_000),
            at(60, "Coast", false, 6_000),
            at(60, "Burn", true, 6_000),
            at(70, "Burn", true, 5_900),
            at(70, "Coast", false, 5_900),
            at(100, "Coast", false, 5_900));

    List<FlightPhase> phases = flight.phases();
    assertEquals(
        List.of("Coast", "Burn", "Coast"), phases.stream().map(FlightPhase::name).toList());
    assertEquals(60.0, phases.get(1).startSeconds(), 1e-9);
    assertEquals(10.0, phases.get(1).seconds(), 1e-9);
    assertEquals(100.0, phases.get(1).propellant(), 1e-9);
    assertEquals(300.0 * G0 * Math.log(6_000.0 / 5_900.0), phases.get(1).deltaV(), 1e-9);
    assertEquals(0.0, phases.get(2).deltaV(), 0.0);
    assertEquals(flight.flightSeconds(), phaseSeconds(flight), 1e-9);
  }

  @Test
  void aHoleBetweenTwoPhasesIsMissingFromTheirDurations() {
    FlightStatistics flight =
        read(
            at(0, "First", false, 6_000),
            at(10, "First", false, 6_000),
            at(15, "Second", false, 6_000),
            at(20, "Second", false, 6_000));

    assertEquals(20.0, flight.flightSeconds(), 1e-9);
    assertEquals(15.0, phaseSeconds(flight), 1e-9);
  }

  @Test
  void aTankBurntPastEmptyReadsMoreBurntThanLoaded() {
    FlightStatistics flight =
        read(at(0, "S1", true, 6_000), at(401, "S1", true, 1_990), at(500, "S1", true, 1_990));

    StageTank lower = flight.tank(StageRole.CORE).orElseThrow();
    assertEquals(4_000.0, lower.loaded(), 1e-9);
    assertEquals(4_010.0, lower.burnt(), 1e-9);
    assertEquals(-10.0, lower.left(), 1e-9);
    assertEquals(0.0, flight.tank(StageRole.UPPER).orElseThrow().burnt(), 1e-9);
  }

  /**
   * Boosters at 30 kg/s beside a core at 10 kg/s: over the 100 s it takes to empty the boosters, a
   * quarter of the 4 000 kg burnt comes from the core.
   */
  @Test
  void aParallelBlockSharesWhatItBurns() {
    Vehicle parallel =
        new VehicleStack(
            List.of(
                stage(500.0, 3_000.0, 300.0, 30.0),
                stage(500.0, 4_000.0, 300.0, 10.0),
                stage(200.0, 800.0, 400.0, 2.0)),
            new StagingPlan(
                List.of(StageRole.BOOSTER, StageRole.CORE, StageRole.UPPER),
                new StagingPlan.ParallelBlock(0, false, ThrottleProgram.FULL_THRUST, 3_000.0, 2)));
    FlightStatistics flight =
        FlightStatistics.of(
            new MissionEphemeris(
                List.of(
                    at(0, "Block", true, 9_000),
                    at(100, "Block", true, 5_000),
                    at(100, "Separation", false, 4_500),
                    at(101, "Separation", false, 4_500),
                    at(101, "Core", true, 4_500),
                    at(102, "Core", true, 4_490))),
            parallel,
            null);

    assertEquals(3_000.0, flight.tank(StageRole.BOOSTER).orElseThrow().burnt(), 1e-6);
    assertEquals(1_010.0, flight.tank(StageRole.CORE).orElseThrow().burnt(), 1e-6);
    assertEquals(0.0, flight.jettisons().get(0).unaccounted(), 1e-6);
  }

  @Test
  void aDisposalReserveCountsAsLoaded() {
    PropulsionSystem engine = new PropulsionSystem(300.0, 300.0 * G0);
    Vehicle satellite = new Spacecraft(100.0, 50.0, 40.0, engine, null, 60.0);
    FlightStatistics flight =
        FlightStatistics.of(
            new MissionEphemeris(
                List.of(at(0, "Deorbit burn", true, 200), at(90, "Deorbit burn", true, 110))),
            satellite,
            null);

    StageTank tank = flight.tanks().get(0);
    assertEquals(100.0, tank.loaded(), 1e-9);
    assertEquals(110.0, tank.capacity(), 1e-9);
    assertEquals(90.0, tank.burnt(), 1e-9);
    assertEquals(10.0, tank.left(), 1e-9);
  }

  /**
   * Held at 1 g, the mass falls as an exponential. Read from the mean thrust of a step over the
   * mass at its end, the peak would come out at 1.017 g.
   */
  @Test
  void theLoadFactorOfAStageHeldAtItsLimitReadsAsThatLimit() {
    FlightStatistics flight =
        FlightStatistics.of(
            new MissionEphemeris(
                List.of(
                    at(0, "S1", true, 2_700),
                    at(10, "S1", true, 2_700 * Math.exp(-10.0 / 300.0)),
                    at(20, "S1", true, 2_700 * Math.exp(-20.0 / 300.0)),
                    at(30, "S1", true, 2_700 * Math.exp(-30.0 / 300.0)))),
            limitedToOneG(),
            null);

    assertEquals(1.0, flight.burns().get(0).peakLoadFactor(), 1e-3);
  }

  /**
   * The limit of 1 g is met at 3 000 kg, halfway through the first step. The thrust is then steady
   * for half of it and falls for the other half: its mean is above that of its two ends.
   */
  @Test
  void theLoadFactorIsNotOverstatedInTheStepTheLimitStartsHoldingIn() {
    FlightStatistics flight =
        FlightStatistics.of(
            new MissionEphemeris(
                List.of(
                    at(0, "S1", true, 3_050),
                    at(10, "S1", true, 3_000 * Math.exp(-5.0 / 300.0)),
                    at(20, "S1", true, 3_000 * Math.exp(-15.0 / 300.0)))),
            limitedToOneG(),
            null);

    assertEquals(1.0, flight.burns().get(0).peakLoadFactor(), 1e-9);
  }

  /** The engine ignites at 0.4 of its first step and cuts off at 0.7 of its last one. */
  @Test
  void theLoadFactorPeaksAtCutoffAtTheThrustOfTheEngine() {
    FlightStatistics flight =
        read(
            at(0, "Transfer", true, 6_000),
            at(1, "Transfer", true, 6_000),
            at(2, "Transfer", true, 5_996),
            at(3, "Transfer", true, 5_986),
            at(4, "Transfer", true, 5_976),
            at(5, "Transfer", true, 5_969),
            at(6, "Transfer", true, 5_969));

    FlightBurn burn = flight.hardestBurn().orElseThrow();
    assertEquals(1.6, burn.startSeconds(), 1e-9);
    assertEquals(4.7, burn.endSeconds(), 1e-9);
    assertEquals(31.0, burn.propellant(), 1e-9);
    assertEquals(3_000.0 * G0, burn.thrust(), 1e-6);
    assertEquals(3_000.0 / 5_969.0, burn.peakLoadFactor(), 1e-9);
    assertEquals(4.7, burn.peakSeconds(), 1e-9);
    assertEquals(3.1, flight.burnSeconds(StageRole.CORE), 1e-9);
  }

  /**
   * Straight up, at 0, 200, 400 then 2 600 m/s over the ground: gravity takes g for the whole 30 s.
   * The climb ends at 19 km, and going on to the reference altitude would cost it more speed: that
   * goes to gravity too, and drag and steering are left alone.
   */
  @Test
  void theAscentCountsItsLossesOverTheGround() {
    AscentStatistics ascent = climb(null).ascent();

    double mu = GravitationalContext.earth().mu();
    double radius = Constants.WGS84_EARTH_EQUATORIAL_RADIUS;
    double gravity = 0.0;
    for (double altitude : new double[] {0.0, 1_000.0, 4_000.0}) {
      gravity += 10.0 * mu / Math.pow(radius + altitude, 2);
    }
    double delivered =
        300.0 * G0 * Math.log(6_000.0 / 5_800.0) + 400.0 * G0 * Math.log(1_000.0 / 980.0);

    double end = radius + 19_000.0;
    double inertial = Math.hypot(2_600.0, Constants.WGS84_EARTH_ANGULAR_VELOCITY * end);
    double climbing =
        inertial
            - Math.sqrt(inertial * inertial + 2.0 * mu * (1.0 / (radius + 175_000.0) - 1.0 / end));

    assertEquals(0.5, ascent.thrustToWeight(), 1e-9);
    assertEquals(30.0, ascent.endSeconds(), 1e-9);
    assertEquals(19_000.0, ascent.endAltitude(), 1e-9);
    assertEquals(2_600.0, ascent.endGroundSpeed(), 1e-6);
    assertEquals(delivered, ascent.deltaV(), 1e-9);
    assertTrue(ascent.hasLosses());
    assertEquals(gravity + climbing, ascent.gravityLoss(), 1e-3);
    assertEquals(delivered - 2_600.0 + climbing, ascent.totalLoss(), 1e-6);
    assertEquals(delivered - 2_600.0 - gravity, ascent.dragAndSteeringLoss(), 1e-3);
    assertEquals(20.0, ascent.soundBarrierSeconds(), 1e-9);
    assertFalse(ascent.hasDynamicPressure());
  }

  @Test
  void anAscentEndingAtTheReferenceAltitudeLosesWhatItsSpeedLacks() {
    AscentStatistics ascent = insertion(175_000.0, 7_800.0).ascent();

    assertEquals(ascent.deltaV() - ascent.endGroundSpeed(), ascent.totalLoss(), 1e-6);
  }

  /**
   * A circular orbit at 500 km flies at 7 612.6 m/s and would reach 175 km at 7 981.2 m/s: these
   * 368.6 m/s were spent on height, and are no loss.
   */
  @Test
  void theHeightGainedAboveTheReferenceAltitudeIsNotALoss() {
    AscentStatistics ascent = insertion(500_000.0, 7_612.6).ascent();

    assertEquals(ascent.deltaV() - ascent.endGroundSpeed() - 368.6, ascent.totalLoss(), 0.1);
  }

  @Test
  void anAscentTooSlowToReachTheReferenceAltitudeTellsNoLoss() {
    AscentStatistics ascent = insertion(19_000.0, 1_500.0).ascent();

    assertFalse(ascent.hasLosses());
    assertTrue(Double.isNaN(ascent.totalLoss()));
  }

  @Test
  void theDynamicPressurePeaksWhereSpeedOutweighsThinnerAir() {
    Atmosphere air =
        new SimpleExponentialAtmosphere(GravitationalContext.earth().shape(), 1.225, 0.0, 8_000.0);

    AscentStatistics ascent = climb(air).ascent();

    double expected = 0.5 * 1.225 * Math.exp(-0.5) * 400.0 * 400.0;
    assertEquals(expected, ascent.peakDynamicPressure(), 0.01 * expected);
    assertEquals(20.0, ascent.peakPressureSeconds(), 1e-9);
    assertEquals(4_000.0, ascent.peakPressureAltitude(), 1e-9);
  }

  @Test
  void aFlightWithoutAnUpperStageBurnHasNoAscent() {
    assertFalse(read(at(0, "S1", true, 6_000), at(1, "S1", true, 5_990)).hasAscent());
  }

  /**
   * Two revolutions at 550 km, a deorbit burn, then the fall down to the ground, which is on no
   * orbit.
   */
  @Test
  void theFinalOrbitIsTheOneFlownBeforeTheDisposal() {
    double radius = Constants.WGS84_EARTH_EQUATORIAL_RADIUS + 550_000.0;
    double period = circularPeriod(radius);
    List<MissionEphemerisPoint> points = new ArrayList<>();
    int steps = 200;
    for (int i = 0; i <= steps; i++) {
      double angle = 4.0 * Math.PI * i / steps;
      points.add(circling(radius, angle, 2.0 * period * i / steps, "Coasting", false, 6_000));
    }
    double ignition = 2.0 * period;
    points.add(circling(radius, 0.0, ignition, "Deorbit burn", true, 6_000));
    points.add(at(ignition + 10.0, "Deorbit burn", true, 5_900));
    points.add(at(ignition + 10.0, "Reentry", false, 5_900));
    points.add(
        new MissionEphemerisPoint(
            epoch.shiftedBy(ignition + 2_500.0),
            new Vector3D(Constants.WGS84_EARTH_EQUATORIAL_RADIUS, 0.0, 0.0),
            new Vector3D(0.0, 470.0, 0.0),
            "Reentry",
            false,
            5_900.0,
            0.0,
            TrajectoryArc.earth()));

    FlownOrbit orbit = FlightStatistics.of(new MissionEphemeris(points), STACK, null).finalOrbit();

    assertEquals(SolarSystemBody.EARTH, orbit.body());
    assertEquals(period, orbit.seconds(), 1e-3);
    assertEquals(0.0, orbit.startSeconds(), 1e-9);
    assertEquals(550_000.0, orbit.lowestHeight(), 1e-3);
    assertEquals(550_000.0, orbit.highestHeight(), 1e-3);
    assertEquals(550_000.0, orbit.lowestAltitude(), 1.0);
    assertEquals(570_000.0, orbit.highestAltitude(), 1.0);
  }

  /** A burn onto 550 km, one revolution there, then one 10 km lower, as the air would have it. */
  @Test
  void theFinalOrbitIsTheFirstRevolutionAfterTheLastBurn() {
    double radius = Constants.WGS84_EARTH_EQUATORIAL_RADIUS + 550_000.0;
    double period = circularPeriod(radius);
    List<MissionEphemerisPoint> points = new ArrayList<>();
    points.add(at(0, "Trim", true, 6_000));
    points.add(circling(radius, 0.0, 10.0, "Trim", true, 5_900));
    int steps = 200;
    for (int i = 0; i <= steps; i++) {
      double flown = i <= steps / 2 ? radius : radius - 10_000.0;
      double angle = 4.0 * Math.PI * i / steps;
      points.add(circling(flown, angle, 10.0 + 2.0 * period * i / steps, "Coasting", false, 5_900));
    }

    FlownOrbit orbit = FlightStatistics.of(new MissionEphemeris(points), STACK, null).finalOrbit();

    assertEquals(10.0, orbit.startSeconds(), 1e-9);
    assertEquals(period, orbit.seconds(), 1e-3);
    assertEquals(550_000.0, orbit.lowestHeight(), 1e-3);
    assertEquals(550_000.0, orbit.highestHeight(), 1e-3);
  }

  @Test
  void aFlightShorterThanARevolutionHasNoFinalOrbit() {
    FlightStatistics flight =
        read(at(0, "Coasting", false, 6_000), at(600, "Coasting", false, 6_000));

    assertFalse(flight.hasFinalOrbit());
    assertFalse(flight.hasClosestApproach());
  }

  /**
   * The plane tilts by 0.4° halfway through the revolution, whose first half is sampled ten times
   * more finely than the second.
   */
  @Test
  void theInclinationOfTheFinalOrbitIsItsMeanOverTime() {
    FlownOrbit orbit = tiltingHalfway(51.4, 51.8, 30.0, 30.0).finalOrbit();

    assertEquals(51.6, orbit.inclinationDeg(), 1e-9);
  }

  @Test
  void theNodeOfTheFinalOrbitIsAveragedAcrossTheZeroOfItsAngle() {
    FlownOrbit orbit = tiltingHalfway(51.6, 51.6, 350.0, 4.0).finalOrbit();

    assertEquals(357.0, orbit.raanDeg(), 1e-9);
  }

  @Test
  void aClosedOrbitLeftBeforeAFullRevolutionIsCut() {
    FlightStatistics flight =
        read(at(0, "Coasting", false, 6_000), at(600, "Coasting", false, 6_000));

    assertTrue(flight.cutsOrbitAround(SolarSystemBody.EARTH));
    assertFalse(flight.cutsOrbitAround(SolarSystemBody.MOON));
  }

  @Test
  void aTrajectoryThatMeetsTheGroundCutsNoOrbit() {
    FlightStatistics flight = read(falling(0), falling(600));

    assertFalse(flight.hasFinalOrbit());
    assertFalse(flight.cutsOrbitAround(SolarSystemBody.EARTH));
  }

  @Test
  void aFullRevolutionCutsNoOrbit() {
    assertFalse(tiltingHalfway(51.6, 51.6, 30.0, 30.0).cutsOrbitAround(SolarSystemBody.EARTH));
  }

  @Test
  void aFlightThatLeavesForAnotherBodyCutsNoOrbit() {
    TrajectoryArc moon = new TrajectoryArc(SolarSystemBody.MOON, FramesFactory.getGCRF());
    MissionEphemerisPoint near = at(600, "Coasting", false, 6_000);
    FlightStatistics flight =
        read(
            at(0, "Coasting", false, 6_000),
            new MissionEphemerisPoint(
                near.time(),
                near.position(),
                near.velocity(),
                near.stageName(),
                near.propulsive(),
                near.mass(),
                near.altitudeMeters(),
                moon));

    assertFalse(flight.cutsOrbitAround(SolarSystemBody.EARTH));
  }

  /** Two revolutions at 300 km, a burn, then a tenth of one at 550 km. */
  @Test
  void aCutOrbitIsNotReplacedByTheParkingOneFlownBeforeIt() {
    double parking = Constants.WGS84_EARTH_EQUATORIAL_RADIUS + 300_000.0;
    double radius = Constants.WGS84_EARTH_EQUATORIAL_RADIUS + 550_000.0;
    double ignition = 2.0 * circularPeriod(parking);
    double cutoff = ignition + 10.0;
    double end = cutoff + 0.1 * circularPeriod(radius);
    FlightStatistics flight =
        read(
            circling(parking, 0.0, 0.0, "Parking", false, 6_000),
            circling(parking, 0.0, ignition, "Transfer", true, 6_000),
            circling(radius, 0.0, cutoff, "Coasting", false, 5_900),
            circling(radius, 0.2 * Math.PI, end, "Coasting", false, 5_900));

    assertFalse(flight.hasFinalOrbit());
    assertTrue(flight.cutsOrbitAround(SolarSystemBody.EARTH));
  }

  @Test
  void anOrbitCutByItsDisposalIsCut() {
    double radius = Constants.WGS84_EARTH_EQUATORIAL_RADIUS + 550_000.0;
    double ignition = 0.4 * circularPeriod(radius);
    FlightStatistics flight =
        read(
            circling(radius, 0.0, 0.0, "Coasting", false, 6_000),
            circling(radius, 0.8 * Math.PI, ignition, "Deorbit burn", true, 6_000),
            falling(ignition + 10.0),
            falling(ignition + 600.0));

    assertFalse(flight.hasFinalOrbit());
    assertTrue(flight.cutsOrbitAround(SolarSystemBody.EARTH));
  }

  @Test
  void theFlightEndsAtTheAltitudeOfItsLastSample() {
    assertEquals(45_000.0, climb(null).endAltitude(), 1e-9);
  }

  /** A straight pass, whose lowest point falls between two samples taken 60 s apart. */
  @Test
  void theClosestApproachIsFoundBetweenTwoSamples() {
    TrajectoryArc moon = new TrajectoryArc(SolarSystemBody.MOON, FramesFactory.getGCRF());
    double surface = GravitationalContext.moon().equatorialRadius();
    double lowest = surface + 100_000.0;
    double speed = 2_400.0;
    List<MissionEphemerisPoint> points = new ArrayList<>();
    points.add(at(0, "Coasting", false, 1_000));
    points.add(at(30, "Coasting", false, 1_000));
    for (double t : new double[] {-90.0, -30.0, 30.0, 90.0}) {
      Vector3D position = new Vector3D(lowest, speed * t, 0.0);
      points.add(
          new MissionEphemerisPoint(
              epoch.shiftedBy(150.0 + t),
              position,
              new Vector3D(0.0, speed, 0.0),
              "Coasting",
              false,
              1_000.0,
              position.getNorm() - surface,
              moon));
    }

    ClosestApproach approach =
        FlightStatistics.of(new MissionEphemeris(points), STACK, null).closestApproach();

    assertEquals(SolarSystemBody.MOON, approach.body());
    assertEquals(150.0, approach.seconds(), 1e-6);
    assertEquals(100_000.0, approach.altitude(), 1e-3);
  }

  /** One revolution at 550 km, on one plane for its first half and on another for the second. */
  private static FlightStatistics tiltingHalfway(
      double firstInclination, double secondInclination, double firstNode, double secondNode) {
    double radius = Constants.WGS84_EARTH_EQUATORIAL_RADIUS + 550_000.0;
    double period = circularPeriod(radius);
    List<MissionEphemerisPoint> points = new ArrayList<>();
    for (int i = 0; i < 100; i++) {
      points.add(onPlane(firstInclination, firstNode, radius, 0.5 * period * i / 100));
    }
    for (int i = 0; i <= 10; i++) {
      points.add(
          onPlane(secondInclination, secondNode, radius, 0.5 * period + 0.51 * period * i / 10));
    }
    return FlightStatistics.of(new MissionEphemeris(points), STACK, null);
  }

  /** A sample of a circular orbit, from the angles of its plane. */
  private static MissionEphemerisPoint onPlane(
      double inclinationDeg, double nodeDeg, double radius, double seconds) {
    double inclination = Math.toRadians(inclinationDeg);
    double node = Math.toRadians(nodeDeg);
    double angle = 2.0 * Math.PI * seconds / circularPeriod(radius);
    double speed = Math.sqrt(GravitationalContext.earth().mu() / radius);
    Vector3D ascending = new Vector3D(Math.cos(node), Math.sin(node), 0.0);
    Vector3D ahead =
        new Vector3D(
            -Math.sin(node) * Math.cos(inclination),
            Math.cos(node) * Math.cos(inclination),
            Math.sin(inclination));
    return new MissionEphemerisPoint(
        epoch.shiftedBy(seconds),
        new Vector3D(radius * Math.cos(angle), ascending, radius * Math.sin(angle), ahead),
        new Vector3D(-speed * Math.sin(angle), ascending, speed * Math.cos(angle), ahead),
        "Coasting",
        false,
        6_000.0,
        550_000.0,
        TrajectoryArc.earth());
  }

  /** A sample too slow to stay above the ground. */
  private static MissionEphemerisPoint falling(double seconds) {
    return new MissionEphemerisPoint(
        epoch.shiftedBy(seconds),
        POSITION,
        new Vector3D(0.0, 5_000.0, 0.0),
        "Reentry",
        false,
        5_900.0,
        400_000.0,
        TrajectoryArc.earth());
  }

  private static FlightStatistics climb(Atmosphere atmosphere) {
    return FlightStatistics.of(
        new MissionEphemeris(
            List.of(
                climbing(0, "S1", true, 6_000, 0.0, 0.0),
                climbing(10, "S1", true, 5_900, 1_000.0, 200.0),
                climbing(20, "S1", true, 5_800, 4_000.0, 400.0),
                climbing(20, "Separation", false, 1_000, 4_000.0, 400.0),
                climbing(20, "S2", true, 1_000, 4_000.0, 400.0),
                climbing(30, "S2", true, 980, 19_000.0, 2_600.0),
                climbing(40, "Coasting", false, 980, 45_000.0, 2_600.0))),
        STACK,
        atmosphere);
  }

  /** An ascent whose upper stage cuts off flying level at the given height and inertial speed. */
  private static FlightStatistics insertion(double altitude, double speed) {
    MissionEphemerisPoint cutoff =
        new MissionEphemerisPoint(
            epoch.shiftedBy(30),
            new Vector3D(Constants.WGS84_EARTH_EQUATORIAL_RADIUS + altitude, 0.0, 0.0),
            new Vector3D(0.0, speed, 0.0),
            "S2",
            true,
            980.0,
            altitude,
            TrajectoryArc.earth());
    return read(
        at(0, "S1", true, 6_000),
        at(20, "S1", true, 5_800),
        at(20, "Separation", false, 1_000),
        at(20, "S2", true, 1_000),
        cutoff,
        at(40, "Coasting", false, 980));
  }

  /** A sample above the equator, going straight up while the Earth carries it sideways. */
  private static MissionEphemerisPoint climbing(
      double seconds, String stage, boolean propulsive, double mass, double altitude, double up) {
    double radius = Constants.WGS84_EARTH_EQUATORIAL_RADIUS + altitude;
    return new MissionEphemerisPoint(
        epoch.shiftedBy(seconds),
        new Vector3D(radius, 0.0, 0.0),
        new Vector3D(up, Constants.WGS84_EARTH_ANGULAR_VELOCITY * radius, 0.0),
        stage,
        propulsive,
        mass,
        altitude,
        TrajectoryArc.earth());
  }

  /** A sample of a circular orbit whose altitude above the ground swings by 20 km. */
  private static MissionEphemerisPoint circling(
      double radius, double angle, double seconds, String stage, boolean propulsive, double mass) {
    double speed = Math.sqrt(GravitationalContext.earth().mu() / radius);
    double height = radius - Constants.WGS84_EARTH_EQUATORIAL_RADIUS;
    return new MissionEphemerisPoint(
        epoch.shiftedBy(seconds),
        new Vector3D(radius * Math.cos(angle), 0.0, radius * Math.sin(angle)),
        new Vector3D(-speed * Math.sin(angle), 0.0, speed * Math.cos(angle)),
        stage,
        propulsive,
        mass,
        height + 20_000.0 * Math.pow(Math.sin(angle), 2),
        TrajectoryArc.earth());
  }

  private static double circularPeriod(double radius) {
    return 2.0 * Math.PI * Math.sqrt(Math.pow(radius, 3) / GravitationalContext.earth().mu());
  }

  /** The stack of the other tests, its lower stage throttled to stay under 1 g. */
  private static Vehicle limitedToOneG() {
    return new VehicleStack(
        ((VehicleStack) STACK).vehicles(),
        new StagingPlan(
            STACK.stagingPlan().roles(), null, new ThrottleProgram(1.0, 0.0, 0.0, 1.0)));
  }

  private static double phaseSeconds(FlightStatistics flight) {
    return flight.phases().stream().mapToDouble(FlightPhase::seconds).sum();
  }

  private static LaunchVehicle stage(double dryMass, double propellant, double isp, double flow) {
    return new LaunchVehicle(dryMass, propellant, new PropulsionSystem(isp, flow * isp * G0));
  }

  private static FlightStatistics read(MissionEphemerisPoint... points) {
    return FlightStatistics.of(new MissionEphemeris(List.of(points)), STACK, null);
  }

  private static MissionEphemerisPoint at(
      double seconds, String stage, boolean propulsive, double mass) {
    return new MissionEphemerisPoint(
        epoch.shiftedBy(seconds),
        POSITION,
        VELOCITY,
        stage,
        propulsive,
        mass,
        400_000.0,
        TrajectoryArc.earth());
  }
}
