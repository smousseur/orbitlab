package com.smousseur.orbitlab.ui;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.input.CameraInput;
import org.junit.jupiter.api.Test;

/** What a test may count on once the interface without a window is handed to it. */
class HeadlessInterfaceTest {

  @Test
  void theEngineHasClaimedItsOwnKeysBeforeATestCanClaimAny() throws Exception {
    HeadlessInterface app = HeadlessInterface.mount();
    try {
      assertTrue(app.getInputManager().hasMapping(CameraInput.FLYCAM_RIGHT));
    } finally {
      app.stop(true);
    }
  }
}
