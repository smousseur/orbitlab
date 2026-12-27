package com.smousseur.orbitlab.simulation.mission.context;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.Mission;
import com.smousseur.orbitlab.simulation.mission.MissionStatus;
import com.smousseur.orbitlab.simulation.mission.MissionType;
import com.smousseur.orbitlab.simulation.mission.ephemeris.SyntheticFlight;
import com.smousseur.orbitlab.simulation.mission.operation.MissionFactory;
import com.smousseur.orbitlab.simulation.mission.operation.MissionSpec;
import com.smousseur.orbitlab.simulation.mission.runtime.AchievedOrbit;
import com.smousseur.orbitlab.simulation.mission.runtime.MissionOptimizerResult;
import com.smousseur.orbitlab.simulation.mission.runtime.MissionSolutions;
import com.smousseur.orbitlab.simulation.mission.statistics.MadeUpStatistics;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** What launching a computation erases, and what a stop, a failure or an edit leaves behind. */
class MissionEntryLaunchTest {

  @BeforeAll
  static void setup() {
    OrekitService.get().initialize();
  }

  @Test
  void aLaunchKeepsTheMissionAndErasesItsResult() {
    MissionEntry entry = computed();
    Mission before = entry.mission();

    entry.prepareComputation();

    assertSame(before, entry.mission());
    assertForgotten(entry);
  }

  @Test
  void aLaunchForgetsTheReasonOfTheLastFailure() {
    MissionEntry entry = new MissionEntry(spec(MissionType.LEO));
    entry.computationFailed(new IllegalStateException("the upper stage runs dry"));

    entry.prepareComputation();

    assertTrue(entry.getLastError().isEmpty());
  }

  @Test
  void theSolutionsOfAWorkspaceAreFlownUntilTheMissionIsEdited() {
    MissionEntry entry = new MissionEntry(spec(MissionType.LEO));
    MissionSolutions solutions = new MissionSolutions(Map.of("stage", new double[] {1}));
    entry.setPendingSolutions(solutions);

    entry.prepareComputation();
    assertSame(solutions, entry.getPendingSolutions().orElseThrow());

    assertTrue(entry.applySpec(spec(MissionType.LEO)));
    assertTrue(entry.getPendingSolutions().isEmpty(), "they are those of another composition");
  }

  @Test
  void aLaunchErasesTheResultOfAMissionThatCannotBeComposedAgain() {
    MissionEntry entry = new MissionEntry(new MissionEntry(spec(MissionType.LEO)).mission());
    entry.setEphemeris(SyntheticFlight.overOneMinute());
    entry.setLastError("OrekitException: boom");

    entry.prepareComputation();

    assertForgotten(entry);
  }

  /** Still to be flown, they would fail every later launch. Lost, no file would have them. */
  @Test
  void aFailedComputationNoLongerFliesItsSolutionsButKeepsThemToBeSaved() {
    MissionEntry entry = new MissionEntry(spec(MissionType.LEO));
    MissionSolutions solutions = new MissionSolutions(Map.of("stage", new double[] {1}));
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
    entry.prepareComputation();
    Mission underWay = entry.mission();
    underWay.setStatus(MissionStatus.COMPUTING);
    int revision = entry.compositionRevision();

    entry.computationStopped();

    assertNotSame(underWay, entry.mission(), "the stages of a stopped one may be half solved");
    assertEquals(MissionStatus.DRAFT, entry.mission().getStatus());
    assertTrue(entry.compositionRevision() > revision, "the window draws it again");
    assertEquals(chain(new MissionEntry(spec(MissionType.LEO))), chain(entry));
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
  void anEditDropsTheSolutionsThatFailed() {
    MissionEntry entry = failedOnTheSolutionsOfItsFile();

    assertTrue(entry.applySpec(spec(MissionType.LEO)));

    assertTrue(entry.getSolutionsOfItsFile().isEmpty());
  }

  private static MissionEntry failedOnTheSolutionsOfItsFile() {
    MissionEntry entry = new MissionEntry(spec(MissionType.LEO));
    entry.setPendingSolutions(new MissionSolutions(Map.of("stage", new double[] {1})));
    entry.prepareComputation();
    entry.computationFailed(new IllegalStateException("the upper stage runs dry"));
    return entry;
  }

  /** They are still good: only a computation that fails on them condemns them. */
  @Test
  void aStoppedComputationKeepsTheSolutionsItWasFlying() {
    MissionEntry entry = new MissionEntry(spec(MissionType.LEO));
    MissionSolutions solutions = new MissionSolutions(Map.of("stage", new double[] {1}));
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

  private static void assertForgotten(MissionEntry entry) {
    assertTrue(entry.getEphemeris().isEmpty());
    assertTrue(entry.getOptimizerResult().isEmpty());
    assertTrue(entry.getDebris().isEmpty());
    assertTrue(entry.getAchievedOrbit().isEmpty());
    assertTrue(entry.getFlightStatistics().isEmpty());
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
    entry.setFlightStatistics(MadeUpStatistics.of(List.of(), 0.0, 0.0));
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
