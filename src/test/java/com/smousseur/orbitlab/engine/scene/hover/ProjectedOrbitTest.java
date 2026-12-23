package com.smousseur.orbitlab.engine.scene.hover;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.smousseur.orbitlab.core.SolarSystemBody;
import org.junit.jupiter.api.Test;

/**
 * An orbit or a trace on the screen: what it holds, and how far the cursor is from what is seen.
 */
class ProjectedOrbitTest {

  private static final float LIMIT = 12f;
  private static final HoverSubject MARS = new HoverSubject.Body(SolarSystemBody.MARS);

  /** The reused polyline must not measure what an earlier, longer one left in its array. */
  @Test
  void forgetsWhatItHeldBefore() {
    ProjectedOrbit line = line(100f, 10f, 300f, 10f);
    line.reset();
    assertTrue(line.isEmpty());

    line.makeRoomFor(2);
    line.add(100f, 500f, 10f);
    line.add(300f, 500f, 10f);

    assertEquals(Float.POSITIVE_INFINITY, line.distanceTo(200f, 105f, LIMIT, ScreenCover.NONE));
    assertEquals(5f, line.distanceTo(200f, 505f, LIMIT, ScreenCover.NONE), 1e-4f);
  }

  @Test
  void growsWithoutLosingWhatItHolds() {
    ProjectedOrbit line = line(100f, 10f, 300f, 10f);
    for (int i = 0; i < 50; i++) {
      line.makeRoomFor(1);
      line.add(300f + i, 400f, 10f);
    }

    assertEquals(5f, line.distanceTo(200f, 105f, LIMIT, ScreenCover.NONE), 1e-4f);
    assertEquals(5f, line.distanceTo(330f, 405f, LIMIT, ScreenCover.NONE), 1e-4f);
  }

  @Test
  void measuresTheDistanceToWhatIsSeen() {
    ProjectedOrbit line = line(100f, 10f, 300f, 10f);

    assertEquals(5f, line.distanceTo(200f, 105f, LIMIT, ScreenCover.NONE), 1e-4f);
    assertEquals(5f, line.distanceTo(200f, 105f, LIMIT, (x, y) -> 20f), 1e-4f);
  }

  @Test
  void aLineIsNowhereBeyondTheLimit() {
    ProjectedOrbit line = line(100f, 10f, 300f, 10f);

    assertEquals(Float.POSITIVE_INFINITY, line.distanceTo(200f, 113f, LIMIT, ScreenCover.NONE));
  }

  @Test
  void aLineIsNowhereWhereItIsHidden() {
    ProjectedOrbit line = line(100f, 10f, 300f, 10f);

    assertEquals(Float.POSITIVE_INFINITY, line.distanceTo(200f, 105f, LIMIT, (x, y) -> 5f));
  }

  /** What hides the line is asked on the line, where the cursor is closest to it. */
  @Test
  void asksWhatHidesTheLineOnTheLine() {
    ProjectedOrbit line = line(100f, 10f, 300f, 10f);
    ScreenCover aboveTheLine = (x, y) -> y > 101f ? 5f : Float.POSITIVE_INFINITY;

    assertEquals(5f, line.distanceTo(200f, 105f, LIMIT, aboveTheLine), 1e-4f);
  }

  /** A segment that dips behind the globe is seen up to there, and not dropped whole. */
  @Test
  void aSegmentIsHiddenOnlyWhereItIsDeeper() {
    ProjectedOrbit line = line(100f, 10f, 300f, 30f);
    ScreenCover globe = (x, y) -> 15f;

    assertEquals(5f, line.distanceTo(110f, 105f, LIMIT, globe), 1e-4f);
    assertEquals(Float.POSITIVE_INFINITY, line.distanceTo(290f, 105f, LIMIT, globe));
  }

  /**
   * A point half way along a segment on the screen is nearer than half way in depth: seen in
   * perspective between 10 and 30, it lies at 15.
   */
  @Test
  void readsTheDepthInPerspective() {
    ProjectedOrbit line = line(100f, 10f, 300f, 30f);

    assertEquals(5f, line.distanceTo(200f, 105f, LIMIT, (x, y) -> 15.1f), 1e-4f);
    assertEquals(Float.POSITIVE_INFINITY, line.distanceTo(200f, 105f, LIMIT, (x, y) -> 14.9f));
  }

  /** A hidden branch of the line does not hide the other one, a little farther from the cursor. */
  @Test
  void aHiddenBranchLeavesTheOtherOne() {
    ProjectedOrbit line = new ProjectedOrbit(MARS, false);
    line.makeRoomFor(5);
    line.add(100f, 102f, 30f);
    line.add(300f, 102f, 30f);
    line.add(Float.NaN, Float.NaN, Float.NaN);
    line.add(100f, 110f, 10f);
    line.add(300f, 110f, 10f);

    assertEquals(7f, line.distanceTo(200f, 103f, LIMIT, (x, y) -> 20f), 1e-4f);
  }

  /** What is drawn in the far view lies behind all the near view shows, whatever its own depth. */
  @Test
  void aLineOfTheFarViewIsHiddenByAnything() {
    ProjectedOrbit line = new ProjectedOrbit(MARS, true);
    line.makeRoomFor(2);
    line.add(100f, 100f, 10f);
    line.add(300f, 100f, 10f);

    assertEquals(5f, line.distanceTo(200f, 105f, LIMIT, ScreenCover.NONE), 1e-4f);
    assertEquals(Float.POSITIVE_INFINITY, line.distanceTo(200f, 105f, LIMIT, (x, y) -> 1e9f));
  }

  /** A level line at 100 px from the bottom, from one depth to another. */
  private static ProjectedOrbit line(float fromX, float fromDepth, float toX, float toDepth) {
    ProjectedOrbit line = new ProjectedOrbit(MARS, false);
    line.makeRoomFor(2);
    line.add(fromX, 100f, fromDepth);
    line.add(toX, 100f, toDepth);
    return line;
  }
}
