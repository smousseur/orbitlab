package com.smousseur.orbitlab.simulation.mission.bench;

import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.Mission;
import com.smousseur.orbitlab.simulation.mission.MissionType;
import com.smousseur.orbitlab.simulation.mission.OptimizationType;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.ephemeris.DebrisTrack;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemeris;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemerisPoint;
import com.smousseur.orbitlab.simulation.mission.operation.MissionFactory;
import com.smousseur.orbitlab.simulation.mission.operation.MissionSpec;
import com.smousseur.orbitlab.simulation.mission.planner.MissionPlan;
import com.smousseur.orbitlab.simulation.mission.planner.MissionPlanOptimizer;
import com.smousseur.orbitlab.simulation.mission.planner.PropellantSizing;
import com.smousseur.orbitlab.simulation.mission.runtime.MissionComputeResult;
import com.smousseur.orbitlab.simulation.mission.runtime.MissionPerformanceReport;
import com.smousseur.orbitlab.simulation.mission.runtime.StagePerformance;
import com.smousseur.orbitlab.simulation.mission.vehicle.StagePropellant;
import com.smousseur.orbitlab.simulation.mission.vehicle.Vehicle;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Launchers;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Payloads;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.LauncherModel;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.PayloadModel;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.hipparchus.util.FastMath;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.orekit.orbits.KeplerianOrbit;
import org.orekit.time.AbsoluteDate;
import org.orekit.time.TimeScalesFactory;
import org.orekit.utils.Constants;
import org.orekit.utils.PVCoordinates;

/**
 * Which stage performs the orbital insertion of a production mission, and therefore whether every
 * stage the ascent drops falls back. NOT a gate: it changes no {@code src/main} and asserts
 * nothing. Run with {@code -Dorbitlab.probe=true --tests '*PlannerCoreFateProbe*'}.
 *
 * <p>Four missions, all built from wizard values by {@code MissionFactory.specFromWizardValues},
 * entered from their spec as the wizard and the scenario loader enter them, and computed by {@code
 * MissionPlanOptimizer.compute()} in FAST from Kourou with the default atmosphere: Ariane 64 and
 * Falcon Heavy to a 400 km LEO with EARTH_OBS_SAT, and to GEO with GEO_SAT, each payload at its
 * default dry mass. The Earth orbits take the measured-load planner, the GEO missions the
 * fixed-load one, exactly as in production.
 *
 * <p>For each mission it prints the planner the plan reports (only the measured-load planner
 * returns a sizing record), the propellant each physical stage was loaded with and kept, the dV
 * each physical stage delivered, the mission stages in order, for every object its separation state
 * -- speed, flight-path angle, osculating perigee and apogee -- and its fate: lowest altitude, last
 * altitude, landed or still in flight. A closing fingerprint line prints the primary's final state
 * and the top stage's load at full precision, so that two runs can be compared to the bit.
 *
 * <p>Perigee and apogee altitudes are radii minus the WGS84 equatorial radius, a spherical
 * reference: they locate an orbit against the atmosphere, they are not geodetic altitudes.
 */
@EnabledIfSystemProperty(named = "orbitlab.probe", matches = "true")
class PlannerCoreFateProbe {

  private static final double ORBIT_ALTITUDE_M = 400_000.0;

  /** Mirror of the private {@code MissionRenderer.LANDED_ALTITUDE_METERS}. */
  private static final double LANDED_ALTITUDE_METERS = 1000.0;

  private static AbsoluteDate epoch;

  @BeforeAll
  static void init() {
    OrekitService.get().initialize();
    epoch = new AbsoluteDate(2026, 1, 1, 12, 0, 0.0, TimeScalesFactory.getUTC());
  }

  @Test
  void coreFateOnProductionMissions() {
    fly("Ariane 64 LEO 400 km", MissionType.LEO, leoValues(Launchers.ARIANE_64));
    fly("Falcon Heavy LEO 400 km", MissionType.LEO, leoValues(Launchers.FALCON_HEAVY));
    fly("Ariane 64 GEO", MissionType.GEO, geoValues(Launchers.ARIANE_64));
    fly("Falcon Heavy GEO", MissionType.GEO, geoValues(Launchers.FALCON_HEAVY));
  }

  private static void fly(String label, MissionType type, Map<String, Object> values) {
    MissionSpec spec = MissionFactory.specFromWizardValues(values, type);
    System.out.printf(
        Locale.ROOT,
        "%n=== %s -- spec %s, payload %.1f kg as flown, budgeted loads %s%n",
        label,
        spec.getClass().getSimpleName(),
        spec.configuration().payload().getMass(),
        formatLoads(spec.configuration().propellantLoads()));
    fly(label, new MissionEntry(spec), spec);
  }

  private static void fly(String label, MissionEntry entry, MissionSpec spec) {
    if (entry.getOptimizationType() != OptimizationType.FAST) {
      throw new IllegalStateException(
          "the entry composed " + entry.getOptimizationType() + " instead of FAST");
    }
    System.out.printf(
        Locale.ROOT,
        "  [%s] entry spec %s, computing...%n",
        label,
        entry.spec().isPresent() ? "carried" : "absent");
    long t0 = System.nanoTime();
    MissionPlan plan;
    try {
      plan = new MissionPlanOptimizer(entry, epoch).compute();
    } catch (RuntimeException e) {
      System.out.printf(Locale.ROOT, "  compute() FAILED: %s%n", e);
      return;
    }
    double seconds = (System.nanoTime() - t0) / 1e9;
    MissionComputeResult result = plan.computation();
    Mission mission = result.mission();
    PropellantSizing sizing = plan.sizing();
    System.out.printf(
        Locale.ROOT,
        "  compute() %.1f s, ephemeris %s, %d debris%n",
        seconds,
        result.ephemeris().isComplete() ? "complete" : "INCOMPLETE",
        result.debris().size());
    if (sizing == null) {
      System.out.println("  planner: fixed loads (the plan carries no sizing record)");
    } else {
      System.out.printf(
          Locale.ROOT,
          "  planner: measured sizing, %d pass(es), lambdas %s%n",
          sizing.passes(),
          formatLambdas(sizing.lambdas()));
    }

    MissionPerformanceReport report = result.performanceReport();
    printLoads(spec, report);
    printStages(report, mission.getVehicle(), spec.configuration().launcher());

    MissionEphemerisPoint launch = result.ephemeris().allPoints().getFirst();
    printObject("primary", result.ephemeris(), launch);
    for (DebrisTrack track : result.debris()) {
      printObject(
          "debris " + track.role() + " #" + track.exemplarIndex(), track.ephemeris(), launch);
    }
    printFingerprint(label, result, spec);
  }

  private static void printFingerprint(
      String label, MissionComputeResult result, MissionSpec spec) {
    MissionEphemerisPoint end = result.ephemeris().allPoints().getLast();
    int top = spec.configuration().launcher().stages().size() - 1;
    StagePropellant topStage = result.performanceReport().residualForStage(top).orElse(null);
    System.out.printf(
        Locale.ROOT,
        "  fingerprint [%s]: points %d, end %s, r (%.17g, %.17g, %.17g) m, v (%.17g, %.17g, %.17g)"
            + " m/s, mass %.17g kg, top stage loaded %s kg%n",
        label,
        result.ephemeris().size(),
        end.time(),
        end.position().getX(),
        end.position().getY(),
        end.position().getZ(),
        end.velocity().getX(),
        end.velocity().getY(),
        end.velocity().getZ(),
        end.mass(),
        topStage == null ? "n/a" : String.format(Locale.ROOT, "%.17g", topStage.loaded()));
  }

  private static void printLoads(MissionSpec spec, MissionPerformanceReport report) {
    LauncherModel launcher = spec.configuration().launcher();
    double[] budgeted = spec.configuration().propellantLoads();
    System.out.println("  propellant per physical stage (budgeted -> loaded, residual at end):");
    for (int i = 0; i < launcher.stages().size(); i++) {
      StagePropellant flown = report.residualForStage(i).orElse(null);
      String loaded =
          flown == null
              ? "no per-stage split"
              : String.format(
                  Locale.ROOT,
                  "%10.1f kg loaded, %10.1f kg residual (%5.1f %%)",
                  flown.loaded(),
                  flown.residual(),
                  100.0 * flown.residualRatio());
      System.out.printf(
          Locale.ROOT,
          "    [%d] %-20s budgeted %10.1f kg -> %s%n",
          i,
          launcher.stages().get(i).name(),
          i < budgeted.length ? budgeted[i] : Double.NaN,
          loaded);
    }
  }

  /**
   * The mission stages in order, each attributed to the physical stage that flew it the way the
   * measured-load planner attributes them (active stage resolved from the entry mass), and the dV
   * summed per physical stage.
   */
  private static void printStages(
      MissionPerformanceReport report, Vehicle vehicle, LauncherModel launcher) {
    double[] deltaVByStage = new double[launcher.stages().size() + 1];
    System.out.println(
        "  mission stages: name | physical stage | mass in -> out kg | burnt kg | dV m/s | s");
    for (StagePerformance stage : report.stages()) {
      int index = vehicle.resolveActiveStage(stage.massIn()).stageIndex();
      if (stage.deltaV() > 0 && index >= 0 && index < deltaVByStage.length) {
        deltaVByStage[index] += stage.deltaV();
      }
      System.out.printf(
          Locale.ROOT,
          "    %-40s [%d] %10.1f -> %10.1f | %9.1f | %7.1f | %7.1f%n",
          stage.stageName(),
          index,
          stage.massIn(),
          stage.massOut(),
          stage.propellantConsumed(),
          stage.deltaV(),
          stage.durationSeconds());
    }
    System.out.printf(
        Locale.ROOT, "  dV per physical stage (total %.1f m/s):%n", report.totalDeltaV());
    for (int i = 0; i < deltaVByStage.length; i++) {
      String name = i < launcher.stages().size() ? launcher.stages().get(i).name() : "above top";
      System.out.printf(Locale.ROOT, "    [%d] %-20s %8.1f m/s%n", i, name, deltaVByStage[i]);
    }
  }

  private static void printObject(
      String label, MissionEphemeris ephemeris, MissionEphemerisPoint launch) {
    List<MissionEphemerisPoint> points = ephemeris.allPoints();
    if (points.isEmpty()) {
      System.out.printf(Locale.ROOT, "  -- %s: empty ephemeris%n", label);
      return;
    }
    MissionEphemerisPoint first = points.getFirst();
    MissionEphemerisPoint last = points.getLast();
    double minAltitude = Double.POSITIVE_INFINITY;
    MissionEphemerisPoint lowest = first;
    for (MissionEphemerisPoint p : points) {
      if (p.altitudeMeters() < minAltitude) {
        minAltitude = p.altitudeMeters();
        lowest = p;
      }
    }
    boolean landed = last.altitudeMeters() < LANDED_ALTITUDE_METERS;
    System.out.printf(
        Locale.ROOT,
        "  -- %s: %d points from t+%.1f s ('%s') to t+%.1f s ('%s')%n",
        label,
        points.size(),
        first.time().durationFrom(launch.time()),
        first.stageName(),
        last.time().durationFrom(launch.time()),
        last.stageName());
    System.out.printf(Locale.ROOT, "     first sample: %s%n", stateOf(first));
    System.out.printf(Locale.ROOT, "     last sample:  %s%n", stateOf(last));
    System.out.printf(
        Locale.ROOT,
        "     lowest %.1f km at t+%.1f s ('%s'); last %.1f km -> %s%n",
        minAltitude / 1000.0,
        lowest.time().durationFrom(launch.time()),
        lowest.stageName(),
        last.altitudeMeters() / 1000.0,
        landed ? "LANDED" : "still in flight");
  }

  private static String stateOf(MissionEphemerisPoint point) {
    double speed = point.velocity().getNorm();
    double radius = point.position().getNorm();
    double flightPathDeg =
        FastMath.toDegrees(
            FastMath.asin(point.position().dotProduct(point.velocity()) / (radius * speed)));
    String orbit;
    if (point.arc().body() != SolarSystemBody.EARTH) {
      orbit = "not on an Earth arc";
    } else {
      KeplerianOrbit osculating =
          new KeplerianOrbit(
              new PVCoordinates(point.position(), point.velocity()),
              point.arc().frame(),
              point.time(),
              Constants.WGS84_EARTH_MU);
      double a = osculating.getA();
      double e = osculating.getE();
      double perigeeKm = (a * (1.0 - e) - Constants.WGS84_EARTH_EQUATORIAL_RADIUS) / 1000.0;
      orbit =
          e < 1.0
              ? String.format(
                  Locale.ROOT,
                  "osculating %.1f x %.1f km, e %.4f",
                  perigeeKm,
                  (a * (1.0 + e) - Constants.WGS84_EARTH_EQUATORIAL_RADIUS) / 1000.0,
                  e)
              : String.format(Locale.ROOT, "unbound, perigee %.1f km, e %.4f", perigeeKm, e);
    }
    return String.format(
        Locale.ROOT,
        "alt %.1f km, |v| %.1f m/s, flight path %+.3f deg, mass %.1f kg, %s",
        point.altitudeMeters() / 1000.0,
        speed,
        flightPathDeg,
        point.mass(),
        orbit);
  }

  private static String formatLoads(double[] loads) {
    StringBuilder text = new StringBuilder("[");
    for (int i = 0; i < loads.length; i++) {
      text.append(i == 0 ? "" : ", ").append(String.format(Locale.ROOT, "%.1f", loads[i]));
    }
    return text.append("] kg").toString();
  }

  private static String formatLambdas(double[] lambdas) {
    StringBuilder text = new StringBuilder("[");
    for (int i = 0; i < lambdas.length; i++) {
      text.append(i == 0 ? "" : ", ").append(String.format(Locale.ROOT, "%.5f", lambdas[i]));
    }
    return text.append(']').toString();
  }

  private static Map<String, Object> commonValues(
      String name, LauncherModel launcher, PayloadModel payload) {
    Map<String, Object> values = new HashMap<>();
    values.put("MISSION_NAME", name);
    values.put("LAUNCH_SITE_NAME", "Kourou - French Guiana");
    values.put("LAUNCH_SITE_LAT", 5.23);
    values.put("LAUNCH_SITE_LONG", -52.77);
    values.put("LAUNCH_SITE_ALT", 0.0);
    values.put("LAUNCHER_TYPE", launcher.id());
    values.put("PAYLOAD_TYPE", payload.id());
    values.put("PAYLOAD_MASS", payload.defaultDryMass());
    return values;
  }

  private static Map<String, Object> leoValues(LauncherModel launcher) {
    Map<String, Object> values =
        commonValues("Core fate probe LEO 400", launcher, Payloads.EARTH_OBSERVATION_SAT);
    values.put("LEO_PERIGEE_ALT", ORBIT_ALTITUDE_M / 1000.0);
    values.put("LEO_APOGEE_ALT", ORBIT_ALTITUDE_M / 1000.0);
    return values;
  }

  private static Map<String, Object> geoValues(LauncherModel launcher) {
    Map<String, Object> values = commonValues("Core fate probe GEO", launcher, Payloads.GEO_SAT);
    values.put("GTO_PARKING_ALT", ORBIT_ALTITUDE_M / 1000.0);
    return values;
  }
}
