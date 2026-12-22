package com.smousseur.orbitlab.ui.timeline.mission;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.asset.DesktopAssetManager;
import com.jme3.font.BitmapFont;
import com.smousseur.orbitlab.ui.timeline.mission.MissionTimelineWidget.Heading;
import org.junit.jupiter.api.Test;

/** The mission name, its summary and the buttons, which share the header line. */
class MissionTimelineHeadingTest {

  private static final String SUMMARY = "17 h 03 min  ·  12 phases";

  private static final BitmapFont NAME_FONT =
      new DesktopAssetManager(true).loadFont("fonts/sora-medium-13.fnt");

  private static final float SUMMARY_WIDTH =
      new DesktopAssetManager(true).loadFont("fonts/share-tech-mono-12.fnt").getLineWidth(SUMMARY);

  private static Heading heading(String missionName) {
    return Heading.of(missionName, SUMMARY_WIDTH, NAME_FONT::getLineWidth);
  }

  @Test
  void theSummaryFollowsTheName() {
    Heading shorter = heading("GEO-001");
    Heading longer = heading("Geostationary relay");
    assertEquals("GEO-001", shorter.name());
    assertEquals("Geostationary relay", longer.name());
    assertEquals(
        NAME_FONT.getLineWidth(longer.name()) - NAME_FONT.getLineWidth(shorter.name()),
        longer.summaryX() - shorter.summaryX(),
        1e-3f);
  }

  /** A text ending with a space is measured too short, and its last word goes to a second line. */
  @Test
  void theSpacesAroundANameAreDropped() {
    assertEquals(heading("Coastal imager"), heading(" Coastal imager "));
  }

  @Test
  void aNameTooLongIsCutSoTheSummaryStopsBeforeTheButtons() {
    Heading heading = heading("A geostationary relay with a name no header line has the room for");
    assertTrue(heading.name().startsWith("A geostationary relay with a"), heading.name());
    assertTrue(heading.name().endsWith("..."), heading.name());
    assertTrue(
        heading.summaryX() + SUMMARY_WIDTH < MissionTimelineWidget.PREVIOUS_X,
        "summary starts at " + heading.summaryX());
  }
}
