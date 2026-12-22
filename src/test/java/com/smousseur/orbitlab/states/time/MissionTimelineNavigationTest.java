package com.smousseur.orbitlab.states.time;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.simsilica.lemur.Label;
import com.simsilica.lemur.event.MouseEventControl;
import com.smousseur.orbitlab.app.HudSurface;
import com.smousseur.orbitlab.app.HudWindow;
import com.smousseur.orbitlab.ui.ShownTooltips;
import com.smousseur.orbitlab.ui.SimulatedPointer;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Going from phase to phase on the mission timeline: by a click on its track, by the list of a
 * group of markers and by the two buttons of its header.
 */
class MissionTimelineNavigationTest extends MissionTimelineTestBase {

  @Test
  void aClickOnALoneMarkerGoesToItsTransition() {
    clickOnTrackAt(5_000.0 + 40.0);

    assertEquals(5_000.0, elapsed());
    assertNull(list());
  }

  @Test
  void aClickOnAGroupListsItsTransitionsAndLeavesTheClock() {
    clickOnTrackAt(100.0);

    assertEquals(-10.0, elapsed());
    assertEquals(
        List.of("B", "T+1 min 40 s", "C", "T+1 min 40 s", "D", "T+1 min 42 s"),
        list().descendantMatches(Label.class).stream().map(Label::getText).toList());
  }

  @Test
  void aRowGoesToItsTransitionAndTheClockGoesOnPlaying() {
    context.clock().play();
    clickOnTrackAt(100.0);

    SimulatedPointer.click(SimulatedPointer.targets(list()).getLast());

    assertEquals(102.0, elapsed());
    assertTrue(context.clock().isPlaying());
    assertNull(list());
  }

  @Test
  void escapeClosesTheListBeforeTheWindow() {
    clickOnTrackAt(100.0);
    assertTrue(context.hudSurfaces().isOpen(HudSurface.TRACK_LIST));

    context.hudSurfaces().dismissTopmost();
    assertNull(list());
    assertTrue(context.hudWindows().isOpen(HudWindow.MISSION_TIMELINE));

    context.hudSurfaces().dismissTopmost();
    assertFalse(context.hudWindows().isOpen(HudWindow.MISSION_TIMELINE));
  }

  @Test
  void theListGoesWithItsWindow() {
    clickOnTrackAt(100.0);

    context.hudWindows().close(HudWindow.MISSION_TIMELINE);

    assertNull(list());
  }

  @Test
  void theButtonsGoFromStopToStopAndBack() {
    assertEquals(List.of(100.0, 102.0, 5_000.0), pressUntilGrey(NEXT));
    assertEquals(List.of(102.0, 100.0), pressUntilGrey(PREVIOUS));
  }

  /** Between two clicks the clock runs on, past the stop, and past several at a high speed. */
  @ParameterizedTest
  @ValueSource(doubles = {1.0, 10.0, 10_000.0})
  void previousGoesOnBackWhileTheClockPlays(double speed) {
    goTo(9_000.0);
    context.clock().setSpeed(speed);
    context.clock().play();

    assertEquals(List.of(5_000.0, 102.0, 100.0), pressWhilePlaying(PREVIOUS, 3));
  }

  @Test
  void nextGoesOnForwardWhileTheClockRewinds() {
    context.clock().setSpeed(-10.0);
    context.clock().play();

    assertEquals(List.of(100.0, 102.0, 5_000.0), pressWhilePlaying(NEXT, 3));
  }

  @Test
  void theButtonsLeaveTheClockPlaying() {
    context.clock().play();
    SimulatedPointer.click(wearing(NEXT));

    assertTrue(context.clock().isPlaying());
  }

  /** Grey, a button leaves the pointer to the window it stands on, which can be moved by it. */
  @Test
  void aButtonWithNowhereToGoListensToNothing() {
    assertNull(wearing(PREVIOUS).getControl(MouseEventControl.class));
    assertNotNull(wearing(NEXT).getControl(MouseEventControl.class));

    goTo(6_000.0);

    assertNotNull(wearing(PREVIOUS).getControl(MouseEventControl.class));
    assertNull(wearing(NEXT).getControl(MouseEventControl.class));
  }

  @Test
  void theButtonsSayWhereTheyGo() {
    goTo(1_000.0);

    assertEquals(List.of("Previous phase"), ShownTooltips.saidBy(wearing(PREVIOUS)));
    assertEquals(List.of("Next phase"), ShownTooltips.saidBy(wearing(NEXT)));
  }

  @Test
  void aDragPausesTheClockAndGivesItsPlayStateBack() {
    context.clock().play();
    button(1_000.0, true);
    move(3_000.0);
    assertFalse(context.clock().isPlaying());
    assertEquals(3_000.0, elapsed(), 0.01);

    button(100.0, false);

    assertTrue(context.clock().isPlaying());
    assertEquals(100.0, elapsed(), 0.01);
    assertNull(list(), "a drag released on a group is not a click on it");
  }

  @Test
  void aWindowClosedDuringADragGivesThePlayStateBack() {
    context.clock().play();
    button(1_000.0, true);
    move(3_000.0);

    context.hudWindows().close(HudWindow.MISSION_TIMELINE);

    assertTrue(context.clock().isPlaying());
  }
}
