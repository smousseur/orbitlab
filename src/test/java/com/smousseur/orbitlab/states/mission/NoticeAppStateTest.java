package com.smousseur.orbitlab.states.mission;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.scene.Node;
import com.simsilica.lemur.Button;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.HudSurface;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.MissionStatus;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.ephemeris.SyntheticFlight;
import com.smousseur.orbitlab.simulation.mission.operation.MissionSpec;
import com.smousseur.orbitlab.simulation.mission.vehicle.LaunchConfiguration;
import com.smousseur.orbitlab.simulation.mission.vehicle.Spacecraft;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Launchers;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.UiLayers;
import com.smousseur.orbitlab.ui.component.NoticeCard;
import com.smousseur.orbitlab.ui.component.NoticeQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Where the notice cards give way to the two windows that reach their corner: the wizard puts them
 * away, and the workspace browser greys their "Watch".
 */
class NoticeAppStateTest {

  private static final float FRAME = 0.1f;

  private static HeadlessInterface app;

  @BeforeAll
  static void mountTheInterface() throws Exception {
    OrekitService.get().initialize();
    app = HeadlessInterface.mount();
  }

  @AfterAll
  static void unmountTheInterface() {
    app.stop(true);
  }

  private final AtomicBoolean wizardOpen = new AtomicBoolean();
  private final AtomicBoolean browserOpen = new AtomicBoolean();
  private ApplicationContext context;
  private NoticeAppState state;
  private MissionEntry entry;

  /** The mission is seen once before it succeeds: a mission first seen gives no card. */
  @BeforeEach
  void mountTheState() {
    context = new ApplicationContext((bucket, model) -> {}, new Node("root"), new Node("gui"));
    context
        .hudSurfaces()
        .register(
            new HudSurface(
                HudSurface.MISSION_WIZARD,
                UiLayers.MODAL,
                wizardOpen::get,
                () -> wizardOpen.set(false)));
    context
        .hudSurfaces()
        .register(
            new HudSurface(
                HudSurface.WORKSPACE_BROWSER,
                UiLayers.MODAL,
                browserOpen::get,
                () -> browserOpen.set(false)));
    state = new NoticeAppState(context);
    state.initialize(app.getStateManager(), app);
    entry = new MissionEntry(spec());
    context.missionContext().addMission(entry);
    state.update(FRAME);
  }

  @AfterEach
  void unmountTheState() {
    state.cleanup();
  }

  @Test
  void theCardsAreAwayWhileTheWizardIsOpenAndASuccessWaitsForIt() {
    wizardOpen.set(true);
    computed();
    state.update(FRAME);
    assertNull(context.guiGraph().getModalNode().getChild(NoticeAppState.NODE_NAME));

    state.update(NoticeQueue.PASSING_SECONDS * 2f);
    wizardOpen.set(false);
    state.update(FRAME);

    Node layer = (Node) context.guiGraph().getModalNode().getChild(NoticeAppState.NODE_NAME);
    assertNotNull(layer);
    assertEquals(1, layer.getQuantity());
  }

  @Test
  void watchIsGreyedWhileTheWorkspaceBrowserIsOpen() {
    computed();
    browserOpen.set(true);
    state.update(FRAME);
    assertFalse(watch().isEnabled());

    browserOpen.set(false);
    state.update(FRAME);
    assertTrue(watch().isEnabled());
  }

  private void computed() {
    entry.mission().setStatus(MissionStatus.READY);
    entry.setEphemeris(SyntheticFlight.overOneMinute());
  }

  private Button watch() {
    Node layer = (Node) context.guiGraph().getModalNode().getChild(NoticeAppState.NODE_NAME);
    NoticeCard card = (NoticeCard) layer.getChild(0);
    return card.descendantMatches(Button.class).getFirst();
  }

  private static MissionSpec.EarthOrbit spec() {
    return MissionSpec.EarthOrbit.dueEast(
        "LEO-001",
        LaunchConfiguration.fullyLoaded(Launchers.FALCON_HEAVY, Spacecraft.LEGACY),
        400_000.0,
        400_000.0,
        "Kourou",
        5.23,
        -52.77,
        0.0,
        null);
  }
}
