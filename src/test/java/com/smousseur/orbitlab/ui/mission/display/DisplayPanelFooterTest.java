package com.smousseur.orbitlab.ui.mission.display;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.simsilica.lemur.Button;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** "Hide all" is offered only while there is a mission to hide. */
class DisplayPanelFooterTest {

  private static HeadlessInterface app;

  private DisplayPanelFooter footer;

  @BeforeAll
  static void mountTheInterface() throws Exception {
    app = HeadlessInterface.mount();
  }

  @AfterAll
  static void unmountTheInterface() {
    app.stop(true);
  }

  @BeforeEach
  void buildTheFooter() {
    footer = new DisplayPanelFooter(350f);
  }

  /** The panel refreshes its footer when its list changes, which an empty list never does. */
  @Test
  void offersNothingToHideBeforeAnyMissionIsListed() {
    assertFalse(hideAll().isEnabled());
  }

  @Test
  void followsTheNumberOfVisibleMissions() {
    footer.refresh(1, 0, 1);

    assertTrue(hideAll().isEnabled());

    footer.refresh(0, 0, 1);

    assertFalse(hideAll().isEnabled());
  }

  private Button hideAll() {
    return footer.getNode().descendantMatches(Button.class).stream()
        .filter(button -> "Hide all".equals(button.getText()))
        .findFirst()
        .orElseThrow();
  }
}
