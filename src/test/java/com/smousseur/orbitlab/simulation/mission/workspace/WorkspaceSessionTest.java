package com.smousseur.orbitlab.simulation.mission.workspace;

import static org.junit.jupiter.api.Assertions.*;

import com.jme3.math.ColorRGBA;
import com.smousseur.orbitlab.app.DisplaySettings;
import com.smousseur.orbitlab.app.converters.TimeConverter;
import com.smousseur.orbitlab.app.settings.SavedDisplay;
import com.smousseur.orbitlab.core.OrbitlabException;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.flight.AtmosphereModel;
import com.smousseur.orbitlab.simulation.mission.MissionType;
import com.smousseur.orbitlab.simulation.mission.OptimizableMissionStage;
import com.smousseur.orbitlab.simulation.mission.OptimizationType;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.operation.MissionFactory;
import com.smousseur.orbitlab.simulation.mission.optimizer.OptimizationResult;
import com.smousseur.orbitlab.simulation.mission.runtime.MissionOptimizerResult;
import com.smousseur.orbitlab.simulation.mission.runtime.MissionSolutions;
import com.smousseur.orbitlab.simulation.mission.workspace.model.WorkspaceFile;
import com.smousseur.orbitlab.simulation.mission.workspace.model.WorkspaceMission;
import com.smousseur.orbitlab.ui.mission.wizard.WizardPrefill;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.orekit.time.AbsoluteDate;

/**
 * Capture and restore, with no disk and no JME: a session becomes a file, a file becomes missions,
 * and a mission this build cannot rebuild is set aside with its reason rather than taking the
 * others down with it.
 */
class WorkspaceSessionTest {

  private static final String LAUNCH_DATE = "2030-03-01 12:00:00";
  private static final String CLOCK_DATE = "2030-02-28 05:30:00";

  @BeforeAll
  static void setup() {
    Assumptions.assumeTrue(
        OrekitService.class.getClassLoader().getResource("orekit-data.zip") != null,
        "orekit-data.zip not on classpath — skipping");
    OrekitService.get().initialize();
  }

  private static Map<String, Object> leoValues(String name) {
    Map<String, Object> values = new HashMap<>();
    values.put("MISSION_NAME", name);
    values.put("LAUNCH_DATE", LAUNCH_DATE);
    values.put("LAUNCH_SITE_NAME", "Kourou - French Guiana");
    values.put("LAUNCH_SITE_LAT", 5.236);
    values.put("LAUNCH_SITE_LONG", -52.769);
    values.put("LAUNCH_SITE_ALT", 14.0);
    values.put("LAUNCHER_TYPE", "FALCON_HEAVY");
    values.put("PAYLOAD_TYPE", "EARTH_OBS_SAT");
    values.put("PAYLOAD_MASS", 8_000.0);
    values.put("LEO_PERIGEE_ALT", 400.0);
    values.put("LEO_APOGEE_ALT", 400.0);
    return values;
  }

  private static MissionEntry entry(String name, OptimizationType mode, ColorRGBA color) {
    return entry(leoValues(name), mode, color);
  }

  private static MissionEntry entry(
      Map<String, Object> values, OptimizationType mode, ColorRGBA color) {
    MissionEntry entry =
        new MissionEntry(MissionFactory.specFromWizardValues(values, MissionType.LEO));
    entry.setScheduledDate(TimeConverter.parseUtcDate(LAUNCH_DATE).orElseThrow());
    entry.setOptimizationType(mode);
    entry.setColor(color);
    entry.setVisible(true);
    return entry;
  }

  private static List<String> stageKeys(MissionEntry entry) {
    return entry.mission().getStages().stream()
        .filter(OptimizableMissionStage.class::isInstance)
        .map(stage -> ((OptimizableMissionStage<?>) stage).optimizationKey())
        .toList();
  }

  /** Fakes a completed optimization: only {@code bestVariables} is ever read back. */
  private static void fakeOptimizerResult(MissionEntry entry) {
    Map<String, OptimizationResult> results = new LinkedHashMap<>();
    double value = 0.1;
    for (String key : stageKeys(entry)) {
      results.put(key, new OptimizationResult(new double[] {value, value + 1}, 0.0, null, 42));
      value += 1.0;
    }
    entry.setOptimizerResult(new MissionOptimizerResult(results));
  }

  private static WorkspaceFile capture(List<MissionEntry> entries) {
    return capture(entries, new DisplaySettings());
  }

  private static WorkspaceFile capture(List<MissionEntry> entries, DisplaySettings display) {
    return WorkspaceSession.capture(
            entries,
            WizardPrefill::fromEntry,
            TimeConverter.parseUtcDate(CLOCK_DATE).orElseThrow(),
            display)
        .file();
  }

  /** The save goes on without it, and says which one it left out, and why. */
  @Test
  void aMissionThatCannotBeSavedIsLeftOutByName() {
    MissionEntry kept = entry("First", OptimizationType.FAST, ColorRGBA.Cyan);
    MissionEntry broken = entry("Second", OptimizationType.FAST, ColorRGBA.Red);

    WorkspaceCapture captured =
        WorkspaceSession.capture(
            List.of(kept, broken),
            entry -> {
              if (entry == broken) {
                throw new IllegalStateException("carries no spec to prefill from");
              }
              return WizardPrefill.fromEntry(entry);
            },
            null,
            new DisplaySettings());

    assertEquals(
        List.of("First"), captured.file().missions().stream().map(WorkspaceMission::name).toList());
    assertEquals(
        List.of(new WorkspaceCapture.LeftOut("Second", "carries no spec to prefill from")),
        captured.leftOut());
  }

  @Test
  void theMissionsOfASessionAreThoseASaveWouldWrite() {
    MissionEntry solved = entry("First", OptimizationType.BALANCED, ColorRGBA.Cyan);
    fakeOptimizerResult(solved);
    MissionEntry broken = entry("Second", OptimizationType.FAST, ColorRGBA.Red);

    List<WorkspaceMission> missions =
        WorkspaceSession.missionsOf(
            List.of(solved, broken),
            entry -> {
              if (entry == broken) {
                throw new IllegalStateException("carries no spec to prefill from");
              }
              return WizardPrefill.fromEntry(entry);
            });

    assertEquals(contents(capture(List.of(solved)).missions()), contents(missions));
  }

  /** From its opening to the end of its replay, a mission has nothing new to save. */
  @Test
  void aMissionFlownAgainKeepsTheContentItWasOpenedWith() {
    MissionEntry saved = entry("First", OptimizationType.PRECISE, ColorRGBA.Cyan);
    fakeOptimizerResult(saved);
    double[] flown = saved.spec().orElseThrow().configuration().propellantLoads();
    flown[0] *= 0.9;
    saved.setFlownLauncherLoads(flown);
    MissionEntry reopened = WorkspaceSession.restore(capture(List.of(saved))).missions().getFirst();
    List<String> opened = contentsOf(reopened);

    reopened.prepareComputation();
    assertEquals(opened, contentsOf(reopened), "while it is flown");

    reopened.setFlownLauncherLoads(flown);
    fakeOptimizerResult(reopened);
    assertEquals(opened, contentsOf(reopened), "once it is ready");
  }

  private static List<String> contentsOf(MissionEntry entry) {
    return contents(WorkspaceSession.missionsOf(List.of(entry), WizardPrefill::fromEntry));
  }

  private static List<String> contents(List<WorkspaceMission> missions) {
    return missions.stream().map(WorkspaceCodec::contentOf).toList();
  }

  @Test
  void capturesTheWholeSession() {
    WorkspaceFile file =
        capture(
            List.of(
                entry("First", OptimizationType.BALANCED, ColorRGBA.Cyan),
                entry("Second", OptimizationType.FAST, ColorRGBA.Red)));

    assertEquals(WorkspaceFile.CURRENT_FORMAT_VERSION, file.formatVersion());
    assertEquals("2030-02-28T05:30:00Z", file.clockDate());
    assertEquals(
        List.of("First", "Second"), file.missions().stream().map(WorkspaceMission::name).toList());
    assertEquals("BALANCED", file.missions().getFirst().optimizationMode());
  }

  @Test
  void restoresWhatItCaptured() {
    MissionEntry saved = entry("First", OptimizationType.BALANCED, ColorRGBA.Cyan);

    WorkspaceLoadReport report = WorkspaceSession.restore(capture(List.of(saved)));

    assertFalse(report.hasRejections());
    MissionEntry restored = report.missions().getFirst();
    assertEquals("First", restored.mission().getName());
    assertEquals(OptimizationType.BALANCED, restored.getOptimizationType());
    assertTrue(restored.isVisible());
    assertEquals(ColorRGBA.Cyan, restored.getColor());
    assertEquals(
        0.0,
        restored
            .getScheduledDate()
            .orElseThrow()
            .durationFrom(saved.getScheduledDate().orElseThrow()),
        1e-6);
    assertArrayEquals(
        saved.spec().orElseThrow().configuration().propellantLoads(),
        restored.spec().orElseThrow().configuration().propellantLoads(),
        0.0,
        "the vehicle must not be resized by a save and a load");
  }

  @Test
  void restoresWhatWasShown() {
    DisplaySettings shown = new DisplaySettings();
    shown.setDebrisVisible(true);
    shown.setTimelineVisible(false);

    WorkspaceLoadReport report = WorkspaceSession.restore(capture(List.of(), shown));

    assertEquals(SavedDisplay.of(shown), report.display());
  }

  /** Without it the screen is black: the orchestrator hides any mission launching after "now". */
  @Test
  void restoresTheClock() {
    WorkspaceLoadReport report =
        WorkspaceSession.restore(capture(List.of(entry("First", OptimizationType.FAST, null))));

    assertTrue(report.hasClockDate());
    AbsoluteDate expected = TimeConverter.parseUtcDate(CLOCK_DATE).orElseThrow();
    assertEquals(0.0, report.clockDate().durationFrom(expected), 1e-6);
  }

  @Test
  void solvedVectorsComeBackReadyToReplay() {
    MissionEntry saved = entry("First", OptimizationType.BALANCED, ColorRGBA.Cyan);
    fakeOptimizerResult(saved);

    MissionEntry restored = WorkspaceSession.restore(capture(List.of(saved))).missions().getFirst();

    MissionSolutions solutions =
        restored.getPendingSolutions().orElseThrow(() -> new AssertionError("no solutions"));
    assertTrue(solutions.covers(restored.mission()));
    assertArrayEquals(
        saved
            .getOptimizerResult()
            .orElseThrow()
            .findFor(stageKeys(saved).getFirst())
            .orElseThrow()
            .bestVariables(),
        solutions.vectorFor(stageKeys(restored).getFirst()),
        0.0);
  }

  /**
   * The PRECISE case: the loads a sizing sweep searched for are the ones that come back, not the
   * ones {@code PropellantBudget} would derive again today.
   */
  @Test
  void flownLoadsComeBackInsteadOfTheBudgetedOnes() {
    MissionEntry saved = entry("First", OptimizationType.PRECISE, ColorRGBA.Cyan);
    fakeOptimizerResult(saved);
    double[] budgeted = saved.spec().orElseThrow().configuration().propellantLoads();
    double[] flown = budgeted.clone();
    flown[0] *= 0.9;
    saved.setFlownLauncherLoads(flown);

    MissionEntry restored = WorkspaceSession.restore(capture(List.of(saved))).missions().getFirst();

    MissionSolutions solutions = restored.getPendingSolutions().orElseThrow();
    assertTrue(solutions.hasLauncherLoads());
    assertArrayEquals(flown, solutions.launcherLoads(), 1e-9);
    assertArrayEquals(
        budgeted,
        restored.spec().orElseThrow().configuration().propellantLoads(),
        1e-9,
        "the spec keeps the budgeted loads; the flown ones ride in the solution");
  }

  @Test
  void aComputedMissionIsSavedInTheModeOfItsTrajectory() {
    MissionEntry saved = entry("First", OptimizationType.BALANCED, ColorRGBA.Cyan);
    fakeOptimizerResult(saved);
    saved.chooseOptimizationType(OptimizationType.PRECISE);

    WorkspaceMission written = capture(List.of(saved)).missions().getFirst();

    assertEquals("BALANCED", written.optimizationMode());
    assertVectors(vectorsOf(saved), written);
  }

  /** The replay waits its turn in the queue, or runs: there is no result to read yet. */
  @Test
  void aReopenedMissionIsSavedAgainBeforeItsReplayIsOver() {
    MissionEntry saved = entry("First", OptimizationType.PRECISE, ColorRGBA.Cyan);
    fakeOptimizerResult(saved);
    double[] flown = saved.spec().orElseThrow().configuration().propellantLoads();
    flown[0] *= 0.9;
    saved.setFlownLauncherLoads(flown);
    WorkspaceFile original = capture(List.of(saved));
    MissionEntry reopened = WorkspaceSession.restore(original).missions().getFirst();

    assertWrittenAs(original, reopened);
    reopened.prepareComputation();
    assertWrittenAs(original, reopened);
  }

  /** Its file is the only place left that holds them: saved without them, they would be lost. */
  @Test
  void aReopenedMissionThatCouldNotBeFlownAgainIsSavedAsItWasUntilComputedInAnotherMode() {
    MissionEntry saved = entry("First", OptimizationType.BALANCED, ColorRGBA.Cyan);
    fakeOptimizerResult(saved);
    saved.setFlownLauncherLoads(saved.spec().orElseThrow().configuration().propellantLoads());
    WorkspaceFile original = capture(List.of(saved));
    MissionEntry reopened = WorkspaceSession.restore(original).missions().getFirst();
    reopened.prepareComputation();

    reopened.computationFailed(new IllegalStateException("the upper stage runs dry"));
    assertWrittenAs(original, reopened);
    reopened.chooseOptimizationType(OptimizationType.FAST);
    assertWrittenAs(original, reopened);

    reopened.prepareComputation();
    assertWrittenWithoutSolutions("FAST", reopened);
  }

  @Test
  void aMissionWithoutAResultIsSavedInTheChosenMode() {
    MissionEntry draft = entry("First", OptimizationType.FAST, ColorRGBA.Cyan);
    draft.chooseOptimizationType(OptimizationType.PRECISE);
    assertWrittenWithoutSolutions("PRECISE", draft);

    draft.prepareComputation();
    assertWrittenWithoutSolutions("PRECISE", draft);

    draft.computationFailed(new IllegalStateException("the upper stage runs dry"));
    assertWrittenWithoutSolutions("PRECISE", draft);
  }

  @Test
  void aMissionComputedAgainIsSavedWithoutItsOldSolutions() {
    MissionEntry computed = entry("First", OptimizationType.BALANCED, ColorRGBA.Cyan);
    fakeOptimizerResult(computed);

    computed.prepareComputation();

    assertWrittenWithoutSolutions("BALANCED", computed);
  }

  private static void assertWrittenWithoutSolutions(String mode, MissionEntry entry) {
    WorkspaceMission written = capture(List.of(entry)).missions().getFirst();
    assertNull(written.solution());
    assertEquals(mode, written.optimizationMode());
  }

  private static void assertWrittenAs(WorkspaceFile original, MissionEntry entry) {
    WorkspaceMission expected = original.missions().getFirst();
    WorkspaceMission written = capture(List.of(entry)).missions().getFirst();
    assertEquals(expected.optimizationMode(), written.optimizationMode());
    assertVectors(expected.solution().vectors(), written);
    assertArrayEquals(expected.solution().launcherLoads(), written.solution().launcherLoads(), 0.0);
  }

  private static void assertVectors(Map<String, double[]> expected, WorkspaceMission written) {
    Map<String, double[]> vectors = written.solution().vectors();
    assertEquals(expected.keySet(), vectors.keySet());
    expected.forEach((stage, vector) -> assertArrayEquals(vector, vectors.get(stage), 0.0, stage));
  }

  private static Map<String, double[]> vectorsOf(MissionEntry entry) {
    return MissionSolutions.from(entry.getOptimizerResult().orElseThrow(), null).vectors();
  }

  /** Outside PRECISE nothing was searched, so nothing is remembered. */
  @Test
  void fixedLoadMission_carriesNoFlownLoads() {
    MissionEntry saved = entry("First", OptimizationType.BALANCED, ColorRGBA.Cyan);
    fakeOptimizerResult(saved);

    MissionEntry restored = WorkspaceSession.restore(capture(List.of(saved))).missions().getFirst();

    assertFalse(restored.getPendingSolutions().orElseThrow().hasLauncherLoads());
  }

  /**
   * REL-22: a mission saved with a non-{@code NONE} atmosphere is restored under that atmosphere.
   * Before PHY-2 this path refused it ("cannot be restored yet"); since L5 the wizard default is
   * drag-on and it round-trips.
   */
  @Test
  void restoresANonNoneAtmosphere() {
    MissionEntry saved = entry("Drag", OptimizationType.FAST, ColorRGBA.Cyan);
    assertEquals(
        AtmosphereModel.NRLMSISE,
        saved.spec().orElseThrow().atmosphere(),
        "the wizard default is drag-on since L5");

    MissionEntry restored = WorkspaceSession.restore(capture(List.of(saved))).missions().getFirst();

    assertEquals(AtmosphereModel.NRLMSISE, restored.spec().orElseThrow().atmosphere());
  }

  /**
   * REL-22, the other direction: a workspace saved in vacuum revoles in vacuum. The saved value is
   * honoured verbatim, so a pre-PHY-2 file is not silently promoted to the new drag-on default.
   */
  @Test
  void restoresAVacuumWorkspaceAsVacuum() {
    MissionEntry saved =
        new MissionEntry(
            MissionFactory.specFromWizardValues(leoValues("Vacuum"), MissionType.LEO)
                .withAtmosphere(AtmosphereModel.NONE));
    saved.setScheduledDate(TimeConverter.parseUtcDate(LAUNCH_DATE).orElseThrow());

    MissionEntry restored = WorkspaceSession.restore(capture(List.of(saved))).missions().getFirst();

    assertEquals(AtmosphereModel.NONE, restored.spec().orElseThrow().atmosphere());
  }

  /** An atmosphere naming a model this build does not know is set aside, not defaulted. */
  @Test
  void unknownAtmosphereModelIsRefused() {
    WorkspaceFile captured = capture(List.of(entry("Alien", OptimizationType.FAST, ColorRGBA.Red)));
    List<WorkspaceMission> missions = new ArrayList<>(captured.missions());
    missions.set(0, withAtmosphere((WorkspaceMission.EarthOrbit) missions.get(0), "PLASMA"));
    WorkspaceFile file =
        new WorkspaceFile(
            captured.formatVersion(),
            captured.savedAt(),
            captured.clockDate(),
            captured.display(),
            missions);

    WorkspaceLoadReport report = WorkspaceSession.restore(file);

    assertTrue(report.missions().isEmpty());
    assertEquals(1, report.rejections().size());
    assertTrue(
        report.rejections().getFirst().reason().contains("PLASMA"),
        report.rejections().getFirst().reason());
  }

  private static WorkspaceMission.EarthOrbit withAtmosphere(
      WorkspaceMission.EarthOrbit mission, String atmosphere) {
    return new WorkspaceMission.EarthOrbit(
        mission.type(),
        mission.name(),
        mission.launchDate(),
        mission.site(),
        mission.vehicle(),
        mission.horizonDays(),
        atmosphere,
        mission.optimizationMode(),
        mission.color(),
        mission.visible(),
        mission.solution(),
        mission.perigeeKm(),
        mission.apogeeKm(),
        mission.inclinationDeg(),
        mission.raanDeg(),
        mission.deorbit());
  }

  /** A workspace of two missions with one broken brings back one, not zero. */
  @Test
  void oneBrokenMissionDoesNotTakeTheOthersDown() {
    WorkspaceFile captured =
        capture(
            List.of(
                entry("Good", OptimizationType.FAST, ColorRGBA.Cyan),
                entry("Broken", OptimizationType.FAST, ColorRGBA.Red)));
    List<WorkspaceMission> missions = new ArrayList<>(captured.missions());
    missions.set(1, withUnknownLauncher((WorkspaceMission.EarthOrbit) missions.get(1)));
    WorkspaceFile file =
        new WorkspaceFile(
            captured.formatVersion(),
            captured.savedAt(),
            captured.clockDate(),
            captured.display(),
            missions);

    WorkspaceLoadReport report = WorkspaceSession.restore(file);

    assertEquals(1, report.missions().size());
    assertEquals(1, report.rejections().size());
    assertEquals("Broken", report.rejections().getFirst().missionName());
    assertTrue(
        report.rejections().getFirst().reason().contains("LEFT_THE_CATALOG"),
        report.rejections().getFirst().reason());
  }

  private static WorkspaceMission.EarthOrbit withUnknownLauncher(
      WorkspaceMission.EarthOrbit mission) {
    return new WorkspaceMission.EarthOrbit(
        mission.type(),
        mission.name(),
        mission.launchDate(),
        mission.site(),
        new com.smousseur.orbitlab.simulation.mission.workspace.model.WorkspaceVehicle(
            "LEFT_THE_CATALOG",
            mission.vehicle().payloadId(),
            mission.vehicle().payloadDryMassKg()),
        mission.horizonDays(),
        mission.atmosphere(),
        mission.optimizationMode(),
        mission.color(),
        mission.visible(),
        mission.solution(),
        mission.perigeeKm(),
        mission.apogeeKm(),
        mission.inclinationDeg(),
        mission.raanDeg(),
        mission.deorbit());
  }

  /** We do not know what we are reading, so nothing is salvaged from it. */
  @Test
  void futureFormatVersionIsRefusedWhole() {
    WorkspaceFile captured = capture(List.of(entry("First", OptimizationType.FAST, null)));
    WorkspaceFile fromTheFuture =
        new WorkspaceFile(
            99, captured.savedAt(), captured.clockDate(), captured.display(), captured.missions());

    OrbitlabException failure =
        assertThrows(OrbitlabException.class, () -> WorkspaceSession.restore(fromTheFuture));
    assertTrue(failure.getMessage().contains("99"), failure.getMessage());
  }

  /**
   * A legacy entry has no wizard values to go back to; it is left out rather than failing the save.
   */
  @Test
  void legacyEntryIsLeftOutOfTheFile() {
    MissionEntry legacy =
        new MissionEntry(MissionFactory.fromWizardValues(leoValues("Legacy"), MissionType.LEO));

    WorkspaceFile file = capture(List.of(legacy, entry("Good", OptimizationType.FAST, null)));

    assertEquals(List.of("Good"), file.missions().stream().map(WorkspaceMission::name).toList());
  }

  /**
   * The toggle survives the round trip: a payload carrying a disposal reserve restores into a
   * mission that flies its tail, and one that never asked for it restores without one.
   */
  @Test
  void restoresTheDeorbitTailOnlyForTheMissionThatAskedForIt() {
    Map<String, Object> deorbitValues = leoValues("Deorbits");
    deorbitValues.put("DEORBIT", Boolean.TRUE);
    MissionEntry deorbiting = entry(deorbitValues, OptimizationType.FAST, ColorRGBA.Cyan);

    List<MissionEntry> restored =
        WorkspaceSession.restore(
                capture(List.of(deorbiting, entry("Plain", OptimizationType.FAST, ColorRGBA.Red))))
            .missions();

    assertTrue(restored.get(0).mission().hasDisposalTail());
    assertFalse(restored.get(1).mission().hasDisposalTail());
  }
}
