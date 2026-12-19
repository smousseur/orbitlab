package com.smousseur.orbitlab.ui.mission.wizard.step;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.jme3.math.ColorRGBA;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.Label;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.SimulatedPointer;
import com.smousseur.orbitlab.ui.form.FormStyles;
import com.smousseur.orbitlab.ui.mission.wizard.MissionDomain;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * What a tab of the mission step shows, open, closed or inert, and what it does with the pointer.
 */
class MissionDomainTabsTest {

  private static HeadlessInterface app;

  @BeforeAll
  static void mountTheInterface() throws Exception {
    app = HeadlessInterface.mount();
  }

  @AfterAll
  static void unmountTheInterface() {
    app.stop(true);
  }

  @Test
  void lightsAClosedTabUpUnderThePointerAndLeavesTheOpenOneAsItIs() {
    Node strip = strip(EnumSet.allOf(MissionDomain.class));
    Spatial earth = SimulatedPointer.targets(strip).getFirst();
    Spatial moon = SimulatedPointer.targets(strip).getLast();
    assertEquals(FormStyles.TEXT_PRIMARY, textColor(earth));
    assertEquals(FormStyles.TEXT_SECONDARY, textColor(moon));

    SimulatedPointer.enter(moon);
    assertEquals(FormStyles.TEXT_PRIMARY, textColor(moon));

    SimulatedPointer.leave(moon);
    SimulatedPointer.enter(earth);
    SimulatedPointer.leave(earth);
    assertEquals(FormStyles.TEXT_SECONDARY, textColor(moon));
    assertEquals(FormStyles.TEXT_PRIMARY, textColor(earth));
  }

  /** The window is dragged by what does nothing else, and Lemur stops at the first listener. */
  @Test
  void leavesThePointerToTheWindowOverATabThatCannotBeOpened() {
    Node strip = strip(EnumSet.of(MissionDomain.EARTH));

    List<Spatial> listening = SimulatedPointer.targets(strip);

    assertEquals(List.of("EARTH"), listening.stream().map(tab -> text(tab).getText()).toList());
    Spatial moon = strip.getChild(strip.getQuantity() - 2);
    assertEquals("MOON", text(moon).getText());
    assertEquals(FormStyles.TEXT_LO, textColor(moon));
  }

  private static Node strip(Set<MissionDomain> enabled) {
    return new MissionDomainTabs(MissionDomain.EARTH, enabled, 600f).getNode();
  }

  private static ColorRGBA textColor(Spatial tab) {
    return text(tab).getColor();
  }

  private static Label text(Spatial tab) {
    return (Label) ((Node) tab).getChild(0);
  }
}
