package com.smousseur.orbitlab.states.fx;

import com.jme3.app.Application;
import com.jme3.app.state.BaseAppState;
import com.jme3.math.Vector3f;
import com.jme3.scene.Spatial;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.view.RenderContext;
import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.engine.AssetFactory;
import com.smousseur.orbitlab.engine.scene.GlobeShape;
import com.smousseur.orbitlab.engine.scene.atmosphere.Air;
import com.smousseur.orbitlab.engine.scene.atmosphere.AirModel;
import com.smousseur.orbitlab.engine.scene.atmosphere.AirView;
import com.smousseur.orbitlab.engine.scene.atmosphere.SunDiscView;
import com.smousseur.orbitlab.engine.scene.body.BodyView;
import com.smousseur.orbitlab.engine.scene.body.EclipseGeometry;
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
 * Draws the sky of the globe the near view is centred on: its air, if it has any, and the Sun.
 *
 * <p>The air is the sky around the globe and the veil over it. The Earth is the only one to have
 * any, see {@link AirModel#of}. The Sun is seen from every globe but its own, as wide as it really
 * is from there: drawn by the sky of the Earth, which reddens it, and by itself elsewhere. Its
 * marker is told to step aside, and stays away once the Sun has set behind the globe.
 *
 * <p><b>The globe and its sky come together.</b> The globe says under which light it is drawn once
 * it wears its air, and the sky is drawn under that one; while there is no globe, still loading or
 * too small to be more than an icon, there is no sky either, only the Sun if the globe is just
 * loading.
 *
 * <p>The air itself is published in the context while the state is at work, for the rockets to be
 * lit through it wherever one looks.
 *
 * <p>To be attached after the states that place the globe and the near camera: the sky is worked
 * out from where both are on the same frame. Never attached, the scene is drawn as if there were no
 * air at all, nor Sun. Disabled, it takes the sky away and the rockets are lit white again; a globe
 * keeps the air it wears.
 */
public final class AtmosphereAppState extends BaseAppState {

  private static final Logger logger = LogManager.getLogger(AtmosphereAppState.class);

  private final ApplicationContext context;
  private final Map<SolarSystemBody, CompletableFuture<Air>> airs =
      new EnumMap<>(SolarSystemBody.class);
  private AirView sky;
  private SunDiscView disc;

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
    disc = new SunDiscView(context.sceneGraph().getNearRoot());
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
    airs.forEach(
        (body, air) -> {
          if (air.isDone() && !air.isCompletedExceptionally()) {
            context.setAir(body, air.join());
          }
        });
    SolarSystemBody body = context.focusView().renderCentreBody();
    PlanetPresenter planet = body == null ? null : context.getPlanets().get(body);
    PlanetPresenter sun = context.getPlanets().get(SolarSystemBody.SUN);
    if (planet == null || sun == null || planet == sun || !isDrawn(planet.view())) {
      hideAll();
      return;
    }
    BodyView globe = planet.view();
    Vector3f centre = globe.nearSpatial().getWorldTranslation();
    Vector3f eye = context.nearCamera().getLocation();
    Vector3f sunSight = sunFrom(eye, sun.view());
    Optional<Air> air = context.air(body);
    Optional<Sunlight> worn = air.flatMap(worked -> globe.wearAir(worked, eye));
    if (worn.isPresent()) {
      sky.show(air.get(), centre, worn.get(), eye, sunSight);
      disc.hide();
    } else {
      sky.hide();
      disc.show(
          GlobeShape.of(body),
          centre,
          globe.sunlight().orElseGet(() -> sunlightOn(globe, sun.view())),
          sunSight);
    }
    sun.view().setDiscDrawn(true);
  }

  private static boolean isDrawn(BodyView globe) {
    // Shown by its view and culled by the frame, in a flight to a spacecraft that has just gone
    // round another body: the frame already shows that body's globe, and the view still names the
    // one it left.
    return globe.isShowing3d() && globe.nearSpatial().getLocalCullHint() != Spatial.CullHint.Always;
  }

  /**
   * Toward the Sun from the eye. Taken in the far scene, seen by a camera that stands where the
   * near one does: the Sun's marker is placed from there, and the disc is drawn in it.
   */
  private static Vector3f sunFrom(Vector3f eye, BodyView sun) {
    Vector3f farEye = eye.divide((float) RenderContext.ratioSolarToPlanetPerUnit());
    return sun.spatial().getWorldTranslation().subtract(farEye).normalizeLocal();
  }

  /** From where the two are in the far scene, as the light of the scene. */
  private static Sunlight sunlightOn(BodyView globe, BodyView sun) {
    Vector3f toTheSun =
        sun.spatial().getWorldTranslation().subtract(globe.spatial().getWorldTranslation());
    double metres = toTheSun.length() * RenderContext.SOLAR_METERS_PER_UNIT;
    return Sunlight.unhidden(
        toTheSun.normalize(), (float) EclipseGeometry.sunApparentRadius(metres));
  }

  private void hideAll() {
    sky.hide();
    disc.hide();
    PlanetPresenter sun = context.getPlanets().get(SolarSystemBody.SUN);
    if (sun != null) {
      sun.view().setDiscDrawn(false);
    }
  }

  @Override
  protected void onEnable() {
    // The next update shows the sky and the Sun.
  }

  @Override
  protected void onDisable() {
    hideAll();
    context.clearAirs();
  }

  @Override
  protected void cleanup(Application app) {
    sky.detach();
    disc.detach();
    airs.values().forEach(air -> air.cancel(true));
    airs.clear();
  }
}
