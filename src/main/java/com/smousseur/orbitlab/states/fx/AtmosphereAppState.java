package com.smousseur.orbitlab.states.fx;

import com.jme3.app.Application;
import com.jme3.app.state.BaseAppState;
import com.jme3.math.Vector3f;
import com.jme3.scene.Spatial;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.engine.AssetFactory;
import com.smousseur.orbitlab.engine.scene.GlobeShape;
import com.smousseur.orbitlab.engine.scene.atmosphere.Air;
import com.smousseur.orbitlab.engine.scene.atmosphere.AirModel;
import com.smousseur.orbitlab.engine.scene.atmosphere.AirView;
import com.smousseur.orbitlab.engine.scene.body.BodyView;
import com.smousseur.orbitlab.engine.scene.body.Sunlight;
import com.smousseur.orbitlab.engine.scene.planet.PlanetPresenter;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Draws the air of the planet the near view is centred on: the sky around its globe, and the veil
 * over it. The Earth is the only one to have any, see {@link AirModel#of}.
 *
 * <p><b>The two come together.</b> The globe says under which light it is drawn once it wears its
 * air, and the sky is drawn under that one; while there is no globe, still loading or too small to
 * be more than an icon, there is no sky either.
 *
 * <p>To be attached after the states that place the globe and the near camera: the sky is worked
 * out from where both are on the same frame. Never attached, the scene is drawn as if there were no
 * air at all. Disabled, it takes only the sky away: a globe keeps the air it wears.
 */
public final class AtmosphereAppState extends BaseAppState {

  private static final Logger logger = LogManager.getLogger(AtmosphereAppState.class);

  private final ApplicationContext context;
  private final Map<SolarSystemBody, CompletableFuture<Air>> airs =
      new EnumMap<>(SolarSystemBody.class);
  private AirView sky;

  /**
   * Creates the state.
   *
   * @param context the application context, for the view, the planets and the scene
   */
  public AtmosphereAppState(ApplicationContext context) {
    this.context = Objects.requireNonNull(context, "context");
  }

  @Override
  protected void initialize(Application app) {
    sky = new AirView(context.sceneGraph().getNearRoot());
    for (SolarSystemBody body : SolarSystemBody.values()) {
      AirModel.of(body).ifPresent(model -> airs.put(body, prepare(body, model)));
    }
  }

  private static CompletableFuture<Air> prepare(SolarSystemBody body, AirModel model) {
    return CompletableFuture.supplyAsync(
            () -> new Air(model, GlobeShape.of(body), LightningAppState.SUN_BRIGHTNESS),
            AssetFactory.get().assetLoadingExecutor())
        .whenComplete(
            (air, failure) -> {
              if (failure != null) {
                logger.error("{} is drawn without its air", body.displayName(), failure);
              }
            });
  }

  @Override
  public void update(float tpf) {
    SolarSystemBody body = context.focusView().renderCentreBody();
    CompletableFuture<Air> prepared = body == null ? null : airs.get(body);
    PlanetPresenter planet = body == null ? null : context.getPlanets().get(body);
    if (planet == null
        || prepared == null
        || !prepared.isDone()
        || prepared.isCompletedExceptionally()) {
      sky.hide();
      return;
    }
    Air air = prepared.join();
    BodyView globe = planet.view();
    if (globe.nearSpatial().getLocalCullHint() == Spatial.CullHint.Always) {
      // A flight to a spacecraft that has just gone round another body: the frame already shows
      // that body's globe, and the view still names the one it left.
      sky.hide();
      return;
    }
    Vector3f centre = globe.nearSpatial().getWorldTranslation();
    Vector3f eye = context.nearCamera().getLocation();
    Optional<Sunlight> sunlight = globe.wearAir(air, eye);
    if (sunlight.isPresent()) {
      sky.show(air, centre, sunlight.get(), eye);
    } else {
      sky.hide();
    }
  }

  @Override
  protected void onEnable() {
    // The next update shows the sky.
  }

  @Override
  protected void onDisable() {
    sky.hide();
  }

  @Override
  protected void cleanup(Application app) {
    sky.detach();
    airs.values().forEach(air -> air.cancel(true));
    airs.clear();
  }
}
