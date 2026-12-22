package com.smousseur.orbitlab.states;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.jme3.app.SimpleApplication;
import com.jme3.input.InputManager;
import com.jme3.scene.Node;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.core.PropertiesService;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.states.scene.MeshCalibrationAppState;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The four keys kept for development, on a jME application with the states it starts with: a user
 * who presses one by accident has to see nothing happen.
 */
class DeveloperKeysTest {

  private HeadlessInterface app;

  @BeforeEach
  void mountTheInterface() throws Exception {
    OrekitService.get().initialize();
    app = HeadlessInterface.mount();
  }

  @AfterEach
  void unmountTheInterface() {
    app.stop(true);
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void theFourKeysAnswerOnlyWithTheSetting(boolean enabled) throws Exception {
    DeveloperKeys keys = new DeveloperKeys(enabled);
    ApplicationContext context =
        new ApplicationContext((bucket, model) -> {}, new Node("root"), new Node("gui"));

    onTheRenderThread(
        () -> {
          keys.settleThoseOfJme(app);
          keys.attachCalibration(app.getStateManager(), context);
        });
    // jME sets C and M, or takes them back, while the states are updated: in the frame after.
    onTheRenderThread(() -> {});

    InputManager input = app.getInputManager();
    assertEquals(
        Map.of("G", enabled, "C", enabled, "M", enabled, "F5", enabled),
        Map.of(
            "G", app.getStateManager().getState(MeshCalibrationAppState.class) != null,
            "C", input.hasMapping(SimpleApplication.INPUT_MAPPING_CAMERA_POS),
            "M", input.hasMapping(SimpleApplication.INPUT_MAPPING_MEMORY),
            "F5", input.hasMapping(SimpleApplication.INPUT_MAPPING_HIDE_STATS)));
  }

  /**
   * The key has to be in the file, even off: only what is there can be set from the command line.
   */
  @Test
  void theSettingIsOffAndInTheFile() {
    assertEquals("false", PropertiesService.get().getProperty("developer.keys"));
    assertFalse(DeveloperKeys.fromSettings().isEnabled());
  }

  private void onTheRenderThread(Runnable action) throws Exception {
    CompletableFuture<Void> done = new CompletableFuture<>();
    app.enqueue(
        () -> {
          action.run();
          done.complete(null);
        });
    done.get(30, TimeUnit.SECONDS);
  }
}
