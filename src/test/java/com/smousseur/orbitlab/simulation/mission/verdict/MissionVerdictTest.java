package com.smousseur.orbitlab.simulation.mission.verdict;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.simulation.mission.operation.MissionSpec;
import com.smousseur.orbitlab.simulation.mission.statistics.ClosestApproach;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightPhase;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightStatistics;
import com.smousseur.orbitlab.simulation.mission.statistics.FlownOrbit;
import com.smousseur.orbitlab.simulation.mission.statistics.MassBalance;
import com.smousseur.orbitlab.simulation.mission.vehicle.LaunchConfiguration;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Launchers;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Payloads;
import com.smousseur.orbitlab.simulation.mission.verdict.Criterion.Kind;
import com.smousseur.orbitlab.simulation.mission.verdict.Criterion.Result;
import com.smousseur.orbitlab.simulation.mission.verdict.MissionVerdict.Outcome;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The verdict of each mission type, on flights made up one figure at a time. */
class MissionVerdictTest {

  private static final double KOUROU = 5.236;
  private static final double GEOSTATIONARY = 35_786_000.0;

  private boolean complete = true;
  private FlownOrbit orbit;
  private SolarSystemBody cutOrbitBody;
  private ClosestApproach approach;
  private double endAltitude = 400_000.0;

  @Test
  void aLowOrbitIsJudgedOnItsTrajectoryAndItsTwoAltitudes() {
    orbit = earthOrbit(398_000.0, 402_000.0, KOUROU, 0.0);

    MissionVerdict verdict = judge(lowOrbit(400_000.0, 400_000.0));

    assertEquals(Outcome.REACHED, verdict.outcome());
    assertEquals(
        List.of(Kind.TRAJECTORY, Kind.LOWEST_ALTITUDE, Kind.HIGHEST_ALTITUDE), kinds(verdict));
  }

  @Test
  void anIncompleteTrajectoryMissesTheObjective() {
    orbit = earthOrbit(400_000.0, 400_000.0, KOUROU, 0.0);
    complete = false;

    MissionVerdict verdict = judge(lowOrbit(400_000.0, 400_000.0));

    assertEquals(Outcome.MISSED, verdict.outcome());
    assertEquals(Result.MISSED, criterion(verdict, Kind.TRAJECTORY).result());
  }

  @ParameterizedTest
  @CsvSource({
    "392_501, 400_000, MET, MET",
    "392_499, 400_000, MISSED, MET",
    "400_000, 407_499, MET, MET",
    "400_000, 407_501, MET, MISSED",
    "407_501, 407_501, MISSED, MISSED",
    "392_499, 392_499, MISSED, MISSED"
  })
  void eachAltitudeIsJudgedWithinSevenAndAHalfKilometers(
      String lowest, String highest, Result lowestResult, Result highestResult) {
    orbit = earthOrbit(meters(lowest), meters(highest), KOUROU, 0.0);

    MissionVerdict verdict = judge(lowOrbit(400_000.0, 400_000.0));

    assertEquals(lowestResult, criterion(verdict, Kind.LOWEST_ALTITUDE).result());
    assertEquals(highestResult, criterion(verdict, Kind.HIGHEST_ALTITUDE).result());
  }

  @Test
  void eachEndOfAnEllipseIsJudgedOnItsOwnTarget() {
    orbit = earthOrbit(330_000.0, 1_200_200.0, KOUROU, 0.0);

    MissionVerdict verdict = judge(lowOrbit(300_000.0, 1_200_000.0));

    assertEquals(Outcome.MISSED, verdict.outcome());
    assertEquals(30_000.0, criterion(verdict, Kind.LOWEST_ALTITUDE).deviation(), 1e-6);
    assertEquals(Result.MET, criterion(verdict, Kind.HIGHEST_ALTITUDE).result());
  }

  @ParameterizedTest
  @CsvSource({"51.481, MET", "51.479, MISSED", "51.719, MET", "51.721, MISSED"})
  void anInclinationTheLauncherAimsAtIsJudgedWithinTwelveHundredths(double flown, Result result) {
    orbit = earthOrbit(400_000.0, 400_000.0, flown, 0.0);

    MissionVerdict verdict = judge(onPlane(51.6, null));

    assertEquals(result, criterion(verdict, Kind.INCLINATION).result());
    assertEquals(result == Result.MET ? Outcome.REACHED : Outcome.MISSED, verdict.outcome());
  }

  /** The flight takes such an inclination for the one the site gives, and does not aim at it. */
  @Test
  void anInclinationEqualToTheLatitudeOfTheSiteIsNotJudged() {
    orbit = earthOrbit(400_000.0, 400_000.0, KOUROU + 0.3, 0.0);

    MissionVerdict verdict = judge(onPlane(KOUROU + 0.005, null));

    assertEquals(Outcome.REACHED, verdict.outcome());
    assertFalse(kinds(verdict).contains(Kind.INCLINATION));
  }

  @Test
  void aNodeIsShownAndDecidesNothing() {
    orbit = earthOrbit(400_000.0, 400_000.0, 51.6, 350.0);

    MissionVerdict verdict = judge(onPlane(51.6, 10.0));

    assertEquals(Outcome.REACHED, verdict.outcome());
    Criterion node = criterion(verdict, Kind.RAAN);
    assertEquals(Result.SHOWN, node.result());
    assertEquals(-20.0, node.deviation(), 1e-9);
  }

  @Test
  void aGeostationaryMissionIsJudgedOnItsFinalOrbitAndItsInclination() {
    orbit = earthOrbit(GEOSTATIONARY + 1_000.0, GEOSTATIONARY + 3_000.0, 0.05, 0.0);

    MissionVerdict verdict = judge(geostationary(0.0));

    assertEquals(Outcome.REACHED, verdict.outcome());
    assertEquals(
        List.of(Kind.TRAJECTORY, Kind.LOWEST_ALTITUDE, Kind.HIGHEST_ALTITUDE, Kind.INCLINATION),
        kinds(verdict));
  }

  /** Its launcher never aims at the final plane: the satellite turns into it on its own. */
  @Test
  void aGeostationaryInclinationIsJudgedEvenWhenItIsTheLatitudeOfTheSite() {
    orbit = earthOrbit(GEOSTATIONARY, GEOSTATIONARY, KOUROU + 0.2, 0.0);

    assertEquals(Outcome.MISSED, judge(geostationary(KOUROU)).outcome());
  }

  @ParameterizedTest
  @CsvSource({"0, MET", "99_999, MET", "100_001, MISSED"})
  void aDisposalIsJudgedOnEndingInTheAtmosphere(String end, Result result) {
    orbit = earthOrbit(400_000.0, 400_000.0, KOUROU, 0.0);
    endAltitude = meters(end);

    MissionVerdict verdict = judge(withDisposal());

    assertEquals(result, criterion(verdict, Kind.REENTRY).result());
    assertEquals(result == Result.MET ? Outcome.REACHED : Outcome.MISSED, verdict.outcome());
  }

  @Test
  void aFlightTooShortForARevolutionIsNotJudged() {
    cutOrbitBody = SolarSystemBody.EARTH;

    MissionVerdict verdict = judge(onPlane(51.6, 10.0));

    assertEquals(Outcome.NOT_JUDGED, verdict.outcome());
    assertEquals(Result.UNMEASURED, criterion(verdict, Kind.LOWEST_ALTITUDE).result());
    assertEquals(Result.UNMEASURED, criterion(verdict, Kind.HIGHEST_ALTITUDE).result());
    assertEquals(Result.UNMEASURED, criterion(verdict, Kind.INCLINATION).result());
    assertEquals(Result.SHOWN, criterion(verdict, Kind.RAAN).result());
    assertFalse(criterion(verdict, Kind.LOWEST_ALTITUDE).hasFlown());
  }

  @Test
  void aFlightTooShortToJudgeStillShowsWhatItMissed() {
    cutOrbitBody = SolarSystemBody.EARTH;

    assertEquals(Outcome.MISSED, judge(withDisposal()).outcome());
  }

  @Test
  void aFlightThatReachesNoOrbitMissesTheObjective() {
    MissionVerdict verdict = judge(onPlane(51.6, null));

    assertEquals(Outcome.MISSED, verdict.outcome());
    assertEquals(Result.MISSED, criterion(verdict, Kind.LOWEST_ALTITUDE).result());
    assertEquals(Result.MISSED, criterion(verdict, Kind.INCLINATION).result());
  }

  @ParameterizedTest
  @CsvSource({"92_499, MISSED", "92_501, MET", "107_499, MET", "107_501, MISSED"})
  void aFlybyIsJudgedOnItsPerilune(String flown, Result result) {
    approach = new ClosestApproach(SolarSystemBody.MOON, 300_000.0, meters(flown));

    MissionVerdict verdict = judge(flyby());

    assertEquals(List.of(Kind.TRAJECTORY, Kind.PERILUNE), kinds(verdict));
    assertEquals(result, criterion(verdict, Kind.PERILUNE).result());
    assertEquals(result == Result.MET ? Outcome.REACHED : Outcome.MISSED, verdict.outcome());
  }

  /** However short the flight was asked to be: passing by the Moon is the objective itself. */
  @Test
  void aFlybyThatNeverReachesTheMoonMissesIt() {
    cutOrbitBody = SolarSystemBody.EARTH;

    assertEquals(Outcome.MISSED, judge(flyby()).outcome());
  }

  @Test
  void aLunarOrbitIsJudgedAroundTheMoon() {
    orbit = orbitAround(SolarSystemBody.MOON, 99_000.0, 101_000.0, 90.0, 0.0);

    MissionVerdict verdict = judge(lunarOrbit());

    assertEquals(Outcome.REACHED, verdict.outcome());
    assertEquals(
        List.of(Kind.TRAJECTORY, Kind.LOWEST_ALTITUDE, Kind.HIGHEST_ALTITUDE), kinds(verdict));
  }

  @Test
  void aLunarOrbitFlownAroundTheEarthMissesTheObjective() {
    orbit = earthOrbit(100_000.0, 100_000.0, KOUROU, 0.0);

    assertEquals(Outcome.MISSED, judge(lunarOrbit()).outcome());
  }

  @Test
  void aLunarMissionCutOnItsWayAroundTheEarthMissesTheObjective() {
    cutOrbitBody = SolarSystemBody.EARTH;

    assertEquals(Outcome.MISSED, judge(lunarOrbit()).outcome());
  }

  @Test
  void aLunarOrbitTooShortForARevolutionIsNotJudged() {
    cutOrbitBody = SolarSystemBody.MOON;

    assertEquals(Outcome.NOT_JUDGED, judge(lunarOrbit()).outcome());
  }

  private MissionVerdict judge(MissionSpec spec) {
    return MissionVerdict.of(
        spec,
        new FlightStatistics(
            10_000.0,
            complete,
            new MassBalance(1_000.0, 0.0, 0.0, 1_000.0),
            List.of(new FlightPhase("Coasting", 0.0, 10_000.0, 0.0, 0.0, endAltitude, 7_600.0)),
            List.of(),
            List.of(),
            List.of(),
            null,
            orbit,
            cutOrbitBody,
            approach));
  }

  private static List<Kind> kinds(MissionVerdict verdict) {
    return verdict.criteria().stream().map(Criterion::kind).toList();
  }

  private static Criterion criterion(MissionVerdict verdict, Kind kind) {
    return verdict.criteria().stream()
        .filter(criterion -> criterion.kind() == kind)
        .findFirst()
        .orElseThrow();
  }

  private static double meters(String grouped) {
    return Double.parseDouble(grouped.replace("_", ""));
  }

  private static FlownOrbit earthOrbit(
      double lowest, double highest, double inclinationDeg, double raanDeg) {
    return orbitAround(SolarSystemBody.EARTH, lowest, highest, inclinationDeg, raanDeg);
  }

  private static FlownOrbit orbitAround(
      SolarSystemBody body, double lowest, double highest, double inclinationDeg, double raanDeg) {
    return new FlownOrbit(
        body, 1_000.0, 5_500.0, lowest, highest, lowest, highest, inclinationDeg, raanDeg);
  }

  private static LaunchConfiguration loaded(double disposalReserve) {
    return LaunchConfiguration.fullyLoaded(
        Launchers.FALCON_HEAVY,
        Payloads.EARTH_OBSERVATION_SAT.toSpacecraft(10_000, 77, disposalReserve));
  }

  private static MissionSpec lowOrbit(double perigee, double apogee) {
    return MissionSpec.EarthOrbit.dueEast(
        "LEO", loaded(0), perigee, apogee, "Kourou", KOUROU, -52.77, 0.0, null);
  }

  private static MissionSpec withDisposal() {
    return MissionSpec.EarthOrbit.dueEast(
        "LEO", loaded(500), 400_000.0, 400_000.0, "Kourou", KOUROU, -52.77, 0.0, null);
  }

  private static MissionSpec onPlane(double inclinationDeg, Double raanDeg) {
    return new MissionSpec.EarthOrbit(
        "LEO",
        loaded(0),
        400_000.0,
        400_000.0,
        Math.toRadians(inclinationDeg),
        null,
        raanDeg,
        "Kourou",
        KOUROU,
        -52.77,
        0.0,
        null);
  }

  private static MissionSpec geostationary(double inclinationDeg) {
    return new MissionSpec.Geo(
        "GEO",
        loaded(0),
        400_000.0,
        GEOSTATIONARY,
        inclinationDeg,
        "Kourou",
        KOUROU,
        -52.77,
        0.0,
        null);
  }

  private static MissionSpec flyby() {
    return new MissionSpec.Lunar(
        "Flyby", loaded(0), 400_000.0, 100_000.0, "Kourou", KOUROU, -52.77, 0.0, null, null, null);
  }

  private static MissionSpec lunarOrbit() {
    return new MissionSpec.LunarOrbit(
        "Moon", loaded(0), 400_000.0, 100_000.0, "Kourou", KOUROU, -52.77, 0.0, null, null, null);
  }
}
