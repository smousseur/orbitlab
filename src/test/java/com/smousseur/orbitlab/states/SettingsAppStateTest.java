package com.smousseur.orbitlab.states;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.jme3.scene.Node;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.DisplaySettings;
import com.smousseur.orbitlab.app.settings.SavedDisplay;
import com.smousseur.orbitlab.app.settings.SettingsFile;
import com.smousseur.orbitlab.app.settings.SettingsStore;
import com.smousseur.orbitlab.simulation.OrekitService;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The settings from one launch to the next, on a temporary folder and without a window. */
class SettingsAppStateTest {

  @TempDir private Path home;

  private SettingsStore store;
  private ApplicationContext context;
  private SettingsAppState state;

  @BeforeAll
  static void initializeOrekit() {
    OrekitService.get().initialize();
  }

  @BeforeEach
  void prepareALaunch() {
    store = new SettingsStore(home.resolve("settings.json"));
    context = new ApplicationContext((bucket, model) -> {}, new Node("root"), new Node("gui"));
    state = new SettingsAppState(context, store);
  }

  @Test
  void launchingPutsBackTheSettingsOfTheLastTime() {
    DisplaySettings last = changed(new DisplaySettings());
    store.write(SettingsFile.of(last));

    state.initialize(null, null);

    assertEquals(SavedDisplay.of(last), SavedDisplay.of(context.displaySettings()));
  }

  @Test
  void closingKeepsTheSettingsAsTheyWereLeft() {
    state.initialize(null, null);
    DisplaySettings left = changed(context.displaySettings());

    state.cleanup();

    assertEquals(SavedDisplay.of(left), store.read().display());
  }

  private static DisplaySettings changed(DisplaySettings settings) {
    settings.setDebrisVisible(true);
    settings.setTelemetryVisible(false);
    return settings;
  }
}
