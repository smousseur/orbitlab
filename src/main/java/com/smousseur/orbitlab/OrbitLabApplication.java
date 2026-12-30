package com.smousseur.orbitlab;

import com.jme3.app.SimpleApplication;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.ViewPort;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.system.AppSettings;
import com.simsilica.lemur.GuiGlobals;
import com.simsilica.lemur.event.PickState;
import com.simsilica.lemur.style.BaseStyles;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.dataset.DatasetChecker;
import com.smousseur.orbitlab.app.dataset.DatasetInstallConfig;
import com.smousseur.orbitlab.app.dataset.DatasetInstaller;
import com.smousseur.orbitlab.app.settings.SettingsStore;
import com.smousseur.orbitlab.engine.ApplicationWindow;
import com.smousseur.orbitlab.engine.AssetFactory;
import com.smousseur.orbitlab.engine.TextureDiagnostics;
import com.smousseur.orbitlab.engine.WindowIcon;
import com.smousseur.orbitlab.engine.events.EventBus;
import com.smousseur.orbitlab.engine.scene.body.lod.Model3dAttacher;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.window.problem.EarthLaunchWindowPlanner;
import com.smousseur.orbitlab.simulation.mission.workspace.WorkspaceStore;
import com.smousseur.orbitlab.states.DeveloperKeys;
import com.smousseur.orbitlab.states.InitAppState;
import com.smousseur.orbitlab.states.SettingsAppState;
import com.smousseur.orbitlab.states.boot.DatasetBootAppState;
import com.smousseur.orbitlab.states.camera.CameraTransitionAppState;
import com.smousseur.orbitlab.states.camera.FloatingOriginAppState;
import com.smousseur.orbitlab.states.camera.NearCameraSyncAppState;
import com.smousseur.orbitlab.states.camera.OrbitCameraAppState;
import com.smousseur.orbitlab.states.camera.ViewModeAppState;
import com.smousseur.orbitlab.states.ephemeris.EphemerisAppState;
import com.smousseur.orbitlab.states.fx.AtmosphereAppState;
import com.smousseur.orbitlab.states.fx.LightningAppState;
import com.smousseur.orbitlab.states.fx.PostFxAppState;
import com.smousseur.orbitlab.states.help.AboutAppState;
import com.smousseur.orbitlab.states.help.HelpAppState;
import com.smousseur.orbitlab.states.mission.AppMenuBarAppState;
import com.smousseur.orbitlab.states.mission.MissionDisplayPanelAppState;
import com.smousseur.orbitlab.states.mission.MissionOrchestratorAppState;
import com.smousseur.orbitlab.states.mission.MissionPanelWidgetAppState;
import com.smousseur.orbitlab.states.mission.MissionWatchAppState;
import com.smousseur.orbitlab.states.mission.MissionWizardAppState;
import com.smousseur.orbitlab.states.mission.NoticeAppState;
import com.smousseur.orbitlab.states.mission.ReportAppState;
import com.smousseur.orbitlab.states.mission.TelemetryWidgetAppState;
import com.smousseur.orbitlab.states.mission.WorkspaceAppState;
import com.smousseur.orbitlab.states.orbits.OrbitInitAppState;
import com.smousseur.orbitlab.states.orbits.OrbitRuntimeAppState;
import com.smousseur.orbitlab.states.scene.BreadcrumbWidgetAppState;
import com.smousseur.orbitlab.states.scene.HoverAppState;
import com.smousseur.orbitlab.states.scene.PlanetHudMarkersAppState;
import com.smousseur.orbitlab.states.scene.PlanetPoseAppState;
import com.smousseur.orbitlab.states.scene.SkyboxAppState;
import com.smousseur.orbitlab.states.scene.SolarSystemSceneAppState;
import com.smousseur.orbitlab.states.time.MissionTimelineAppState;
import com.smousseur.orbitlab.states.time.SimulationClockAppState;
import com.smousseur.orbitlab.states.time.TimelineWidgetAppState;
import com.smousseur.orbitlab.ui.AppStyles;
import com.smousseur.orbitlab.ui.HudInputRelay;
import com.smousseur.orbitlab.ui.UiKit;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Main entry point for the OrbitLab application.
 *
 * <p>Extends JMonkeyEngine's {@link SimpleApplication} to set up a dual-viewport 3D rendering
 * environment for orbital mechanics simulation. Initializes the Orekit astrodynamics library,
 * configures the GUI (Lemur), and registers all application states that drive the simulation,
 * rendering, and user interaction.
 *
 * <p>The dataset is checked first: when it is not ready, {@link DatasetBootAppState} installs it
 * behind a start-up screen, and the simulation starts once it is.
 */
public class OrbitLabApplication extends SimpleApplication implements Model3dAttacher {
  private static final int ANISOTROPIC_FILTER_LEVEL = 8;

  private static final Logger LOGGER = LogManager.getLogger(OrbitLabApplication.class);

  /** Name of the frame warm-up thread, so a thread dump taken during it explains itself. */
  private static final String FRAME_WARM_UP_THREAD_NAME = "orekit-frame-warmup";

  private final HudInputRelay hudInputRelay = new HudInputRelay();
  private final DeveloperKeys developerKeys = DeveloperKeys.fromSettings();

  /** The simulation once it is started, or {@code null} while the dataset is being installed. */
  private ApplicationContext simulation;

  /**
   * Application entry point. Configures window settings and starts the JME3 application loop.
   *
   * @param args command-line arguments (currently unused)
   */
  public static void main(String[] args) {
    OrbitLabApplication app = new OrbitLabApplication();
    var settings = new AppSettings(true);
    settings.setResolution(1280, 720);
    settings.setTitle("OrbitLab");
    WindowIcon.images().ifPresent(settings::setIcons);
    settings.setSamples(4);
    app.setSettings(settings);
    app.setShowSettings(false);
    app.start();
  }

  @Override
  public void simpleInitApp() {
    // Shown again by F5, when the developer keys answer.
    setDisplayFps(false);
    setDisplayStatView(false);
    developerKeys.settleThoseOfJme(this);
    // jME delivers events in registration order and Lemur consumes the ones it uses, so the relay
    // has to be registered first to see them.
    inputManager.addRawInputListener(hudInputRelay);
    GuiGlobals.initialize(this);
    UiKit.keepActivationOffTheKeyboard(GuiGlobals.getInstance().getInputMapper());
    OrekitService.get().initialize();
    startFrameWarmUp();
    BaseStyles.loadGlassStyle();
    GuiGlobals.getInstance().getStyles().setDefaultStyle("base");
    AssetFactory.init(assetManager);
    AppStyles.init(assetManager);
    renderer.setDefaultAnisotropicFilter(ANISOTROPIC_FILTER_LEVEL);
    TextureDiagnostics.logRendererCaps(renderer);

    long checkStart = System.nanoTime();
    DatasetChecker checker = DatasetChecker.forThisBuild();
    boolean ready = checker.check().ready();
    LOGGER.info(
        "Dataset checked in {} ms: {}",
        (System.nanoTime() - checkStart) / 1_000_000L,
        ready ? "ready" : "to install");
    if (ready) {
      startSimulation();
      return;
    }
    // The fly camera is on until startSimulation turns it off, and it would hide the cursor and
    // capture the mouse over the start-up screen.
    flyCam.setEnabled(false);
    stateManager.attach(
        new DatasetBootAppState(
            new DatasetInstaller(checker, DatasetInstallConfig.defaults()),
            guiNode,
            this::startSimulation));
  }

  /**
   * Attaches every state of the simulation and sets up its viewports: what {@code simpleInitApp}
   * did in one piece before the dataset had to be checked first. Runs on the render thread, from
   * {@code simpleInitApp} when the dataset is ready, or at the start of the frame after it was
   * installed.
   */
  private void startSimulation() {
    // jME resets its timer before simpleInitApp. The clock created here starts at real time, and
    // the first frame would add to it the loading that came before: seconds it never loses again.
    timer.reset();
    ApplicationContext applicationContext = new ApplicationContext(this, rootNode, guiNode);
    attachStates(applicationContext, SettingsStore.inUserHome());
    openViews(applicationContext);
  }

  /**
   * Attaches the states, in the order they are initialised and closed. The three that hang on a
   * view are attached with it, by {@link #openViews}.
   */
  void attachStates(ApplicationContext applicationContext, SettingsStore settingsStore) {
    simulation = applicationContext;
    // First: the states below open on what it reads, and it writes before any of them is torn down.
    stateManager.attach(new SettingsAppState(applicationContext, settingsStore));
    stateManager.attach(new InitAppState());
    stateManager.attach(new SimulationClockAppState(applicationContext));
    stateManager.attach(new EphemerisAppState(applicationContext));
    stateManager.attach(new PlanetPoseAppState(applicationContext));
    stateManager.attach(new ViewModeAppState(applicationContext));
    CameraTransitionAppState cameraTransition = new CameraTransitionAppState(applicationContext);
    applicationContext.setCameraTransition(cameraTransition);
    stateManager.attach(cameraTransition);
    stateManager.attach(new FloatingOriginAppState(applicationContext));
    MissionWizardAppState wizardState = new MissionWizardAppState(applicationContext);
    flyCam.setEnabled(false);
    hudInputRelay.connect(
        applicationContext.guiGraph().getGuiFrame(),
        applicationContext.guiGraph().getModalNode(),
        applicationContext.hudWindows(),
        applicationContext.windowPlaces(),
        cam);
    OrbitCameraAppState orbitCam =
        new OrbitCameraAppState(
            applicationContext,
            () -> Vector3f.ZERO,
            () -> wizardState.isWizardVisible() || cameraTransition.isActive(),
            () -> {
              Vector2f cursor = inputManager.getCursorPosition();
              return hudInputRelay.isOverWindowOrModal(cursor.x, cursor.y);
            },
            hudInputRelay::isRightButtonDown);
    applicationContext.setOrbitCamera(orbitCam);
    stateManager.attach(orbitCam);
    // After the camera whose attitude it copies: the stars would otherwise lag a frame behind the
    // scene, which shows as soon as the view turns with a rocket in fast motion.
    stateManager.attach(new SkyboxAppState(applicationContext));

    stateManager.attach(new MissionOrchestratorAppState(applicationContext));
    stateManager.attach(new MissionWatchAppState(applicationContext));
    // After the camera it projects through and the missions it lights, before the planet markers it
    // sets the intensities for.
    stateManager.attach(new HoverAppState(applicationContext));
    stateManager.attach(new PlanetHudMarkersAppState(applicationContext));
    developerKeys.attachCalibration(stateManager, applicationContext);
    stateManager.attach(new SolarSystemSceneAppState(applicationContext));
    stateManager.attach(new OrbitInitAppState(applicationContext));
    stateManager.attach(new OrbitRuntimeAppState(applicationContext));
    stateManager.attach(new TimelineWidgetAppState(applicationContext));
    stateManager.attach(new BreadcrumbWidgetAppState(applicationContext));
    stateManager.attach(new TelemetryWidgetAppState(applicationContext));
    stateManager.attach(new MissionTimelineAppState(applicationContext));
    stateManager.attach(new AppMenuBarAppState(applicationContext));
    stateManager.attach(new MissionDisplayPanelAppState(applicationContext));
    stateManager.attach(new MissionPanelWidgetAppState(applicationContext));
    stateManager.attach(new ReportAppState(applicationContext));
    stateManager.attach(
        new WorkspaceAppState(applicationContext, WorkspaceStore.inUserHome(), settingsStore));
    stateManager.attach(new LightningAppState(applicationContext));
    stateManager.attach(wizardState);
    // After the states whose modals it explains: it reads the step they show on the same frame.
    stateManager.attach(new HelpAppState(applicationContext));
    stateManager.attach(new AboutAppState(applicationContext));
    // Last: after the workspace state, which publishes the missions an opened workspace computes
    // again before the first frame this one sees them, and after the wizard, which opens in its
    // own update and must not find the cards over its buttons on that frame.
    stateManager.attach(new NoticeAppState(applicationContext));
  }

  /**
   * Called by jME when the window is asked to close, by its cross or by Alt+F4: goes the way of the
   * menu's <i>Quit</i>, which asks first when something is not saved. The window closes at once
   * while there is no simulation, hence no mission.
   */
  @Override
  public void requestClose(boolean esc) {
    if (simulation == null) {
      super.requestClose(esc);
      return;
    }
    ApplicationWindow.keepOpen(context);
    simulation.eventBus().publishUiNavigation(new EventBus.UiNavigationEvent.QuitApplication());
  }

  private void openViews(ApplicationContext applicationContext) {
    cam.setLocation(new Vector3f(0f, 0f, 9000f));
    cam.lookAt(Vector3f.ZERO, Vector3f.UNIT_Y);

    cam.setFrustumNear(1f);
    cam.setFrustumFar(50000f);

    flyCam.setMoveSpeed(2000f);

    // Dual viewports:
    // - far: current cam + current viewport
    // - near: new cam + new viewport rendering nearRoot, with depth cleared
    var sceneGraph = applicationContext.sceneGraph();

    Camera farCam = cam;
    ViewPort farViewport = viewPort;

    farViewport.detachScene(rootNode);
    farViewport.attachScene(sceneGraph.getFarRoot());

    Camera skyCam = farCam.clone();
    applicationContext.setSkyCamera(skyCam);
    ViewPort skyViewport = renderManager.createPreView("SkyView", skyCam);
    skyViewport.setClearFlags(true, true, true);
    skyViewport.attachScene(sceneGraph.getSkyRoot());

    farViewport.setClearFlags(false, true, true);

    Camera nearCam = farCam.clone();
    applicationContext.setNearCamera(nearCam);
    ViewPort nearViewport = renderManager.createPostView("NearView", nearCam);

    nearViewport.setClearFlags(false, true, false); // don't clear color, DO clear depth
    nearViewport.attachScene(sceneGraph.getNearRoot());

    // Re-order the GUI viewport so it renders AFTER NearView.
    guiViewPort.detachScene(guiNode);
    ViewPort guiPost = renderManager.createPostView("GuiPost", cam);
    guiPost.setClearFlags(false, false, false);
    guiPost.attachScene(guiNode);

    getStateManager().getState(PickState.class).removeCollisionRoot(guiViewPort);
    getStateManager().getState(PickState.class).addCollisionRoot(guiPost, PickState.PICK_LAYER_GUI);

    stateManager.attach(new NearCameraSyncAppState(applicationContext, nearCam));
    stateManager.attach(new AtmosphereAppState(applicationContext));

    stateManager.attach(
        new PostFxAppState(applicationContext, nearViewport, skyViewport, farViewport));
  }

  /**
   * Starts the Orekit terrestrial-frame warm-up on a daemon thread.
   *
   * <p><b>What it buys.</b> The first {@link OrekitService#itrf()} of a JVM costs 8 483 ms — Orekit
   * loading the Earth-orientation data the terrestrial chain hangs on — and every user of that
   * frame reaches it lazily, so the bill lands on whoever asks first. In this application that is
   * the render thread, whether through a mission being created or through the wizard's planning
   * page. A second tier of 549 ms, JIT and first-solve caching, follows it; {@link
   * EarthLaunchWindowPlanner#warmUp()} absorbs that one. Neither is a property of the launch window
   * criterion, which measures 4–9 ms per solve once warm.
   *
   * <p><b>Background rather than blocking, and that is a trade decided.</b> Blocking {@code
   * simpleInitApp} would guarantee no freeze but would add nine seconds to every start. Started
   * here, startup stays exactly as fast as it was; a user who reaches the wizard within the first
   * nine seconds still waits, which is rare and in any case strictly better than the state before
   * this warm-up, where every user waited.
   *
   * <p><b>Daemon</b>, so that a warm-up still running cannot hold up JVM shutdown, and
   * <b>named</b>, so that a thread dump taken during those nine seconds explains itself. A failure
   * is logged and swallowed: everything it warms works without it, only slowly, so it must never be
   * able to take the application down.
   */
  private void startFrameWarmUp() {
    Thread thread = new Thread(OrbitLabApplication::warmUpFrames, FRAME_WARM_UP_THREAD_NAME);
    thread.setDaemon(true);
    thread.start();
  }

  private static void warmUpFrames() {
    long startNanos = System.nanoTime();
    try {
      OrekitService.get().warmUpFrames();
      EarthLaunchWindowPlanner.warmUp();
      LOGGER.info(
          "Earth frame warm-up finished in {} ms", (System.nanoTime() - startNanos) / 1_000_000L);
    } catch (RuntimeException e) {
      LOGGER.warn(
          "Earth frame warm-up failed after {} ms; frames and launch windows still work, but the"
              + " first use of either will pay the cost on its own thread",
          (System.nanoTime() - startNanos) / 1_000_000L,
          e);
    }
  }

  @Override
  public void attach(Node modelBucket, Spatial model3d) {
    // Sets the bucket's single model rather than only adding one: the initial load clears an empty
    // bucket (a no-op), while a live mesh swap (PHY-5 / L3) replaces the previous silhouette
    // instead
    // of overlapping it.
    this.enqueue(
        () -> {
          modelBucket.detachAllChildren();
          modelBucket.attachChild(model3d);
        });
  }

  /**
   * Logs an error JME reports — an exception escaping the render thread, or a failure of the
   * context — through Log4j, then lets JME handle it as before.
   *
   * <p>JME logs it through {@code java.util.logging} only, which writes to the console. The
   * packaged Windows launcher has no console, so without this the log file would miss the crash.
   *
   * @param errMsg the message JME gives the error
   * @param t the error, or null when JME gives none
   */
  @Override
  public void handleError(String errMsg, Throwable t) {
    LOGGER.error(errMsg, t);
    super.handleError(errMsg, t);
  }

  @Override
  public void destroy() {
    try {
      AssetFactory.get().shutdown();
    } finally {
      super.destroy();
    }
  }
}
