package com.smousseur.orbitlab.ui.component;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.scene.Node;
import com.smousseur.orbitlab.ui.SimulatedPointer;
import com.smousseur.orbitlab.ui.component.Hover.State;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Which of its three states an element is asked to draw, as the pointer and its use change. */
class HoverTest {

  private final Node element = new Node("element");

  private State drawn;
  private int clicks;
  private Hover hover;

  @BeforeEach
  void listenToTheElement() {
    hover = Hover.on(element, state -> drawn = state, () -> clicks++);
  }

  @Test
  void isDrawnAtRestWithoutWaitingForThePointer() {
    assertEquals(State.REST, drawn);
  }

  @Test
  void lightsUpUnderThePointerAndGoesBackWhenItLeaves() {
    SimulatedPointer.enter(element);
    assertEquals(State.HOVERED, drawn);

    SimulatedPointer.leave(element);
    assertEquals(State.REST, drawn);
  }

  @Test
  void answersAClick() {
    SimulatedPointer.click(element);

    assertEquals(1, clicks);
  }

  @Test
  void answersNeitherThePointerNorAClickWhileDisabled() {
    hover.setEnabled(false);

    SimulatedPointer.enter(element);
    SimulatedPointer.click(element);

    assertEquals(State.DISABLED, drawn);
    assertEquals(0, clicks);
  }

  @Test
  void keepsTheClickToItselfWhileDisabled() {
    hover.setEnabled(false);

    assertTrue(SimulatedPointer.click(element));
  }

  @Test
  void drawsAnInertElementDisabledEachTime() {
    Hover inert = Hover.inert(state -> drawn = state);
    assertEquals(State.DISABLED, drawn);

    drawn = null;
    inert.repaint();
    assertEquals(State.DISABLED, drawn);
  }

  @Test
  void lightsUpAtOnceWhenEnabledUnderThePointer() {
    hover.setEnabled(false);
    SimulatedPointer.enter(element);

    hover.setEnabled(true);

    assertEquals(State.HOVERED, drawn);
  }

  @Test
  void isDrawnAgainOnRequestAsThePointerLeftIt() {
    SimulatedPointer.enter(element);
    drawn = null;

    hover.repaint();

    assertEquals(State.HOVERED, drawn);
  }

  @Test
  void keepsAClickToItselfOnlyWhenItAnswersIt() {
    Node silent = new Node("silent");
    Hover.on(silent, state -> {});

    assertTrue(SimulatedPointer.click(element));
    assertFalse(SimulatedPointer.click(silent));
  }
}
