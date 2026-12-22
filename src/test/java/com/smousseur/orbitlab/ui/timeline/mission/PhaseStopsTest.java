package com.smousseur.orbitlab.ui.timeline.mission;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Arrays;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.orekit.time.AbsoluteDate;

/** Where the "previous phase" and "next phase" buttons stop. */
class PhaseStopsTest {

  /** Two transitions a millisecond apart, two at two seconds, one alone. */
  private final PhaseStops stops = stopsAt(150.0, 150.001, 180.0, 182.0, 3000.0);

  @Test
  void transitionsLessThanASecondApartAreOneStop() {
    assertEquals(4, stops.stops().size());
    assertEquals(2, stopsAt(10.0, 11.0).stops().size());
    assertEquals(1, stopsAt(10.0, 10.999).stops().size());
  }

  /** Measured from the previous transition, a chain of short gaps would make one endless stop. */
  @Test
  void theGapIsMeasuredFromTheFirstTransitionOfAStop() {
    assertEquals(2, stopsAt(10.0, 10.6, 11.2).stops().size());
  }

  @Test
  void nextGoesToTheFirstStopAheadOfTheClock() {
    assertEquals(at(150.0), stops.after(date(-10.0)));
    assertEquals(at(180.0), stops.after(date(150.0)));
    assertEquals(at(182.0), stops.after(date(181.0)));
    assertEquals(Optional.empty(), stops.after(date(3000.0)));
  }

  @Test
  void previousGoesBackToTheStartOfThePhase() {
    assertEquals(at(3000.0), stops.before(date(9000.0)));
    assertEquals(at(182.0), stops.before(date(182.1)));
    assertEquals(at(180.0), stops.before(date(182.0)));
    assertEquals(Optional.empty(), stops.before(date(150.0)));
  }

  /** The list can put the clock on the second of two transitions: they are the same stop. */
  @Test
  void aClockOnTheLastTransitionOfAStopIsOnThatStop() {
    assertEquals(Optional.empty(), stops.before(date(150.001)));
    assertEquals(at(180.0), stops.after(date(150.001)));
  }

  @Test
  void aMissionWithoutTransitionsHasNowhereToGo() {
    assertEquals(Optional.empty(), PhaseStops.NONE.after(date(0.0)));
    assertEquals(Optional.empty(), PhaseStops.NONE.before(date(0.0)));
  }

  private static PhaseStops stopsAt(double... seconds) {
    return PhaseStops.ofTransitions(Arrays.stream(seconds).mapToObj(PhaseStopsTest::date).toList());
  }

  private static Optional<AbsoluteDate> at(double seconds) {
    return Optional.of(date(seconds));
  }

  private static AbsoluteDate date(double seconds) {
    return AbsoluteDate.J2000_EPOCH.shiftedBy(seconds);
  }
}
