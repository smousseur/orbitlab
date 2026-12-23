package com.smousseur.orbitlab.states.scene;

import com.jme3.app.Application;
import com.jme3.app.state.BaseAppState;
import com.jme3.input.InputManager;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.scene.Geometry;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.HoverState;
import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.engine.HoverConfig;
import com.smousseur.orbitlab.engine.scene.body.BodyView;
import com.smousseur.orbitlab.engine.scene.graph.SceneGraph;
import com.smousseur.orbitlab.engine.scene.hover.GlobeCover;
import com.smousseur.orbitlab.engine.scene.hover.HoverDim;
import com.smousseur.orbitlab.engine.scene.hover.HoverFades;
import com.smousseur.orbitlab.engine.scene.hover.HoverResolver;
import com.smousseur.orbitlab.engine.scene.hover.HoverSubject;
import com.smousseur.orbitlab.engine.scene.hover.HoverTarget;
import com.smousseur.orbitlab.engine.scene.hover.Hoverable;
import com.smousseur.orbitlab.engine.scene.hover.OrbitHalo;
import com.smousseur.orbitlab.engine.scene.hover.OrbitHoverDetector;
import com.smousseur.orbitlab.engine.scene.hover.OrbitScreenProjector;
import com.smousseur.orbitlab.engine.scene.hover.ScreenCover;
import com.smousseur.orbitlab.engine.scene.planet.PlanetPresenter;
import com.smousseur.orbitlab.ui.SceneHoverSensor;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Resolves, once a frame, what the cursor designates — a planet, by its icon or by its orbit, or an
 * object of a mission, by its icon or by its trace — and lights it in a fade, icon and line
 * together. While something is lit, all the rest is dimmed, planets and missions alike.
 *
 * <p>Each frame, in order:
 *
 * <ol>
 *   <li>the orbit ribbons not found yet are looked up, and each one found is switched to its halo
 *       variant, see {@link OrbitHalo};
 *   <li>the hover is frozen while the camera turns or flies, so that nothing sweeping under a still
 *       cursor lights up;
 *   <li>{@link HoverResolver} designates one subject from the facts the listeners recorded in
 *       {@link HoverState}; the detection of the lines it may ask for projects the orbits through
 *       the far camera and the traces through the near one — those they are drawn with — and
 *       searches them around the cursor, leaving out what the globe hides, see {@link GlobeCover};
 *   <li>the fade of every planet and of every mission object moves toward lit or unlit, in real
 *       time, see {@link HoverFades};
 *   <li>each planet's intensity is pushed to its view and to its orbit's halo, and each mission
 *       object's to the object, see {@link Hoverable}, together with how far it trails the most lit
 *       of them all, which dims its icon and its line — see {@link HoverDim};
 *   <li>the scene sensor follows the screen's size.
 * </ol>
 *
 * <p>A left press over the scene on what is designated by its line does what a press on its icon
 * does: the camera flies to it, and the telemetry follows a mission's object.
 *
 * <p><b>Attach order matters.</b> This state runs after the orbit camera, whose pose it projects
 * the orbits through; after the mission orchestrator, so that the mission objects it lights, and
 * the traces it searches, are those this frame draws; and before the planet markers, since the
 * intensities the planet icons are sized from must be set before the icons are placed. The missions
 * have been placed already by then: they show their look one frame later than the planets do.
 *
 * <p>What moves later in the frame is searched where it was drawn one frame earlier: the Moon's
 * orbit, whose node the orbit runtime moves, and the traces while the wheel zooms, since the near
 * camera copies the far one at the end of the frame. Turning and flying freeze the hover anyway.
 */
public final class HoverAppState extends BaseAppState {

  /** The name {@code OrbitLineFactory} gives a body's ribbon, prefixed to the body's name. */
  private static final String RIBBON_PREFIX = "OrbitLine-";

  private final ApplicationContext context;
  private final HoverConfig config;
  private final HoverState state;
  private final Set<SolarSystemBody> orbitBodies;
  private final OrbitScreenProjector projector = new OrbitScreenProjector();
  private final OrbitHoverDetector detector;
  private final HoverResolver.OrbitPicker orbitPicker = this::pickOrbit;
  private final Map<SolarSystemBody, Geometry> ribbons = new EnumMap<>(SolarSystemBody.class);
  private final Map<SolarSystemBody, OrbitHalo> halos = new EnumMap<>(SolarSystemBody.class);
  private final HoverFades fades;
  private final Set<HoverSubject> present = new HashSet<>();

  private InputManager inputManager;
  private Camera camera;
  private SceneHoverSensor sensor;

  /**
   * Creates the hover state.
   *
   * @param context the application context, for the hover state, the cameras, the planets, the
   *     missions and the orbit layer
   */
  public HoverAppState(ApplicationContext context) {
    this.context = Objects.requireNonNull(context, "context");
    this.config = context.getEngineConfig().hover();
    this.state = context.hoverState();
    this.orbitBodies = context.config().orbitBodies();
    this.detector = new OrbitHoverDetector(config.enterPx(), config.exitPx());
    this.fades = new HoverFades(config);
  }

  @Override
  protected void initialize(Application app) {
    Objects.requireNonNull(context.orbitCamera(), "orbitCamera");
    Objects.requireNonNull(context.cameraTransition(), "cameraTransition");
    inputManager = app.getInputManager();
    camera = app.getCamera();
    sensor = new SceneHoverSensor(state, this::onScenePressed);
    sensor.update(camera);
    context.guiGraph().getSceneSensorNode().attachChild(sensor.getNode());
  }

  @Override
  public void update(float tpf) {
    collectRibbons();
    boolean frozen = context.orbitCamera().isRotating() || context.cameraTransition().isActive();
    HoverTarget target =
        HoverResolver.resolve(
                frozen,
                state.target().orElse(null),
                state.iconUnderCursor().orElse(null),
                state.isSceneUnderCursor(),
                orbitPicker)
            .orElse(null);
    state.update(target, frozen);

    Collection<PlanetPresenter> planets = context.getPlanets().values();
    present.clear();
    planets.forEach(presenter -> present.add(subjectOf(presenter)));
    forEachMissionObject(object -> present.add(object.subject()));
    fades.advance(present, target == null ? null : target.subject(), tpf);

    float strongest = fades.strongest();
    pushLooks(planets, strongest);
    forEachMissionObject(
        object -> {
          float intensity = fades.intensity(object.subject());
          object.setHoverLook(
              intensity,
              HoverDim.of(strongest, intensity, config.iconDimAlpha()),
              HoverDim.of(strongest, intensity, config.orbitDimAlpha()));
        });
    sensor.update(camera);
  }

  private void pushLooks(Collection<PlanetPresenter> planets, float strongest) {
    for (PlanetPresenter presenter : planets) {
      SolarSystemBody body = presenter.body();
      float intensity = fades.intensity(subjectOf(presenter));
      BodyView view = presenter.view();
      view.setHoverIntensity(intensity);
      view.setHoverDim(HoverDim.of(strongest, intensity, config.iconDimAlpha()));
      OrbitHalo halo = halos.get(body);
      if (halo != null) {
        halo.setIntensity(intensity);
        halo.setDim(HoverDim.of(strongest, intensity, config.orbitDimAlpha()));
      }
    }
  }

  private static HoverSubject subjectOf(PlanetPresenter presenter) {
    return new HoverSubject.Body(presenter.body());
  }

  private void forEachMissionObject(Consumer<Hoverable> action) {
    context.missionRenderers().values().forEach(renderer -> renderer.forEachHoverable(action));
  }

  private Optional<HoverSubject> pickOrbit(HoverSubject current) {
    Vector2f cursor = inputManager.getCursorPosition();
    projector.lookAround(cursor.x, cursor.y, config.exitPx());
    projector.addOrbits(camera, ribbons, config.detectionStride());
    Camera nearCamera = context.nearCamera();
    forEachMissionObject(
        object -> projector.addTrace(nearCamera, object.subject(), object.trace()));
    return detector.pick(projector.projected(), cursor.x, cursor.y, current, coverOfTheGlobe());
  }

  /**
   * What the globe hides: nothing while the body at the centre of the scene is only an icon. Where
   * its globe is drawn, it is drawn over the orbits, which belong to the far view.
   */
  private ScreenCover coverOfTheGlobe() {
    SolarSystemBody centre = context.focusView().renderCentreBody();
    PlanetPresenter presenter = context.getPlanets().get(centre);
    if (presenter == null || !presenter.view().isShowing3d()) {
      return ScreenCover.NONE;
    }
    Vector3f place = presenter.view().nearSpatial().getWorldTranslation();
    return GlobeCover.of(context.nearCamera(), centre, place);
  }

  /**
   * Looks up the ribbons not found yet, and switches each one found to its halo variant. They are
   * built by the orbit states, which are attached after this one, and a body whose dataset file is
   * missing never gets one.
   */
  private void collectRibbons() {
    if (ribbons.size() == orbitBodies.size()) {
      return;
    }
    SceneGraph.OrbitLayer layer = context.sceneGraph().orbits();
    for (SolarSystemBody body : orbitBodies) {
      if (!ribbons.containsKey(body)
          && layer.orbitNode(body).getChild(RIBBON_PREFIX + body.name()) instanceof Geometry g) {
        ribbons.put(body, g);
        halos.put(body, new OrbitHalo(g.getMaterial(), config));
      }
    }
  }

  private void onScenePressed() {
    state.routeScenePress(this::flyTo);
  }

  private void flyTo(HoverSubject subject) {
    switch (subject) {
      case HoverSubject.Body planet -> context.cameraTransition().requestPlanet(planet.body());
      case HoverSubject.Craft craft -> context.focusController().select(craft.object());
    }
  }

  @Override
  protected void cleanup(Application app) {
    sensor.getNode().removeFromParent();
    state.update(null, false);
  }

  @Override
  protected void onEnable() {}

  @Override
  protected void onDisable() {}
}
