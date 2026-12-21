package com.smousseur.orbitlab.simulation.mission;

public enum MissionStatus {
  UPDATING,
  CREATING,
  DRAFT,
  COMPUTING,
  READY,
  FAILED;

  /**
   * Whether the mission is waiting for its launch window, which is being searched or soon will be.
   * Its launch date is then only the earliest one it may fly at.
   *
   * @return {@code true} for a mission being created or updated
   */
  public boolean isSearchingWindow() {
    return this == CREATING || this == UPDATING;
  }
}
