package com.smousseur.orbitlab.tools.missiongrid;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.simulation.mission.statistics.ClosestApproach;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class ExactRuleTest {

  private final FlownCells flight = new FlownCells();

  @Test
  void aSoundFlightBreaksNoRule() {
    assertEquals(Set.of(), broken(FlownCells.LOW_ORBIT));
  }

  @Test
  void aJettisonThatTakesMoreThanItsStageBreaksTheMassRule() {
    flight.jettisoned += 2.0;

    assertEquals(Set.of(ExactRule.MASS), broken(FlownCells.LOW_ORBIT));
  }

  @Test
  void aMassThatVanishesOutsideAJettisonBreaksTheMassRule() {
    flight.remaining -= 2.0;

    assertEquals(Set.of(ExactRule.MASS), broken(FlownCells.LOW_ORBIT));
  }

  @Test
  void aTankThatBurnsMoreThanItsLoadBreaksTheTankRule() {
    flight.burnt = 95_002.0;

    assertEquals(Set.of(ExactRule.TANK), broken(FlownCells.LOW_ORBIT));
  }

  /** What is shown is then short of the flight by the same time. */
  @Test
  void phasesThatDoNotAddUpToTheFlightBreakTheDurationRule() {
    flight.flightSeconds += 2.0;

    assertEquals(Set.of(ExactRule.DURATION, ExactRule.REPORT), broken(FlownCells.LOW_ORBIT));
  }

  @Test
  void anOrbitWithOneEndOffItsTargetBreaksTheTargetRule() {
    flight.highestHeight = 558_000.0;

    assertEquals(Set.of(ExactRule.TARGET), broken(FlownCells.LOW_ORBIT));
  }

  @Test
  void anIncompleteTrajectoryBreaksTheTargetRule() {
    flight.complete = false;

    assertEquals(Set.of(ExactRule.TARGET), broken(FlownCells.LOW_ORBIT));
  }

  @Test
  void aGeostationaryMissionIsJudgedOnItsFinalOrbitAndNotOnItsParkingOne() {
    assertEquals(Set.of(ExactRule.TARGET), broken(FlownCells.GEOSTATIONARY));

    flight.lowestHeight = 35_785_000.0;
    flight.highestHeight = 35_787_000.0;

    assertEquals(Set.of(), broken(FlownCells.GEOSTATIONARY));
  }

  @Test
  void aFlybyIsJudgedOnItsClosestApproachAndNotOnAnOrbit() {
    flight.approach = new ClosestApproach(SolarSystemBody.MOON, 300_000.0, 101_000.0);
    assertEquals(Set.of(), broken(FlownCells.FLYBY));

    flight.approach = null;
    assertEquals(Set.of(ExactRule.TARGET), broken(FlownCells.FLYBY));
    assertEquals("la Lune n'est pas atteinte", targetBreach(FlownCells.FLYBY));
  }

  @Test
  void aMissedOrbitNamesEachFigureThatIsOff() {
    flight.lowestHeight = 540_000.0;
    flight.highestHeight = 558_000.0;

    assertEquals("descend à 540.0 km, monte à 558.0 km", targetBreach(FlownCells.LOW_ORBIT));
  }

  @Test
  void anInclinationOffItsTargetBreaksTheTargetRule() {
    flight.lowestHeight = 35_785_000.0;
    flight.highestHeight = 35_787_000.0;
    flight.inclinationDeg = 0.2;

    assertEquals("vole à 0.200° pour 0.000° demandés", targetBreach(FlownCells.GEOSTATIONARY));
  }

  @Test
  void aDisposalThatStaysAboveTheAirBreaksTheTargetRule() {
    assertEquals("finit à 550.0 km", targetBreach(FlownCells.LOW_ORBIT_WITH_DISPOSAL));

    flight.endAltitude = 0.0;

    assertEquals(Set.of(), broken(FlownCells.LOW_ORBIT_WITH_DISPOSAL));
  }

  @Test
  void aFlightThatReachesNoOrbitSaysItOnce() {
    flight.revolving = false;

    assertEquals("aucune orbite atteinte", targetBreach(FlownCells.LOW_ORBIT));
  }

  /** The grid gives every mission the time it needs: one that cannot be judged is a fault too. */
  @Test
  void aFlightTooShortToBeJudgedBreaksTheTargetRule() {
    flight.revolving = false;
    flight.cutOrbitBody = SolarSystemBody.EARTH;

    assertEquals("vol trop court pour juger l'orbite", targetBreach(FlownCells.LOW_ORBIT));
  }

  @Test
  void linesThatDoNotAccountForTheFlightNameEachGap() {
    flight.ascentDeltaV -= 25.0;
    flight.ascentPropellant -= 40.0;
    flight.flightSeconds += 600.0;

    assertEquals(
        "-25.0 m/s, -40.0 kg, -600 s",
        ExactRule.REPORT.breach(flight.on(FlownCells.LOW_ORBIT)).orElseThrow());
  }

  @Test
  void aLoadNeitherBurntNorDroppedNorAboardBreaksTheReportRule() {
    flight.loaded += 40.0;

    assertEquals(
        "+40.0 kg d'ergol sans emploi",
        ExactRule.REPORT.breach(flight.on(FlownCells.LOW_ORBIT)).orElseThrow());
  }

  private String targetBreach(GridCell cell) {
    return ExactRule.TARGET.breach(flight.on(cell)).orElseThrow();
  }

  private Set<ExactRule> broken(GridCell cell) {
    FlownCell flown = flight.on(cell);
    return Arrays.stream(ExactRule.values())
        .filter(rule -> rule.breach(flown).isPresent())
        .collect(Collectors.toCollection(() -> EnumSet.noneOf(ExactRule.class)));
  }
}
