package com.smousseur.orbitlab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.app.state.AppState;
import com.jme3.app.state.AppStateManager;
import com.jme3.input.FlyByCamera;
import com.jme3.renderer.Camera;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.settings.SettingsStore;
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

  private List<Class<?>> attached;

  @BeforeAll
  static void loadOrekit() {
    OrekitService.get().initialize();
  }

  @BeforeEach
  void attachTheStates() {
    attached = new NotStarted().attached(home.resolve("settings.json"));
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

  private static final class NotStarted extends OrbitLabApplication {

    private final List<Class<?>> attached = new ArrayList<>();

    NotStarted() {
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

    List<Class<?>> attached(Path settings) {
      attachStates(new ApplicationContext(this, rootNode, guiNode), new SettingsStore(settings));
      return attached;
    }
  }
}
