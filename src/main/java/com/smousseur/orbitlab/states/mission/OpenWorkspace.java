package com.smousseur.orbitlab.states.mission;

import com.smousseur.orbitlab.simulation.mission.workspace.WorkspaceCodec;
import com.smousseur.orbitlab.simulation.mission.workspace.model.WorkspaceMission;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Which workspace is open, and what its missions were when it was last opened or saved.
 *
 * <p>What is to be saved is not deduced from what the user did, but from what a save would write
 * now: a mission created then deleted leaves nothing to save. Only the missions count. The clock
 * never stops, and what is shown is not work that can be lost.
 *
 * <p>Pure logic, with no Lemur and no JME.
 */
final class OpenWorkspace {

  private static final String APPLICATION = "OrbitLab";

  /** The name it is saved under, or {@code null} while none is open. */
  private String name;

  private List<Held> held = List.of();

  /** A mission as the file has it: its name, and all that a save writes of it. */
  private record Held(String name, String content) {}

  /**
   * @return the name of the open workspace, or empty when none is
   */
  Optional<String> name() {
    return Optional.ofNullable(name);
  }

  /**
   * Records that a workspace has just been opened or saved: it is the open one from now on.
   *
   * @param name its name
   * @param missions the missions it holds
   */
  void hold(String name, List<WorkspaceMission> missions) {
    this.name = Objects.requireNonNull(name, "name");
    this.held = contents(missions);
  }

  /**
   * Records that a workspace was opened without all it holds. It is not the open one: saved again
   * under its name, it would lose the missions this build refused, or the solutions that no longer
   * fit theirs.
   *
   * @param missions the missions restored, which its file still holds
   */
  void holdWithoutName(List<WorkspaceMission> missions) {
    this.name = null;
    this.held = contents(missions);
  }

  /**
   * Names the missions a save would change in the workspace, in their order, then those it would
   * remove from it. A mission renamed is told by both names: the file has the old one.
   *
   * @param missions the missions a save would write now
   * @return their names, or an empty list when there is nothing to save
   */
  List<String> unsaved(List<WorkspaceMission> missions) {
    if (name == null && missions.isEmpty()) {
      return List.of();
    }
    List<Held> gone = new ArrayList<>(held);
    List<String> changed = new ArrayList<>();
    for (Held mission : contents(missions)) {
      if (!gone.remove(mission)) {
        changed.add(mission.name());
      }
    }
    List<String> unsaved = new ArrayList<>(changed);
    for (Held mission : gone) {
      if (!changed.contains(mission.name())) {
        unsaved.add(mission.name() + " (removed)");
      }
    }
    return unsaved;
  }

  /**
   * @param missions the missions a save would write now
   * @return whether closing would lose something
   */
  boolean hasToBeSaved(List<WorkspaceMission> missions) {
    return !unsaved(missions).isEmpty();
  }

  /**
   * @param missions the missions a save would write now
   * @return the title of the window: the open workspace, and a star while it has to be saved
   */
  String title(List<WorkspaceMission> missions) {
    return APPLICATION + (name == null ? "" : " - " + name) + (hasToBeSaved(missions) ? " *" : "");
  }

  private static List<Held> contents(List<WorkspaceMission> missions) {
    return missions.stream()
        .map(mission -> new Held(mission.name(), WorkspaceCodec.contentOf(mission)))
        .toList();
  }
}
