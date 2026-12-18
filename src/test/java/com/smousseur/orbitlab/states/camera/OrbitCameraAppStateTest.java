package com.smousseur.orbitlab.states.camera;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.simulation.OrekitService;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Where a right drag may start turning the camera, and what ends it. */
class OrbitCameraAppStateTest {

  private boolean cursorOverUi;
  private boolean rightButtonDown;

  private final OrbitCameraAppState camera =
      new OrbitCameraAppState(
          new ApplicationContext(null, new Node("root"), new Node("gui")),
          () -> Vector3f.ZERO,
          () -> false,
          () -> cursorOverUi,
          () -> rightButtonDown);

  /** The context starts its clock on construction, which needs the time scales. */
  @BeforeAll
  static void loadOrekitData() {
    OrekitService.get().initialize();
  }

  @Test
  void aRightPressOnTheSceneTurnsUntilTheRelease() {
    rightButton(true);
    assertTrue(camera.isRotating());

    rightButton(false);
    assertFalse(camera.isRotating());
  }

  @Test
  void aRightPressOverAWindowNeverTurns() {
    cursorOverUi = true;
    rightButton(true);
    assertFalse(camera.isRotating());

    cursorOverUi = false;
    assertFalse(camera.isRotating(), "leaving the window with the button held");
  }

  @Test
  void aDragStartedOnTheSceneGoesOnOverAWindow() {
    rightButton(true);
    cursorOverUi = true;
    assertTrue(camera.isRotating());

    rightButton(false);
    assertFalse(camera.isRotating());
  }

  @Test
  void aReleaseTheUiConsumedEndsTheDragOnTheNextUpdate() {
    rightButton(true);
    camera.update(0f);
    assertTrue(camera.isRotating(), "still held");

    rightButtonDown = false;
    camera.update(0f);
    assertFalse(camera.isRotating());
  }

  private void rightButton(boolean pressed) {
    rightButtonDown = pressed;
    camera.onAction(OrbitCameraAppState.ACTION_MMB, pressed, 0f);
  }
}
