package com.smousseur.orbitlab.simulation.mission.workspace.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.smousseur.orbitlab.app.settings.SavedDisplay;
import java.util.List;

/**
 * A saved session: the missions that were open, the clock they were being watched with, and what
 * was shown of them.
 *
 * <p>The unit is the <b>session</b>, not the mission. That is what the end of phase asks for — "a
 * mission survives the application closing" — and it is the only shape in which the file describes
 * what was on screen. The clock is part of it for the same reason: the orchestrator hides any
 * mission whose ephemeris starts after the current instant, so a workspace whose missions launch in
 * six months, reopened on "now", would restore a list of missions and a black screen.
 *
 * @param formatVersion the schema this file was written with; a file claiming more than {@link
 *     #CURRENT_FORMAT_VERSION} is refused whole, since nothing here knows what it is reading
 * @param savedAt when the file was written, ISO UTC — displayed by the browser window, read by
 *     nothing else
 * @param clockDate the simulation clock at save time, ISO UTC
 * @param display what was shown at save time, {@link SavedDisplay#NONE} when the file says nothing
 *     of it: those written before the block existed do not, and still open under the same version
 * @param missions the saved missions, in roster order
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record WorkspaceFile(
    int formatVersion,
    String savedAt,
    String clockDate,
    SavedDisplay display,
    List<WorkspaceMission> missions) {

  /** The version this build writes, and the highest one it accepts to read. */
  public static final int CURRENT_FORMAT_VERSION = 1;

  public WorkspaceFile {
    display = display == null ? SavedDisplay.NONE : display;
  }
}
