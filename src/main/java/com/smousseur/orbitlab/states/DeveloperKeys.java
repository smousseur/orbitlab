package com.smousseur.orbitlab.states;

import com.jme3.app.DebugKeysAppState;
import com.jme3.app.SimpleApplication;
import com.jme3.app.state.AppStateManager;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.core.PropertiesService;
import com.smousseur.orbitlab.states.scene.MeshCalibrationAppState;

/**
 * The four keys that only serve the development of the application: G draws the calibration grid on
 * the globe, C and M print the camera and the memory on the console, F5 shows the frame rate. The
 * last three are set by jME itself.
 *
 * <p>Off unless {@code developer.keys} says otherwise, in {@code application.properties} or as
 * {@code -Ddeveloper.keys=true}: nothing on screen explains them, and a user presses one by
 * accident.
 */
public final class DeveloperKeys {

  private static final String SETTING = "developer.keys";

  private final boolean enabled;

  /**
   * @param enabled whether the four keys answer
   */
  DeveloperKeys(boolean enabled) {
    this.enabled = enabled;
  }

  /**
   * @return the keys as the settings of the application want them
   */
  public static DeveloperKeys fromSettings() {
    return new DeveloperKeys(Boolean.parseBoolean(PropertiesService.get().getProperty(SETTING)));
  }

  boolean isEnabled() {
    return enabled;
  }

  /**
   * Leaves C, M and F5 to jME, or takes them away from it. To be called from {@code simpleInitApp}:
   * jME has set F5 by then, and sets the other two on the first update of its states.
   *
   * @param app the application
   */
  public void settleThoseOfJme(SimpleApplication app) {
    if (enabled) {
      return;
    }
    AppStateManager states = app.getStateManager();
    states.detach(states.getState(DebugKeysAppState.class));
    app.getInputManager().deleteMapping(SimpleApplication.INPUT_MAPPING_HIDE_STATS);
  }

  /**
   * Attaches the state behind G, when the keys answer.
   *
   * @param states the states of the application
   * @param context the application context
   */
  public void attachCalibration(AppStateManager states, ApplicationContext context) {
    if (enabled) {
      states.attach(new MeshCalibrationAppState(context));
    }
  }
}
