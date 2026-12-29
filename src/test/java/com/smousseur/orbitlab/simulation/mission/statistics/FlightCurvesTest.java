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
import com.smousseur.orbitlab.simulation.mission.statistics.FlightCurves.Run;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightCurves.Sample;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightCurves.Stay;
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
import org.hipparchus.CalculusFieldElement;
import org.hipparchus.geometry.euclidean.threed.FieldVector3D;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.orekit.frames.Frame;
import org.orekit.frames.FramesFactory;
import org.orekit.models.earth.atmosphere.Atmosphere;
import org.orekit.models.earth.atmosphere.SimpleExponentialAtmosphere;
import org.orekit.time.AbsoluteDate;
import org.orekit.time.FieldAbsoluteDate;
import org.orekit.utils.Constants;

/**
 * The curves of a flight worked out by hand: 10 kg/s at 300 s for 20 s, a separation, then an upper
 * stage that burns 2 kg/s at 400 s and cuts off 0.7 of the way through its last step.
 */
class FlightCurvesTest {

  private static final double G0 = 9.80665;
  private static final double CUTOFF = 38.4;

  private static final Vehicle STACK =
      new VehicleStack(
          List.of(stage(1_000.0, 4_000.0, 300.0, 10.0), stage(200.0, 800.0, 400.0, 2.0)),
          new StagingPlan(List.of(StageRole.CORE, StageRole.UPPER), null));

  private static final List<ToDoubleFunction<Sample>> FIGURES =
      List.of(
          Sample::altitude,
          Sample::height,
          Sample::speed,
          Sample::groundSpeed,
          Sample::thrust,
          Sample::loadFactor);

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
    FlightCurves curves = FlightCurves.of(climb(2.0), STACK, air);

    FlightBurn hardest = flight.hardestBurn().orElseThrow();
    Sample load = highest(curves, Sample::loadFactor);
    assertEquals(hardest.peakLoadFactor(), load.loadFactor());
    assertEquals(hardest.peakSeconds(), load.seconds());

    double thrust = flight.burns().stream().mapToDouble(FlightBurn::thrust).max().orElseThrow();
    assertEquals(thrust, highest(curves, Sample::thrust).thrust());

    Sample pressure = highest(curves, Sample::dynamicPressure);
    assertTrue(curves.hasDynamicPressure());
    assertEquals(flight.ascent().peakDynamicPressure(), pressure.dynamicPressure());
    assertEquals(flight.ascent().peakPressureSeconds(), pressure.seconds());
  }

  @Test
  void theFirstLoadFactorIsTheThrustToWeightAtLiftoff() {
    FlightStatistics flight = FlightStatistics.of(climb(2.0), STACK, air);
    FlightCurves curves = FlightCurves.of(climb(2.0), STACK, air);

    assertEquals(0.0, curves.samples().getFirst().seconds());
    assertEquals(flight.ascent().thrustToWeight(), curves.samples().getFirst().loadFactor());
  }

  @Test
  void theThrustDropsStraightDownAtCutoffAndStaysThere() {
    List<Sample> samples = FlightCurves.of(climb(2.0), STACK, null).samples();

    List<Sample> atCutoff =
        samples.stream().filter(s -> Math.abs(s.seconds() - 20.0) < 1e-9).toList();
    assertEquals(2, atCutoff.size());
    assertEquals(3_000.0 * G0, atCutoff.getFirst().thrust(), 1e-6);
    assertEquals(0.0, atCutoff.getLast().thrust());
    assertEquals(0.0, atCutoff.getLast().loadFactor());

    Sample last = samples.stream().filter(s -> s.thrust() > 0.0).toList().getLast();
    assertEquals(CUTOFF, last.seconds(), 1e-6);
    assertEquals(4_000.0, last.groundSpeed(), 1.0, "between two samples of the flight");
    assertTrue(
        samples.stream().filter(s -> s.seconds() > CUTOFF + 1e-6).allMatch(s -> s.thrust() == 0.0));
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

    List<Sample> samples = FlightCurves.of(flight, STACK, null).samples();
    assertEquals(
        List.of(), samples.stream().filter(s -> s.seconds() < 38.0 && s.thrust() == 0.0).toList());
  }

  @Test
  void aRunIsOneBurnOrOneCoast() {
    List<Run> runs = FlightCurves.of(climb(2.0), STACK, null).runs();

    assertEquals(4, runs.size());
    assertRun(0.0, 20.0, true, runs.get(0));
    assertRun(20.0, 22.0, false, runs.get(1));
    assertRun(22.0, CUTOFF, true, runs.get(2));
    assertRun(CUTOFF, 280.0, false, runs.get(3));
  }

  /** The verdict counts from the radius of the equator, which over a pole is above the ground. */
  @Test
  void theHeightIsCountedFromTheRadiusOfTheEquator() {
    double radius = 6_800_000.0;
    MissionEphemeris overThePole =
        new MissionEphemeris(
            List.of(
                overThePole(0.0, radius, 443_247.0), overThePole(60.0, radius + 10.0, 443_257.0)));

    Sample first = FlightCurves.of(overThePole, STACK, null).samples().getFirst();

    assertEquals(443_247.0, first.altitude());
    assertEquals(radius - Constants.WGS84_EARTH_EQUATORIAL_RADIUS, first.height(), 1e-6);
  }

  @Test
  void aPartOfTheFlightStartsAndEndsWhereItIsAsked() {
    FlightCurves part = FlightCurves.of(climb(2.0), STACK, null).between(5.0, CUTOFF + 60.0);

    assertEquals(5.0, part.samples().getFirst().seconds());
    assertEquals(500.0, part.samples().getFirst().altitude(), 1e-6, "half of the first step");
    assertEquals(3_000.0 * G0, part.samples().getFirst().thrust(), 1e-6);
    assertEquals(CUTOFF + 60.0, part.samples().getLast().seconds());
    assertEquals(158_400.0, part.samples().getLast().altitude(), 1.0, "58.4 s of the last 240");
  }

  /**
   * The end of a burn is the sum of its start and its length, which rounding puts a hair before its
   * cutoff: one point of its thrust would set the scale of a chart that starts there.
   */
  @Test
  void aPartThatStartsAtACutoffHoldsNothingOfTheBurn() {
    FlightCurves part =
        FlightCurves.of(climb(2.0), STACK, null).between(Math.nextDown(20.0), 1e-9 + 22.0);

    assertEquals(1, part.runs().size());
    assertTrue(part.samples().stream().allMatch(sample -> sample.thrust() == 0.0));
  }

  /** A trim can last less than a millisecond, and its row still leads to its curves. */
  @Test
  void aBurnShorterThanTheRoundingOfAnEdgeIsNotLost() {
    Sample ignition = new Sample(10.0, 400e3, 400e3, 7_600.0, 7_100.0, 981e3, 1.5, 0.0);
    Sample cutoff = new Sample(10.0005, 400e3, 400e3, 7_600.0, 7_100.0, 981e3, 1.6, 0.0);
    FlightCurves flight =
        new FlightCurves(List.of(new Run(SolarSystemBody.EARTH, List.of(ignition, cutoff))));

    assertEquals(List.of(ignition, cutoff), flight.between(0.0, 20.0).samples());
    assertEquals(List.of(), flight.between(10.0001, 20.0).samples());
  }

  @Test
  void aFlightThatEndsSoonerStopsThePartWithIt() {
    MissionEphemeris whole = climb(2.0);
    MissionEphemeris cut =
        new MissionEphemeris(whole.allPoints().subList(0, whole.allPoints().size() - 1));

    List<Sample> samples = FlightCurves.of(cut, STACK, null).between(0.0, 100.0).samples();

    assertEquals(40.0, samples.getLast().seconds(), 1e-9);
  }

  @Test
  void aFlightWithoutAnAtmosphereHasNoPressure() {
    assertFalse(FlightCurves.of(climb(2.0), STACK, null).hasDynamicPressure());
  }

  @Test
  void thinnedCurvesStayWithinAThousandthOfTheRangeOfEachRun() {
    FlightCurves whole = FlightCurves.of(climbAndLongCoast(), STACK, null);
    FlightCurves thinned = whole.thinned();

    assertTrue(
        thinned.samples().size() < whole.samples().size() / 10,
        () -> thinned.samples().size() + " of " + whole.samples().size());
    assertEquals(whole.runs().size(), thinned.runs().size());
    for (int i = 0; i < whole.runs().size(); i++) {
      List<Sample> every = whole.runs().get(i).samples();
      List<Sample> kept = thinned.runs().get(i).samples();
      for (ToDoubleFunction<Sample> figure : FIGURES) {
        double highest = every.stream().mapToDouble(figure).max().orElseThrow();
        double lowest = every.stream().mapToDouble(figure).min().orElseThrow();
        double allowed = 1e-3 * (highest - lowest) + 1e-6 * Math.abs(highest) + 1e-9;
        for (Sample sample : every) {
          assertEquals(figure.applyAsDouble(sample), read(kept, sample, figure), allowed);
        }
      }
    }
  }

  /** A maximum a hair lower would be written otherwise on the page than in the statistics. */
  @Test
  void thinnedCurvesKeepEveryExtremeAndEveryIgnitionAndCutoff() {
    FlightCurves whole = FlightCurves.of(climbAndLongCoast(), STACK, null);
    FlightCurves thinned = whole.thinned();

    for (int i = 0; i < whole.runs().size(); i++) {
      Run every = whole.runs().get(i);
      Run kept = thinned.runs().get(i);
      assertEquals(every.samples().getFirst(), kept.samples().getFirst());
      assertEquals(every.samples().getLast(), kept.samples().getLast());
      for (ToDoubleFunction<Sample> figure : FIGURES) {
        assertEquals(
            every.samples().stream().mapToDouble(figure).max(),
            kept.samples().stream().mapToDouble(figure).max());
        assertEquals(
            every.samples().stream().mapToDouble(figure).min(),
            kept.samples().stream().mapToDouble(figure).min());
      }
    }
  }

  /**
   * A sphere of influence is crossed between two samples, whose altitudes have nothing to share.
   */
  @Test
  void nothingIsDrawnBetweenTwoBodies() {
    List<Run> runs = FlightCurves.of(visitToTheMoon(true), STACK, null).runs();

    assertEquals(
        List.of(SolarSystemBody.EARTH, SolarSystemBody.MOON, SolarSystemBody.EARTH),
        runs.stream().map(Run::body).toList());
    assertRun(0.0, 60.0, false, runs.get(0));
    assertRun(100.0, 160.0, false, runs.get(1));
    assertRun(200.0, 260.0, false, runs.get(2));
    assertEquals(
        10_000.0 - GravitationalContext.moon().equatorialRadius(),
        runs.get(1).samples().getFirst().height(),
        1e-6);
  }

  /** A perilune is as low as the air of the Earth is high. */
  @Test
  void theMoonHasNoAir() {
    FlightCurves curves = FlightCurves.of(visitToTheMoon(false), STACK, new UniformAir());

    assertEquals(0.0, highest(curves, Sample::dynamicPressure).dynamicPressure());
  }

  @Test
  void aStayGoesFromTheArrivalToTheDeparture() {
    FlightCurves leaving = FlightCurves.of(visitToTheMoon(true), STACK, null);
    FlightCurves staying = FlightCurves.of(visitToTheMoon(false), STACK, null);

    assertEquals(
        new Stay(100.0, 200.0, true), leaving.stayAround(SolarSystemBody.MOON).orElseThrow());
    assertEquals(
        new Stay(100.0, 160.0, false), staying.stayAround(SolarSystemBody.MOON).orElseThrow());
    assertTrue(FlightCurves.of(climb(2.0), STACK, null).stayAround(SolarSystemBody.MOON).isEmpty());
  }

  private static void assertRun(double from, double to, boolean fires, Run run) {
    assertEquals(from, run.startSeconds(), 1e-6);
    assertEquals(to, run.endSeconds(), 1e-6);
    assertTrue(run.samples().stream().allMatch(sample -> sample.thrust() > 0.0 == fires));
  }

  /** What a curve reads at the date of a sample, on the straight line between two of its points. */
  private static double read(List<Sample> kept, Sample at, ToDoubleFunction<Sample> figure) {
    for (int i = 1; i < kept.size(); i++) {
      Sample a = kept.get(i - 1);
      Sample b = kept.get(i);
      if (at.seconds() <= b.seconds()) {
        double share = (at.seconds() - a.seconds()) / (b.seconds() - a.seconds());
        return figure.applyAsDouble(a)
            + share * (figure.applyAsDouble(b) - figure.applyAsDouble(a));
      }
    }
    throw new AssertionError("no point after " + at.seconds());
  }

  private static Sample highest(FlightCurves curves, ToDoubleFunction<Sample> figure) {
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

  /** One revolution of a high oval orbit, sampled every minute like the coasts of real flights. */
  private static MissionEphemeris climbAndLongCoast() {
    List<MissionEphemerisPoint> points = new ArrayList<>(climb(2.0).allPoints());
    double mass = points.getLast().mass();
    for (int minute = 1; minute <= 720; minute++) {
      double phase = 2.0 * Math.PI * minute / 720.0;
      points.add(
          sample(
              280.0 + 60.0 * minute,
              "Coasting",
              false,
              mass,
              340_000.0 + 150_000.0 * (1.0 - Math.cos(phase)),
              4_800.0 + 170.0 * Math.sin(phase)));
    }
    return new MissionEphemeris(points);
  }

  private static MissionEphemeris visitToTheMoon(boolean comesBack) {
    TrajectoryArc moon = TrajectoryArc.forBody(SolarSystemBody.MOON);
    List<MissionEphemerisPoint> points =
        new ArrayList<>(
            List.of(
                coasting(0.0, 300e6, TrajectoryArc.earth()),
                coasting(60.0, 310e6, TrajectoryArc.earth()),
                coasting(100.0, 10_000.0, moon),
                coasting(160.0, 20_000.0, moon)));
    if (comesBack) {
      points.add(coasting(200.0, 330e6, TrajectoryArc.earth()));
      points.add(coasting(260.0, 340e6, TrajectoryArc.earth()));
    }
    return new MissionEphemeris(points);
  }

  private static MissionEphemerisPoint coasting(double seconds, double radius, TrajectoryArc arc) {
    return new MissionEphemerisPoint(
        epoch.shiftedBy(seconds),
        new Vector3D(radius, 0.0, 0.0),
        new Vector3D(0.0, 1_000.0, 0.0),
        "Coasting",
        false,
        1_000.0,
        radius,
        arc);
  }

  private static MissionEphemerisPoint overThePole(double seconds, double radius, double altitude) {
    return new MissionEphemerisPoint(
        epoch.shiftedBy(seconds),
        new Vector3D(0.0, 0.0, radius),
        new Vector3D(7_600.0, 0.0, 0.0),
        "Coasting",
        false,
        1_000.0,
        altitude,
        TrajectoryArc.earth());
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

  /** An atmosphere that is as thick anywhere: what is not asked of it is what is not thought of. */
  private static final class UniformAir implements Atmosphere {

    @Override
    public Frame getFrame() {
      return FramesFactory.getGCRF();
    }

    @Override
    public double getDensity(AbsoluteDate date, Vector3D position, Frame frame) {
      return 1.0;
    }

    @Override
    public <T extends CalculusFieldElement<T>> T getDensity(
        FieldAbsoluteDate<T> date, FieldVector3D<T> position, Frame frame) {
      return date.getField().getOne();
    }
  }

  private static LaunchVehicle stage(double dryMass, double propellant, double isp, double flow) {
    return new LaunchVehicle(dryMass, propellant, new PropulsionSystem(isp, flow * isp * G0));
  }
}
