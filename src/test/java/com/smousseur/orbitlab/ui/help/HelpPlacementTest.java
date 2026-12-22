package com.smousseur.orbitlab.ui.help;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.jme3.math.Vector2f;
import com.smousseur.orbitlab.app.ScreenRect;
import org.junit.jupiter.api.Test;

/** Where the help opens, on a screen of 1280 by 720. */
class HelpPlacementTest {

  private static final float HEIGHT = 500f;
  private static final float HEADER = 36f;

  private static final Vector2f RIGHT = new Vector2f(864f, 676f);
  private static final Vector2f LEFT = new Vector2f(16f, 676f);

  private static Vector2f choose(ScreenRect explained, float height) {
    return HelpPlacement.choose(explained, HEADER, HelpPanel.WIDTH, height, 1280, 720);
  }

  @Test
  void withNothingToExplainItOpensAtTheRight() {
    assertEquals(RIGHT, choose(ScreenRect.EMPTY, HEIGHT));
  }

  @Test
  void aWindowOnTheLeftSendsItToTheRight() {
    assertEquals(RIGHT, choose(new ScreenRect(16f, 450f, 366f, 671f), HEIGHT));
  }

  @Test
  void aWindowOnTheRightSendsItToTheLeft() {
    assertEquals(LEFT, choose(new ScreenRect(1010f, 425f, 1250f, 664f), HEIGHT));
  }

  @Test
  void aWindowLowerThanTheHelpIsNotInItsWay() {
    assertEquals(RIGHT, choose(new ScreenRect(340f, 86f, 940f, 158f), HEIGHT));
  }

  /** The wizard leaves no side free: its cross and its "?" have to stay in sight. */
  @Test
  void aWindowInTheWayOnBothSidesKeepsItsTitleBar() {
    Vector2f place = choose(new ScreenRect(200f, 20f, 1080f, 700f), HEIGHT);

    assertEquals(new Vector2f(864f, 664f), place);
  }

  @Test
  void theSideThatHidesLessWinsWhenNeitherIsFree() {
    Vector2f place = choose(new ScreenRect(300f, 20f, 1180f, 700f), HEIGHT);

    assertEquals(new Vector2f(16f, 664f), place);
  }

  /** Under the title bar of a window that low, the help would leave the screen. */
  @Test
  void itStaysUpWhenItWouldNotFitUnderTheTitleBar() {
    Vector2f place = choose(new ScreenRect(100f, 100f, 1180f, 300f), HEIGHT);

    assertEquals(RIGHT, place);
  }

  /** Its title is already in sight above the help, which has no reason to climb over the band. */
  @Test
  void itNeverGoesUpOverTheBand() {
    Vector2f place = choose(new ScreenRect(200f, 40f, 1080f, 720f), HEIGHT);

    assertEquals(RIGHT, place);
  }
}
