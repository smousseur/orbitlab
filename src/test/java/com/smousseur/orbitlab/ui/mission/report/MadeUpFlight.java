package com.smousseur.orbitlab.ui.mission.report;

import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.simulation.flight.AtmosphereModel;
import com.smousseur.orbitlab.simulation.mission.operation.MissionSpec;
import com.smousseur.orbitlab.simulation.mission.stage.StageNames;
import com.smousseur.orbitlab.simulation.mission.statistics.AscentStatistics;
import com.smousseur.orbitlab.simulation.mission.statistics.ClosestApproach;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightBurn;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightCurves;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightCurves.Run;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightCurves.Sample;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightCurves.Stay;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightJettison;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightPath;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightPhase;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightStatistics;
import com.smousseur.orbitlab.simulation.mission.statistics.FlownOrbit;
import com.smousseur.orbitlab.simulation.mission.statistics.FreeOrbit;
import com.smousseur.orbitlab.simulation.mission.statistics.MassBalance;
import com.smousseur.orbitlab.simulation.mission.statistics.StageTank;
import com.smousseur.orbitlab.simulation.mission.vehicle.LaunchConfiguration;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Launchers;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Payloads;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.stage.StageRole;
import com.smousseur.orbitlab.simulation.mission.verdict.MissionVerdict;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.hipparchus.util.FastMath;
import org.orekit.time.AbsoluteDate;
import org.orekit.time.TimeScalesFactory;

/**
 * Flights made up for the tests of the report, which change one figure of them at a time.
 *
 * <p>A new one is geostationary: three burns in the ascent, two on the parking orbit under the same
 * phase, an injection, and a trim that lasts two milliseconds.
 */
final class MadeUpFlight {

  static final Instant COMPUTED = Instant.parse("2026-12-29T13:32:05Z");

  static final double GEOSTATIONARY = 35_786_000.0;

  private static final FreeOrbit SUBORBITAL =
      new FreeOrbit(SolarSystemBody.EARTH, -1_000_000.0, 134_300.0, 5.302);

  boolean complete = true;
  boolean cut;
  boolean withAir = true;
  double flightSeconds = 378_570.0;
  FlownOrbit orbit = orbit(SolarSystemBody.EARTH, GEOSTATIONARY - 1_200.0, GEOSTATIONARY + 3_400.0);
  ClosestApproach approach;
  AscentStatistics ascent = ascent(37_000.0, 48.0, 1_111.0);
  double endAltitude = GEOSTATIONARY;

  /** When the upper stage is dropped, {@code NaN} when it is kept. */
  double upperStageDropped = 9_100.0;

  /** When the flight is in the sphere of influence of the Moon, or {@code null}. */
  Stay nearTheMoon;

  List<FlightBurn> burns = new ArrayList<>(ascentBurns());

  /** The orbit after each burn. */
  List<FreeOrbit> orbits = new ArrayList<>(List.of(SUBORBITAL, SUBORBITAL, SUBORBITAL));

  List<StageTank> tanks =
      new ArrayList<>(
          List.of(
              new StageTank(0, StageRole.BOOSTER, 822_000.0, 822_000.0, 815_000.0),
              new StageTank(1, StageRole.CORE, 411_000.0, 411_000.0, 405_000.0),
              new StageTank(2, StageRole.UPPER, 107_500.0, 107_500.0, 97_500.0),
              new StageTank(3, StageRole.KICK, 3_500.0, 1_314.0, 1_258.4)));

  MadeUpFlight() {
    add(burn("Parking", 400.0, 12.0, StageRole.UPPER, 60.0, 934_000.0, 1.1), 134e3, 379.5e3, 5.304);
    add(burn("Parking", 3_100.0, 9.0, StageRole.UPPER, 45.0, 934e3, 1.1), 379.4e3, 400.5e3, 5.304);
    add(
        burn("GTO injection", 9_000.0, 95.0, StageRole.UPPER, 2_440.0, 934_000.0, 3.2),
        398e3,
        35_786e3,
        5.311);
    add(
        burn("Trim", 120_000.0, 0.002, StageRole.KICK, 0.012, 400.0, 0.004),
        GEOSTATIONARY - 1_200.0,
        GEOSTATIONARY + 3_400.0,
        0.004);
  }

  /** Two burns of the upper stage to a circular orbit, which it then leaves the payload on. */
  static MadeUpFlight lowOrbitFlight() {
    MadeUpFlight flight = new MadeUpFlight();
    flight.leaveTheGroundOnly();
    flight.add(
        burn("Transfer", 3_600.0, 25.5, StageRole.UPPER, 173.0, 180e3, 0.72), 390e3, 402e3, 5.3);
    flight.add(
        burn("Trim", 7_000.0, 0.6, StageRole.UPPER, 4.4, 180e3, 0.72), 399_700.0, 400_300.0, 5.3);
    flight.upperStageDropped = 7_010.0;
    flight.flightSeconds = 280_000.0;
    flight.orbit = orbit(SolarSystemBody.EARTH, 7_000.6, 5_550.0, 399_700.0, 400_300.0, 5.3);
    flight.endAltitude = 401_000.0;
    return flight;
  }

  /** The same, brought down by two burns of the payload. */
  static MadeUpFlight deorbitedFlight() {
    MadeUpFlight flight = lowOrbitFlight();
    flight.add(deorbit(270_000.0, 1_400.0), 200e3, 401e3, 5.31);
    flight.add(deorbit(276_000.0, 1_300.0), 33_300.0, 400e3, 5.31);
    flight.endAltitude = 12.0;
    return flight;
  }

  /** An injection of the upper stage, which goes to the Moon with its probe and comes back. */
  static MadeUpFlight flybyFlight() {
    MadeUpFlight flight = new MadeUpFlight();
    flight.leaveTheGroundOnly();
    flight.add(
        burn("Parking", 3_369.0, 14.3, StageRole.UPPER, 84.2, 180e3, 0.6), 399e3, 401e3, 5.3);
    flight.add(
        burn("Translunar injection", 3_923.0, 382.0, StageRole.UPPER, 3_165.0, 180e3, 1.2),
        402e3,
        380_000e3,
        5.3);
    flight.upperStageDropped = Double.NaN;
    flight.flightSeconds = 604_800.0;
    flight.orbit = null;
    flight.nearTheMoon = new Stay(278_969.0, 399_072.0, true);
    flight.approach = new ClosestApproach(SolarSystemBody.MOON, 338_597.0, 100_900.0);
    return flight;
  }

  /** The upper stage drops its probe on the way, which brakes by itself into its orbit. */
  static MadeUpFlight lunarOrbitFlight() {
    MadeUpFlight flight = flybyFlight();
    flight.upperStageDropped = 4_400.0;
    flight.add(
        burn("Lunar orbit insertion", 337_355.0, 355.0, StageRole.KICK, 837.0, 5_500.0, 0.28),
        99_700.0,
        100_000.0,
        128.12);
    flight.orbit = orbit(SolarSystemBody.MOON, 337_710.0, 7_100.0, 99_700.0, 100_000.0, 128.12);
    flight.nearTheMoon = new Stay(277_920.0, 422_567.0, false);
    flight.flightSeconds = 422_567.0;
    flight.approach = new ClosestApproach(SolarSystemBody.MOON, 339_000.0, 98_000.0);
    return flight;
  }

  private static List<FlightBurn> ascentBurns() {
    return List.of(
        burn("Vertical Ascent", 0.0, 149.0, StageRole.BOOSTER, 3_400.0, 22_800_000.0, 5.32),
        burn("Gravity turn core", 149.0, 38.0, StageRole.CORE, 2_100.0, 7_600_000.0, 5.98),
        burn("Gravity turn S2", 190.0, 111.0, StageRole.UPPER, 2_050.0, 934_000.0, 0.91));
  }

  private static FlightBurn deorbit(double start, double seconds) {
    return burn(StageNames.DEORBIT_BURN, start, seconds, StageRole.KICK, 54.0, 400.0, 0.004);
  }

  /** Takes out every burn after the ascent. */
  void leaveTheGroundOnly() {
    burns.subList(3, burns.size()).clear();
    orbits.subList(3, orbits.size()).clear();
  }

  void add(FlightBurn burn, double lowest, double highest, double inclinationDeg) {
    burns.add(burn);
    SolarSystemBody body =
        burn.phase().startsWith("Lunar") ? SolarSystemBody.MOON : SolarSystemBody.EARTH;
    orbits.add(new FreeOrbit(body, lowest, highest, inclinationDeg));
  }

  /** An ascent, whose losses and speed over the ground are counted at the same altitude. */
  static AscentStatistics ascent(double peakPressure, double soundBarrier, double gravityLoss) {
    return ascent(301.0, peakPressure, soundBarrier, gravityLoss);
  }

  static AscentStatistics ascent(
      double end, double peakPressure, double soundBarrier, double gravityLoss) {
    double groundSpeed = Double.isNaN(gravityLoss) ? Double.NaN : 6_328.4;
    return new AscentStatistics(
        1.533,
        soundBarrier,
        peakPressure,
        69.0,
        13_214.0,
        end,
        112_000.0,
        6_886.0,
        6_415.0,
        groundSpeed,
        7_566.4,
        gravityLoss);
  }

  static FlownOrbit orbit(SolarSystemBody body, double lowest, double highest) {
    return orbit(body, 120_038.0, 86_177.0, lowest, highest, 0.004);
  }

  private static FlownOrbit orbit(
      SolarSystemBody body,
      double start,
      double seconds,
      double lowest,
      double highest,
      double inclinationDeg) {
    return new FlownOrbit(
        body, start, seconds, lowest, highest, lowest, highest, inclinationDeg, 12.0);
  }

  static FlightBurn burn(
      String phase,
      double start,
      double seconds,
      StageRole role,
      double deltaV,
      double thrust,
      double peak) {
    return new FlightBurn(
        phase,
        start,
        seconds,
        role.ordinal(),
        role,
        deltaV,
        1_000.0,
        thrust,
        peak,
        start + seconds);
  }

  FlightStatistics statistics() {
    List<FlightJettison> jettisons =
        new ArrayList<>(
            List.of(
                new FlightJettison(
                    149.0, 0, StageRole.BOOSTER, 51_000.0, 44_000.0, 7_000.0, 62e3, 2e3),
                new FlightJettison(
                    187.0, 1, StageRole.CORE, 28_000.0, 22_000.0, 6_000.0, 95e3, 4e3)));
    if (!Double.isNaN(upperStageDropped)) {
      jettisons.add(
          new FlightJettison(upperStageDropped, 2, StageRole.UPPER, 14e3, 4e3, 10e3, 401e3, 10e3));
    }
    return new FlightStatistics(
        flightSeconds,
        complete,
        new MassBalance(1_413_815.0, 1_318_692.0, 93_067.0, 2_056.0),
        List.of(
            new FlightPhase("Vertical Ascent", 0.0, 7.0, 90.0, 60_000.0, 300.0, 480.0),
            new FlightPhase("S1 separation", 149.0, 0.001, 0.0, 0.0, 62_000.0, 2_700.0),
            new FlightPhase("Coasting", 120_038.0, 258_532.0, 0.0, 0.0, endAltitude, 3_075.0)),
        burns,
        jettisons,
        tanks,
        ascent,
        orbit,
        cut ? SolarSystemBody.EARTH : null,
        approach);
  }

  /**
   * Three points for the ascent, the second one at the peaks the statistics give, then two for each
   * burn and each coast.
   */
  FlightCurves curves() {
    double air = withAir ? 0.0 : Double.NaN;
    double peak = withAir ? 37_000.0 : Double.NaN;
    double ascentEnd = ascent == null ? 301.0 : ascent.endSeconds();
    List<Run> runs = new ArrayList<>();
    runs.add(
        new Run(
            SolarSystemBody.EARTH,
            List.of(
                new Sample(0.0, 10.0, 0.0, 463.0, 0.0, 21_300_000.0, 1.533, air),
                new Sample(187.0, 95_000.4, 95e3, 4_000.0, 3_600.0, 7_600_000.0, 5.98, peak),
                new Sample(ascentEnd, 113_456.7, 113e3, 6_890.0, 6_420.0, 934e3, 0.91, air))));
    double cutoff = ascentEnd;
    for (FlightBurn burn : burns.subList(FastMath.min(3, burns.size()), burns.size())) {
      addCoast(runs, cutoff, burn.startSeconds(), air);
      cutoff = burn.endSeconds();
      runs.add(
          new Run(
              bodyAt(burn.startSeconds()),
              List.of(
                  sample(burn.startSeconds(), burn.thrust(), 0.9 * burn.peakLoadFactor(), air),
                  sample(cutoff, burn.thrust(), burn.peakLoadFactor(), air))));
    }
    addCoast(runs, cutoff, flightSeconds, air);
    return new FlightCurves(runs);
  }

  /** A coast, cut where it enters the sphere of influence of the Moon and where it leaves it. */
  private void addCoast(List<Run> runs, double from, double to, double air) {
    List<Double> dates = new ArrayList<>(List.of(from, to));
    if (nearTheMoon != null) {
      if (nearTheMoon.toSeconds() < to) {
        dates.add(1, nearTheMoon.toSeconds());
      }
      if (nearTheMoon.fromSeconds() > from && nearTheMoon.fromSeconds() < to) {
        dates.add(1, nearTheMoon.fromSeconds());
      }
    }
    for (int i = 1; i < dates.size(); i++) {
      runs.add(
          new Run(
              bodyAt(dates.get(i - 1)),
              List.of(
                  sample(dates.get(i - 1), 0.0, 0.0, air), sample(dates.get(i), 0.0, 0.0, air))));
    }
  }

  private SolarSystemBody bodyAt(double seconds) {
    return nearTheMoon != null
            && seconds >= nearTheMoon.fromSeconds()
            && seconds < nearTheMoon.toSeconds()
        ? SolarSystemBody.MOON
        : SolarSystemBody.EARTH;
  }

  /** Higher and higher, and one kilometer more above the ground than above the equator. */
  private static Sample sample(double seconds, double thrust, double loadFactor, double air) {
    double height = 400_000.0 + 100.0 * seconds;
    return new Sample(seconds, height + 1_000.0, height, 7_668.0, 7_200.0, thrust, loadFactor, air);
  }

  /** A quarter of a turn an hour around the Earth, and the Moon far on the right. */
  FlightPath path() {
    List<FlightPath.Point> points = new ArrayList<>();
    for (double seconds = 0.0; seconds <= flightSeconds; seconds += 600.0) {
      double angle = 0.5 * FastMath.PI * seconds / 3_600.0;
      points.add(
          new FlightPath.Point(seconds, 6.8e6 * FastMath.cos(angle), 6.8e6 * FastMath.sin(angle)));
    }
    return new FlightPath(
        points, nearTheMoon == null ? null : new FlightPath.Moon(384e6, 0.0, 66.1e6));
  }

  ReportFigures figuresOf(MissionSpec spec) {
    FlightStatistics flight = statistics();
    return new ReportFigures(
        spec,
        flight,
        curves(),
        orbits,
        path(),
        MissionVerdict.of(spec, flight),
        new AbsoluteDate(2026, 1, 1, 12, 0, 0.0, TimeScalesFactory.getUTC()),
        COMPUTED);
  }

  FlightLegs legs(MissionSpec spec) {
    return FlightLegs.of(figuresOf(spec));
  }

  ReportPage page(MissionSpec spec) {
    return FlightReport.of(figuresOf(spec));
  }

  ReportPage page() {
    return page(geostationary("GEO-001"));
  }

  static MissionSpec geostationary(String name) {
    return new MissionSpec.Geo(
        name,
        configuration(Payloads.GEO_SAT.id()),
        400_000.0,
        GEOSTATIONARY,
        0.0,
        "Kourou - French Guiana",
        5.236,
        -52.769,
        14.0,
        null,
        AtmosphereModel.NRLMSISE);
  }

  static MissionSpec lowOrbit(double perigee, double apogee) {
    return MissionSpec.EarthOrbit.dueEast(
        "LEO-001", configuration(null), perigee, apogee, null, 5.236, -52.769, 14.0, null);
  }

  static MissionSpec deorbited() {
    return MissionSpec.EarthOrbit.dueEast(
        "LEO-002",
        new LaunchConfiguration(
            Launchers.FALCON_HEAVY,
            Launchers.FALCON_HEAVY.fullLoads(),
            Payloads.EARTH_OBSERVATION_SAT.toSpacecraft(1_000.0, 0.0, 100.0)),
        400_000.0,
        400_000.0,
        null,
        5.236,
        -52.769,
        14.0,
        null);
  }

  static MissionSpec flyby() {
    return new MissionSpec.Lunar(
        "MOON-001",
        configuration(Payloads.LUNAR_PROBE.id()),
        185_000.0,
        100_000.0,
        "Kourou - French Guiana",
        5.236,
        -52.769,
        14.0,
        null,
        null);
  }

  static MissionSpec lunarOrbit() {
    return new MissionSpec.LunarOrbit(
        "MOON-002",
        configuration(Payloads.LUNAR_ORBITER.id()),
        185_000.0,
        100_000.0,
        "Kourou - French Guiana",
        5.236,
        -52.769,
        14.0,
        null,
        null);
  }

  private static LaunchConfiguration configuration(String payloadId) {
    return new LaunchConfiguration(
        Launchers.FALCON_HEAVY,
        Launchers.FALCON_HEAVY.fullLoads(),
        Payloads.GEO_SAT.toSpacecraft(2_000.0, 1_314.0),
        payloadId);
  }
}
