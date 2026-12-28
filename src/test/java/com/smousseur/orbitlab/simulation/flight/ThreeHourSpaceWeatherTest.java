package com.smousseur.orbitlab.simulation.flight;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.smousseur.orbitlab.simulation.OrekitService;
import java.io.Serial;
import java.util.Random;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.orekit.models.earth.atmosphere.NRLMSISE00InputParameters;
import org.orekit.models.earth.atmosphere.data.CssiSpaceWeatherData;
import org.orekit.time.AbsoluteDate;
import org.orekit.time.TimeScale;
import org.orekit.time.TimeScalesFactory;

/** The indices must be those of the file, to the bit, and be read from it once per slot. */
class ThreeHourSpaceWeatherTest {

  private static final double SLOT = 10_800.0;

  private static TimeScale utc;

  @BeforeAll
  static void initOrekit() {
    OrekitService.get().initialize();
    utc = TimeScalesFactory.getUTC();
  }

  /** In 2024 the file holds observed indices, which change every slot; in 2026, predicted ones. */
  @Test
  void theIndicesAreThoseOfTheFile() {
    CssiSpaceWeatherData file =
        new CssiSpaceWeatherData(CssiSpaceWeatherData.DEFAULT_SUPPORTED_NAMES);
    ThreeHourSpaceWeather weather = new ThreeHourSpaceWeather(file, utc);
    Random random = new Random(1);

    for (String day : new String[] {"2024-05-10", "2024-10-28", "2026-01-01", "2026-12-26"}) {
      AbsoluteDate midnight = new AbsoluteDate(day, utc);
      for (int i = 0; i < 2_000; i++) {
        assertSameIndices(file, weather, midnight.shiftedBy(random.nextDouble() * 24 * SLOT));
      }
      for (int slot = 0; slot < 24; slot++) {
        AbsoluteDate change = midnight.shiftedBy(slot * SLOT);
        assertSameIndices(file, weather, change.shiftedBy(-1.0e-3));
        assertSameIndices(file, weather, change);
        assertSameIndices(file, weather, change.shiftedBy(1.0e-3));
      }
    }
  }

  @Test
  void theSourceIsReadOncePerSlot() {
    CountingSource source = new CountingSource();
    ThreeHourSpaceWeather weather = new ThreeHourSpaceWeather(source, utc);
    AbsoluteDate noon = new AbsoluteDate("2026-01-01T12:00:00", utc);

    for (double t = 0.0; t < SLOT; t += 100.0) {
      weather.getDailyFlux(noon.shiftedBy(t));
      weather.getAverageFlux(noon.shiftedBy(t));
      weather.getAp(noon.shiftedBy(t));
    }
    assertEquals(1, source.reads);

    weather.getAp(noon.shiftedBy(SLOT));
    assertEquals(2, source.reads);
  }

  /** The caller owns the array it gets, and may write into it. */
  @Test
  void whatACallerDoesToItsIndicesStaysWithIt() {
    ThreeHourSpaceWeather weather = new ThreeHourSpaceWeather(new CountingSource(), utc);
    AbsoluteDate date = new AbsoluteDate("2026-01-01T12:00:00", utc);

    weather.getAp(date)[0] = -1.0;

    assertArrayEquals(new double[] {4.0}, weather.getAp(date));
  }

  private static void assertSameIndices(
      NRLMSISE00InputParameters file, ThreeHourSpaceWeather weather, AbsoluteDate date) {
    assertEquals(file.getDailyFlux(date), weather.getDailyFlux(date), 0.0);
    assertEquals(file.getAverageFlux(date), weather.getAverageFlux(date), 0.0);
    assertArrayEquals(file.getAp(date), weather.getAp(date), 0.0);
  }

  private static final class CountingSource implements NRLMSISE00InputParameters {
    @Serial private static final long serialVersionUID = 1L;

    private int reads;

    @Override
    public AbsoluteDate getMinDate() {
      return AbsoluteDate.PAST_INFINITY;
    }

    @Override
    public AbsoluteDate getMaxDate() {
      return AbsoluteDate.FUTURE_INFINITY;
    }

    @Override
    public double getDailyFlux(AbsoluteDate date) {
      return 150.0;
    }

    @Override
    public double getAverageFlux(AbsoluteDate date) {
      return 140.0;
    }

    @Override
    public double[] getAp(AbsoluteDate date) {
      reads++;
      return new double[] {4.0};
    }
  }
}
