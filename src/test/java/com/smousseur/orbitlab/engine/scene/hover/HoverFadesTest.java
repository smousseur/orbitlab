package com.smousseur.orbitlab.engine.scene.hover;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.engine.HoverConfig;
import com.smousseur.orbitlab.simulation.mission.FollowedObject;
import com.smousseur.orbitlab.simulation.mission.MissionId;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.stage.StageRole;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Each planet and each mission object fades on its own, toward the one target of the hover. */
class HoverFadesTest {

  private static final float LONG = 1f;
  private static final float SHORT = 0.05f;

  private static final MissionId MISSION = MissionId.newId();
  private static final HoverSubject MARS = new HoverSubject.Body(SolarSystemBody.MARS);
  private static final HoverSubject ROCKET =
      new HoverSubject.Craft(new FollowedObject.Primary(MISSION));
  private static final HoverSubject CORE =
      new HoverSubject.Craft(new FollowedObject.Debris(MISSION, StageRole.CORE, 1));
  private static final Set<HoverSubject> ALL = Set.of(MARS, ROCKET, CORE);

  private final HoverFades fades = new HoverFades(HoverConfig.defaults());

  @Test
  void lightsWhatIsDesignatedAndNothingElse() {
    fades.advance(ALL, ROCKET, LONG);

    assertEquals(1f, fades.intensity(ROCKET));
    assertEquals(0f, fades.intensity(CORE), "a piece of the same mission");
    assertEquals(0f, fades.intensity(MARS));
  }

  @Test
  void putsOutWhatIsNoLongerDesignated() {
    fades.advance(ALL, ROCKET, LONG);

    fades.advance(ALL, MARS, LONG);
    assertEquals(0f, fades.intensity(ROCKET));
    assertEquals(1f, fades.intensity(MARS));

    fades.advance(ALL, null, LONG);
    assertEquals(0f, fades.intensity(MARS), "nothing designated");
  }

  /** What the hover does while frozen: the target is held, and the fade runs on toward it. */
  @Test
  void keepsFadingTowardATargetThatIsHeld() {
    fades.advance(ALL, ROCKET, SHORT);
    float partway = fades.intensity(ROCKET);

    fades.advance(ALL, ROCKET, SHORT);

    assertTrue(partway > 0f && partway < 1f, "partway: " + partway);
    assertTrue(fades.intensity(ROCKET) > partway, "the fade runs on");
  }

  @Test
  void startsAgainFromRestWhatCameBack() {
    fades.advance(ALL, ROCKET, LONG);
    fades.advance(Set.of(MARS), null, LONG);

    assertEquals(0f, fades.intensity(ROCKET), "gone with its mission");

    fades.advance(ALL, ROCKET, SHORT);
    assertTrue(fades.intensity(ROCKET) < 1f, "lit from rest, not from where it was");
  }

  /** The strongest is what the others are dimmed by, whether it is a planet or a mission's. */
  @Test
  void knowsTheMostLitOfAllSubjects() {
    assertEquals(0f, fades.strongest(), "before anything was there");

    fades.advance(ALL, null, LONG);
    assertEquals(0f, fades.strongest(), "nothing lit");

    fades.advance(ALL, ROCKET, LONG);
    assertEquals(1f, fades.strongest(), "a rocket lit");

    fades.advance(ALL, MARS, SHORT);
    assertEquals(
        Math.max(fades.intensity(ROCKET), fades.intensity(MARS)),
        fades.strongest(),
        "from one to the other");
  }
}
