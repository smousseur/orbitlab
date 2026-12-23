package com.smousseur.orbitlab.states.mission;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.MissionStatus;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.ephemeris.SyntheticFlight;
import com.smousseur.orbitlab.simulation.mission.operation.MissionSpec;
import com.smousseur.orbitlab.simulation.mission.vehicle.LaunchConfiguration;
import com.smousseur.orbitlab.simulation.mission.vehicle.Spacecraft;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Launchers;
import com.smousseur.orbitlab.ui.component.NoticeCard.Content;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Which cards the missions of the session give, from one frame to the next: one for each failure
 * and each trajectory, none for what was already there when the mission was first seen.
 */
class MissionNoticesTest {

  private final MissionNotices notices = new MissionNotices();
  private final List<MissionEntry> missions = new ArrayList<>();
  private MissionEntry entry;

  @BeforeAll
  static void readOrekitData() {
    OrekitService.get().initialize();
  }

  @BeforeEach
  void listAMission() {
    entry = new MissionEntry(spec("LEO-001"));
    missions.add(entry);
  }

  @Test
  void aMissionFirstSeenGivesNoCardWhateverItAlreadyHolds() {
    failWith("the upper stage runs dry");
    MissionEntry ready = new MissionEntry(spec("LEO-002"));
    ready.mission().setStatus(MissionStatus.READY);
    ready.setEphemeris(SyntheticFlight.overOneMinute());
    missions.add(ready);

    assertEquals(List.of(), frame());
    assertEquals(List.of(), frame());
  }

  @Test
  void aFailureGivesOneCardWithItsReason() {
    frame();

    failWith("the upper stage runs dry");

    assertEquals(List.of(Content.failed("LEO-001", "the upper stage runs dry")), frame());
    assertEquals(List.of(), frame());
  }

  /** The status is written first on the thread that fails: the reason may arrive a frame later. */
  @Test
  void aFailureWithoutItsReasonYetWaitsForIt() {
    frame();

    entry.mission().setStatus(MissionStatus.FAILED);
    assertEquals(List.of(), frame());

    entry.setLastError("the upper stage runs dry");
    assertEquals(List.of(Content.failed("LEO-001", "the upper stage runs dry")), frame());
  }

  /**
   * A failed mission that fails again stays failed, and its reason can be the very same string: a
   * message without a run of spaces, or the name of an exception without one, comes back as it is.
   */
  @Test
  void theSameReasonFailingAgainGivesANewCard() {
    String reason = "UnsupportedOperationException";
    frame();
    failWith(reason);
    frame();

    entry.setLastError(reason);

    assertEquals(List.of(Content.failed("LEO-001", reason)), frame());
  }

  /** The optimizer marks a mission ready before its trajectory is posted. */
  @Test
  void aSuccessIsToldOnceItsTrajectoryArrives() {
    frame();

    entry.mission().setStatus(MissionStatus.READY);
    assertEquals(List.of(), frame());

    entry.setEphemeris(SyntheticFlight.overOneMinute());
    assertEquals(List.of(Content.ready("LEO-001")), frame());
    assertEquals(List.of(), frame());
  }

  @Test
  void aMissionAWorkspaceComputesAgainIsNotAnnouncedReady() {
    notices.relaunched(Set.of(entry.id()));
    frame();

    entry.mission().setStatus(MissionStatus.READY);
    entry.setEphemeris(SyntheticFlight.overOneMinute());

    assertEquals(List.of(), frame());
  }

  @Test
  void aMissionAWorkspaceComputesAgainTellsItsFailure() {
    notices.relaunched(Set.of(entry.id()));
    frame();

    failWith("the upper stage runs dry");

    assertEquals(List.of(Content.failed("LEO-001", "the upper stage runs dry")), frame());
  }

  /** Only the computation the workspace asked for goes unannounced. */
  @Test
  void aComputationAskedLaterIsAnnouncedAgain() {
    notices.relaunched(Set.of(entry.id()));
    frame();
    entry.mission().setStatus(MissionStatus.READY);
    entry.setEphemeris(SyntheticFlight.overOneMinute());
    frame();

    entry.setEphemeris(SyntheticFlight.overOneMinute());

    assertEquals(List.of(Content.ready("LEO-001")), frame());
  }

  @Test
  void aStoppedComputationGivesNoCard() {
    entry.mission().setStatus(MissionStatus.COMPUTING);
    frame();

    entry.computationStopped();

    assertEquals(List.of(), frame());
  }

  /** The workspace asked for the computation that was stopped, not for the next one. */
  @Test
  void aComputationAskedAfterAStopIsAnnouncedAgain() {
    notices.relaunched(Set.of(entry.id()));
    frame();
    entry.mission().setStatus(MissionStatus.COMPUTING);
    frame();
    entry.computationStopped();
    frame();

    entry.mission().setStatus(MissionStatus.READY);
    entry.setEphemeris(SyntheticFlight.overOneMinute());

    assertEquals(List.of(Content.ready("LEO-001")), frame());
  }

  @Test
  void aMissionRemovedIsToldGone() {
    frame();

    missions.remove(entry);
    MissionNotices.Observation observation = notices.observe(missions);

    assertEquals(Set.of(entry.id()), observation.gone());
    assertTrue(notices.observe(missions).gone().isEmpty());
  }

  @Test
  void everyCardNamesItsMission() {
    frame();
    failWith("the upper stage runs dry");

    MissionNotices.Observation observation = notices.observe(missions);

    assertEquals(
        List.of(entry.id()), observation.notices().stream().map(n -> n.mission()).toList());
  }

  private void failWith(String reason) {
    entry.mission().setStatus(MissionStatus.FAILED);
    entry.setLastError(reason);
  }

  private List<Content> frame() {
    return notices.observe(missions).notices().stream()
        .map(MissionNotices.Notice::content)
        .toList();
  }

  private static MissionSpec.EarthOrbit spec(String name) {
    return MissionSpec.EarthOrbit.dueEast(
        name,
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
