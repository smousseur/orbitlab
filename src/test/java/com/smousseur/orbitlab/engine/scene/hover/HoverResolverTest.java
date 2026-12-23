package com.smousseur.orbitlab.engine.scene.hover;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.engine.scene.hover.HoverTarget.Handle;
import com.smousseur.orbitlab.simulation.mission.FollowedObject;
import com.smousseur.orbitlab.simulation.mission.MissionId;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * Which planet the hover designates, from what is under the cursor — and when the orbit detection
 * is allowed to run at all.
 */
class HoverResolverTest {

  private static final HoverSubject VENUS = new HoverSubject.Body(SolarSystemBody.VENUS);
  private static final HoverSubject EARTH = new HoverSubject.Body(SolarSystemBody.EARTH);
  private static final HoverSubject MARS = new HoverSubject.Body(SolarSystemBody.MARS);

  private static final HoverTarget EARTH_ICON = new HoverTarget(EARTH, Handle.ICON);
  private static final HoverTarget MARS_ORBIT = new HoverTarget(MARS, Handle.ORBIT);

  @Test
  void aPlanetIconWinsOverTheScene() {
    CountingPicker picker = new CountingPicker(VENUS);

    Optional<HoverTarget> target = HoverResolver.resolve(false, null, MARS, true, picker);

    assertEquals(Optional.of(new HoverTarget(MARS, Handle.ICON)), target);
    assertEquals(0, picker.calls, "the detection is not run under an icon");
  }

  @Test
  void theSceneAloneRunsTheDetection() {
    CountingPicker picker = new CountingPicker(VENUS);

    Optional<HoverTarget> target = HoverResolver.resolve(false, null, null, true, picker);

    assertEquals(Optional.of(new HoverTarget(VENUS, Handle.ORBIT)), target);
    assertEquals(1, picker.calls);
  }

  @Test
  void anOrbitFarFromTheCursorDesignatesNothing() {
    CountingPicker picker = new CountingPicker(null);

    assertTrue(HoverResolver.resolve(false, MARS_ORBIT, null, true, picker).isEmpty());
  }

  @Test
  void theDetectionKnowsWhichPlanetWasLit() {
    CountingPicker picker = new CountingPicker(EARTH);

    HoverResolver.resolve(false, EARTH_ICON, null, true, picker);
    assertEquals(EARTH, picker.lastCurrent, "a planet lit by its icon");

    HoverResolver.resolve(false, null, null, true, picker);
    assertNull(picker.lastCurrent, "nothing lit");
  }

  @Test
  void neitherAnIconNorTheSceneDesignatesNothing() {
    CountingPicker picker = new CountingPicker(VENUS);

    assertTrue(HoverResolver.resolve(false, MARS_ORBIT, null, false, picker).isEmpty());
    assertEquals(0, picker.calls, "the detection is not run over a panel");
  }

  @Test
  void frozenKeepsThePreviousTargetWhateverIsUnderTheCursor() {
    CountingPicker picker = new CountingPicker(VENUS);

    assertEquals(
        Optional.of(MARS_ORBIT), HoverResolver.resolve(true, MARS_ORBIT, EARTH, true, picker));
    assertEquals(
        Optional.of(EARTH_ICON), HoverResolver.resolve(true, EARTH_ICON, null, true, picker));
    assertTrue(HoverResolver.resolve(true, null, EARTH, true, picker).isEmpty());
    assertEquals(0, picker.calls, "the detection is not run while frozen");
  }

  @Test
  void aMissionIconSweepingUnderAFrozenHoverChangesNothing() {
    CountingPicker picker = new CountingPicker(null);
    HoverSubject rocket = new HoverSubject.Craft(new FollowedObject.Primary(MissionId.newId()));
    HoverTarget rocketIcon = new HoverTarget(rocket, Handle.ICON);

    assertTrue(
        HoverResolver.resolve(true, null, rocket, false, picker).isEmpty(),
        "entered while frozen: stays out");
    assertEquals(
        Optional.of(rocketIcon),
        HoverResolver.resolve(false, null, rocket, false, picker),
        "thawed: lights up");
    assertEquals(
        Optional.of(rocketIcon),
        HoverResolver.resolve(true, rocketIcon, null, true, picker),
        "left while frozen: stays lit");
  }

  private static final class CountingPicker implements HoverResolver.OrbitPicker {
    private final HoverSubject answer;
    private int calls;
    private HoverSubject lastCurrent;

    CountingPicker(HoverSubject answer) {
      this.answer = answer;
    }

    @Override
    public Optional<HoverSubject> pick(HoverSubject current) {
      calls++;
      lastCurrent = current;
      return Optional.ofNullable(answer);
    }
  }
}
