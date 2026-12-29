package com.smousseur.orbitlab.ui.mission.report;

import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.simulation.flight.AtmosphereModel;
import com.smousseur.orbitlab.simulation.mission.operation.MissionSpec;
import com.smousseur.orbitlab.simulation.mission.statistics.AscentCurves;
import com.smousseur.orbitlab.simulation.mission.statistics.AscentStatistics;
import com.smousseur.orbitlab.simulation.mission.statistics.ClosestApproach;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightBurn;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightJettison;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightPhase;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightStatistics;
import com.smousseur.orbitlab.simulation.mission.statistics.FlownOrbit;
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
import org.orekit.time.AbsoluteDate;
import org.orekit.time.TimeScalesFactory;

/**
 * A geostationary flight made up for the tests of the report, which change one figure of it at a
 * time: three burns in the ascent, two on the parking orbit under the same phase, an injection, and
 * a trim that lasts two milliseconds.
 */
final class MadeUpFlight {

  static final Instant COMPUTED = Instant.parse("2026-12-29T13:32:05Z");

  static final double GEOSTATIONARY = 35_786_000.0;

  boolean complete = true;
  boolean cut;
  boolean withAir = true;
  FlownOrbit orbit = orbit(SolarSystemBody.EARTH, GEOSTATIONARY - 1_200.0, GEOSTATIONARY + 3_400.0);
  ClosestApproach approach;
  AscentStatistics ascent = ascent(37_000.0, 48.0, 1_111.0);
  double endAltitude = GEOSTATIONARY;
  double curvesEnd = 361.0;
  List<FlightBurn> burns =
      new ArrayList<>(
          List.of(
              burn("Vertical Ascent", 0.0, 149.0, StageRole.BOOSTER, 3_400.0, 22_800_000.0, 5.32),
              burn("Gravity turn core", 149.0, 38.0, StageRole.CORE, 2_100.0, 7_600_000.0, 5.98),
              burn("Gravity turn S2", 190.0, 111.0, StageRole.UPPER, 2_050.0, 934_000.0, 0.91),
              burn("Parking", 400.0, 12.0, StageRole.UPPER, 60.0, 934_000.0, 1.1),
              burn("Parking", 3_100.0, 9.0, StageRole.UPPER, 45.0, 934_000.0, 1.1),
              burn("GTO injection", 9_000.0, 95.0, StageRole.UPPER, 2_440.0, 934_000.0, 3.2),
              burn("Trim", 120_000.0, 0.002, StageRole.KICK, 0.012, 400.0, 0.004)));
  List<StageTank> tanks =
      new ArrayList<>(
          List.of(
              new StageTank(0, StageRole.BOOSTER, 822_000.0, 822_000.0, 815_000.0),
              new StageTank(1, StageRole.CORE, 411_000.0, 411_000.0, 405_000.0),
              new StageTank(2, StageRole.UPPER, 107_500.0, 107_500.0, 97_500.0),
              new StageTank(3, StageRole.KICK, 3_500.0, 1_314.0, 1_258.4)));

  /** An ascent, whose losses and speed over the ground are counted at the same altitude. */
  static AscentStatistics ascent(double peakPressure, double soundBarrier, double gravityLoss) {
    double groundSpeed = Double.isNaN(gravityLoss) ? Double.NaN : 6_328.4;
    return new AscentStatistics(
        1.533,
        soundBarrier,
        peakPressure,
        69.0,
        13_214.0,
        301.0,
        112_000.0,
        6_886.0,
        6_415.0,
        groundSpeed,
        7_566.4,
        gravityLoss);
  }

  static FlownOrbit orbit(SolarSystemBody body, double lowest, double highest) {
    return new FlownOrbit(body, 120_038.0, 86_177.0, lowest, highest, lowest, highest, 0.004, 12.0);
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
    return new FlightStatistics(
        378_570.0,
        complete,
        new MassBalance(1_413_815.0, 1_318_692.0, 93_067.0, 2_056.0),
        List.of(
            new FlightPhase("Vertical Ascent", 0.0, 7.0, 90.0, 60_000.0, 300.0, 480.0),
            new FlightPhase("S1 separation", 149.0, 0.001, 0.0, 0.0, 62_000.0, 2_700.0),
            new FlightPhase("Coasting", 120_038.0, 258_532.0, 0.0, 0.0, endAltitude, 3_075.0)),
        burns,
        List.of(
            new FlightJettison(149.0, 0, StageRole.BOOSTER, 51_000.0, 44_000.0, 7_000.0, 62e3, 2e3),
            new FlightJettison(187.0, 1, StageRole.CORE, 28_000.0, 22_000.0, 6_000.0, 95e3, 4e3),
            new FlightJettison(
                9_100.0, 2, StageRole.UPPER, 14_000.0, 4_000.0, 10_000.0, 401e3, 10e3)),
        tanks,
        ascent,
        orbit,
        cut ? SolarSystemBody.EARTH : null,
        approach);
  }

  /** Two points of the ascent, the second one at the peak the statistics give. */
  AscentCurves curves() {
    double air = withAir ? 0.0 : Double.NaN;
    double peak = withAir ? 37_000.0 : Double.NaN;
    return new AscentCurves(
        List.of(
            new AscentCurves.Sample(0.0, 10.0, 463.0, 0.0, 21_300_000.0, 1.533, air),
            new AscentCurves.Sample(187.0, 95_000.4, 4_000.0, 3_600.0, 7_600_000.0, 5.98, peak),
            new AscentCurves.Sample(curvesEnd, 113_456.7, 6_890.0, 6_420.0, 0.0, 0.0, air)));
  }

  ReportFigures figuresOf(MissionSpec spec) {
    FlightStatistics flight = statistics();
    return new ReportFigures(
        spec,
        flight,
        ascent == null ? null : curves(),
        MissionVerdict.of(spec, flight),
        new AbsoluteDate(2026, 1, 1, 12, 0, 0.0, TimeScalesFactory.getUTC()),
        COMPUTED);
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
