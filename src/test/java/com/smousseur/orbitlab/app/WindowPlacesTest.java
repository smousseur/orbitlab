package com.smousseur.orbitlab.app;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.smousseur.orbitlab.app.WindowPlaces.Place;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Which windows have a place of their own, and which open where the interface puts them. */
class WindowPlacesTest {

  private final WindowPlaces places = new WindowPlaces();

  @Test
  void aWindowIsWhereItWasPutLast() {
    places.keep(HudWindow.TELEMETRY, 900f, 640f);
    places.keep(HudWindow.TELEMETRY, 700f, 600f);

    assertEquals(Optional.of(new Place(700f, 600f)), places.of(HudWindow.TELEMETRY));
    assertEquals(Map.of(HudWindow.TELEMETRY, new Place(700f, 600f)), places.all());
  }

  @Test
  void aWindowThatWasNeverMovedHasNoPlace() {
    places.keep(HudWindow.TELEMETRY, 900f, 640f);

    assertEquals(Optional.empty(), places.of(HudWindow.TIMELINE));
  }

  @Test
  void thePlacesOfAnotherLaunchArePutBack() {
    Map<String, Place> saved =
        Map.of(HudWindow.TELEMETRY, new Place(900f, 640f), HudWindow.TIMELINE, new Place(0f, 52f));

    places.putBack(saved);

    assertEquals(saved, places.all());
  }

  @Test
  void theForgottenPlacesLeaveNothingToSave() {
    places.keep(HudWindow.TELEMETRY, 900f, 640f);
    places.keep(HudWindow.TIMELINE, 0f, 52f);

    places.forgetAll();

    assertEquals(Optional.empty(), places.of(HudWindow.TELEMETRY));
    assertEquals(Map.of(), places.all());
  }

  /** A file changed by hand can name a window and give it nothing. */
  @Test
  void aWindowPutBackWithoutAPlaceOpensWhereTheInterfacePutsIt() {
    Map<String, Place> saved = new HashMap<>();
    saved.put(HudWindow.TELEMETRY, null);

    places.putBack(saved);

    assertEquals(Optional.empty(), places.of(HudWindow.TELEMETRY));
    assertEquals(Map.of(), places.all());
  }

  /** It steps aside from the window it explains, until it is moved: a kept place would end that. */
  @Test
  void theHelpIsNeverKept() {
    places.keep(HudWindow.HELP, 700f, 600f);
    places.putBack(Map.of(HudWindow.HELP, new Place(700f, 600f)));

    assertEquals(Map.of(), places.all());
  }
}
