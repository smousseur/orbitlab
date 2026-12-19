package com.smousseur.orbitlab.ui.form;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.math.ColorRGBA;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.Panel;
import com.simsilica.lemur.component.QuadBackgroundComponent;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.SimulatedPointer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The cross of every window: grey, then white, and red never, since closing loses nothing. */
class CloseCrossTest {

  private static HeadlessInterface app;

  private Spatial zone;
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
  void attachACross() {
    Node header = new Node("header");
    CloseCross.attach(header, 0f, 0f, 1f, () -> closed++);
    zone = SimulatedPointer.targets(header).getFirst();
  }

  @Test
  void goesFromGreyToWhiteAndBack() {
    assertEquals(FormStyles.TEXT_LO, tint());

    SimulatedPointer.enter(zone);
    assertEquals(FormStyles.TEXT_PRIMARY, tint());

    SimulatedPointer.leave(zone);
    assertEquals(FormStyles.TEXT_LO, tint());
  }

  @Test
  void closesAndKeepsTheClickToItself() {
    assertTrue(SimulatedPointer.click(zone));
    assertEquals(1, closed);
  }

  private ColorRGBA tint() {
    Panel icon = (Panel) ((Node) zone).getChildren().getLast();
    return ((QuadBackgroundComponent) icon.getBackground()).getColor();
  }
}
