package com.smousseur.orbitlab.ui.timeline.mission;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.asset.DesktopAssetManager;
import com.jme3.font.BitmapFont;
import com.smousseur.orbitlab.ui.timeline.mission.MissionTimelineWidget.Heading;
import org.junit.jupiter.api.Test;

/** The mission name, its summary and the START button, which share the header line. */
class MissionTimelineHeadingTest {

  private static final String SUMMARY = "17 h 03 min  ·  12 phases";

  private static final BitmapFont FONT =
      new DesktopAssetManager(true).loadFont("fonts/share-tech-mono-12.fnt");

  private static Heading heading(String missionName) {
    return Heading.of(missionName, SUMMARY, FONT::getLineWidth);
  }

  @Test
  void theSummaryFollowsTheName() {
    Heading shorter = heading("GEO-001");
    Heading longer = heading("Geostationary relay");
    assertEquals("GEO-001", shorter.name());
    assertEquals("Geostationary relay", longer.name());
    assertEquals(
        FONT.getLineWidth(longer.name()) - FONT.getLineWidth(shorter.name()),
        longer.summaryX() - shorter.summaryX(),
        1e-3f);
  }

  /** A text ending with a space is measured too short, and its last word goes to a second line. */
  @Test
  void theSpacesAroundANameAreDropped() {
    assertEquals(heading("Coastal imager"), heading(" Coastal imager "));
  }

  @Test
  void aNameTooLongIsCutSoTheSummaryStopsBeforeStart() {
    Heading heading = heading("A geostationary relay with a name no header line has the room for");
    assertTrue(heading.name().startsWith("A geostationary relay with a"), heading.name());
    assertTrue(heading.name().endsWith("..."), heading.name());
    assertTrue(
        heading.summaryX() + FONT.getLineWidth(SUMMARY) < MissionTimelineWidget.START_X,
        "summary starts at " + heading.summaryX());
  }
}
