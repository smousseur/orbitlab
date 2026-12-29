package com.smousseur.orbitlab.ui.mission.detail;

import static com.smousseur.orbitlab.simulation.mission.statistics.MadeUpStatistics.phase;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.simsilica.lemur.Button;
import com.simsilica.lemur.Label;
import com.smousseur.orbitlab.simulation.OrbitElements;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.MissionStatus;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.operation.MissionSpec;
import com.smousseur.orbitlab.simulation.mission.runtime.AchievedOrbit;
import com.smousseur.orbitlab.simulation.mission.runtime.MadeUpComputation;
import com.smousseur.orbitlab.simulation.mission.stage.StageNames;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightPhase;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightStatistics;
import com.smousseur.orbitlab.simulation.mission.statistics.MadeUpStatistics;
import com.smousseur.orbitlab.simulation.mission.vehicle.LaunchConfiguration;
import com.smousseur.orbitlab.simulation.mission.vehicle.Spacecraft;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Launchers;
import com.smousseur.orbitlab.ui.CutName;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.ShownTooltips;
import com.smousseur.orbitlab.ui.SimulatedPointer;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The detail screen: the name of the mission gives way, never its status, and the figures are those
 * of the flight.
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

  /** What the application showed before was the plan: no coast, no disposal, no lost propellant. */
  @Test
  void theTotalsAreThoseOfTheFlightAndTellTheLostPropellantFromTheOneAboard() {
    MissionDetailView view =
        view(
            MadeUpStatistics.of(
                List.of(
                    phase("Insertion", 500.0, 9_000.0, 800_000.0),
                    phase(StageNames.TERMINAL_COAST, 276_021.0, 0.0, 0.0),
                    phase(StageNames.DEORBIT_COAST, 3_550.0, 0.0, 0.0),
                    phase(StageNames.DEORBIT_BURN, 1_438.0, 155.0, 750.0)),
                20_000.0,
                57.0));

    label(view, "TOTAL DV 9155 m/s    LOADED 820.8 t    RESIDUAL 57 kg    DROPPED 20.0 t (2.44%)");
    label(view, "76:40:21");
    label(view, "Deorbit (1 burn)");
    label(view, "1:23:08");
    label(view, "750 kg");
  }

  @Test
  void aStackThatDropsNothingShowsNoShare() {
    MissionDetailView view =
        view(MadeUpStatistics.of(List.of(phase("Insertion", 500.0, 9_000.0, 2_000.0)), 0.0, 57.0));

    label(view, "TOTAL DV 9000 m/s    LOADED 2.1 t    RESIDUAL 57 kg    DROPPED -");
  }

  /**
   * The most lines a mission takes, a geostationary one's, under the widest totals. The room is the
   * one the panel leaves between its header and its footer.
   */
  @Test
  void theLongestMissionFitsInTheWindow() {
    List<FlightPhase> phases = new ArrayList<>();
    for (int i = 1; i <= 14; i++) {
      phases.add(phase("Phase " + i, 2_070_443.0, 1_000.0, 100_000.0));
    }
    MissionDetailView view = view(MadeUpStatistics.of(phases, 100_000.0, 2_500.0));

    Label last = label(view, "Phase 14");
    Label totals =
        view.getNode().descendantMatches(Label.class).stream()
            .filter(label -> label.getText().startsWith("TOTAL DV"))
            .findFirst()
            .orElseThrow();
    assertTrue(
        CutName.rightOf(totals) <= WIDTH - PAD_X, () -> "ends at " + CutName.rightOf(totals));
    float bottom = last.getSize().y - last.getWorldTranslation().y;
    assertTrue(bottom <= CONTENT_HEIGHT, () -> "ends at " + bottom);
  }

  private static MissionDetailView view(FlightStatistics flight) {
    MissionEntry entry = entry("LEO-001", MissionStatus.READY);
    OrbitElements orbit = new OrbitElements(6_778_137.0, 0.001, 0.0913, 393_000.0, 407_000.0);
    entry.setAchievedOrbit(new AchievedOrbit(orbit, orbit));
    entry.setFlightStatistics(flight);
    return laidOut(entry);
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

  private static Label label(MissionDetailView view, String text) {
    return view.getNode().descendantMatches(Label.class).stream()
        .filter(label -> text.equals(label.getText()))
        .findFirst()
        .orElseThrow(() -> new AssertionError("nothing reads " + text));
  }
}
