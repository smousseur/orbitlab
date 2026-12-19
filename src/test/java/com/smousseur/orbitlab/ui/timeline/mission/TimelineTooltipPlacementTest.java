package com.smousseur.orbitlab.ui.timeline.mission;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.math.Vector2f;
import com.smousseur.orbitlab.app.ScreenRect;
import org.junit.jupiter.api.Test;

/** Where the track's tooltip goes once the track is a window that can sit against any edge. */
class TimelineTooltipPlacementTest {

  private static final Vector2f SCREEN = new Vector2f(1280f, 720f);

  /** Five lines, as measured on the longest group of transitions of a real mission. */
  private static final Vector2f CARD = new Vector2f(286f, 70f);

  private static ScreenRect trackAt(float left, float top) {
    return new ScreenRect(
        left, top - MissionTimelineWidget.HEIGHT, left + MissionTimelineWidget.WIDTH, top);
  }

  private static void assertOnScreen(Vector2f topLeft) {
    assertTrue(topLeft.x >= 0f, "left edge: " + topLeft);
    assertTrue(topLeft.x + CARD.x <= SCREEN.x, "right edge: " + topLeft);
    assertTrue(topLeft.y <= SCREEN.y, "top edge: " + topLeft);
    assertTrue(topLeft.y - CARD.y >= 0f, "bottom edge: " + topLeft);
  }

  @Test
  void theCardOpensAboveTheTrackAndRightOfTheCursorWhenThereIsRoom() {
    Vector2f at = TimelineTooltip.place(400f, trackAt(340f, 158f), CARD, SCREEN);

    assertEquals(412f, at.x);
    assertEquals(238f, at.y);
    assertOnScreen(at);
  }

  @Test
  void theCardOpensBelowTheTrackWhenThereIsNoRoomAbove() {
    Vector2f at = TimelineTooltip.place(400f, trackAt(340f, 704f), CARD, SCREEN);

    assertEquals(412f, at.x);
    assertEquals(622f, at.y);
    assertOnScreen(at);
  }

  @Test
  void theCardStillOpensAboveWhenItJustFits() {
    Vector2f at = TimelineTooltip.place(400f, trackAt(340f, 640f), CARD, SCREEN);

    assertEquals(720f, at.y);
    assertOnScreen(at);
  }

  @Test
  void theCardSlidesLeftAgainstTheRightEdge() {
    Vector2f at = TimelineTooltip.place(1266f, trackAt(680f, 158f), CARD, SCREEN);

    assertEquals(994f, at.x);
    assertEquals(238f, at.y);
    assertOnScreen(at);
  }

  @Test
  void bothRulesApplyInTheTopRightCorner() {
    Vector2f at = TimelineTooltip.place(1266f, trackAt(680f, 704f), CARD, SCREEN);

    assertEquals(994f, at.x);
    assertEquals(622f, at.y);
    assertOnScreen(at);
  }
}
