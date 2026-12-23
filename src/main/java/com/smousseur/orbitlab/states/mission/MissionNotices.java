package com.smousseur.orbitlab.states.mission;

import com.smousseur.orbitlab.simulation.mission.Mission;
import com.smousseur.orbitlab.simulation.mission.MissionId;
import com.smousseur.orbitlab.simulation.mission.MissionStatus;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemeris;
import com.smousseur.orbitlab.ui.component.NoticeCard.Content;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Compares the missions of the session from one frame to the next, and tells which cards they give:
 * one for each failure, one for each trajectory.
 *
 * <p>A failure is one the mission's count of failures did not hold before: a mission that fails
 * again with the same words is told again, while one read twice is told once. A success is a
 * trajectory of a ready mission, other than the last one announced, compared by identity. What a
 * mission already holds when it is first seen gives nothing, which is what a mission opened from a
 * workspace holds.
 *
 * <p>Read on the render thread while the computations write from theirs. The count of failures, the
 * reason, the trajectory and the mission are written after the status they come with, the count
 * last, so they are read before it, the count first: whoever sees a new count sees its reason and
 * the failed status. A failed mission whose reason is not there yet is looked at again on the next
 * frame, and a ready one waits for its trajectory, which the optimizer posts after the status.
 *
 * <p>Pure logic, with no Lemur and no JME.
 */
final class MissionNotices {

  /**
   * One card a mission gives.
   *
   * @param mission the mission the card speaks of
   * @param content what the card says
   */
  record Notice(MissionId mission, Content content) {}

  /**
   * What one frame showed.
   *
   * @param notices the cards to show, in the order of the missions
   * @param gone the missions no longer in the session since the last frame
   */
  record Observation(List<Notice> notices, Set<MissionId> gone) {}

  /**
   * What was last told of a mission: how many failures it had, and which trajectory. Whether it was
   * computing tells a stopped computation, which goes back to a draft, from one yet to begin.
   */
  private static final class Seen {
    private int failures;
    private MissionEphemeris trajectory;
    private boolean computing;

    private Seen(int failures, MissionEphemeris trajectory) {
      this.failures = failures;
      this.trajectory = trajectory;
    }
  }

  private final Map<MissionId, Seen> seen = new HashMap<>();
  private final Set<MissionId> relaunched = new HashSet<>();

  /**
   * Marks missions an opened workspace computes again by itself: their next trajectory gives no
   * card, their failure does, and either ends the mark, as does a stop.
   *
   * @param missionIds the missions computed again
   */
  void relaunched(Collection<MissionId> missionIds) {
    relaunched.addAll(missionIds);
  }

  /**
   * Looks at the missions of this frame.
   *
   * @param missions the missions of the session
   * @return the cards they give, and the missions gone
   */
  Observation observe(List<MissionEntry> missions) {
    Objects.requireNonNull(missions, "missions");
    List<Notice> notices = new ArrayList<>();
    Set<MissionId> present = new HashSet<>();
    for (MissionEntry entry : missions) {
      present.add(entry.id());
      Notice notice = look(entry);
      if (notice != null) {
        notices.add(notice);
      }
    }
    Set<MissionId> gone = new HashSet<>(seen.keySet());
    gone.removeAll(present);
    gone.forEach(
        id -> {
          seen.remove(id);
          relaunched.remove(id);
        });
    return new Observation(notices, gone);
  }

  /** Compares a mission with what was last seen of it, in the order the class comment gives. */
  private Notice look(MissionEntry entry) {
    int failures = entry.failureCount();
    String reason = entry.getLastError().orElse(null);
    MissionEphemeris trajectory = entry.getEphemeris().orElse(null);
    Mission mission = entry.mission();
    MissionStatus status = mission.getStatus();

    Seen before = seen.get(entry.id());
    if (before == null) {
      seen.put(entry.id(), new Seen(failures, trajectory));
      return null;
    }
    if (before.computing && status == MissionStatus.DRAFT) {
      relaunched.remove(entry.id());
    }
    before.computing = status == MissionStatus.COMPUTING;
    if (status == MissionStatus.FAILED && reason != null && failures != before.failures) {
      before.failures = failures;
      relaunched.remove(entry.id());
      return new Notice(entry.id(), Content.failed(mission.getName(), reason));
    }
    if (status == MissionStatus.READY && trajectory != null && trajectory != before.trajectory) {
      before.trajectory = trajectory;
      if (relaunched.remove(entry.id())) {
        return null;
      }
      return new Notice(entry.id(), Content.ready(mission.getName()));
    }
    return null;
  }
}
