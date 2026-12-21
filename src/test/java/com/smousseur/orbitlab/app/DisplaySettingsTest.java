package com.smousseur.orbitlab.app;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class DisplaySettingsTest {

  @Test
  void debrisAreHiddenByDefault() {
    assertFalse(new DisplaySettings().isDebrisVisible(), "debris are decluttered by default (L7)");
  }

  @Test
  void debrisVisibilityToggles() {
    DisplaySettings settings = new DisplaySettings();
    settings.setDebrisVisible(true);
    assertTrue(settings.isDebrisVisible());
    settings.setDebrisVisible(false);
    assertFalse(settings.isDebrisVisible());
  }

  @Test
  void telemetryIsShownByDefault() {
    assertTrue(new DisplaySettings().isTelemetryVisible());
  }

  @Test
  void telemetryVisibilityToggles() {
    DisplaySettings settings = new DisplaySettings();
    settings.setTelemetryVisible(false);
    assertFalse(settings.isTelemetryVisible());
    settings.setTelemetryVisible(true);
    assertTrue(settings.isTelemetryVisible());
  }

  @Test
  void theMissionTimelineIsShownByDefault() {
    assertTrue(new DisplaySettings().isMissionTimelineVisible());
  }

  @Test
  void missionTimelineVisibilityTogglesOnItsOwn() {
    DisplaySettings settings = new DisplaySettings();
    settings.setMissionTimelineVisible(false);
    assertFalse(settings.isMissionTimelineVisible());
    assertTrue(settings.isTelemetryVisible(), "the two windows are closed separately");
    settings.setMissionTimelineVisible(true);
    assertTrue(settings.isMissionTimelineVisible());
  }

  @Test
  void orbitsAndLabelsAreShownByDefault() {
    DisplaySettings settings = new DisplaySettings();
    assertTrue(settings.isOrbitsVisible(), "nothing changes until the user asks");
    assertTrue(settings.isLabelsVisible(), "nothing changes until the user asks");
  }

  @Test
  void orbitsAndLabelsToggleOnTheirOwn() {
    DisplaySettings settings = new DisplaySettings();
    settings.setOrbitsVisible(false);
    assertFalse(settings.isOrbitsVisible());
    assertTrue(settings.isLabelsVisible(), "hiding the orbits leaves the names");
    assertTrue(settings.isTrajectoriesVisible(), "hiding the orbits leaves the trajectories");
    settings.setLabelsVisible(false);
    assertFalse(settings.isLabelsVisible());
    settings.setOrbitsVisible(true);
    assertTrue(settings.isOrbitsVisible());
    assertFalse(settings.isLabelsVisible(), "showing the orbits leaves the names hidden");
  }
}
