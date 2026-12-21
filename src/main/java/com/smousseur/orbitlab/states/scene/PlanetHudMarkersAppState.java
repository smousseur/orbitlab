package com.smousseur.orbitlab.states.scene;

import com.jme3.app.Application;
import com.jme3.app.state.BaseAppState;
import com.jme3.renderer.Camera;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.DisplaySettings;
import com.smousseur.orbitlab.app.view.FocusView;
import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.engine.scene.body.BodyView;
import com.smousseur.orbitlab.engine.scene.planet.PlanetPresenter;
import java.util.Map;

/**
 * Application state that updates HUD markers (screen-space labels and indicators) for all planets
 * each frame.
 *
 * <p>Projects the 3D world positions of planet presenters onto the 2D screen using the application
 * camera, keeping on-screen markers aligned with their corresponding celestial bodies as the camera
 * moves.
 *
 * <p>When the main camera's frustum far plane is too small (e.g. in planet view), a temporary
 * projection camera with an extended far plane is used so distant planets still project to valid
 * screen coordinates.
 *
 * <p>Whether a planet's name is drawn at rest follows the display settings, read each frame and
 * applied before the icon is placed, since the icon is placed from its size.
 */
public class PlanetHudMarkersAppState extends BaseAppState {
  private final FocusView focusView;
  private final DisplaySettings displaySettings;
  private Camera camera;

  /** Dedicated camera clone used only for screen-space projection of distant icons. */
  private Camera projectionCam;

  private final Map<SolarSystemBody, PlanetPresenter> planets;

  /**
   * Creates a new planet HUD markers state.
   *
   * @param context the application context providing the planet presenter registry
   */
  public PlanetHudMarkersAppState(ApplicationContext context) {
    focusView = context.focusView();
    displaySettings = context.displaySettings();
    planets = context.getPlanets();
  }

  @Override
  protected void initialize(Application app) {
    camera = app.getCamera();
    projectionCam = camera.clone();
  }

  @Override
  public void update(float tpf) {
    // Sync projection camera with the real camera
    projectionCam.setLocation(camera.getLocation());
    projectionCam.setRotation(camera.getRotation());
    projectionCam.setFrustumNear(camera.getFrustumNear());
    projectionCam.setFrustumLeft(camera.getFrustumLeft());
    projectionCam.setFrustumRight(camera.getFrustumRight());
    projectionCam.setFrustumTop(camera.getFrustumTop());
    projectionCam.setFrustumBottom(camera.getFrustumBottom());

    // Use a far plane large enough to encompass the whole solar system for projection
    projectionCam.setFrustumFar(Math.max(camera.getFrustumFar(), 50_000f));

    boolean labelsVisible = displaySettings.isLabelsVisible();
    for (PlanetPresenter presenter : planets.values()) {
      SolarSystemBody body = presenter.body();
      BodyView view = presenter.view();
      view.setLabelShownAtRest(labelsVisible);
      if (!body.isSatellite() || focusView.isSatelliteVisible(body)) {
        // Only the body the scene is centred on may take the near viewport, so it is the only one
        // allowed a 3D model — and during a transition that centre hands over to the destination
        // partway through, which is what lets its model appear before the last frame.
        view.updateScreen(projectionCam, body == focusView.renderCentreBody());
      }
    }
  }

  @Override
  protected void cleanup(Application app) {}

  @Override
  protected void onEnable() {}

  @Override
  protected void onDisable() {}
}
