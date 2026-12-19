package com.smousseur.orbitlab.ui.form;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.scene.Spatial;
import com.simsilica.lemur.Button;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.SimulatedPointer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The action a header can offer beside its cross: neither may take the other's click. */
class WindowHeaderTest {

  private static final float WIDTH = 350f;

  private static HeadlessInterface app;

  private WindowHeader header;
  private int managed;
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
  void buildAHeaderWithAnAction() {
    header = new WindowHeader("MISSIONS", WIDTH, () -> closed++);
    header.addAction("Manage", () -> managed++);
  }

  @Test
  void theActionRunsWithoutClosing() {
    SimulatedPointer.click(action());

    assertEquals(1, managed);
    assertEquals(0, closed);
  }

  @Test
  void theActionStopsBeforeTheZoneOfTheCross() {
    Button action = action();
    Spatial cross =
        SimulatedPointer.targets(header.getNode()).stream()
            .filter(target -> target != action)
            .findFirst()
            .orElseThrow();

    float end = action.getLocalTranslation().x + action.getSize().x;
    assertTrue(end <= cross.getLocalTranslation().x, "the action ends at " + end);
    assertTrue(action.getSize().x >= action.getFont().getLineWidth(action.getText()));
  }

  private Button action() {
    return header.getNode().descendantMatches(Button.class).getFirst();
  }
}
