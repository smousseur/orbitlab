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
    ScreenRect area = FAR_AWAY;
    float z;
    int closes;

    FakeWindow(String name) {
      this.name = name;
    }

    void close() {
      open = false;
      closes++;
      closed.add(name);
      windows.sendToBack(name);
    }

    HudWindow asWindow() {
      return new HudWindow(name, () -> open, () -> area, depth -> z = depth, this::close);
    }
  }

  private FakeWindow register(String name) {
    FakeWindow window = new FakeWindow(name);
    windows.register(window.asWindow());
    return window;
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

  /** The HUD registers four windows; the one in front has to stay under the menu's catcher, 120. */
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
