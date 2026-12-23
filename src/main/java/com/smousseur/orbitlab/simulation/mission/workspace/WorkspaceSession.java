package com.smousseur.orbitlab.simulation.mission.workspace;

import com.smousseur.orbitlab.app.DisplaySettings;
import com.smousseur.orbitlab.app.OrekitTime;
import com.smousseur.orbitlab.app.converters.TimeConverter;
import com.smousseur.orbitlab.app.settings.SavedDisplay;
import com.smousseur.orbitlab.core.OrbitlabException;
import com.smousseur.orbitlab.simulation.flight.AtmosphereModel;
import com.smousseur.orbitlab.simulation.mission.OptimizationType;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.operation.MissionFactory;
import com.smousseur.orbitlab.simulation.mission.operation.MissionSpec;
import com.smousseur.orbitlab.simulation.mission.runtime.MissionSolutions;
import com.smousseur.orbitlab.simulation.mission.workspace.model.WorkspaceFile;
import com.smousseur.orbitlab.simulation.mission.workspace.model.WorkspaceMission;
import com.smousseur.orbitlab.simulation.mission.workspace.model.WorkspaceSolution;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.orekit.time.AbsoluteDate;

/**
 * The meaning of a workspace, with no disk and no JME under it: a list of missions becomes a {@link
 * WorkspaceFile}, and a {@link WorkspaceFile} becomes a list of missions plus its rejections.
 *
 * <p>This is the single place where {@code WorkspaceSolution} and {@code MissionSolutions} are put
 * face to face — one a file format that must not break, the other a type the optimization core owns
 * — because it is the only piece that depends on both the format and the replay.
 *
 * <p><b>It installs nothing.</b> {@link #restore(WorkspaceFile)} <em>returns</em> entries; swapping
 * the session is the caller's business. That is what makes the file entirely converted before a
 * single current mission is destroyed, so a corrupt file never costs the session on screen.
 */
public final class WorkspaceSession {

  private static final Logger logger = LogManager.getLogger(WorkspaceSession.class);

  private WorkspaceSession() {}

  /**
   * Captures the current session.
   *
   * <p>The prefill is handed in rather than called directly: {@code WizardPrefill} is UI-layer, and
   * the whole point of going through the wizard values map is that the "absence is meaningful" rule
   * has one implementation. The caller — the workspace {@code AppState} — supplies {@code
   * WizardPrefill::fromEntry}.
   *
   * <p>A mission carrying no spec is skipped rather than failing the save: a legacy entry has no
   * wizard values to go back to, which is also why the roster does not offer to edit it. Every
   * mission skipped is named in the result, with its reason, for the caller to tell.
   *
   * @param entries the missions currently open, in roster order
   * @param prefill turns an entry into its wizard values, i.e. {@code WizardPrefill::fromEntry}
   * @param clockDate the simulation clock at save time, or {@code null}
   * @param display what is shown at save time
   * @return the workspace to write, and the missions it leaves out
   */
  public static WorkspaceCapture capture(
      List<MissionEntry> entries,
      Function<MissionEntry, Map<String, Object>> prefill,
      AbsoluteDate clockDate,
      DisplaySettings display) {
    Objects.requireNonNull(entries, "entries");
    Objects.requireNonNull(prefill, "prefill");
    Objects.requireNonNull(display, "display");

    List<WorkspaceMission> missions = new ArrayList<>();
    List<WorkspaceCapture.LeftOut> leftOut = new ArrayList<>();
    for (MissionEntry entry : entries) {
      try {
        missions.add(missionOf(entry, prefill));
      } catch (RuntimeException e) {
        String name = entry.mission().getName();
        leftOut.add(new WorkspaceCapture.LeftOut(name, MissionEntry.describeFailure(e)));
        logger.warn(
            "Mission '{}' [{}] cannot be saved and is left out of the workspace",
            name,
            entry.id().shortForm(),
            e);
      }
    }
    WorkspaceFile file =
        new WorkspaceFile(
            WorkspaceFile.CURRENT_FORMAT_VERSION,
            TimeConverter.toUtcIsoString(OrekitTime.utcNow()),
            clockDate == null ? null : TimeConverter.toUtcIsoString(clockDate),
            SavedDisplay.of(display),
            missions);
    return new WorkspaceCapture(file, leftOut);
  }

  /**
   * The missions {@link #capture} would write now, without the workspace around them. A mission it
   * would leave out is left out here too, in silence: this is asked every second, to tell whether
   * there is something to save.
   *
   * @param entries the missions currently open, in roster order
   * @param prefill turns an entry into its wizard values, i.e. {@code WizardPrefill::fromEntry}
   * @return the missions as the file would carry them
   */
  public static List<WorkspaceMission> missionsOf(
      List<MissionEntry> entries, Function<MissionEntry, Map<String, Object>> prefill) {
    List<WorkspaceMission> missions = new ArrayList<>();
    for (MissionEntry entry : entries) {
      try {
        missions.add(missionOf(entry, prefill));
      } catch (RuntimeException e) {
        logger.trace("Mission [{}] cannot be saved", entry.id().shortForm(), e);
      }
    }
    return missions;
  }

  private static WorkspaceMission missionOf(
      MissionEntry entry, Function<MissionEntry, Map<String, Object>> prefill) {
    return WorkspaceMapper.toWorkspaceMission(entry, prefill.apply(entry), solutionOf(entry));
  }

  /**
   * Rebuilds the missions a workspace describes.
   *
   * <p>Every mission is tried on its own. One whose launcher left the catalog, whose inclination is
   * no longer reachable from its site, or whose atmosphere names a model this build does not know
   * is set aside with its raw reason; the others come back. Since PHY-2 / L5 a known atmosphere is
   * <em>restored</em>, not refused ({@code REL-22}): the mission revoles under the model the file
   * saved.
   *
   * @param file the workspace as read
   * @return the rebuilt missions, the clock and the display to restore, and the rejections
   * @throws OrbitlabException if the file was written by a later format version
   */
  public static WorkspaceLoadReport restore(WorkspaceFile file) {
    Objects.requireNonNull(file, "file");
    if (file.formatVersion() > WorkspaceFile.CURRENT_FORMAT_VERSION) {
      throw new OrbitlabException(
          "Workspace format version "
              + file.formatVersion()
              + " is newer than this build reads (version "
              + WorkspaceFile.CURRENT_FORMAT_VERSION
              + ")");
    }

    List<MissionEntry> entries = new ArrayList<>();
    List<WorkspaceLoadReport.Rejection> rejections = new ArrayList<>();
    boolean isSolutionLeft = false;
    for (WorkspaceMission mission : file.missions()) {
      try {
        MissionEntry entry = restoreMission(mission);
        entries.add(entry);
        isSolutionLeft |= hasSolution(mission) && entry.getPendingSolutions().isEmpty();
      } catch (RuntimeException e) {
        rejections.add(
            new WorkspaceLoadReport.Rejection(mission.name(), MissionEntry.describeFailure(e)));
        logger.warn("Mission '{}' was rejected: {}", mission.name(), e.getMessage(), e);
      }
    }
    return new WorkspaceLoadReport(
        entries, clockDateOf(file), file.display(), rejections, isSolutionLeft);
  }

  private static boolean hasSolution(WorkspaceMission mission) {
    WorkspaceSolution solution = mission.solution();
    return solution != null && solution.vectors() != null && !solution.vectors().isEmpty();
  }

  private static MissionEntry restoreMission(WorkspaceMission mission) {
    // The atmosphere is not a wizard field, so specFromWizardValues rebuilds the spec at the
    // production default; withAtmosphere then re-applies the value the file saved — verbatim, so a
    // pre-PHY-2 workspace saved in vacuum revoles in vacuum rather than picking up the new default
    MissionSpec spec =
        MissionFactory.specFromWizardValues(
                WorkspaceMapper.toMissionValues(mission), mission.type())
            .withAtmosphere(restoredAtmosphere(mission));
    MissionEntry entry = new MissionEntry(spec);
    // Before anything derived is posted: the mode recomposes, and a recomposition drops everything
    // the previous composition produced — the pending solutions included.
    entry.setOptimizationType(optimizationMode(mission));
    if (mission.launchDate() != null) {
      entry.setScheduledDate(
          TimeConverter.parseUtcDate(mission.launchDate())
              .orElseThrow(
                  () ->
                      new OrbitlabException(
                          "Launch date is not a UTC date: " + mission.launchDate())));
    }
    entry.setColor(WorkspaceMapper.fromHex(mission.color()));
    entry.setVisible(mission.visible());
    applySolution(entry, mission);
    return entry;
  }

  /**
   * Posts the solutions to replay, if and only if they describe exactly the composition just built.
   *
   * <p>A mismatch is not a rejection: the mission is perfectly valid, it simply arrives in {@code
   * DRAFT} and is recomputed by an ordinary {@code OPTIMIZE}. Replaying the stages that happen to
   * match would fly a trajectory nobody asked for. The report says so all the same, since the file
   * is then the only place left that holds the solution.
   */
  private static void applySolution(MissionEntry entry, WorkspaceMission mission) {
    if (!hasSolution(mission)) {
      return;
    }
    WorkspaceSolution solution = mission.solution();
    MissionSolutions solutions = new MissionSolutions(solution.vectors(), solution.launcherLoads());
    if (!solutions.covers(entry.mission())) {
      logger.info(
          "Mission '{}' was saved with another stage composition; it will be optimized rather than"
              + " replayed",
          mission.name());
      return;
    }
    entry.setPendingSolutions(solutions);
  }

  /**
   * The atmosphere a workspace was saved with, to re-apply to the restored spec ({@code REL-22}).
   *
   * <p>The value the file carries is used, not the current default: a workspace saved in vacuum
   * revoles in vacuum, one saved under a model revoles under that model. Before PHY-2 a non-{@code
   * NONE} atmosphere was refused here because nothing could mount it; PHY-2 mounts every model, so
   * the only refusal left is an <em>unreadable</em> model name — the rule {@code MissionFactory}
   * applies to an unreadable mission type. An absent or blank value is a pre-atmosphere file: it
   * was flown in vacuum, so it restores as {@link AtmosphereModel#NONE}, not as the new default.
   */
  private static AtmosphereModel restoredAtmosphere(WorkspaceMission mission) {
    String name = mission.atmosphere();
    if (name == null || name.isBlank()) {
      return AtmosphereModel.NONE;
    }
    try {
      return AtmosphereModel.valueOf(name);
    } catch (IllegalArgumentException e) {
      throw new OrbitlabException("Unknown atmosphere model: " + name, e);
    }
  }

  private static OptimizationType optimizationMode(WorkspaceMission mission) {
    String name = mission.optimizationMode();
    if (name == null || name.isBlank()) {
      return OptimizationType.FAST;
    }
    try {
      return OptimizationType.valueOf(name);
    } catch (IllegalArgumentException e) {
      throw new OrbitlabException("Unknown optimization mode: " + name, e);
    }
  }

  /**
   * The solutions to write for this mission: those of its trajectory or, for a mission of a
   * workspace that is still to be flown again or could not be, those it came with. {@code null}
   * when it has neither.
   */
  private static WorkspaceSolution solutionOf(MissionEntry entry) {
    return entry
        .getOptimizerResult()
        .map(result -> MissionSolutions.from(result, entry.getFlownLauncherLoads()))
        .or(entry::getSolutionsOfItsFile)
        .map(solutions -> new WorkspaceSolution(solutions.vectors(), solutions.launcherLoads()))
        .orElse(null);
  }

  /**
   * The clock the file asks for, or {@code null} when it carries none this build can read — the
   * caller then keeps the clock it has rather than jumping to a date nobody chose.
   */
  private static AbsoluteDate clockDateOf(WorkspaceFile file) {
    if (file.clockDate() == null) {
      return null;
    }
    AbsoluteDate clockDate = TimeConverter.parseUtcDate(file.clockDate()).orElse(null);
    if (clockDate == null) {
      logger.warn(
          "Workspace clock date is unreadable, keeping the current clock: {}", file.clockDate());
    }
    return clockDate;
  }
}
