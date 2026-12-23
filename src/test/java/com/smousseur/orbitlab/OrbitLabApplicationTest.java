package com.smousseur.orbitlab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.app.state.AppState;
import com.jme3.app.state.AppStateManager;
import com.jme3.input.FlyByCamera;
import com.jme3.renderer.Camera;
import com.jme3.system.JmeContext;
import com.jme3.system.NullContext;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.settings.SettingsStore;
import com.smousseur.orbitlab.engine.SimulatedWindow;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.states.SettingsAppState;
import com.smousseur.orbitlab.states.help.HelpAppState;
import com.smousseur.orbitlab.states.mission.MissionPanelWidgetAppState;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The states as the application attaches them, none of them being started. */
class OrbitLabApplicationTest {

  @TempDir private Path home;

  private NotStarted application;
  private List<Class<?>> attached;

  @BeforeAll
  static void loadOrekit() {
    OrekitService.get().initialize();
  }

  @BeforeEach
  void attachTheStates() {
    application = new NotStarted();
    attached = application.attached(home.resolve("settings.json"));
  }

  /**
   * The windows read their place once, when they are built: attached after them, the settings of
   * the last launch would come too late, and nothing would say so.
   */
  @Test
  void theSettingsAreReadBeforeAnythingOpensOnThem() {
    assertEquals(SettingsAppState.class, attached.getFirst());
  }

  /** The management window goes back to its place in its own update, and the help looks there. */
  @Test
  void theHelpIsPlacedAfterTheWindowItExplains() {
    int management = attached.indexOf(MissionPanelWidgetAppState.class);

    assertTrue(management >= 0);
    assertTrue(attached.indexOf(HelpAppState.class) > management);
  }

  /** What is lost by closing is for the workspace to say: the cross asks, as Quit does. */
  @Test
  void theCrossOfTheWindowAsksToQuitLikeTheMenu() {
    application.requestClose(false);

    assertNotNull(application.simulation.eventBus().pollQuitApplication());
    assertFalse(application.isWindowDestroyed);
  }

  /** Left up, the request would bring the question back on every frame, whatever is answered. */
  @Test
  void theCrossAsksOnlyOnce() {
    try (SimulatedWindow window = new SimulatedWindow()) {
      application.runIn(window);
      window.pressTheCross();

      application.requestClose(false);

      assertFalse(window.isAskedToClose());
    }
  }

  /** There is no mission yet, and nothing that would answer. */
  @Test
  void theCrossClosesAtOnceWhileTheDatasetIsBeingInstalled() {
    NotStarted installing = new NotStarted();

    installing.requestClose(false);

    assertTrue(installing.isWindowDestroyed);
  }

  private static final class NotStarted extends OrbitLabApplication {

    private final List<Class<?>> attached = new ArrayList<>();
    private ApplicationContext simulation;
    private boolean isWindowDestroyed;

    NotStarted() {
      context =
          new NullContext() {
            @Override
            public void destroy(boolean waitFor) {
              isWindowDestroyed = true;
            }
          };
      cam = new Camera(1280, 720);
      flyCam = new FlyByCamera(cam);
      stateManager =
          new AppStateManager(this) {
            @Override
            public boolean attach(AppState state) {
              return attached.add(state.getClass());
            }
          };
    }

    void runIn(JmeContext window) {
      context = window;
    }

    List<Class<?>> attached(Path settings) {
      simulation = new ApplicationContext(this, rootNode, guiNode);
      attachStates(simulation, new SettingsStore(settings));
      return attached;
    }
  }
}
