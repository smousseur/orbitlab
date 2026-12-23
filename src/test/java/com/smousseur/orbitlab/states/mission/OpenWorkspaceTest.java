package com.smousseur.orbitlab.states.mission;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.smousseur.orbitlab.simulation.mission.MissionType;
import com.smousseur.orbitlab.simulation.mission.workspace.model.WorkspaceMission;
import com.smousseur.orbitlab.simulation.mission.workspace.model.WorkspaceSite;
import com.smousseur.orbitlab.simulation.mission.workspace.model.WorkspaceSolution;
import com.smousseur.orbitlab.simulation.mission.workspace.model.WorkspaceVehicle;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Which workspace is open, and whether its missions are still those it holds. */
class OpenWorkspaceTest {

  private static final WorkspaceMission ALPHA = mission("Alpha", true, null);
  private static final WorkspaceMission BRAVO = mission("Bravo", true, null);

  private final OpenWorkspace workspace = new OpenWorkspace();

  @Test
  void withoutAWorkspaceTheTitleOnlySaysWhetherMissionsAreToBeSaved() {
    assertEquals("OrbitLab", workspace.title(List.of()));
    assertEquals("OrbitLab *", workspace.title(List.of(ALPHA)));
    assertTrue(workspace.name().isEmpty());
  }

  @Test
  void theOpenWorkspaceIsNamedInTheTitle() {
    workspace.hold("w1", List.of(ALPHA));

    assertEquals("w1", workspace.name().orElseThrow());
    assertEquals("OrbitLab - w1", workspace.title(List.of(ALPHA)));
    assertEquals("OrbitLab - w1 *", workspace.title(List.of(ALPHA, BRAVO)));
  }

  @Test
  void aMissionAddedComputedOrDeletedIsToBeSaved() {
    workspace.hold("w1", List.of(ALPHA));
    WorkspaceMission computed =
        mission("Alpha", true, new WorkspaceSolution(Map.of("ascent", new double[] {0.1}), null));

    assertFalse(workspace.hasToBeSaved(List.of(ALPHA)));
    assertTrue(workspace.hasToBeSaved(List.of(ALPHA, BRAVO)));
    assertTrue(workspace.hasToBeSaved(List.of(computed)));
    assertTrue(workspace.hasToBeSaved(List.of()));
  }

  /** What would be written is compared, not what was done: nothing is left to save here. */
  @Test
  void aMissionCreatedThenDeletedLeavesNothingToSave() {
    workspace.hold("w1", List.of(ALPHA));
    assertTrue(workspace.hasToBeSaved(List.of(ALPHA, BRAVO)));

    assertFalse(workspace.hasToBeSaved(List.of(ALPHA)));
  }

  @Test
  void aMissionShownOrHiddenIsNotToBeSaved() {
    workspace.hold("w1", List.of(ALPHA));

    assertFalse(workspace.hasToBeSaved(List.of(mission("Alpha", false, null))));
  }

  /** Saved again under its name, a workspace restored in part would lose the missions refused. */
  @Test
  void aWorkspaceRestoredInPartIsNotTheOpenOne() {
    workspace.hold("w1", List.of(BRAVO));

    workspace.holdWithoutName(List.of(ALPHA));

    assertTrue(workspace.name().isEmpty());
    assertEquals("OrbitLab", workspace.title(List.of(ALPHA)), "its file still has them all");
    assertEquals("OrbitLab *", workspace.title(List.of(ALPHA, BRAVO)));
    assertEquals("OrbitLab", workspace.title(List.of()), "no mission, and no file to update");
  }

  @Test
  void theMissionsToBeSavedAreNamed() {
    workspace.hold("w1", List.of(ALPHA, BRAVO));
    WorkspaceMission computed =
        mission("Alpha", true, new WorkspaceSolution(Map.of("ascent", new double[] {0.1}), null));
    WorkspaceMission charlie = mission("Charlie", true, null);

    assertEquals(List.of(), workspace.unsaved(List.of(ALPHA, BRAVO)));
    assertEquals(List.of("Alpha", "Charlie"), workspace.unsaved(List.of(computed, BRAVO, charlie)));
    assertEquals(List.of("Bravo (removed)"), workspace.unsaved(List.of(ALPHA)));
  }

  /** The file has the old name until it is saved again. */
  @Test
  void aMissionRenamedIsNamedBothWays() {
    workspace.hold("w1", List.of(ALPHA));

    assertEquals(List.of("Bravo", "Alpha (removed)"), workspace.unsaved(List.of(BRAVO)));
  }

  @Test
  void withoutAWorkspaceNoMissionIsNothingToSave() {
    assertEquals(List.of("Alpha"), workspace.unsaved(List.of(ALPHA)));
    assertEquals(List.of(), workspace.unsaved(List.of()));
  }

  /** A file written by hand may name two missions alike. */
  @Test
  void ofTwoMissionsNamedAlikeTheOneDeletedIsMissed() {
    WorkspaceMission other =
        mission("Alpha", true, new WorkspaceSolution(Map.of("ascent", new double[] {0.1}), null));
    workspace.hold("w1", List.of(ALPHA, other));

    assertEquals(List.of("Alpha (removed)"), workspace.unsaved(List.of(ALPHA)));
  }

  private static WorkspaceMission mission(
      String name, boolean visible, WorkspaceSolution solution) {
    return new WorkspaceMission.Geo(
        MissionType.GEO,
        name,
        "2030-03-01T12:00:00Z",
        new WorkspaceSite("Kourou - French Guiana", 5.236, -52.769, 14.0),
        new WorkspaceVehicle("FALCON_HEAVY", "GEO_SAT", 2_000.0),
        null,
        "NONE",
        "FAST",
        "#FFAA00",
        visible,
        solution,
        300.0);
  }
}
