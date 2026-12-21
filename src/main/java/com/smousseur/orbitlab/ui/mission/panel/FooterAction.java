package com.smousseur.orbitlab.ui.mission.panel;

import com.smousseur.orbitlab.simulation.mission.MissionStatus;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;

/**
 * The next step the footer of the mission management window offers for the selected mission:
 * compute it, then watch it fly. Greyed while the step exists but cannot be taken yet.
 */
enum FooterAction {
  COMPUTE("Compute", true),
  COMPUTE_GREYED("Compute", false),
  WATCH("Watch", true),

  /**
   * A mission is said ready by the optimizer before the rest of the computation, its disposal tail
   * included, has been flown and its trajectory handed over: there is nothing to watch yet, and a
   * new computation would be overwritten by the one still running.
   */
  WATCH_GREYED("Watch", false);

  private final String text;
  private final boolean enabled;

  FooterAction(String text, boolean enabled) {
    this.text = text;
    this.enabled = enabled;
  }

  /**
   * The step for a mission. A ready mission whose result comes from another mode than the one now
   * chosen is to be computed again: that is what choosing the mode asked for.
   *
   * @param entry the selected mission
   * @return its next step
   */
  static FooterAction of(MissionEntry entry) {
    MissionStatus status = entry.mission().getStatus();
    if (status == MissionStatus.COMPUTING || status.isSearchingWindow()) {
      return COMPUTE_GREYED;
    }
    if (status != MissionStatus.READY) {
      return COMPUTE;
    }
    if (entry.getEphemeris().isEmpty()) {
      return WATCH_GREYED;
    }
    return entry.getOptimizationType() == entry.getChosenOptimizationType() ? WATCH : COMPUTE;
  }

  String text() {
    return text;
  }

  boolean isEnabled() {
    return enabled;
  }

  boolean isWatch() {
    return this == WATCH || this == WATCH_GREYED;
  }
}
