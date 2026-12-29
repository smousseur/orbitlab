package com.smousseur.orbitlab.simulation.mission.statistics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.gravity.GravitationalContext;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemeris;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemerisPoint;
import com.smousseur.orbitlab.simulation.mission.ephemeris.TrajectoryArc;
import com.smousseur.orbitlab.simulation.mission.vehicle.LaunchVehicle;
import com.smousseur.orbitlab.simulation.mission.vehicle.PropulsionSystem;
import com.smousseur.orbitlab.simulation.mission.vehicle.StagingPlan;
import com.smousseur.orbitlab.simulation.mission.vehicle.Vehicle;
import com.smousseur.orbitlab.simulation.mission.vehicle.VehicleStack;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.stage.StageRole;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.ToDoubleFunction;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.orekit.models.earth.atmosphere.Atmosphere;
import org.orekit.models.earth.atmosphere.SimpleExponentialAtmosphere;
import org.orekit.time.AbsoluteDate;
import org.orekit.utils.Constants;

/**
 * The curves of an ascent, on a flight worked out by hand: 10 kg/s at 300 s for 20 s, a separation,
 * then an upper stage that burns 2 kg/s at 400 s and cuts off 0.7 of the way through its last step.
 */
class AscentCurvesTest {

  private static final double G0 = 9.80665;

  private static final Vehicle STACK =
      new VehicleStack(
          List.of(stage(1_000.0, 4_000.0, 300.0, 10.0), stage(200.0, 800.0, 400.0, 2.0)),
          new StagingPlan(List.of(StageRole.CORE, StageRole.UPPER), null));

  private static AbsoluteDate epoch;
  private static Atmosphere air;

  @BeforeAll
  static void init() {
    OrekitService.get().initialize();
    epoch = AbsoluteDate.J2000_EPOCH;
    air =
        new SimpleExponentialAtmosphere(GravitationalContext.earth().shape(), 1.225, 0.0, 8_000.0);
  }

  @Test
  void theCurvesPeakAtTheFiguresOfTheFlight() {
    FlightStatistics flight = FlightStatistics.of(climb(2.0), STACK, air);
    AscentCurves curves = AscentCurves.of(climb(2.0), STACK, air).orElseThrow();

    FlightBurn hardest = flight.hardestBurn().orElseThrow();
    AscentCurves.Sample load = highest(curves, AscentCurves.Sample::loadFactor);
    assertEquals(hardest.peakLoadFactor(), load.loadFactor());
    assertEquals(hardest.peakSeconds(), load.seconds());

    double thrust = flight.burns().stream().mapToDouble(FlightBurn::thrust).max().orElseThrow();
    assertEquals(thrust, highest(curves, AscentCurves.Sample::thrust).thrust());

    AscentCurves.Sample pressure = highest(curves, AscentCurves.Sample::dynamicPressure);
    assertTrue(curves.hasDynamicPressure());
    assertEquals(flight.ascent().peakDynamicPressure(), pressure.dynamicPressure());
    assertEquals(flight.ascent().peakPressureSeconds(), pressure.seconds());
  }

  @Test
  void theFirstLoadFactorIsTheThrustToWeightAtLiftoff() {
    FlightStatistics flight = FlightStatistics.of(climb(2.0), STACK, air);
    AscentCurves curves = AscentCurves.of(climb(2.0), STACK, air).orElseThrow();

    assertEquals(0.0, curves.samples().getFirst().seconds());
    assertEquals(flight.ascent().thrustToWeight(), curves.samples().getFirst().loadFactor());
  }

  @Test
  void theThrustDropsStraightDownAtCutoffAndStaysThere() {
    List<AscentCurves.Sample> samples =
        AscentCurves.of(climb(2.0), STACK, null).orElseThrow().samples();

    List<AscentCurves.Sample> atCutoff =
        samples.stream().filter(s -> Math.abs(s.seconds() - 20.0) < 1e-9).toList();
    assertEquals(2, atCutoff.size());
    assertEquals(3_000.0 * G0, atCutoff.getFirst().thrust(), 1e-6);
    assertEquals(0.0, atCutoff.getLast().thrust());
    assertEquals(0.0, atCutoff.getLast().loadFactor());

    double end = 38.4;
    AscentCurves.Sample last = samples.stream().filter(s -> s.thrust() > 0.0).toList().getLast();
    assertEquals(end, last.seconds(), 1e-6);
    assertEquals(4_000.0, last.groundSpeed(), 1.0, "between two samples of the flight");
    assertTrue(
        samples.stream().filter(s -> s.seconds() > end + 1e-6).allMatch(s -> s.thrust() == 0.0));
  }

  /**
   * The boosters leave over one millisecond, which the model spends with the engines off. The
   * cutoff before and the ignition after both fall inside a step of the flight.
   */
  @Test
  void aSeparationUnderThrustDoesNotDrawAnEngineCut() {
    List<MissionEphemerisPoint> points = new ArrayList<>(climb(0.005).allPoints());
    points.set(3, sample(20.002, "S1", true, 5_799.99, 4_000.0, 400.0));
    points.set(4, sample(20.002, "Separation", false, 1_000, 4_000.0, 400.0));
    points.set(5, sample(20.003, "Separation", false, 1_000, 4_000.0, 400.0));
    points.add(6, sample(20.003, "S2", true, 1_000, 4_000.0, 400.0));
    points.add(7, sample(20.005, "S2", true, 999.998, 4_000.0, 400.0));
    MissionEphemeris flight = new MissionEphemeris(points);

    List<FlightBurn> burns = FlightStatistics.of(flight, STACK, null).burns();
    assertEquals(20.001, burns.getFirst().endSeconds(), 1e-5);
    assertEquals(20.004, burns.getLast().startSeconds(), 1e-5);

    List<AscentCurves.Sample> samples =
        AscentCurves.of(flight, STACK, null).orElseThrow().samples();
    assertEquals(
        List.of(), samples.stream().filter(s -> s.seconds() < 38.0 && s.thrust() == 0.0).toList());
  }

  @Test
  void theCurvesGoOnForAMinuteAfterTheAscent() {
    double end = FlightStatistics.of(climb(2.0), STACK, null).ascent().endSeconds();
    List<AscentCurves.Sample> samples =
        AscentCurves.of(climb(2.0), STACK, null).orElseThrow().samples();

    assertEquals(end + 60.0, samples.getLast().seconds(), 1e-9);
    assertEquals(160_000.0, samples.getLast().altitude(), 1.0, "60 s of the 240 it climbs in");
  }

  @Test
  void aFlightThatEndsSoonerStopsTheCurvesWithIt() {
    MissionEphemeris whole = climb(2.0);
    MissionEphemeris cut =
        new MissionEphemeris(whole.allPoints().subList(0, whole.allPoints().size() - 1));

    List<AscentCurves.Sample> samples = AscentCurves.of(cut, STACK, null).orElseThrow().samples();

    assertEquals(40.0, samples.getLast().seconds(), 1e-9);
  }

  @Test
  void aFlightWithoutAnAtmosphereHasNoPressure() {
    assertFalse(AscentCurves.of(climb(2.0), STACK, null).orElseThrow().hasDynamicPressure());
  }

  @Test
  void aFlightWithoutAnAscentHasNoCurves() {
    MissionEphemeris lowerStageOnly = new MissionEphemeris(climb(2.0).allPoints().subList(0, 3));

    assertTrue(AscentCurves.of(lowerStageOnly, STACK, null).isEmpty());
  }

  private static AscentCurves.Sample highest(
      AscentCurves curves, ToDoubleFunction<AscentCurves.Sample> figure) {
    return curves.samples().stream().max(Comparator.comparingDouble(figure)).orElseThrow();
  }

  private static MissionEphemeris climb(double separationSeconds) {
    double ignition = 20.0 + separationSeconds;
    return new MissionEphemeris(
        List.of(
            sample(0, "S1", true, 6_000, 0.0, 0.0),
            sample(10, "S1", true, 5_900, 1_000.0, 200.0),
            sample(20, "S1", true, 5_800, 4_000.0, 400.0),
            sample(20, "Separation", false, 1_000, 4_000.0, 400.0),
            sample(ignition, "Separation", false, 1_000, 5_000.0, 400.0),
            sample(ignition, "S2", true, 1_000, 5_000.0, 400.0),
            sample(30, "S2", true, 1_000 - 2.0 * (30.0 - ignition), 40_000.0, 2_000.0),
            sample(36, "S2", true, 988 - 2.0 * (30.0 - ignition), 80_000.0, 3_400.0),
            sample(38, "S2", true, 984 - 2.0 * (30.0 - ignition), 95_000.0, 3_800.0),
            sample(40, "S2", true, 983.2 - 2.0 * (30.0 - ignition), 100_000.0, 4_800.0),
            sample(40, "Coasting", false, 983.2 - 2.0 * (30.0 - ignition), 100_000.0, 4_800.0),
            sample(280, "Coasting", false, 983.2 - 2.0 * (30.0 - ignition), 340_000.0, 4_800.0)));
  }

  /** A sample above the equator, going straight up while the Earth carries it sideways. */
  private static MissionEphemerisPoint sample(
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

  private static LaunchVehicle stage(double dryMass, double propellant, double isp, double flow) {
    return new LaunchVehicle(dryMass, propellant, new PropulsionSystem(isp, flow * isp * G0));
  }
}
