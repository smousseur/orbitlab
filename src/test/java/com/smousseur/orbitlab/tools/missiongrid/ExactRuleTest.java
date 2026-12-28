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

  private Set<ExactRule> broken(GridCell cell) {
    FlownCell flown = flight.on(cell);
    return Arrays.stream(ExactRule.values())
        .filter(rule -> rule.breach(flown).isPresent())
        .collect(Collectors.toCollection(() -> EnumSet.noneOf(ExactRule.class)));
  }
}
