package com.smousseur.orbitlab.states.time;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.scene.Spatial;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.component.IconComponent;
import com.simsilica.lemur.event.CursorButtonEvent;
import com.simsilica.lemur.event.CursorEventControl;
import com.simsilica.lemur.event.CursorMotionEvent;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.SimulatedPointer;
import com.smousseur.orbitlab.ui.timeline.TimelineButton;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Looking at a part of the flight on the mission timeline: the wheel, the buttons, the drag. */
class MissionTimelineZoomTest extends MissionTimelineTestBase {

  /** Shows 60 s of a flight of 10 000 s, and more notches than that takes. */
  private static final int CLOSEST = 20;

  @Test
  void theWheelKeepsTheDateUnderThePointer() {
    wheel(3_000.0, 5);
    clickOnTrackAt(3_000.0);
    assertEquals(3_000.0, elapsed(), 0.5);

    clickOnTrackAt(4_000.0);
    assertEquals(3_000.0 + 1_000.0 / Math.pow(1.5, 5), elapsed(), 0.5);
  }

  @Test
  void theWheelAndTheRightDragLeaveTheClock() {
    context.clock().play();
    wheel(3_000.0, 5);
    rightDrag(3_000.0, 4_000.0);

    assertEquals(-10.0, elapsed());
    assertTrue(context.clock().isPlaying());
  }

  @Test
  void aGroupComesApartAndTheTransitionsOutOfSightAreNotDrawn() {
    assertEquals(List.of("×3"), counts());
    assertEquals(2, markers());

    wheel(100.0, CLOSEST);

    assertEquals(List.of("×2"), counts());
    assertEquals(2, markers());

    wheel(100.0, -CLOSEST);
    wheel(9_000.0, CLOSEST);
    assertEquals(0, markers());
  }

  @Test
  void theButtonsGoToTheClosestAndBackThenGrey() {
    assertFalse(isLive("-"));
    int clicks = 0;
    while (isLive("+")) {
      press("+");
      clicks++;
      assertTrue(isLive("-"));
      assertNotNull(overview());
    }
    assertEquals(4, clicks);
    while (isLive("-")) {
      press("-");
    }
    assertTrue(isLive("+"));
    assertNull(overview());
  }

  @Test
  void aButtonZoomsAroundTheClockWhenItIsInSight() {
    goTo(8_000.0);
    press("+");
    press("+");

    clickOnTrackAt(8_000.0);

    assertEquals(8_000.0, elapsed(), 0.5);
  }

  @Test
  void theRightDragTakesTheTrackAlongAndStopsAtTheEndsOfTheFlight() {
    wheel(5_000.0, 5);
    double length = LENGTH / Math.pow(1.5, 5);
    rightDrag(5_000.0, 6_000.0);
    clickOnTrackAt(6_000.0);
    assertEquals(5_000.0, elapsed(), 1.0);

    rightDrag(0.0, 10.0 * LENGTH);
    clickOnTrackAt(LENGTH / 2);
    assertEquals(length / 2, elapsed(), 1.0);

    rightDrag(0.0, -10.0 * LENGTH);
    clickOnTrackAt(LENGTH / 2);
    assertEquals(LENGTH - length / 2, elapsed(), 1.0);
  }

  @Test
  void theTrackStaysWhereTheRightButtonLetItGo() {
    wheel(5_000.0, 5);
    rightDrag(5_000.0, 6_000.0);
    move(9_000.0);
    state.update(0.016f);
    clickOnTrackAt(6_000.0);
    assertEquals(5_000.0, elapsed(), 1.0);
  }

  @ParameterizedTest
  @ValueSource(doubles = {1.0, 10.0, -10.0})
  void theTrackTurnsItsPagesWithAClockThatPlays(double speed) {
    goTo(3_000.0);
    wheel(3_000.0, CLOSEST);
    context.clock().setSpeed(speed);
    context.clock().play();

    play(90.0 / Math.abs(speed));

    assertNull(badge());
  }

  /** The clock then goes through what is shown in a hundredth of a second. */
  @Test
  void aClockTooFastToBeReadLeavesTheTrack() {
    goTo(3_000.0);
    wheel(3_000.0, CLOSEST);
    context.clock().setSpeed(10_000.0);
    context.clock().play();

    play(0.2);

    assertNotNull(badge());
    goTo(3_000.0);
    assertNull(badge(), "a jump brings the track back");
  }

  @Test
  void aTrackMovedElsewhereByHandStaysThere() {
    goTo(3_000.0);
    wheel(6_000.0, CLOSEST);
    context.clock().play();

    play(5.0);

    assertNotNull(badge());
    clickOnTrackAt(6_000.0);
    assertEquals(6_000.0, elapsed(), 0.5);
  }

  @Test
  void aJumpInSightDoesNotMoveTheTrackAndOneOutOfSightCentresIt() {
    wheel(3_000.0, CLOSEST);
    goTo(3_005.0);
    clickOnTrackAt(3_000.0);
    assertEquals(3_000.0, elapsed(), 0.5);

    SimulatedPointer.click(wearing(NEXT));
    state.update(0.016f);
    assertEquals(5_000.0, elapsed());
    clickOnTrackAt(LENGTH / 2 + 1_000.0);
    assertEquals(5_000.0 + 6.0, elapsed(), 0.5);
  }

  @Test
  void aNewComputationShowsTheWholeFlightAgainAndAReopenedWindowKeepsItsPart() {
    wheel(3_000.0, CLOSEST);
    context.displaySettings().setMissionTimelineVisible(false);
    state.update(0.016f);
    context.displaySettings().setMissionTimelineVisible(true);
    state.update(0.016f);
    assertNotNull(overview());

    context.missionContext().getMissions().iterator().next().setEphemeris(flight());
    state.update(0.016f);
    assertNull(overview());
  }

  @Test
  void theListOfAGroupGoesWhenTheTrackChanges() {
    clickOnTrackAt(100.0);
    assertNotNull(list());

    wheel(100.0, 1);

    assertNull(list());
  }

  @Test
  void theWheelDoesNothingDuringADrag() {
    button(1_000.0, true);
    move(3_000.0);
    wheel(3_000.0, 5);
    button(3_000.0, false);
    state.update(0.016f);

    assertNull(overview());
    assertEquals(3_000.0, elapsed(), 0.01);
  }

  // ---------------------------------------------------------------------------------------------

  private void wheel(double seconds, int notches) {
    Spatial window = window();
    for (int i = 0; i < Math.abs(notches); i++) {
      window
          .getControl(CursorEventControl.class)
          .cursorMoved(
              new CursorMotionEvent(
                  view, window, screenX(seconds), 0f, 0, 120 * Integer.signum(notches), null),
              window,
              null);
    }
    state.update(0.016f);
  }

  private void rightDrag(double from, double to) {
    state.update(0.016f);
    rightButton(from, true);
    move(to);
    rightButton(to, false);
    state.update(0.016f);
  }

  private void rightButton(double seconds, boolean pressed) {
    Spatial track = track();
    track
        .getControl(CursorEventControl.class)
        .cursorButtonEvent(
            new CursorButtonEvent(1, pressed, view, track, screenX(seconds), 0f, null),
            track,
            track);
  }

  private List<String> counts() {
    return window().descendantMatches(Label.class).stream()
        .map(Label::getText)
        .filter(text -> text.startsWith("×"))
        .toList();
  }

  private long markers() {
    return window().descendantMatches(Label.class).stream()
        .filter(
            label ->
                label.getIcon() instanceof IconComponent icon
                    && "event-marker-cyan"
                        .equals(HeadlessInterface.drawing(icon.getImageTexture())))
        .count();
  }

  private Label labelled(String text) {
    return window().descendantMatches(Label.class).stream()
        .filter(label -> text.equals(label.getText()))
        .findFirst()
        .orElseThrow();
  }

  private boolean isLive(String text) {
    return labelled(text) instanceof TimelineButton;
  }

  private void press(String text) {
    SimulatedPointer.click(labelled(text));
    state.update(0.016f);
  }

  private Spatial overview() {
    return window().getChild("overview");
  }

  private Spatial badge() {
    return window().getChild("edgeBadge");
  }
}
