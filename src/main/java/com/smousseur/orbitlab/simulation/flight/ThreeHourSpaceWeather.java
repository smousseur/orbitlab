package com.smousseur.orbitlab.simulation.flight;

import java.io.Serial;
import java.util.Objects;
import org.orekit.models.earth.atmosphere.NRLMSISE00InputParameters;
import org.orekit.time.AbsoluteDate;
import org.orekit.time.DateComponents;
import org.orekit.time.DateTimeComponents;
import org.orekit.time.TimeComponents;
import org.orekit.time.TimeScale;

/**
 * The solar and geomagnetic indices of a source that gives them by slots of three hours, read once
 * per slot and kept for the next dates that fall in it.
 *
 * <p>The CSSI file is such a source: every index it returns holds from one multiple of three hours
 * UTC to the next, and it looks some twenty of them up, date by date, each time the density of the
 * air is asked for. A trial ascent asks for it some 4 000 times over a quarter of an hour. Keeping
 * the slot takes 15 % off the search of an ascent and changes no figure.
 *
 * <p>Only the last slot is kept. Several threads may read it at once: they fly the same quarter of
 * an hour.
 */
public final class ThreeHourSpaceWeather implements NRLMSISE00InputParameters {
  @Serial private static final long serialVersionUID = 1L;

  private static final int SLOT_HOURS = 3;
  private static final int LAST_SLOT = 24 / SLOT_HOURS - 1;

  private final NRLMSISE00InputParameters source;
  private final TimeScale utc;
  private transient volatile Slot last;

  /** What the source gives from {@code start} up to {@code end}, excluded. */
  private record Slot(
      AbsoluteDate start, AbsoluteDate end, double dailyFlux, double averageFlux, double[] ap) {

    boolean holds(AbsoluteDate date) {
      return date.compareTo(start) >= 0 && date.compareTo(end) < 0;
    }
  }

  /**
   * @param source the indices, constant over each slot of three hours of the UTC day
   * @param utc the UTC time scale, which the slots are cut in
   */
  public ThreeHourSpaceWeather(NRLMSISE00InputParameters source, TimeScale utc) {
    this.source = Objects.requireNonNull(source, "source");
    this.utc = Objects.requireNonNull(utc, "utc");
  }

  @Override
  public AbsoluteDate getMinDate() {
    return source.getMinDate();
  }

  @Override
  public AbsoluteDate getMaxDate() {
    return source.getMaxDate();
  }

  @Override
  public double getDailyFlux(AbsoluteDate date) {
    return slotOf(date).dailyFlux();
  }

  @Override
  public double getAverageFlux(AbsoluteDate date) {
    return slotOf(date).averageFlux();
  }

  @Override
  public double[] getAp(AbsoluteDate date) {
    return slotOf(date).ap().clone();
  }

  private Slot slotOf(AbsoluteDate date) {
    Slot slot = last;
    if (slot == null || !slot.holds(date)) {
      slot = read(date);
      last = slot;
    }
    return slot;
  }

  private Slot read(AbsoluteDate date) {
    DateTimeComponents components = date.getComponents(utc);
    DateComponents day = components.getDate();
    int slot = components.getTime().getHour() / SLOT_HOURS;
    AbsoluteDate end =
        slot == LAST_SLOT
            ? new AbsoluteDate(new DateComponents(day, 1), TimeComponents.H00, utc)
            : startOf(day, slot + 1);
    return new Slot(
        startOf(day, slot),
        end,
        source.getDailyFlux(date),
        source.getAverageFlux(date),
        source.getAp(date));
  }

  private AbsoluteDate startOf(DateComponents day, int slot) {
    return new AbsoluteDate(day, new TimeComponents(slot * SLOT_HOURS, 0, 0.0), utc);
  }
}
