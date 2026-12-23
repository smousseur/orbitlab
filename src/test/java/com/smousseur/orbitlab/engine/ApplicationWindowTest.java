package com.smousseur.orbitlab.engine;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ApplicationWindowTest {

  private SimulatedWindow window;

  @BeforeEach
  void open() {
    window = new SimulatedWindow();
  }

  @AfterEach
  void close() {
    window.close();
  }

  /** jME reads the request after every frame and never lowers it. */
  @Test
  void theRequestToCloseIsTakenBack() {
    window.pressTheCross();
    assertTrue(window.isAskedToClose());

    ApplicationWindow.keepOpen(window);

    assertFalse(window.isAskedToClose());
  }

  @Test
  void aMinimizedWindowComesBackInFront() {
    window.minimize();
    window.putAnotherWindowInFront();
    assertTrue(window.isMinimized());

    ApplicationWindow.bringToFront(window);

    assertFalse(window.isMinimized());
    assertTrue(window.isInFront());
  }

  @Test
  void aWindowBehindAnotherComesInFront() {
    window.putAnotherWindowInFront();
    assertFalse(window.isInFront());

    ApplicationWindow.bringToFront(window);

    assertTrue(window.isInFront());
  }
}
