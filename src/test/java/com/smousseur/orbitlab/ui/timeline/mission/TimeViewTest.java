package com.smousseur.orbitlab.ui.timeline.mission;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The part of a flight the mission track shows. */
class TimeViewTest {

  private static final double FLIGHT = 300_000.0;
  private final TimeView whole = TimeView.whole(FLIGHT);

  @Test
  void aDateKeepsItsPlaceWhileTheScaleChanges() {
    TimeView view = whole;
    double anchor = 90_000.0;
    for (int i = 0; i < 10; i++) {
      view = view.zoomed(1.5, anchor);
      assertEquals(0.3, (anchor - view.from()) / view.length(), 1e-9);
    }
  }

  @Test
  void itStopsAtAMinuteAndAtTheWholeFlight() {
    TimeView closest = whole.zoomed(1e9, 100.0);
    assertEquals(TimeView.SHORTEST_SECONDS, closest.length());
    assertFalse(closest.canZoomIn());
    assertTrue(whole.canZoomIn());
    assertEquals(whole, closest.zoomed(1e-9, 100.0));
  }

  @Test
  void itNeverLeavesTheFlight() {
    TimeView view = whole.zoomed(100.0, 0.0);
    assertEquals(0.0, view.movedBy(-1e6).from());
    assertEquals(FLIGHT, view.movedBy(1e6).to(), 1e-6);
    assertEquals(0.0, view.centredOn(-10.0).from());
    assertEquals(FLIGHT, view.startingAt(FLIGHT).to(), 1e-6);
  }

  @Test
  void aFlightShorterThanAMinuteIsShownWhole() {
    TimeView shortFlight = TimeView.whole(40.0);
    assertTrue(shortFlight.isWhole());
    assertFalse(shortFlight.canZoomIn());
    assertEquals(shortFlight, shortFlight.zoomed(4.0, 20.0));
  }
}
