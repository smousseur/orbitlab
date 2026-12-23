package com.smousseur.orbitlab.simulation.mission.context;

import static com.smousseur.orbitlab.simulation.mission.OptimizationType.BALANCED;
import static com.smousseur.orbitlab.simulation.mission.OptimizationType.FAST;
import static com.smousseur.orbitlab.simulation.mission.OptimizationType.PRECISE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.Mission;
import com.smousseur.orbitlab.simulation.mission.MissionStatus;
import com.smousseur.orbitlab.simulation.mission.MissionType;
import com.smousseur.orbitlab.simulation.mission.OptimizationType;
import com.smousseur.orbitlab.simulation.mission.ephemeris.SyntheticFlight;
import com.smousseur.orbitlab.simulation.mission.operation.MissionFactory;
import com.smousseur.orbitlab.simulation.mission.operation.MissionSpec;
import com.smousseur.orbitlab.simulation.mission.runtime.AchievedOrbit;
import com.smousseur.orbitlab.simulation.mission.runtime.MissionOptimizerResult;
import com.smousseur.orbitlab.simulation.mission.runtime.MissionPerformanceReport;
import com.smousseur.orbitlab.simulation.mission.runtime.MissionSolutions;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** What choosing a mode leaves alone, and what launching a computation replaces and erases. */
class MissionEntryLaunchTest {

  @BeforeAll
  static void setup() {
    OrekitService.get().initialize();
  }

  @Test
  void choosingAModeOnlyWritesTheSetting() {
    MissionEntry entry = computed();
    Mission mission = entry.mission();
    int revision = entry.compositionRevision();

    entry.chooseOptimizationType(PRECISE);

    assertEquals(PRECISE, entry.getChosenOptimizationType());
    assertEquals(FAST, entry.getOptimizationType(), "the mode of the result does not move");
    assertSame(mission, entry.mission());
    assertEquals(MissionStatus.READY, entry.mission().getStatus());
    assertEquals(revision, entry.compositionRevision());
    assertTrue(entry.getEphemeris().isPresent());
    assertTrue(entry.getOptimizerResult().isPresent());
    assertTrue(entry.getAchievedOrbit().isPresent());
    assertTrue(entry.getPerformanceReport().isPresent());
  }

  @Test
  void choosingAModeKeepsTheReasonOfAFailure() {
    MissionEntry entry = new MissionEntry(spec(MissionType.LEO));
    entry.computationFailed(new IllegalStateException("the upper stage runs dry"));

    entry.chooseOptimizationType(PRECISE);

    assertEquals(MissionStatus.FAILED, entry.mission().getStatus());
    assertEquals("the upper stage runs dry", entry.getLastError().orElseThrow());
  }

  @Test
  void aNewMissionHasChosenTheModeItIsComposedFor() {
    MissionEntry entry = new MissionEntry(spec(MissionType.LEO));

    assertEquals(entry.getOptimizationType(), entry.getChosenOptimizationType());
  }

  @Test
  void settingTheModeDirectlyAlsoChoosesIt() {
    MissionEntry entry = new MissionEntry(spec(MissionType.LEO));

    entry.setOptimizationType(BALANCED);
    assertEquals(BALANCED, entry.getChosenOptimizationType());

    entry.chooseOptimizationType(PRECISE);
    entry.setOptimizationType(BALANCED);
    assertEquals(BALANCED, entry.getChosenOptimizationType(), "even when it was already built so");
  }

  @Test
  void aLaunchInAnotherModeComposesTheMissionAgain() {
    MissionEntry entry = computed();
    Mission before = entry.mission();
    entry.chooseOptimizationType(BALANCED);

    assertTrue(entry.prepareComputation());

    assertNotSame(before, entry.mission());
    assertEquals(BALANCED, entry.getOptimizationType());
    assertForgotten(entry);
  }

  @Test
  void aLaunchInTheSameModeKeepsTheMissionAndErasesItsResult() {
    MissionEntry entry = computed();
    Mission before = entry.mission();

    assertTrue(entry.prepareComputation());

    assertSame(before, entry.mission());
    assertForgotten(entry);
  }

  @Test
  void aLaunchForgetsTheReasonOfTheLastFailure() {
    MissionEntry entry = new MissionEntry(spec(MissionType.LEO));
    entry.computationFailed(new IllegalStateException("the upper stage runs dry"));

    assertTrue(entry.prepareComputation());

    assertTrue(entry.getLastError().isEmpty());
  }

  @Test
  void aLaunchInTheSameModeStillFliesTheSolutionsOfAWorkspace() {
    MissionEntry entry = new MissionEntry(spec(MissionType.LEO));
    MissionSolutions solutions = new MissionSolutions(Map.of("stage", new double[] {1}), null);
    entry.setPendingSolutions(solutions);

    entry.prepareComputation();
    assertSame(solutions, entry.getPendingSolutions().orElseThrow());

    entry.chooseOptimizationType(BALANCED);
    entry.prepareComputation();
    assertTrue(entry.getPendingSolutions().isEmpty(), "they are those of another mode");
  }

  @Test
  void aLaunchInAnotherModeErasesTheResultOfAMissionThatCannotBeComposedAgain() {
    MissionEntry entry = new MissionEntry(new MissionEntry(spec(MissionType.LEO)).mission());
    entry.setEphemeris(SyntheticFlight.overOneMinute());
    entry.setLastError("OrekitException: boom");
    entry.chooseOptimizationType(BALANCED);

    assertTrue(entry.prepareComputation());

    assertEquals(BALANCED, entry.getOptimizationType());
    assertForgotten(entry);
  }

  /** Still to be flown, they would fail every later launch. Lost, no file would have them. */
  @Test
  void aFailedComputationNoLongerFliesItsSolutionsButKeepsThemToBeSaved() {
    MissionEntry entry = new MissionEntry(spec(MissionType.LEO));
    MissionSolutions solutions = new MissionSolutions(Map.of("stage", new double[] {1}), null);
    entry.setPendingSolutions(solutions);
    entry.prepareComputation();
    assertSame(solutions, entry.getSolutionsOfItsFile().orElseThrow());

    entry.computationFailed(new IllegalStateException("the upper stage runs dry"));

    assertTrue(entry.getPendingSolutions().isEmpty());
    assertSame(solutions, entry.getSolutionsOfItsFile().orElseThrow());
    assertEquals(MissionStatus.FAILED, entry.mission().getStatus());
    assertEquals("the upper stage runs dry", entry.getLastError().orElseThrow());
  }

  @Test
  void aStoppedComputationGivesTheMissionBackAsItWasComposed() {
    MissionEntry entry = computed();
    entry.chooseOptimizationType(BALANCED);
    entry.prepareComputation();
    Mission underWay = entry.mission();
    underWay.setStatus(MissionStatus.COMPUTING);
    int revision = entry.compositionRevision();

    entry.computationStopped();

    assertNotSame(underWay, entry.mission(), "the stages of a stopped one may be half solved");
    assertEquals(MissionStatus.DRAFT, entry.mission().getStatus());
    assertEquals(BALANCED, entry.getOptimizationType());
    assertEquals(BALANCED, entry.getChosenOptimizationType());
    assertTrue(entry.compositionRevision() > revision, "the window draws it again");
    MissionEntry direct = new MissionEntry(spec(MissionType.LEO));
    direct.setOptimizationType(BALANCED);
    assertEquals(chain(direct), chain(entry));
    assertForgotten(entry);
  }

  @Test
  void aStopIsNotAFailure() {
    MissionEntry entry = new MissionEntry(spec(MissionType.LEO));
    entry.prepareComputation();

    entry.computationStopped();

    assertTrue(entry.getLastError().isEmpty());
    assertEquals(0, entry.failureCount());
  }

  @Test
  void neitherAStopNorAnotherFailureLosesTheSolutionsThatFailed() {
    MissionEntry entry = failedOnTheSolutionsOfItsFile();
    MissionSolutions solutions = entry.getSolutionsOfItsFile().orElseThrow();

    entry.prepareComputation();
    entry.computationStopped();
    assertSame(solutions, entry.getSolutionsOfItsFile().orElseThrow(), "stopped");
    assertTrue(entry.getPendingSolutions().isEmpty(), "not flown again");

    entry.prepareComputation();
    entry.computationFailed(new IllegalStateException("the upper stage runs dry"));
    assertSame(solutions, entry.getSolutionsOfItsFile().orElseThrow(), "failed");
  }

  /** The next launch forgets the result: the old solutions must not come back in its place. */
  @Test
  void aResultReplacesTheSolutionsThatFailed() {
    MissionEntry entry = failedOnTheSolutionsOfItsFile();
    entry.prepareComputation();
    entry.setOptimizerResult(new MissionOptimizerResult(Map.of()));

    entry.prepareComputation();

    assertTrue(entry.getSolutionsOfItsFile().isEmpty());
  }

  @Test
  void aLaunchInAnotherModeDropsTheSolutionsThatFailed() {
    MissionEntry entry = failedOnTheSolutionsOfItsFile();
    entry.chooseOptimizationType(BALANCED);
    assertTrue(entry.getSolutionsOfItsFile().isPresent(), "a choice alone changes nothing");

    entry.prepareComputation();

    assertTrue(entry.getSolutionsOfItsFile().isEmpty());
  }

  private static MissionEntry failedOnTheSolutionsOfItsFile() {
    MissionEntry entry = new MissionEntry(spec(MissionType.LEO));
    entry.setPendingSolutions(new MissionSolutions(Map.of("stage", new double[] {1}), null));
    entry.prepareComputation();
    entry.computationFailed(new IllegalStateException("the upper stage runs dry"));
    return entry;
  }

  /** They are still good: only a computation that fails on them condemns them. */
  @Test
  void aStoppedComputationKeepsTheSolutionsItWasFlying() {
    MissionEntry entry = new MissionEntry(spec(MissionType.LEO));
    MissionSolutions solutions = new MissionSolutions(Map.of("stage", new double[] {1}), null);
    entry.setPendingSolutions(solutions);
    entry.prepareComputation();

    entry.computationStopped();

    assertSame(solutions, entry.getPendingSolutions().orElseThrow());
  }

  @Test
  void aStoppedMissionThatCannotBeComposedAgainIsADraftToo() {
    MissionEntry entry = new MissionEntry(new MissionEntry(spec(MissionType.LEO)).mission());
    entry.prepareComputation();
    entry.mission().setStatus(MissionStatus.COMPUTING);

    entry.computationStopped();

    assertEquals(MissionStatus.DRAFT, entry.mission().getStatus());
    assertForgotten(entry);
  }

  @ParameterizedTest
  @EnumSource(MissionType.class)
  void aMissionComposedAtLaunchIsTheOneADirectChangeOfModeComposes(MissionType type) {
    for (OptimizationType mode : OptimizationType.values()) {
      MissionEntry direct = new MissionEntry(spec(type));
      direct.setOptimizationType(mode);
      MissionEntry launched = new MissionEntry(spec(type));
      launched.chooseOptimizationType(mode);

      assertTrue(launched.prepareComputation());

      assertEquals(chain(direct), chain(launched), type + " in " + mode);
      assertEquals(direct.mission().getHorizon(), launched.mission().getHorizon());
      assertEquals(direct.mission().getAtmosphere(), launched.mission().getAtmosphere());
    }
  }

  @Test
  void anEditComposesTheMissionInTheChosenMode() {
    MissionEntry entry = computed();
    entry.chooseOptimizationType(BALANCED);

    assertTrue(entry.applySpec(spec(MissionType.LEO)));

    assertEquals(BALANCED, entry.getOptimizationType());
    assertEquals(BALANCED, entry.getChosenOptimizationType());
    MissionEntry direct = new MissionEntry(spec(MissionType.LEO));
    direct.setOptimizationType(BALANCED);
    assertEquals(chain(direct), chain(entry));
  }

  private static void assertForgotten(MissionEntry entry) {
    assertTrue(entry.getEphemeris().isEmpty());
    assertTrue(entry.getOptimizerResult().isEmpty());
    assertTrue(entry.getDebris().isEmpty());
    assertTrue(entry.getAchievedOrbit().isEmpty());
    assertTrue(entry.getPerformanceReport().isEmpty());
    assertNull(entry.getFlownLauncherLoads());
  }

  private static List<String> chain(MissionEntry entry) {
    return entry.mission().getStages().stream()
        .map(stage -> stage.getClass().getSimpleName() + " " + stage.getName())
        .toList();
  }

  /** A mission that looks computed: what it carries is made up. */
  private static MissionEntry computed() {
    MissionEntry entry = new MissionEntry(spec(MissionType.LEO));
    entry.setEphemeris(SyntheticFlight.overOneMinute());
    entry.setOptimizerResult(new MissionOptimizerResult(Map.of()));
    entry.setAchievedOrbit(AchievedOrbit.UNAVAILABLE);
    entry.setPerformanceReport(new MissionPerformanceReport(List.of(), 0.0, 0.0, 0.0));
    entry.setFlownLauncherLoads(new double[] {1, 2});
    entry.mission().setStatus(MissionStatus.READY);
    return entry;
  }

  private static MissionSpec spec(MissionType type) {
    boolean earth = type == MissionType.LEO;
    Map<String, Object> values = new HashMap<>();
    values.put("MISSION_NAME", "Launched mission");
    values.put("LAUNCH_SITE_LAT", 5.236);
    values.put("LAUNCH_SITE_LONG", -52.769);
    values.put("LAUNCH_SITE_ALT", 14.0);
    values.put("LAUNCHER_TYPE", "FALCON_HEAVY");
    values.put("PAYLOAD_TYPE", earth ? "EARTH_OBS_SAT" : "GEO_SAT");
    values.put("PAYLOAD_MASS", 2_000.0);
    values.put("LEO_PERIGEE_ALT", 400.0);
    values.put("LEO_APOGEE_ALT", 400.0);
    values.put("GTO_PARKING_ALT", 300.0);
    values.put("LUNAR_PERILUNE_ALT", 200.0);
    values.put("LUNAR_ORBIT_ALT", 200.0);
    return MissionFactory.specFromWizardValues(values, type);
  }
}
