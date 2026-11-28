package com.smousseur.orbitlab.states.mission;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Whether a debris' trajectory ribbon is shown at all. The global "show trajectories" toggle wins
 * over everything, the "show debris" toggle and the followed object included; while it is on, a
 * debris shows its ribbon when debris are shown or when it is the object the view follows. A pure
 * function of three flags, so no Orekit is needed.
 */
class MissionRendererTrailTest {

  @Test
  void trajectoriesOffHideADebrisTheDebrisToggleShows() {
    assertFalse(MissionRenderer.debrisTrailShown(false, true, false));
  }

  @Test
  void trajectoriesOffHideTheFollowedDebris() {
    assertFalse(MissionRenderer.debrisTrailShown(false, false, true));
  }

  @Test
  void trajectoriesOnShowADebrisTheDebrisToggleShows() {
    assertTrue(MissionRenderer.debrisTrailShown(true, true, false));
  }

  @Test
  void trajectoriesOnShowTheFollowedDebris() {
    assertTrue(MissionRenderer.debrisTrailShown(true, false, true));
  }

  @Test
  void trajectoriesOnHideADebrisNeitherShownNorFollowed() {
    assertFalse(MissionRenderer.debrisTrailShown(true, false, false));
  }
}
