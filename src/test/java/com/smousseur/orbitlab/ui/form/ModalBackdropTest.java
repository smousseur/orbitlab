package com.smousseur.orbitlab.ui.form;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.input.MouseInput;
import com.jme3.input.event.MouseButtonEvent;
import com.jme3.math.ColorRGBA;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.event.MouseEventControl;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.UiLayers;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * What a backdrop does with the mouse: it keeps every button event from the scene behind, and runs
 * its action on a click, as Lemur delivers one — a press, then a release at the same place.
 */
class ModalBackdropTest {

  private static final int X = 400;
  private static final int Y = 300;

  /** Far enough for Lemur to see a drag rather than a click. */
  private static final int DRAG = 50;

  private static HeadlessInterface app;

  private ModalBackdrop backdrop;
  private int clicks;

  @BeforeAll
  static void mountTheInterface() throws Exception {
    app = HeadlessInterface.mount();
  }

  @AfterAll
  static void unmountTheInterface() {
    app.stop(true);
  }

  @BeforeEach
  void lay() {
    backdrop = new ModalBackdrop(UiLayers.MENU_CATCHER, new ColorRGBA(0f, 0f, 0f, 0f));
    clicks = 0;
    backdrop.setOnClick(() -> clicks++);
  }

  @Test
  void aClickOnTheBackdropRunsItsAction() {
    send(true, X, Y);
    send(false, X, Y);

    assertEquals(1, clicks);
  }

  @Test
  void theBackdropKeepsThePressAndTheReleaseFromTheSceneBehind() {
    MouseButtonEvent press = send(true, X, Y);
    MouseButtonEvent release = send(false, X, Y);

    assertTrue(press.isConsumed(), "the press reaches the scene");
    assertTrue(release.isConsumed(), "the release reaches the scene");
  }

  @Test
  void aDragAcrossTheBackdropRunsNothing() {
    send(true, X, Y);
    MouseButtonEvent release = send(false, X + DRAG, Y);

    assertEquals(0, clicks);
    assertTrue(release.isConsumed(), "the release reaches the scene");
  }

  @Test
  void aBackdropWithoutActionSwallowsTheClickQuietly() {
    backdrop.setOnClick(null);

    MouseButtonEvent release = send(true, X, Y);
    send(false, X, Y);

    assertTrue(release.isConsumed());
  }

  /** Hands a button event to the backdrop as Lemur's picking does, through its mouse control. */
  private MouseButtonEvent send(boolean pressed, int x, int y) {
    Spatial node = backdrop.getNode();
    MouseButtonEvent event = new MouseButtonEvent(MouseInput.BUTTON_LEFT, pressed, x, y);
    node.getControl(MouseEventControl.class).mouseButtonEvent(event, node, node);
    return event;
  }
}
