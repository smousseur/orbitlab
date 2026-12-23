package com.smousseur.orbitlab.states.scene;

import com.jme3.app.Application;
import com.jme3.app.state.BaseAppState;
import com.jme3.input.InputManager;
import com.jme3.math.Vector2f;
import com.jme3.renderer.Camera;
import com.jme3.scene.Geometry;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.HoverState;
import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.engine.HoverConfig;
import com.smousseur.orbitlab.engine.scene.body.BodyView;
import com.smousseur.orbitlab.engine.scene.graph.SceneGraph;
import com.smousseur.orbitlab.engine.scene.hover.HoverDim;
import com.smousseur.orbitlab.engine.scene.hover.HoverFades;
import com.smousseur.orbitlab.engine.scene.hover.HoverResolver;
import com.smousseur.orbitlab.engine.scene.hover.HoverSubject;
import com.smousseur.orbitlab.engine.scene.hover.HoverTarget;
import com.smousseur.orbitlab.engine.scene.hover.Hoverable;
import com.smousseur.orbitlab.engine.scene.hover.OrbitHalo;
import com.smousseur.orbitlab.engine.scene.hover.OrbitHoverDetector;
import com.smousseur.orbitlab.engine.scene.hover.OrbitScreenProjector;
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
 * object of a mission, by its icon — and lights it in a fade. While a planet is lit, the other
 * bodies are dimmed.
 *
 * <p>Each frame, in order:
 *
 * <ol>
 *   <li>the orbit ribbons not found yet are looked up, and each one found is switched to its halo
 *       variant, see {@link OrbitHalo};
 *   <li>the hover is frozen while the camera turns or flies, so that nothing sweeping under a still
 *       cursor lights up;
 *   <li>{@link HoverResolver} designates one subject from the facts the listeners recorded in
 *       {@link HoverState}; the orbit detection it may ask for projects the orbit ribbons through
 *       the far camera — the one they are drawn with — and searches them around the cursor;
 *   <li>the fade of every planet and of every mission object moves toward lit or unlit, in real
 *       time, see {@link HoverFades};
 *   <li>each planet's intensity is pushed to its view and to its orbit's halo, together with how
 *       far it trails the most lit planet, which dims its icon and its orbit — see {@link
 *       HoverDim}. The most lit intensity has to be known before anything is pushed, hence the two
 *       passes;
 *   <li>each mission object is handed its intensity, see {@link Hoverable};
 *   <li>the scene sensor follows the screen's size.
 * </ol>
 *
 * <p>A left press over the scene on a planet designated by its orbit flies to that planet, as a
 * press on its icon does.
 *
 * <p><b>Attach order matters.</b> This state runs after the orbit camera, whose pose it projects
 * through; after the mission orchestrator, so that the mission objects it lights are those this
 * frame draws; and before the planet markers, since the intensities the planet icons are sized from
 * must be set before the icons are placed. The mission icons have been placed already by then: they
 * show their intensity one frame later than the planets do. The Moon's orbit node is moved later in
 * the frame, by the orbit runtime, so the Moon's orbit is detected where it was drawn one frame
 * earlier.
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
   * @param context the application context, for the hover state, the cameras, the planets and the
   *     orbit layer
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

    pushLooks(planets);
    forEachMissionObject(object -> object.setHoverIntensity(fades.intensity(object.subject())));
    sensor.update(camera);
  }

  private void pushLooks(Collection<PlanetPresenter> planets) {
    float strongest = 0f;
    for (PlanetPresenter presenter : planets) {
      strongest = Math.max(strongest, fades.intensity(subjectOf(presenter)));
    }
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
    return detector.pick(
        projector.project(camera, ribbons, config.detectionStride()), cursor.x, cursor.y, current);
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
