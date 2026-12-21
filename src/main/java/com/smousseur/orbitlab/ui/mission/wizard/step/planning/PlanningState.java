package com.smousseur.orbitlab.ui.mission.wizard.step.planning;

import com.smousseur.orbitlab.core.OrbitlabException;
import com.smousseur.orbitlab.simulation.mission.window.LaunchWindow;
import java.util.List;

/**
 * What the line below the launch date, and the list of windows beside it, have to show. Five cases
 * and no sixth, which is what makes their rendering a switch rather than a chain of null checks.
 */
public sealed interface PlanningState {

  /** No target node: the common case, and not an error. The mission leaves at its date. */
  record Idle() implements PlanningState {}

  /**
   * A search runs for the card on display, and nothing found for that card can stand in for its
   * answer meanwhile.
   */
  record Searching() implements PlanningState {}

  /**
   * A window was asked for and none can be shown, for a reason the user can act on: an unreadable
   * pad, an unreadable node, a plane the site cannot reach, or a search that came back empty.
   *
   * @param reason the line shown below the launch date
   */
  record Unavailable(String reason) implements PlanningState {}

  /**
   * The search itself broke. Not the same news as a search that found nothing, which would send the
   * user to the target plane for a fault that is not theirs.
   */
  record Failed() implements PlanningState {}

  /**
   * The opportunities found, in chronological order. The mission leaves at the first one: it is the
   * next window after the launch date, and the date is where the user moves it.
   *
   * @param windows the slots, never empty
   */
  record Windows(List<LaunchWindow> windows) implements PlanningState {

    public Windows {
      windows = List.copyOf(windows);
      if (windows.isEmpty()) {
        throw new OrbitlabException("an empty window list is Unavailable, not Windows");
      }
    }
  }
}
