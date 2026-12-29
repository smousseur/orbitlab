package com.smousseur.orbitlab.ui.mission.report;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.operation.MissionSpec;
import com.smousseur.orbitlab.simulation.mission.statistics.ClosestApproach;
import com.smousseur.orbitlab.ui.mission.report.ReportPage.Tone;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** What the top of the report says of the objective, and why. */
class VerdictTextTest {

  private final MadeUpFlight flight = new MadeUpFlight();

  @BeforeAll
  static void loadOrekit() {
    OrekitService.get().initialize();
  }

  @Test
  void aReachedObjectiveNeedsNoExplanation() {
    ReportPage.Verdict verdict = flight.page().verdict();

    assertEquals("OBJECTIVE REACHED", verdict.text());
    assertEquals(Tone.GOOD, verdict.tone());
    assertEquals(List.of(), verdict.reasons());
  }

  @Test
  void eachMissedFigureSaysByHowMuch() {
    flight.orbit =
        MadeUpFlight.orbit(
            SolarSystemBody.EARTH,
            MadeUpFlight.GEOSTATIONARY - 45_600.0,
            MadeUpFlight.GEOSTATIONARY + 12_300.0);

    ReportPage.Verdict verdict = flight.page().verdict();

    assertEquals("OBJECTIVE MISSED", verdict.text());
    assertEquals(Tone.BAD, verdict.tone());
    assertEquals(
        List.of(
            "Lowest altitude is 45.6 km below the target, 7.5 km allowed.",
            "Highest altitude is 12.3 km above the target, 7.5 km allowed."),
        verdict.reasons());
  }

  @Test
  void aMissedInclinationIsInDegrees() {
    MissionSpec tilted =
        new MissionSpec.Geo(
            "GEO-001",
            MadeUpFlight.geostationary("GEO-001").configuration(),
            400_000.0,
            MadeUpFlight.GEOSTATIONARY,
            0.5,
            null,
            5.236,
            -52.769,
            14.0,
            null);

    assertEquals(
        List.of("Inclination is 0.496\u00b0 below the target, 0.12\u00b0 allowed."),
        flight.page(tilted).verdict().reasons());
  }

  @Test
  void aFlightCutTooSoonIsNotJudged() {
    flight.orbit = null;
    flight.cut = true;

    ReportPage.Verdict verdict = flight.page().verdict();

    assertEquals("NOT JUDGED", verdict.text());
    assertEquals(Tone.WARNING, verdict.tone());
    assertEquals(
        List.of("The flight ends before a full revolution of its final orbit."), verdict.reasons());
  }

  /** One sentence for the two altitudes and the inclination no orbit gives. */
  @Test
  void aFlightLeftOnNoOrbitSaysItOnce() {
    flight.orbit = null;
    flight.complete = false;

    assertEquals(
        List.of(
            "The trajectory stops before its planned end.",
            "The flight does not end on an orbit around the Earth."),
        flight.page().verdict().reasons());
    assertEquals(
        List.of(
            "The trajectory stops before its planned end.",
            "The flight does not end on an orbit around the Moon."),
        flight.page(MadeUpFlight.lunarOrbit()).verdict().reasons());
  }

  @Test
  void aFlybyThatMissesTheMoonSaysSo() {
    flight.orbit = null;

    assertEquals(
        List.of("The flight never reaches the Moon."),
        flight.page(MadeUpFlight.flyby()).verdict().reasons());
  }

  @Test
  void aPeriluneIsMissedLikeAnyAltitude() {
    flight.orbit = null;
    flight.approach = new ClosestApproach(SolarSystemBody.MOON, 380_000.0, 120_000.0);

    assertEquals(
        List.of("Perilune is 20.0 km above the target, 7.5 km allowed."),
        flight.page(MadeUpFlight.flyby()).verdict().reasons());
  }

  @Test
  void aFlightThatStaysUpMissesItsReentry() {
    flight.orbit = MadeUpFlight.orbit(SolarSystemBody.EARTH, 400_000.0, 400_000.0);
    flight.endAltitude = 412_000.0;

    List<String> reasons = flight.page(MadeUpFlight.deorbited()).verdict().reasons();

    assertEquals(
        List.of("The flight ends at 412.0 km, reentry asks for less than 100 km."), reasons);
    assertTrue(flight.page(MadeUpFlight.lowOrbit(400e3, 400e3)).verdict().reasons().isEmpty());
  }
}
