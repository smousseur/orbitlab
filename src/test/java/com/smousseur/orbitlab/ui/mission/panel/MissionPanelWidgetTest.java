package com.smousseur.orbitlab.ui.mission.panel;

import static com.smousseur.orbitlab.simulation.mission.OptimizationType.BALANCED;
import static com.smousseur.orbitlab.simulation.mission.OptimizationType.FAST;
import static com.smousseur.orbitlab.simulation.mission.OptimizationType.PRECISE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.renderer.Camera;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.Button;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.Panel;
import com.simsilica.lemur.component.QuadBackgroundComponent;
import com.simsilica.lemur.component.TbtQuadBackgroundComponent;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.MissionType;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemeris;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemerisPoint;
import com.smousseur.orbitlab.simulation.mission.ephemeris.TrajectoryArc;
import com.smousseur.orbitlab.simulation.mission.operation.MissionFactory;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.SimulatedPointer;
import com.smousseur.orbitlab.ui.form.FormStyles;
import java.util.List;
import java.util.Map;
import java.util.stream.DoubleStream;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.orekit.time.AbsoluteDate;

/** What choosing another mode costs a mission, and what is asked before it. */
class MissionPanelWidgetTest {

  /** The width the dialog leaves its question. */
  private static final float QUESTION_ROOM = 332f;

  private static HeadlessInterface app;

  private ApplicationContext context;
  private Node screen;
  private MissionPanelWidget window;

  @BeforeAll
  static void mountTheInterface() throws Exception {
    OrekitService.get().initialize();
    app = HeadlessInterface.mount();
  }

  @AfterAll
  static void unmountTheInterface() {
    app.stop(true);
  }

  @BeforeEach
  void openTheWindow() {
    context = new ApplicationContext((bucket, model) -> {}, new Node("root"), new Node("gui"));
    screen = new Node("screen");
    window = new MissionPanelWidget(context);
    window.attachTo(screen);
  }

  @Test
  void aMissionWithoutATrajectoryChangesModeAtOnce() {
    MissionEntry draft = mission("Coastal imager");

    choose("precise");

    assertFalse(asking());
    assertEquals(PRECISE, draft.getOptimizationType());
  }

  @Test
  void aTrajectoryIsNotLostBeforeTheQuestionIsAnswered() {
    MissionEntry computed = computed("Coastal imager");

    choose("balanced");

    assertEquals("Discard the trajectory of \"Coastal imager\"?", question().getText());
    assertEquals(
        FormStyles.DESTRUCTIVE,
        ((TbtQuadBackgroundComponent) button("Discard").getBorder()).getColor());
    assertKeptAsItWas(computed);
  }

  @Test
  void cancelKeepsTheModeAndTheTrajectory() {
    MissionEntry computed = computed("Coastal imager");
    choose("balanced");

    press("Cancel");

    assertFalse(asking());
    assertKeptAsItWas(computed);
  }

  @Test
  void escapeKeepsTheModeAndTheTrajectory() {
    MissionEntry computed = computed("Coastal imager");
    choose("balanced");

    context.hudSurfaces().dismissTopmost();

    assertFalse(asking());
    assertKeptAsItWas(computed);
  }

  @Test
  void discardChangesTheModeAndLosesTheTrajectory() {
    MissionEntry computed = computed("Coastal imager");
    choose("balanced");

    press("Discard");

    assertFalse(asking());
    assertEquals(BALANCED, computed.getOptimizationType());
    assertTrue(computed.getEphemeris().isEmpty());
    assertNull(context.eventBus().pollMissionAction(), "nothing is computed again by itself");
  }

  @Test
  void asksOneQuestionAtATime() {
    computed("Coastal imager");
    SimulatedPointer.click(drawing("icon-action-delete-white"));
    int asked = dialogs().getQuantity();

    choose("balanced");

    assertEquals(asked, dialogs().getQuantity());
    assertEquals("Delete \"Coastal imager\"?", question().getText());
  }

  @Test
  void cutsALongNameAndKeepsTheEndOfTheQuestion() {
    computed("Sun-synchronous observation demonstrator of the northern coasts");

    choose("balanced");

    String asked = question().getText();
    assertTrue(asked.startsWith("Discard the trajectory of \"Sun-"), asked);
    assertTrue(asked.endsWith("...\"?"), asked);
    assertTrue(question().getFont().getLineWidth(asked) <= QUESTION_ROOM, asked);
  }

  @Test
  void aDeletionIsStillAskedInItsOwnWords() {
    mission("Coastal imager");

    SimulatedPointer.click(drawing("icon-action-delete-white"));

    assertEquals("Delete \"Coastal imager\"?", question().getText());
    press("Delete");
    assertEquals(List.of(), context.missionContext().getMissions());
  }

  private MissionEntry mission(String name) {
    Map<String, Object> form =
        Map.of(
            "MISSION_NAME", name,
            "LAUNCH_SITE_NAME", "Kourou - French Guiana",
            "LAUNCH_SITE_LAT", 5.236,
            "LAUNCH_SITE_LONG", -52.769,
            "LAUNCH_SITE_ALT", 14d,
            "LAUNCHER_TYPE", "FALCON_HEAVY",
            "PAYLOAD_TYPE", "EARTH_OBS_SAT",
            "PAYLOAD_MASS", 10_000d,
            "LEO_PERIGEE_ALT", 400d,
            "LEO_APOGEE_ALT", 400d);
    MissionEntry entry =
        new MissionEntry(MissionFactory.specFromWizardValues(form, MissionType.LEO));
    context.missionContext().addMission(entry);
    frame();
    return entry;
  }

  private MissionEntry computed(String name) {
    MissionEntry entry = mission(name);
    entry.setEphemeris(
        new MissionEphemeris(
            DoubleStream.of(0, 60).mapToObj(MissionPanelWidgetTest::point).toList()));
    return entry;
  }

  private static MissionEphemerisPoint point(double seconds) {
    return new MissionEphemerisPoint(
        AbsoluteDate.J2000_EPOCH.shiftedBy(seconds),
        new Vector3D(6_778_137.0, 7_600.0 * seconds, 0.0),
        new Vector3D(0.0, 7_600.0, 0.0),
        "Coasting",
        false,
        10_000.0,
        400_000.0,
        TrajectoryArc.earth());
  }

  private static void assertKeptAsItWas(MissionEntry entry) {
    assertEquals(FAST, entry.getOptimizationType());
    assertTrue(entry.getEphemeris().isPresent());
  }

  /** Opens the only mission's modes and clicks one of them. */
  private void choose(String mode) {
    SimulatedPointer.enter(drawing("mode-fast-white").getParent());
    SimulatedPointer.click(drawing("mode-" + mode + "-white").getParent());
    frame();
  }

  private void press(String verb) {
    SimulatedPointer.click(button(verb));
    frame();
  }

  private Button button(String verb) {
    return dialogs().descendantMatches(Button.class).stream()
        .filter(candidate -> verb.equals(candidate.getText()))
        .findFirst()
        .orElseThrow(() -> new AssertionError("no button reads " + verb));
  }

  private void frame() {
    window.update(0.016f, new Camera(1280, 800));
  }

  private boolean asking() {
    return dialogs().getQuantity() > 0;
  }

  private Label question() {
    return dialogs().descendantMatches(Label.class).stream()
        .filter(label -> !(label instanceof Button))
        .findFirst()
        .orElseThrow(() -> new AssertionError("nothing is asked"));
  }

  private Node dialogs() {
    return context.guiGraph().getModalNode();
  }

  private Spatial drawing(String name) {
    return screen.descendantMatches(Panel.class).stream()
        .filter(
            panel ->
                panel.getBackground() instanceof QuadBackgroundComponent skin
                    && skin.getTexture() != null
                    && name.equals(HeadlessInterface.drawing(skin.getTexture())))
        .findFirst()
        .orElseThrow(() -> new AssertionError("no element is drawn with " + name));
  }
}
