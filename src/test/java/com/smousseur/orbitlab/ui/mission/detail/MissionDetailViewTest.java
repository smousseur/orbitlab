package com.smousseur.orbitlab.ui.mission.detail;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.bounding.BoundingBox;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.Button;
import com.simsilica.lemur.Label;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.MissionStatus;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.operation.MissionSpec;
import com.smousseur.orbitlab.simulation.mission.runtime.MadeUpComputation;
import com.smousseur.orbitlab.simulation.mission.vehicle.LaunchConfiguration;
import com.smousseur.orbitlab.simulation.mission.vehicle.Spacecraft;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Launchers;
import com.smousseur.orbitlab.ui.CutName;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.ShownTooltips;
import com.smousseur.orbitlab.ui.SimulatedPointer;
import com.smousseur.orbitlab.ui.form.FormStyles;
import com.smousseur.orbitlab.ui.mission.report.MadeUpMissions;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The detail screen: the name of the mission gives way, never its status, and what is under it says
 * whether the objective is reached.
 */
class MissionDetailViewTest {

  private static final float WIDTH = 720f;
  private static final float PAD_X = 32f;

  /**
   * What the 588 px of the mission panel leave between its header, of 36, and its footer of 100.
   */
  private static final float CONTENT_HEIGHT = 452f;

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

  @ParameterizedTest
  @EnumSource(MissionStatus.class)
  void aLongNameLeavesTheStatusInTheWindow(MissionStatus status) {
    MissionDetailView view = view(CutName.LONG, status);

    Label name = CutName.in(view.getNode(), CutName.LONG);
    Label shownStatus = label(view, "[ " + status.name() + " ]");

    assertTrue(CutName.rightOf(name) < shownStatus.getWorldTranslation().x);
    assertTrue(CutName.rightOf(shownStatus) <= WIDTH - PAD_X, () -> "ends out of the content");
  }

  @Test
  void aCutNameIsToldInFullUnderThePointer() {
    MissionDetailView view = view(CutName.LONG, MissionStatus.DRAFT);

    assertEquals(
        List.of(CutName.LONG), ShownTooltips.saidBy(CutName.in(view.getNode(), CutName.LONG)));
  }

  @Test
  void aNameThatFitsIsWrittenInFullAndLeavesThePointerAlone() {
    MissionDetailView view = view("LEO-001", MissionStatus.DRAFT);

    assertFalse(SimulatedPointer.targets(view.getNode()).contains(label(view, "LEO-001")));
  }

  @ParameterizedTest
  @ValueSource(strings = {"LEO-001", CutName.LONG})
  void theReportOfAFlightIsAskedForAtTheEndOfTheHeader(String name) {
    MissionDetailView view = laidOut(computed(name));
    int[] asked = new int[1];
    view.setOnReport(() -> asked[0]++);

    Button report = report(view).orElseThrow();
    Label status = label(view, "[ READY ]");
    assertEquals(WIDTH - PAD_X, report.getWorldTranslation().x + report.getSize().x, 1e-3f);
    assertTrue(CutName.rightOf(status) < report.getWorldTranslation().x);
    SimulatedPointer.click(report);

    assertEquals(1, asked[0]);
  }

  /** The button is not greyed out: there is nothing the user could do for it to work. */
  @Test
  void aMissionWithoutAFlightToReportHasNoButtonForIt() {
    assertTrue(report(view("LEO-001", MissionStatus.DRAFT)).isEmpty());

    MissionEntry computedAgain = computed("LEO-001");
    computedAgain.mission().setStatus(MissionStatus.COMPUTING);
    assertTrue(report(laidOut(computedAgain)).isEmpty());

    MissionEntry unreadable = computed("LEO-001");
    unreadable.setFlightStatistics(null);
    assertTrue(report(laidOut(unreadable)).isEmpty());
  }

  /** The answer comes first, in its colour, and the table and the main figures under it. */
  @Test
  void aReachedObjectiveIsSaidWithItsCriteriaAndItsMainFigures() {
    MissionDetailView view = laidOut(MadeUpMissions.lowOrbit());

    assertEquals(FormStyles.SUCCESS, label(view, "OBJECTIVE REACHED").getColor());
    assertEquals(
        List.of(
            "CRITERION",
            "FLOWN",
            "TARGET",
            "DEVIATION",
            "ALLOWED",
            "Trajectory",
            "complete",
            "complete",
            "OK",
            "Lowest altitude",
            "399.7 km",
            "400.0 km",
            "-0.3 km",
            "+/-7.5 km",
            "OK",
            "Highest altitude",
            "400.3 km",
            "400.0 km",
            "+0.3 km",
            "+/-7.5 km",
            "OK",
            "TOTAL DV",
            "7 727 m/s",
            "ORBIT REACHED",
            "T+1:56:41",
            "UPPER STAGE LEFT",
            "10.0 t",
            "9.3 % of its load",
            "PAYLOAD LEFT",
            "56 kg",
            "of 1.3 t"),
        textsAfter(view, "OBJECTIVE REACHED"));
  }

  @Test
  void aMissedObjectiveSaysWhyAndWhichCriterionIsWrong() {
    MissionDetailView view = laidOut(MadeUpMissions.lostFlyby());

    assertEquals(FormStyles.DANGER, label(view, "OBJECTIVE MISSED").getColor());
    label(view, "The flight never reaches the Moon.");
    assertEquals(FormStyles.SUCCESS, label(view, "OK").getColor());
    assertEquals(FormStyles.DANGER, label(view, "Missed").getColor());
  }

  /** The banner is drawn as wide as the table under it, and keeps its text off its edges. */
  @Test
  void theBannerHoldsItsTextAwayFromItsEdges() {
    MissionDetailView view = laidOut(MadeUpMissions.wrongInEveryWay());
    Label title = label(view, "OBJECTIVE MISSED");
    List<Label> labels = shown(view);
    Label lastReason = labels.get(labels.indexOf(label(view, "CRITERION")) - 1);

    Spatial fill =
        title.getParent().getChildren().stream()
            .filter(Geometry.class::isInstance)
            .findFirst()
            .orElseThrow();
    BoundingBox drawn = (BoundingBox) fill.getWorldBound();
    Vector3f least = drawn.getMin(null);
    Vector3f most = drawn.getMax(null);

    assertEquals(PAD_X, least.x, 1e-3f);
    assertEquals(WIDTH - PAD_X, most.x, 1e-3f);
    assertEquals(16f, title.getWorldTranslation().x - least.x, 1e-3f);
    assertEquals(11f, most.y - title.getWorldTranslation().y, 1e-3f);
    assertEquals(11f, lastReason.getWorldTranslation().y - lastReason.getSize().y - least.y, 1e-3f);
  }

  @Test
  void aFlightTooShortIsNotJudged() {
    MissionDetailView view = laidOut(MadeUpMissions.cutTooSoon());

    assertEquals(FormStyles.WARNING, label(view, "NOT JUDGED").getColor());
    label(view, "The flight ends before a full revolution of its final orbit.");
    assertEquals(FormStyles.WARNING, label(view, "Not measured").getColor());
  }

  @Test
  void aFlightThatCouldNotBeReadHasNoVerdict() {
    label(
        laidOut(MadeUpMissions.unreadable()),
        "The flight could not be read: there is no verdict to give.");
  }

  @Test
  void aMissionNotComputedAsksForCompute() {
    label(
        view("LEO-001", MissionStatus.DRAFT),
        "This mission has not produced a result yet - run Compute.");
  }

  @Test
  void aFailedComputationKeepsItsReason() {
    MissionEntry entry = entry("LEO-001", MissionStatus.FAILED);
    entry.setLastError("the upper stage is dry");

    label(laidOut(entry), "the upper stage is dry");
  }

  /** Every criterion there is, each of them missed, with the widest figures. */
  @Test
  void theLongestDetailFitsInTheWindow() {
    MissionDetailView view = laidOut(MadeUpMissions.wrongInEveryWay());

    List<Label> labels = shown(view);
    for (Label label : labels) {
      float bottom = label.getSize().y - label.getWorldTranslation().y;
      assertTrue(bottom <= CONTENT_HEIGHT, () -> label.getText() + " ends at " + bottom);
      assertTrue(
          CutName.rightOf(label) <= WIDTH - PAD_X,
          () -> label.getText() + " ends at " + CutName.rightOf(label));
      assertEquals(1, CutName.linesOf(label), () -> "lines of " + label.getText());
    }
    for (int i = 1; i < labels.size(); i++) {
      Label left = labels.get(i - 1);
      Label right = labels.get(i);
      if (left.getWorldTranslation().y == right.getWorldTranslation().y) {
        assertTrue(
            CutName.rightOf(left) + 6f <= right.getWorldTranslation().x,
            () -> left.getText() + " runs into " + right.getText());
      }
    }
  }

  private static MissionDetailView view(String name, MissionStatus status) {
    return laidOut(entry(name, status));
  }

  private static MissionEntry entry(String name, MissionStatus status) {
    MissionEntry entry =
        new MissionEntry(
            MissionSpec.EarthOrbit.dueEast(
                name,
                LaunchConfiguration.fullyLoaded(Launchers.FALCON_HEAVY, Spacecraft.LEGACY),
                400_000.0,
                400_000.0,
                "Kourou",
                5.23,
                -52.77,
                0.0,
                null));
    entry.mission().setStatus(status);
    return entry;
  }

  private static MissionEntry computed(String name) {
    MissionEntry entry = entry(name, MissionStatus.COMPUTING);
    entry.computationSucceeded(MadeUpComputation.of(entry.mission()));
    return entry;
  }

  private static Optional<Button> report(MissionDetailView view) {
    return view.getNode().descendantMatches(Button.class).stream()
        .filter(button -> "Report".equals(button.getText()))
        .findFirst();
  }

  private static MissionDetailView laidOut(MissionEntry entry) {
    MissionDetailView view = new MissionDetailView(entry, WIDTH, CONTENT_HEIGHT);
    view.getNode().updateLogicalState(0.016f);
    view.getNode().updateGeometricState();
    return view;
  }

  private static List<Label> shown(MissionDetailView view) {
    return view.getNode().descendantMatches(Label.class).stream()
        .filter(label -> !(label instanceof Button))
        .filter(label -> label.getText() != null && !label.getText().isBlank())
        .toList();
  }

  private static List<String> textsAfter(MissionDetailView view, String text) {
    List<String> texts = shown(view).stream().map(Label::getText).toList();
    return texts.subList(texts.indexOf(text) + 1, texts.size());
  }

  private static Label label(MissionDetailView view, String text) {
    return view.getNode().descendantMatches(Label.class).stream()
        .filter(label -> text.equals(label.getText()))
        .findFirst()
        .orElseThrow(() -> new AssertionError("nothing reads " + text));
  }
}
