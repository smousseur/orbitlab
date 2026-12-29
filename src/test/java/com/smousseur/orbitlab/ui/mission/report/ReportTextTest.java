package com.smousseur.orbitlab.ui.mission.report;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** How the report writes its figures. */
class ReportTextTest {

  @Test
  void thousandsAreSpacedAndTheMinusIsOne() {
    assertEquals("12\u202f592", ReportText.number(12_591.6, 0));
    assertEquals("\u22121.2", ReportText.number(-1.2, 1));
    assertEquals("0.0", ReportText.number(-0.04, 1), "no sign in front of nothing");
    assertEquals("+3.4", ReportText.signed(3.4, 1));
    assertEquals("\u22121.2", ReportText.signed(-1.2, 1));
    assertEquals("0.0", ReportText.signed(0.01, 1));
  }

  @ParameterizedTest
  @CsvSource({
    "0, -",
    "0.002, < 0.1 s",
    "0.1, 0.1 s",
    "7, 7.0 s",
    "59.94, 59.9 s",
    "59.96, 1:00",
    "149.4, 2:29",
    "3599.6, 1:00:00",
    "33638, 9:20:38",
    "120038, 1d 09h 20m"
  })
  void aDurationIsReadAtAGlance(double seconds, String text) {
    assertEquals(text, ReportText.duration(seconds));
  }

  @ParameterizedTest
  @CsvSource({"0, T+0:00", "7.4, T+0:07", "149.4, T+2:29", "120038, T+1d 09h 20m"})
  void aDateIsCountedFromLiftoff(double seconds, String text) {
    assertEquals(text, ReportText.at(seconds));
  }

  @ParameterizedTest
  @CsvSource({"0, -", "0.012, < 0.1 m/s", "4.26, 4.3 m/s", "99.96, 100 m/s", "845.3, 845 m/s"})
  void aSmallVelocityKeepsItsDecimal(double velocity, String text) {
    assertEquals(text, ReportText.deltaV(velocity).text());
  }

  @ParameterizedTest
  @CsvSource({"55.6, 56 kg", "999.7, 1.0 t", "7044, 7.0 t", "0, 0 kg", "0.3, < 1 kg"})
  void aMassIsInTonnesPastOne(double mass, String text) {
    assertEquals(text, ReportText.mass(mass).text());
  }

  @ParameterizedTest
  @CsvSource({"400, 400 N", "9999, 10 kN", "934000, 934 kN", "22800000, 22.8 MN"})
  void aThrustIsInTheUnitOfItsSize(double thrust, String text) {
    assertEquals(text, ReportText.thrust(thrust).text());
  }

  /** Both ends are written alike, for one to be held against the other. */
  @ParameterizedTest
  @CsvSource({
    "134200, 399800, 134.2 \u00d7 399.8 km",
    "399600, 400040, 399.6 \u00d7 400.0 km",
    "398000, 35786000, 398 \u00d7 35\u202f786 km"
  })
  void anOrbitIsGivenByItsTwoHeights(double lowest, double highest, String text) {
    assertEquals(text, ReportText.orbit(lowest, highest).text());
  }

  @ParameterizedTest
  @CsvSource({"5.98, 6.0 g", "0.021, 0.02 g", "0.004, < 0.01 g"})
  void aFaintAccelerationIsNotWrittenAsNone(double load, String text) {
    assertEquals(text, ReportText.loadFactor(load).text());
  }
}
