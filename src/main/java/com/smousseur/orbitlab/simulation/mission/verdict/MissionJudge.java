package com.smousseur.orbitlab.simulation.mission.verdict;

import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.simulation.mission.detector.AtmosphericInterfaceDetector;
import com.smousseur.orbitlab.simulation.mission.operation.MissionSpec;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightStatistics;
import com.smousseur.orbitlab.simulation.mission.statistics.FlownOrbit;
import com.smousseur.orbitlab.simulation.mission.verdict.Criterion.Kind;
import com.smousseur.orbitlab.simulation.mission.verdict.Criterion.Result;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.ToDoubleFunction;
import org.hipparchus.util.FastMath;

/** Holds one flight against what was asked of it, one criterion at a time. */
final class MissionJudge {

  /** Three standard deviations of the altitude the Ariane 6 user's manual gives at 800 km. */
  private static final double ALTITUDE_TOLERANCE_M = 7_500.0;

  /** Three standard deviations of the inclination the same table gives. */
  private static final double INCLINATION_TOLERANCE_DEG = 0.12;

  private final FlightStatistics flight;
  private final List<Criterion> criteria = new ArrayList<>();

  /**
   * Prepares the judgement of a flight.
   *
   * @param flight its statistics
   */
  MissionJudge(FlightStatistics flight) {
    this.flight = Objects.requireNonNull(flight, "flight");
  }

  /**
   * Judges the flight. Called once per judge.
   *
   * @param spec the mission as it was asked for
   * @return its criteria, the trajectory first
   */
  List<Criterion> judge(MissionSpec spec) {
    add(Kind.TRAJECTORY, Double.NaN, Double.NaN, Double.NaN, metWhen(flight.complete()));
    switch (spec) {
      case MissionSpec.EarthOrbit orbit -> judgeEarthOrbit(orbit);
      case MissionSpec.Geo geo -> {
        judgeAltitudes(SolarSystemBody.EARTH, geo.targetAltitude(), geo.targetAltitude());
        judgeInclination(geo.finalInclination());
      }
      case MissionSpec.Lunar flyby -> judgePerilune(flyby.periluneAltitude());
      case MissionSpec.LunarOrbit orbit ->
          judgeAltitudes(SolarSystemBody.MOON, orbit.orbitAltitude(), orbit.orbitAltitude());
    }
    return criteria;
  }

  private void judgeEarthOrbit(MissionSpec.EarthOrbit spec) {
    judgeAltitudes(SolarSystemBody.EARTH, spec.perigeeAltitude(), spec.apogeeAltitude());
    if (spec.launchPlane().commands(FastMath.toRadians(spec.latitude()))) {
      judgeInclination(spec.launchPlane().targetInclinationDeg());
    }
    if (spec.hasTargetRaan()) {
      double flown = figureOf(SolarSystemBody.EARTH, FlownOrbit::raanDeg);
      add(Kind.RAAN, spec.targetRaan(), flown, Double.NaN, Result.SHOWN);
    }
    if (spec.deorbits()) {
      double ceiling = AtmosphericInterfaceDetector.KARMAN_ALTITUDE;
      double end = flight.endAltitude();
      add(Kind.REENTRY, ceiling, end, Double.NaN, metWhen(end < ceiling));
    }
  }

  private void judgeAltitudes(SolarSystemBody body, double lowest, double highest) {
    judgeOrbit(Kind.LOWEST_ALTITUDE, body, lowest, ALTITUDE_TOLERANCE_M, FlownOrbit::lowestHeight);
    judgeOrbit(
        Kind.HIGHEST_ALTITUDE, body, highest, ALTITUDE_TOLERANCE_M, FlownOrbit::highestHeight);
  }

  private void judgeInclination(double askedDeg) {
    judgeOrbit(
        Kind.INCLINATION,
        SolarSystemBody.EARTH,
        askedDeg,
        INCLINATION_TOLERANCE_DEG,
        FlownOrbit::inclinationDeg);
  }

  private void judgeOrbit(
      Kind kind,
      SolarSystemBody body,
      double asked,
      double tolerance,
      ToDoubleFunction<FlownOrbit> figure) {
    double flown = figureOf(body, figure);
    Result result =
        flight.cutsOrbitAround(body) ? Result.UNMEASURED : within(asked, flown, tolerance);
    add(kind, asked, flown, tolerance, result);
  }

  private void judgePerilune(double asked) {
    double flown = flight.hasClosestApproach() ? flight.closestApproach().altitude() : Double.NaN;
    add(
        Kind.PERILUNE,
        asked,
        flown,
        ALTITUDE_TOLERANCE_M,
        within(asked, flown, ALTITUDE_TOLERANCE_M));
  }

  /** A figure of the final orbit, {@code NaN} when the flight was left on none around that body. */
  private double figureOf(SolarSystemBody body, ToDoubleFunction<FlownOrbit> figure) {
    return flight.hasFinalOrbit() && flight.finalOrbit().body() == body
        ? figure.applyAsDouble(flight.finalOrbit())
        : Double.NaN;
  }

  /** A flown value that is {@code NaN} is a miss: no comparison holds with it. */
  private static Result within(double asked, double flown, double tolerance) {
    return metWhen(FastMath.abs(flown - asked) <= tolerance);
  }

  private static Result metWhen(boolean met) {
    return met ? Result.MET : Result.MISSED;
  }

  private void add(Kind kind, double asked, double flown, double tolerance, Result result) {
    criteria.add(new Criterion(kind, asked, flown, tolerance, result));
  }
}
