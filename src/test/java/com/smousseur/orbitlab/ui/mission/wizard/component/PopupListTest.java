package com.smousseur.orbitlab.ui.mission.wizard.component;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.scene.Spatial;
import com.simsilica.lemur.Panel;
import com.simsilica.lemur.component.TbtQuadBackgroundComponent;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.SimulatedPointer;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** When the box of a list is lit: under the pointer, and as long as its choices are shown. */
class PopupListTest {

  private static HeadlessInterface app;

  private PopupList list;
  private Spatial box;

  @BeforeAll
  static void mountTheInterface() throws Exception {
    app = HeadlessInterface.mount();
  }

  @AfterAll
  static void unmountTheInterface() {
    app.stop(true);
  }

  @BeforeEach
  void buildAListOfTwo() {
    list = new PopupList(200f, 0f, 0f, List.of("Kourou", "Canaveral"), "Kourou");
    box = SimulatedPointer.targets(list.getNode()).getFirst();
  }

  @Test
  void lightsUpUnderThePointerAndGoesBackWhenItLeaves() {
    SimulatedPointer.enter(box);
    assertTrue(isLit());

    SimulatedPointer.leave(box);
    assertFalse(isLit());
  }

  @Test
  void staysLitWhileItsChoicesAreShown() {
    open();

    SimulatedPointer.leave(box);

    assertTrue(isLit());
  }

  @Test
  void goesBackOnceAChoiceHasClosedIt() {
    open();
    SimulatedPointer.leave(box);

    Spatial choice = SimulatedPointer.targets(list.getNode()).getLast();
    SimulatedPointer.enter(choice);
    SimulatedPointer.click(choice);

    assertEquals("Canaveral", list.getSelectedValue());
    assertFalse(isLit());
  }

  private void open() {
    SimulatedPointer.enter(box);
    SimulatedPointer.click(box);
    assertEquals(3, SimulatedPointer.targets(list.getNode()).size());
  }

  private boolean isLit() {
    return "input-focus"
        .equals(
            HeadlessInterface.drawing(
                ((TbtQuadBackgroundComponent) ((Panel) box).getBackground()).getTexture()));
  }
}
