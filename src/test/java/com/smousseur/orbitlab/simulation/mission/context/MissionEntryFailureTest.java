package com.smousseur.orbitlab.simulation.mission.context;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.OptimizationType;
import com.smousseur.orbitlab.simulation.mission.operation.MissionSpec;
import com.smousseur.orbitlab.simulation.mission.runtime.AchievedOrbit;
import com.smousseur.orbitlab.simulation.mission.runtime.MissionPerformanceReport;
import com.smousseur.orbitlab.simulation.mission.vehicle.LaunchConfiguration;
import com.smousseur.orbitlab.simulation.mission.vehicle.Spacecraft;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Launchers;
import java.util.List;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * What a mission entry must remember about a computation, and what it must forget when the
 * composition is replaced.
 */
class MissionEntryFailureTest {

  @BeforeAll
  static void setup() {
    Assumptions.assumeTrue(
        OrekitService.class.getClassLoader().getResource("orekit-data.zip") != null,
        "orekit-data.zip not on classpath — skipping");
    OrekitService.get().initialize();
  }

  private static MissionSpec.EarthOrbit leoSpec() {
    return MissionSpec.EarthOrbit.dueEast(
        "Detail view fixture",
        LaunchConfiguration.fullyLoaded(Launchers.FALCON_HEAVY, Spacecraft.LEGACY),
        400_000.0,
        400_000.0,
        "Kourou",
        5.23,
        -52.77,
        0.0,
        null);
  }

  private static MissionPerformanceReport emptyReport() {
    return new MissionPerformanceReport(List.of(), 0.0, 0.0, 0.0);
  }

  /** The pointer to the class stays in the log, with the stack; the screen says what happened. */
  @Test
  void describeFailure_keepsTheMessageOnly() {
    assertEquals(
        "mass becomes negative",
        MissionEntry.describeFailure(new IllegalStateException("mass becomes negative")));
  }

  @Test
  void describeFailure_namesTheClassWhenThereIsNoMessage() {
    // Orekit rebuilds exceptions without a message often enough that "null" would be a routine
    // sight in the UI.
    assertEquals(
        "IllegalStateException", MissionEntry.describeFailure(new IllegalStateException()));
    assertEquals(
        "IllegalStateException", MissionEntry.describeFailure(new IllegalStateException(" \n ")));
  }

  /**
   * A reason is drawn on lines of its own: the breaks of the message are not those of the screen.
   */
  @Test
  void describeFailure_collapsesEveryRunOfWhitespace() {
    assertEquals(
        "Cannot read the workspace: Unrecognized token 'not' at [Source: line 1]",
        MissionEntry.describeFailure(
            new IllegalStateException(
                "  Cannot read the workspace:\tUnrecognized token 'not'\n at [Source:  line 1]\n")));
  }

  /**
   * The same failure twice is two failures, though its description is the same string object both
   * times: the class name of an exception without a message, or a message with nothing to clean.
   */
  @Test
  void everyFailureRecordedCounts_theSameOneTwiceIncluded() {
    assertSame(
        MissionEntry.describeFailure(new UnsupportedOperationException()),
        MissionEntry.describeFailure(new UnsupportedOperationException()));
    MissionEntry entry = new MissionEntry(leoSpec());
    assertEquals(0, entry.failureCount(), "a fresh entry has failed nothing");

    entry.computationFailed(new UnsupportedOperationException());
    entry.computationFailed(new UnsupportedOperationException());
    entry.setLastError("diverged");

    assertEquals(3, entry.failureCount());
  }

  @Test
  void lastError_roundTrips() {
    MissionEntry entry = new MissionEntry(leoSpec());
    assertTrue(entry.getLastError().isEmpty(), "a fresh entry has no error");

    entry.setLastError("OrekitException: boom");
    assertEquals("OrekitException: boom", entry.getLastError().orElseThrow());
  }

  @Test
  void recomposingDropsTheResultOfThePreviousComposition() {
    MissionEntry entry = new MissionEntry(leoSpec());
    entry.setAchievedOrbit(AchievedOrbit.UNAVAILABLE);
    entry.setPerformanceReport(emptyReport());
    entry.setLastError("OrekitException: from the previous run");

    // A mode toggle recomposes the mission and returns it to DRAFT; everything derived from the
    // abandoned composition must go with it, or the footer keeps showing an orbit no longer flown.
    entry.setOptimizationType(OptimizationType.PRECISE);

    assertTrue(entry.getAchievedOrbit().isEmpty(), "achieved orbit must not survive a recompose");
    assertTrue(entry.getPerformanceReport().isEmpty(), "report must not survive a recompose");
    assertTrue(entry.getLastError().isEmpty(), "error must not survive a recompose");
  }
}
