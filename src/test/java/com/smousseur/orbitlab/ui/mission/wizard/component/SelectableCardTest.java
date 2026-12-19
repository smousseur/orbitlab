package com.smousseur.orbitlab.ui.mission.wizard.component;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.jme3.scene.Spatial;
import com.simsilica.lemur.component.TbtQuadBackgroundComponent;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.SimulatedPointer;
import com.smousseur.orbitlab.ui.mission.wizard.component.SelectableCard.State;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** What a card of the wizard shows, chosen or not, and what it does with the pointer. */
class SelectableCardTest {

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
  void lightsUpUnderThePointerAndGoesBackWhenItLeaves() {
    SelectableCard card = card(State.IDLE);
    assertEquals("card-mission", skin(card));

    SimulatedPointer.enter(card.getNode());
    assertEquals("card-mission-hover", skin(card));

    SimulatedPointer.leave(card.getNode());
    assertEquals("card-mission", skin(card));
  }

  @Test
  void staysChosenWhateverThePointerDoesOnceClicked() {
    SelectableCard card = card(State.IDLE);

    SimulatedPointer.enter(card.getNode());
    SimulatedPointer.click(card.getNode());
    assertEquals("card-mission-selected", skin(card));

    SimulatedPointer.leave(card.getNode());
    assertEquals("card-mission-selected", skin(card));
  }

  /** The window is dragged by what does nothing else, and Lemur stops at the first listener. */
  @Test
  void leavesThePointerToTheWindowWhenItCannotBeChosen() {
    SelectableCard card = card(State.DISABLED);

    assertEquals("card-mission-disabled", skin(card));
    assertEquals(List.<Spatial>of(), SimulatedPointer.targets(card.getNode()));
  }

  private static SelectableCard card(State initial) {
    return new SelectableCard(
        200f,
        180f,
        "GEO",
        "Geostationary Orbit",
        null,
        null,
        initial,
        null,
        48f,
        SelectableCard.Variant.MISSION);
  }

  private static String skin(SelectableCard card) {
    return HeadlessInterface.drawing(
        ((TbtQuadBackgroundComponent) card.getNode().getBackground()).getTexture());
  }
}
