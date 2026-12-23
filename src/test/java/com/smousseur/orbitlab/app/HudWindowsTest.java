package com.smousseur.orbitlab.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for the window list. No Lemur, no JME: a window is a flag, a rectangle and a depth,
 * and it closes the way a real owner does — it clears its flag, then sends itself to the back.
 */
class HudWindowsTest {

  private static final ScreenRect FAR_AWAY = new ScreenRect(500f, 500f, 600f, 600f);
  private static final ScreenRect HERE = new ScreenRect(0f, 0f, 100f, 100f);

  private final HudSurfaces surfaces = new HudSurfaces();
  private final HudWindows windows = new HudWindows(surfaces);
  private final List<String> closed = new ArrayList<>();

  private final class FakeWindow {
    final String name;
    boolean open = true;
    final boolean companion;
    ScreenRect area = FAR_AWAY;
    float z;
    int closes;
    int placements;

    FakeWindow(String name) {
      this(name, false);
    }

    FakeWindow(String name, boolean companion) {
      this.name = name;
      this.companion = companion;
    }

    void close() {
      open = false;
      closes++;
      closed.add(name);
      windows.sendToBack(name);
    }

    HudWindow asWindow() {
      return new HudWindow(
          name,
          () -> open,
          () -> area,
          () -> placements++,
          depth -> z = depth,
          this::close,
          companion);
    }
  }

  private FakeWindow register(String name) {
    return register(new FakeWindow(name));
  }

  private FakeWindow register(FakeWindow window) {
    windows.register(window.asWindow());
    return window;
  }

  private FakeWindow registerCompanion() {
    return register(new FakeWindow("help", true));
  }

  @Test
  void windowsStackInRegistrationOrder() {
    FakeWindow a = register("a");
    FakeWindow b = register("b");
    FakeWindow c = register("c");

    assertEquals(20f, a.z);
    assertEquals(40f, b.z);
    assertEquals(60f, c.z);
  }

  /** The one in front has to stay under the menus: {@code UiLayersTest} counts them all. */
  @Test
  void fourWindowsStackEveryTwentyUnits() {
    FakeWindow a = register("a");
    FakeWindow b = register("b");
    FakeWindow c = register("c");
    FakeWindow d = register("d");

    windows.bringToFront("a");

    assertEquals(20f, b.z);
    assertEquals(40f, c.z);
    assertEquals(60f, d.z);
    assertEquals(80f, a.z);
  }

  @Test
  void everyWindowIsPutAtItsPlaceOpenOrNotWithoutChangingTheOrder() {
    FakeWindow a = register("a");
    FakeWindow b = register("b");
    FakeWindow help = registerCompanion();
    windows.bringToFront("a");
    b.open = false;
    long requests = windows.requests();

    windows.placeAll();

    assertEquals(List.of(1, 1, 1), List.of(a.placements, b.placements, help.placements));
    assertEquals(List.of(60f, 20f, 40f), List.of(a.z, b.z, help.z));
    assertEquals(requests, windows.requests());
  }

  @Test
  void bringingToFrontRestacksTheOthers() {
    FakeWindow a = register("a");
    FakeWindow b = register("b");
    FakeWindow c = register("c");

    windows.bringToFront("a");

    assertEquals(20f, b.z);
    assertEquals(40f, c.z);
    assertEquals(60f, a.z);
  }

  @Test
  void sendingToBackRestacksTheOthers() {
    FakeWindow a = register("a");
    FakeWindow b = register("b");
    FakeWindow c = register("c");

    windows.sendToBack("c");

    assertEquals(20f, c.z);
    assertEquals(40f, a.z);
    assertEquals(60f, b.z);
  }

  @Test
  void depthsArePushedEvenWhenTheOrderDoesNotChange() {
    register("a");
    register("b");
    FakeWindow c = register("c");
    c.z = 0f;

    windows.bringToFront("c");

    assertEquals(60f, c.z);
  }

  @Test
  void focusIsTheLastWindowClickedOrRequested() {
    register("a");
    register("b");
    register("c");

    windows.bringToFront("c");
    windows.bringToFront("a");

    assertEquals(Optional.of("a"), windows.focused());
  }

  /** Both timelines are open from the start, without the user having asked for them. */
  @Test
  void anOpenWindowNobodyAskedForHasNoFocus() {
    register("a");
    register("b");

    assertEquals(Optional.empty(), windows.focused());
  }

  @Test
  void closingTheFocusedWindowGivesTheFocusBackToThePreviousOne() {
    FakeWindow a = register("a");
    FakeWindow b = register("b");
    register("c");
    windows.bringToFront("b");
    windows.bringToFront("a");

    a.close();
    assertEquals(Optional.of("b"), windows.focused());

    b.close();
    assertEquals(Optional.empty(), windows.focused());
  }

  @Test
  void aClosedWindowThatComesBackByItselfHasLostItsFocus() {
    FakeWindow a = register("a");
    windows.bringToFront("a");
    a.close();

    a.open = true;

    assertEquals(Optional.empty(), windows.focused());
  }

  /** A window may be brought to the front one frame before its owner really opens it. */
  @Test
  void aWindowRequestedBeforeItOpensTakesTheFocusOnceOpen() {
    FakeWindow a = register("a");
    a.open = false;

    windows.bringToFront("a");
    assertEquals(Optional.empty(), windows.focused());

    a.open = true;
    assertEquals(Optional.of("a"), windows.focused());
  }

  /** A click on the window already in front leaves the order alone, and is still a click. */
  @Test
  void everyRequestIsCountedEvenOnTheFocusedWindow() {
    register("a");
    long before = windows.requests();

    windows.bringToFront("a");
    windows.bringToFront("a");

    assertEquals(before + 2, windows.requests());
  }

  @Test
  void theAreaOfAWindowIsReadByName() {
    FakeWindow a = register("a");
    a.area = HERE;

    assertEquals(HERE, windows.drawnArea("a"));

    a.open = false;
    assertEquals(ScreenRect.EMPTY, windows.drawnArea("a"));
  }

  @Test
  void aWindowIsCoveredOnlyByAnOpenWindowInFront() {
    FakeWindow a = register("a");
    FakeWindow b = register("b");
    a.area = HERE;
    b.area = new ScreenRect(50f, 50f, 150f, 150f);

    assertTrue(windows.isCovered("a"));

    b.open = false;
    assertFalse(windows.isCovered("a"));

    b.open = true;
    assertFalse(windows.isCovered("b"));

    b.area = new ScreenRect(100f, 0f, 200f, 100f);
    assertFalse(windows.isCovered("a"));
  }

  @Test
  void aMenuEntryOpensAClosedWindowInFront() {
    FakeWindow a = register("a");
    register("b");
    register("c");
    a.open = false;
    int[] opened = {0};

    windows.activateFromMenu(
        "a",
        () -> {
          opened[0]++;
          a.open = true;
        });

    assertEquals(1, opened[0]);
    assertEquals(60f, a.z);
  }

  @Test
  void aMenuEntryRaisesACoveredWindow() {
    FakeWindow a = register("a");
    FakeWindow b = register("b");
    register("c");
    a.area = HERE;
    b.area = HERE;
    int[] opened = {0};

    windows.activateFromMenu("a", () -> opened[0]++);

    assertEquals(60f, a.z);
    assertEquals(0, opened[0]);
    assertEquals(0, a.closes);
  }

  @Test
  void aMenuEntryClosesAFullyVisibleWindowEvenWithoutFocus() {
    FakeWindow a = register("a");
    register("b");
    register("c");
    a.area = HERE;

    windows.activateFromMenu("a", () -> {});

    assertEquals(1, a.closes);
    assertFalse(a.open);
  }

  @Test
  void closingByNameRunsTheWindowsOwnCloseAction() {
    FakeWindow a = register("a");
    register("b");

    windows.close("a");

    assertEquals(1, a.closes);
    assertFalse(a.open);
    assertEquals(20f, a.z);
  }

  @Test
  void closingByNameLeavesAClosedWindowAlone() {
    FakeWindow a = register("a");
    a.close();

    windows.close("a");

    assertEquals(1, a.closes);
  }

  @Test
  void escapeClosesWindowsFrontToBack() {
    register("a");
    register("b");
    register("c");
    windows.bringToFront("a");

    assertTrue(surfaces.dismissTopmost());
    assertTrue(surfaces.dismissTopmost());
    assertTrue(surfaces.dismissTopmost());
    assertFalse(surfaces.dismissTopmost());

    assertEquals(List.of("a", "c", "b"), closed);
  }

  @Test
  void aWindowThatOpensByItselfStaysBehind() {
    register("a");
    FakeWindow b = register("b");
    register("c");
    windows.bringToFront("c");
    b.close();

    b.open = true;

    assertEquals(20f, b.z);
    assertEquals(Optional.of("c"), windows.focused());
  }

  // -----------------------------------------------------------------------------------------------
  // The companion
  // -----------------------------------------------------------------------------------------------

  @Test
  void theCompanionStacksLikeAnyWindow() {
    FakeWindow help = registerCompanion();
    FakeWindow a = register("a");

    windows.bringToFront("help");
    assertEquals(20f, a.z);
    assertEquals(40f, help.z);

    windows.bringToFront("a");
    assertEquals(20f, help.z);
    assertEquals(40f, a.z);
  }

  /** It is about the window the user works in, and would otherwise be about itself. */
  @Test
  void aClickOnTheCompanionIsNotAFocus() {
    registerCompanion();
    register("a");
    windows.bringToFront("a");
    long requests = windows.requests();

    windows.bringToFront("help");

    assertEquals(Optional.of("a"), windows.focused());
    assertEquals(requests, windows.requests());
  }

  @Test
  void aModalThatOpensStandsInFrontOfTheCompanion() {
    FakeWindow a = register("a");
    FakeWindow help = registerCompanion();
    windows.bringToFront("help");

    windows.modalUp(() -> HERE);

    assertEquals(HudWindows.COMPANION_UNDER_MODAL_DEPTH, help.z);
    assertEquals(20f, a.z, "the others stay under the backdrop");
  }

  @Test
  void overAModalTheCompanionAndTheModalComeInFrontInTurn() {
    register("a");
    FakeWindow help = registerCompanion();
    windows.modalUp(() -> HERE);

    windows.bringToFront("help");
    assertEquals(HudWindows.COMPANION_OVER_MODAL_DEPTH, help.z);

    windows.pressModal(50f, 50f);
    assertEquals(HudWindows.COMPANION_UNDER_MODAL_DEPTH, help.z);
  }

  /** The backdrop, a notice card: nothing the user turns to. */
  @Test
  void aPressBesideTheModalLeavesTheCompanionInFront() {
    FakeWindow help = registerCompanion();
    windows.modalUp(() -> HERE);
    windows.bringToFront("help");

    windows.pressModal(500f, 50f);

    assertEquals(HudWindows.COMPANION_OVER_MODAL_DEPTH, help.z);
  }

  @Test
  void onceTheModalIsGoneTheCompanionIsBackAmongTheWindows() {
    FakeWindow a = register("a");
    FakeWindow help = registerCompanion();
    windows.modalUp(() -> HERE);
    windows.pressModal(50f, 50f);

    windows.modalDown();
    assertEquals(20f, a.z);
    assertEquals(40f, help.z, "the rank it had");

    windows.pressModal(50f, 50f);
    assertEquals(40f, help.z, "no modal left to press");
  }

  @Test
  void aModalInFrontCoversTheCompanionWhereTheyOverlap() {
    FakeWindow help = registerCompanion();
    help.area = new ScreenRect(50f, 50f, 150f, 150f);
    windows.modalUp(() -> HERE);
    assertTrue(windows.isCovered("help"));

    windows.bringToFront("help");
    assertFalse(windows.isCovered("help"));

    windows.pressModal(10f, 10f);
    help.area = FAR_AWAY;
    assertFalse(windows.isCovered("help"));
  }

  /** The surface at 201 is the modal, as its owner registers it. */
  @Test
  void escapeSendsAwayTheCompanionOrTheModalWhicheverIsInFront() {
    boolean[] modalOpen = {true};
    surfaces.register(new HudSurface("modal", 201f, () -> modalOpen[0], () -> closed.add("modal")));
    registerCompanion();
    windows.modalUp(() -> HERE);

    surfaces.dismissTopmost();
    assertEquals(List.of("modal"), closed);

    windows.bringToFront("help");
    surfaces.dismissTopmost();
    assertEquals(List.of("modal", "help"), closed);
  }

  // PMD.CloseResource: closing the handle is what this test asserts on.
  @Test
  @SuppressWarnings("PMD.CloseResource")
  void unregisteringRemovesTheWindowFromBothRegistries() throws Exception {
    FakeWindow a = new FakeWindow("a");
    AutoCloseable handle = windows.register(a.asWindow());
    FakeWindow b = register("b");
    FakeWindow c = register("c");
    assertTrue(windows.isOpen("a"));
    assertTrue(surfaces.isOpen("a"));

    handle.close();

    assertFalse(windows.isOpen("a"));
    assertFalse(surfaces.isOpen("a"));
    assertEquals(20f, b.z);
    assertEquals(40f, c.z);
  }

  @Test
  void unknownAndDuplicateNamesAreRejected() {
    register("a");

    assertThrows(IllegalArgumentException.class, () -> windows.bringToFront("nope"));
    assertThrows(IllegalArgumentException.class, () -> windows.sendToBack("nope"));
    assertThrows(IllegalArgumentException.class, () -> windows.activateFromMenu("nope", () -> {}));
    assertThrows(IllegalArgumentException.class, () -> windows.close("nope"));
    assertThrows(IllegalArgumentException.class, () -> windows.drawnArea("nope"));
    assertThrows(IllegalArgumentException.class, () -> register("a"));
  }
}
