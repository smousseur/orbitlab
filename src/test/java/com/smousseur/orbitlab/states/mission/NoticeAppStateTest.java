package com.smousseur.orbitlab.states.mission;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.Button;
import com.simsilica.lemur.Label;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.HudSurface;
import com.smousseur.orbitlab.engine.events.EventBus;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.MissionStatus;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.ephemeris.SyntheticFlight;
import com.smousseur.orbitlab.simulation.mission.operation.MissionSpec;
import com.smousseur.orbitlab.simulation.mission.vehicle.LaunchConfiguration;
import com.smousseur.orbitlab.simulation.mission.vehicle.Spacecraft;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Launchers;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.SimulatedPointer;
import com.smousseur.orbitlab.ui.UiLayers;
import com.smousseur.orbitlab.ui.component.NoticeCard;
import com.smousseur.orbitlab.ui.component.NoticeQueue;
import java.util.List;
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

  /**
   * The wizard can only be open then if a save failed on the way out: nothing else would say it.
   */
  @Test
  void aFailureToldWhileTheWizardIsOpenComesInFrontOfItUntilDismissed() {
    wizardOpen.set(true);
    fail("w1");
    state.update(FRAME);
    assertEquals(1, layer().getQuantity());

    SimulatedPointer.click(crossOf(card(0)));
    state.update(FRAME);
    assertNull(layer());
  }

  @Test
  void aFailureToldBeforeTheWizardOpensIsPutAway() {
    fail("w1");
    state.update(FRAME);
    wizardOpen.set(true);
    state.update(FRAME);

    assertNull(layer());
  }

  @Test
  void watchIsGreyedBesideAFailureInFrontOfTheWizard() {
    computed();
    state.update(FRAME);
    wizardOpen.set(true);
    fail("w1");
    state.update(FRAME);

    assertFalse(watch().isEnabled());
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

  @Test
  void aWorkspaceSavedIsToldOnACardWithoutAButtonThatPasses() {
    context.eventBus().publishWorkspaceSaved("w1");
    state.update(FRAME);

    assertEquals(List.of("\"w1\" saved"), textsOf(card(0)));

    state.update(NoticeQueue.PASSING_SECONDS);
    assertEquals(0, layer().getQuantity());
  }

  /** Ctrl+S twice in a row must not pile up two cards that say the same. */
  @Test
  void aWorkspaceSavedAgainReplacesItsCardAndLeavesTheOthers() {
    computed();
    context.eventBus().publishWorkspaceSaved("w1");
    state.update(FRAME);

    context.eventBus().publishWorkspaceSaved("w2");
    state.update(FRAME);

    assertEquals(2, layer().getQuantity());
    assertEquals(List.of("\"w2\" saved"), textsOf(card(1)));
  }

  /** Side by side, "saved" would deny the save that has just failed. */
  @Test
  void aFailureTakesAwayTheCardOfTheLastSave() {
    context.eventBus().publishWorkspaceSaved("w1");
    state.update(FRAME);

    fail("w1");
    state.update(FRAME);

    assertEquals(1, layer().getQuantity());
    assertTrue(textsOf(card(0)).getFirst().startsWith("Could not save"));
  }

  /** Failures hold their places until they are dismissed, which may be long after the save. */
  @Test
  void aWorkspaceSavedWhileNoPlaceIsFreeIsNotToldLater() {
    for (int i = 0; i < NoticeQueue.MAX_SHOWN; i++) {
      fail("w" + i);
    }
    context.eventBus().publishWorkspaceSaved("w1");
    state.update(FRAME);

    SimulatedPointer.click(crossOf(card(0)));
    state.update(FRAME);

    assertEquals(NoticeQueue.MAX_SHOWN - 1, layer().getQuantity());
  }

  private void fail(String workspace) {
    context
        .eventBus()
        .publishNotice(new EventBus.Notice("Could not save \"", workspace, "\"", "Disk full"));
  }

  /** All that answers the pointer on the card of a failure, beside the card itself. */
  private static Spatial crossOf(NoticeCard card) {
    return SimulatedPointer.targets(card).stream()
        .filter(target -> target != card)
        .findFirst()
        .orElseThrow();
  }

  private static List<String> textsOf(NoticeCard card) {
    return card.descendantMatches(Label.class).stream().map(Label::getText).toList();
  }

  private NoticeCard card(int index) {
    return (NoticeCard) layer().getChild(index);
  }

  private Node layer() {
    return (Node) context.guiGraph().getModalNode().getChild(NoticeAppState.NODE_NAME);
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
