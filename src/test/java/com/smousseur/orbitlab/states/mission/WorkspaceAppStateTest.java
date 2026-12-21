package com.smousseur.orbitlab.states.mission;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.smousseur.orbitlab.engine.events.EventBus;
import com.smousseur.orbitlab.simulation.mission.workspace.WorkspaceCapture.LeftOut;
import com.smousseur.orbitlab.simulation.mission.workspace.WorkspaceLoadReport.Rejection;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The cards a workspace gives for the missions it could not take: one card for all of them. */
class WorkspaceAppStateTest {

  @Test
  void theMissionsNotRestoredAreToldOnOneCardOneLineEach() {
    EventBus.Notice notice =
        WorkspaceAppState.notRestored(
            List.of(
                new Rejection("Radar mapper", "Unknown launcher id: SATURN_V"),
                new Rejection("Relay", "Unknown atmosphere model: MARS")));

    assertEquals("2 missions not restored", title(notice));
    assertEquals(
        "Radar mapper: Unknown launcher id: SATURN_V\nRelay: Unknown atmosphere model: MARS",
        notice.reason());
  }

  @Test
  void oneMissionNotRestoredIsSaidInTheSingular() {
    EventBus.Notice notice =
        WorkspaceAppState.notRestored(List.of(new Rejection("Radar mapper", "Unknown launcher")));

    assertEquals("1 mission not restored", title(notice));
  }

  /** The name of the workspace is what gives way when the title is too long. */
  @Test
  void theMissionsLeftOutAreToldWithTheWorkspaceTheyAreMissingFrom() {
    EventBus.Notice notice =
        WorkspaceAppState.leftOut(
            "Tuesday", List.of(new LeftOut("Radar mapper", "carries no spec to prefill from")));

    assertEquals("1 mission left out of \"Tuesday\"", title(notice));
    assertEquals("Tuesday", notice.name());
    assertEquals("Radar mapper: carries no spec to prefill from", notice.reason());
  }

  @Test
  void twoMissionsLeftOutAreSaidInThePlural() {
    EventBus.Notice notice =
        WorkspaceAppState.leftOut(
            "Tuesday", List.of(new LeftOut("Alpha", "no spec"), new LeftOut("Bravo", "no spec")));

    assertEquals("2 missions left out of \"Tuesday\"", title(notice));
  }

  private static String title(EventBus.Notice notice) {
    return notice.before() + notice.name() + notice.after();
  }
}
