package com.smousseur.orbitlab.ui.form;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.Panel;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.SimulatedPointer;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The "?" of a header, beside the cross. */
class HelpMarkTest {

  private static HeadlessInterface app;

  private Node header;
  private Spatial zone;
  private int helped;
  private int closed;

  @BeforeAll
  static void mountTheInterface() throws Exception {
    app = HeadlessInterface.mount();
  }

  @AfterAll
  static void unmountTheInterface() {
    app.stop(true);
  }

  @BeforeEach
  void buildAHeaderWithAMark() {
    WindowHeader window = new WindowHeader("NEW MISSION", 880f, () -> closed++);
    window.addHelp(() -> helped++);
    header = window.getNode();
    zone =
        SimulatedPointer.targets(header).stream()
            .filter(target -> !((Node) target).descendantMatches(Label.class).isEmpty())
            .findFirst()
            .orElseThrow();
  }

  @Test
  void goesFromGreyToWhiteAndBack() {
    Label mark = ((Node) zone).descendantMatches(Label.class).getFirst();
    assertEquals(FormStyles.TEXT_LO, mark.getColor());

    SimulatedPointer.enter(zone);
    assertEquals(FormStyles.TEXT_PRIMARY, mark.getColor());

    SimulatedPointer.leave(zone);
    assertEquals(FormStyles.TEXT_LO, mark.getColor());
  }

  @Test
  void opensTheHelpWithoutClosingTheWindowAndKeepsTheClickToItself() {
    assertTrue(SimulatedPointer.click(zone));

    assertEquals(1, helped);
    assertEquals(0, closed);
  }

  @Test
  void itsZoneStopsBeforeTheOneOfTheCross() {
    List<Spatial> zones = SimulatedPointer.targets(header);
    Spatial cross = zones.stream().filter(target -> target != zone).findFirst().orElseThrow();

    float end = zone.getLocalTranslation().x + ((Panel) zone).getSize().x;
    assertTrue(end <= cross.getLocalTranslation().x, "the mark ends at " + end);
  }
}
