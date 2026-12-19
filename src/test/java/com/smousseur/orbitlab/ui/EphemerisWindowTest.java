package com.smousseur.orbitlab.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.smousseur.orbitlab.app.converters.TimeConverter;
import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.ephemeris.BodySample;
import com.smousseur.orbitlab.simulation.source.EphemerisSource;
import com.smousseur.orbitlab.simulation.source.EphemerisSourceRegistry;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.orekit.time.AbsoluteDate;
import org.orekit.time.TimeScalesFactory;

/** The coverage announced to a user who types a date: whole days, each of them accepted. */
class EphemerisWindowTest {

  private EphemerisSource source;

  @BeforeAll
  static void loadTheTimeScales() {
    OrekitService.get().initialize();
  }

  @AfterEach
  void takeTheSourceBack() {
    EphemerisSourceRegistry.clear(source);
  }

  @Test
  void announcesTheWholeDaysOfABoundHeldInAnotherTimeScale() {
    publish(
        new AbsoluteDate(1990, 1, 1, TimeScalesFactory.getTAI()),
        new AbsoluteDate(2101, 1, 1, TimeScalesFactory.getTAI()));

    assertEquals(Optional.of("1990-01-01 to 2100-12-30"), EphemerisWindow.rangeLabel());
    assertTrue(EphemerisWindow.covers(date("1990-01-01 00:00:00")));
    assertTrue(EphemerisWindow.covers(date("2100-12-30 23:59:59")));
    assertFalse(EphemerisWindow.covers(date("2100-12-31 23:59:59")));
  }

  @Test
  void keepsABoundThatIsAlreadyAWholeDay() {
    publish(date("1990-01-01 00:00:00"), date("2101-01-01 00:00:00"));

    assertEquals(Optional.of("1990-01-01 to 2100-12-31"), EphemerisWindow.rangeLabel());
  }

  @Test
  void dropsADayThatIsOnlyCoveredInPart() {
    publish(date("1990-01-01 06:00:00"), date("2100-12-31 18:00:00"));

    assertEquals(Optional.of("1990-01-02 to 2100-12-30"), EphemerisWindow.rangeLabel());
  }

  @Test
  void announcesNothingWhenNothingBoundsTheDates() {
    publish(null, null);

    assertTrue(EphemerisWindow.rangeLabel().isEmpty());
  }

  private static AbsoluteDate date(String text) {
    return TimeConverter.parseUtcDate(text).orElseThrow();
  }

  private void publish(AbsoluteDate start, AbsoluteDate endExclusive) {
    source =
        new EphemerisSource() {
          @Override
          public BodySample sampleIcrf(SolarSystemBody body, AbsoluteDate date) {
            throw new UnsupportedOperationException();
          }

          @Override
          public Optional<AbsoluteDate> coverageStart() {
            return Optional.ofNullable(start);
          }

          @Override
          public Optional<AbsoluteDate> coverageEndExclusive() {
            return Optional.ofNullable(endExclusive);
          }
        };
    EphemerisSourceRegistry.publish(source);
  }
}
