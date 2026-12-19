package com.smousseur.orbitlab.ui.mission.wizard.step;

import static org.junit.jupiter.api.Assertions.assertEquals;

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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.orekit.time.AbsoluteDate;

/** The line below the launch date: when the mission leaves, or what is wrong with the date. */
class LaunchDateHelpTest {

  private static final EphemerisSource TWO_CENTURIES =
      new EphemerisSource() {
        @Override
        public BodySample sampleIcrf(SolarSystemBody body, AbsoluteDate date) {
          throw new UnsupportedOperationException();
        }

        @Override
        public Optional<AbsoluteDate> coverageStart() {
          return TimeConverter.parseUtcDate("1990-01-01");
        }

        @Override
        public Optional<AbsoluteDate> coverageEndExclusive() {
          return TimeConverter.parseUtcDate("2100-12-31");
        }
      };

  @BeforeAll
  static void loadTheTimeScales() {
    OrekitService.get().initialize();
  }

  @AfterEach
  void takeTheSourceBack() {
    EphemerisSourceRegistry.clear(TWO_CENTURIES);
  }

  @Test
  void saysTheMissionLeavesAtTheDateWhenItWaitsForNothing() {
    assertEquals("the mission leaves at this date", LaunchDateHelp.sentence(false, false));
  }

  @Test
  void saysTheDateIsTheEarliestOneWhenTheMissionWaitsForAWindow() {
    assertEquals(
        "earliest date - leaves at the next launch window", LaunchDateHelp.sentence(false, true));
  }

  @Test
  void saysTheDateIsTheOneOfTheWindowThatWasChosen() {
    assertEquals("best instant of the chosen launch window", LaunchDateHelp.sentence(true, true));
  }

  @ParameterizedTest
  @ValueSource(strings = {"2026-12-19 19:40:10", "2026-12-19", "2026-12-19T19:40:10Z"})
  void takesTheDatesTheApplicationWrites(String text) {
    EphemerisSourceRegistry.publish(TWO_CENTURIES);

    assertEquals(Optional.empty(), LaunchDateHelp.refusal(text));
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "tomorrow", "19/12/2026", "2026-02-30 00:00:00"})
  void namesTheFormatOfWhatIsNoDate(String text) {
    assertEquals(Optional.of("expected: yyyy-MM-dd HH:mm:ss"), LaunchDateHelp.refusal(text));
  }

  @ParameterizedTest
  @ValueSource(strings = {"1989-12-31 23:59:59", "2101-06-01"})
  void namesTheDaysThatAreCovered(String text) {
    EphemerisSourceRegistry.publish(TWO_CENTURIES);

    assertEquals(
        Optional.of("outside ephemeris coverage: 1990-01-01 to 2100-12-30"),
        LaunchDateHelp.refusal(text));
  }
}
