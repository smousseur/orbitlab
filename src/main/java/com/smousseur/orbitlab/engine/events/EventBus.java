package com.smousseur.orbitlab.engine.events;

import com.smousseur.orbitlab.simulation.mission.MissionId;
import com.smousseur.orbitlab.simulation.mission.MissionType;
import java.util.Map;
import java.util.Objects;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Application-wide thread-safe event bus for asynchronous inter-state communication.
 *
 * <p>Producer: any thread (UI widgets, background workers).
 *
 * <p>Consumer: typically JME render thread (drain in AppState.update()).
 */
public final class EventBus {
  // -------------------------------------------------------------------------
  // Mission action events
  // -------------------------------------------------------------------------

  /** Actions that can be requested on a mission from the UI. */
  public enum MissionAction {
    OPTIMIZE,
    STOP,
    TOGGLE_VISIBLE,
    DELETE
  }

  /**
   * Request to perform an action on a mission, published by the UI and consumed by the
   * orchestrator.
   *
   * @param missionId the id of the target mission
   * @param action the action to perform
   */
  public record MissionActionRequest(MissionId missionId, MissionAction action) {
    public MissionActionRequest {
      Objects.requireNonNull(missionId, "missionId");
      Objects.requireNonNull(action, "action");
    }
  }

  private final Queue<MissionActionRequest> missionActionQueue = new ConcurrentLinkedQueue<>();

  /**
   * Publishes a mission action request. Can be called from any thread.
   *
   * @param missionId the id of the target mission
   * @param action the action to perform
   */
  public void publishMissionAction(MissionId missionId, MissionAction action) {
    missionActionQueue.add(new MissionActionRequest(missionId, action));
  }

  /** Poll one mission action request; returns null if none. */
  public MissionActionRequest pollMissionAction() {
    return missionActionQueue.poll();
  }

  // -------------------------------------------------------------------------
  // UI navigation events
  // -------------------------------------------------------------------------

  /**
   * UI navigation events, published by widgets and consumed by AppStates. Each concrete event type
   * has its own queue so independent consumers do not race to drain a shared queue.
   */
  public sealed interface UiNavigationEvent
      permits UiNavigationEvent.CreateMission,
          UiNavigationEvent.OpenAbout,
          UiNavigationEvent.OpenMissionDisplay,
          UiNavigationEvent.OpenMissionManagement,
          UiNavigationEvent.OpenMissionWizard,
          UiNavigationEvent.OpenReport,
          UiNavigationEvent.OpenWorkspaceBrowser,
          UiNavigationEvent.QuitApplication,
          UiNavigationEvent.SaveWorkspace,
          UiNavigationEvent.UpdateMission,
          UiNavigationEvent.WatchMission {

    /**
     * Request to open the mission wizard, either blank or on an existing mission.
     *
     * @param missionId the mission to edit, or {@code null} to create a new one
     */
    record OpenMissionWizard(MissionId missionId) implements UiNavigationEvent {

      /** Request to open the wizard on a new mission. */
      public OpenMissionWizard() {
        this(null);
      }

      /**
       * @return {@code true} when the wizard should open prefilled on an existing mission
       */
      public boolean isEdit() {
        return missionId != null;
      }
    }

    /**
     * Request to create a mission from the wizard form values.
     *
     * @param type the type picked in the wizard, which may hold another one by the time the request
     *     is served
     * @param values aggregated form values keyed by {@code FormField.key()}
     */
    record CreateMission(MissionType type, Map<String, Object> values)
        implements UiNavigationEvent {
      public CreateMission {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(values, "values");
        values = Map.copyOf(values);
      }
    }

    /**
     * Request to re-specify an existing mission from the wizard form values. The mission keeps its
     * identity; only what the spec describes changes.
     *
     * @param missionId the mission to update
     * @param values aggregated form values keyed by {@code FormField.key()}
     */
    record UpdateMission(MissionId missionId, Map<String, Object> values)
        implements UiNavigationEvent {
      public UpdateMission {
        Objects.requireNonNull(missionId, "missionId");
        Objects.requireNonNull(values, "values");
        values = Map.copyOf(values);
      }
    }

    /**
     * Request to open the mission management window, or to bring it to the front when it is already
     * open. It never closes it.
     */
    record OpenMissionManagement() implements UiNavigationEvent {}

    /**
     * Request to open the MISSIONS panel, or to bring it to the front when it is already open. It
     * never closes it.
     */
    record OpenMissionDisplay() implements UiNavigationEvent {}

    /** Request to quit the application, which asks first when something is not saved. */
    record QuitApplication() implements UiNavigationEvent {}

    /** Request to open the window that says which version of the application runs. */
    record OpenAbout() implements UiNavigationEvent {}

    /**
     * Request to open the workspace browser, in one of its two modes.
     *
     * <p>The mode travels with the event rather than being asked of the window afterwards: the two
     * menu entries are the only thing that decides it, and the window is built and destroyed on
     * each opening.
     *
     * @param mode whether the browser opens to read a workspace or to write one
     */
    record OpenWorkspaceBrowser(WorkspaceBrowserMode mode) implements UiNavigationEvent {
      public OpenWorkspaceBrowser {
        Objects.requireNonNull(mode, "mode");
      }
    }

    /**
     * Request to save the open workspace again, under its name and without a window. While none is
     * open, the workspace browser opens for a name to be chosen.
     */
    record SaveWorkspace() implements UiNavigationEvent {}

    /**
     * Request to watch a computed mission fly: the clock, the mission's windows and the camera are
     * set for it, and the mission management window closes.
     *
     * @param missionId the mission to watch
     */
    record WatchMission(MissionId missionId) implements UiNavigationEvent {
      public WatchMission {
        Objects.requireNonNull(missionId, "missionId");
      }
    }

    /**
     * Request to write the flight report of a computed mission and to open it in the browser.
     *
     * @param missionId the mission to report
     */
    record OpenReport(MissionId missionId) implements UiNavigationEvent {
      public OpenReport {
        Objects.requireNonNull(missionId, "missionId");
      }
    }
  }

  private final Queue<UiNavigationEvent.OpenMissionWizard> openWizardQueue =
      new ConcurrentLinkedQueue<>();
  private final Queue<UiNavigationEvent.CreateMission> createMissionQueue =
      new ConcurrentLinkedQueue<>();
  private final Queue<UiNavigationEvent.UpdateMission> updateMissionQueue =
      new ConcurrentLinkedQueue<>();
  private final Queue<UiNavigationEvent.OpenMissionManagement> openManagementQueue =
      new ConcurrentLinkedQueue<>();
  private final Queue<UiNavigationEvent.OpenWorkspaceBrowser> openWorkspaceQueue =
      new ConcurrentLinkedQueue<>();
  private final Queue<UiNavigationEvent.SaveWorkspace> saveWorkspaceQueue =
      new ConcurrentLinkedQueue<>();
  private final Queue<UiNavigationEvent.WatchMission> watchMissionQueue =
      new ConcurrentLinkedQueue<>();
  private final Queue<UiNavigationEvent.OpenReport> openReportQueue = new ConcurrentLinkedQueue<>();
  private final Queue<UiNavigationEvent.OpenMissionDisplay> openMissionDisplayQueue =
      new ConcurrentLinkedQueue<>();
  private final Queue<UiNavigationEvent.QuitApplication> quitQueue = new ConcurrentLinkedQueue<>();
  private final Queue<UiNavigationEvent.OpenAbout> openAboutQueue = new ConcurrentLinkedQueue<>();

  /**
   * Publishes a UI navigation event. Routes to the per-type queue. Can be called from any thread.
   *
   * @param event the navigation event
   */
  public void publishUiNavigation(UiNavigationEvent event) {
    Objects.requireNonNull(event);
    switch (event) {
      case UiNavigationEvent.OpenMissionWizard w -> openWizardQueue.add(w);
      case UiNavigationEvent.CreateMission c -> createMissionQueue.add(c);
      case UiNavigationEvent.UpdateMission u -> updateMissionQueue.add(u);
      case UiNavigationEvent.OpenMissionManagement m -> openManagementQueue.add(m);
      case UiNavigationEvent.OpenWorkspaceBrowser s -> openWorkspaceQueue.add(s);
      case UiNavigationEvent.SaveWorkspace s -> saveWorkspaceQueue.add(s);
      case UiNavigationEvent.WatchMission w -> watchMissionQueue.add(w);
      case UiNavigationEvent.OpenReport r -> openReportQueue.add(r);
      case UiNavigationEvent.OpenMissionDisplay d -> openMissionDisplayQueue.add(d);
      case UiNavigationEvent.QuitApplication q -> quitQueue.add(q);
      case UiNavigationEvent.OpenAbout a -> openAboutQueue.add(a);
    }
  }

  /** Poll one open-wizard request; returns null if none. */
  public UiNavigationEvent.OpenMissionWizard pollOpenWizard() {
    return openWizardQueue.poll();
  }

  /** Poll one create-mission request; returns null if none. */
  public UiNavigationEvent.CreateMission pollCreateMission() {
    return createMissionQueue.poll();
  }

  /** Poll one update-mission request; returns null if none. */
  public UiNavigationEvent.UpdateMission pollUpdateMission() {
    return updateMissionQueue.poll();
  }

  /** Poll one open-management request; returns null if none. */
  public UiNavigationEvent.OpenMissionManagement pollOpenManagement() {
    return openManagementQueue.poll();
  }

  /** Poll one open-workspace-browser request; returns null if none. */
  public UiNavigationEvent.OpenWorkspaceBrowser pollOpenWorkspaceBrowser() {
    return openWorkspaceQueue.poll();
  }

  /** Poll one save-workspace request; returns null if none. */
  public UiNavigationEvent.SaveWorkspace pollSaveWorkspace() {
    return saveWorkspaceQueue.poll();
  }

  /** Poll one watch-mission request; returns null if none. */
  public UiNavigationEvent.WatchMission pollWatchMission() {
    return watchMissionQueue.poll();
  }

  /** Poll one open-report request; returns null if none. */
  public UiNavigationEvent.OpenReport pollOpenReport() {
    return openReportQueue.poll();
  }

  /** Poll one open-mission-display request; returns null if none. */
  public UiNavigationEvent.OpenMissionDisplay pollOpenMissionDisplay() {
    return openMissionDisplayQueue.poll();
  }

  /** Poll one quit request; returns null if none. */
  public UiNavigationEvent.QuitApplication pollQuitApplication() {
    return quitQueue.poll();
  }

  /** Poll one open-about request; returns null if none. */
  public UiNavigationEvent.OpenAbout pollOpenAbout() {
    return openAboutQueue.poll();
  }

  // -------------------------------------------------------------------------
  // Notice events
  // -------------------------------------------------------------------------

  /**
   * A failure no mission of the session carries, to be told on a notice card: a mission that could
   * not be created, a workspace that could not be saved or opened, missions it could not restore or
   * had to leave out. The failures of a mission are read from the mission itself.
   *
   * <p>The title is given around the name it carries, which is what gives way when the title is too
   * long for its card.
   *
   * @param before what the title says before the name
   * @param name the name the title carries, or an empty text when it carries none
   * @param after what the title says after the name
   * @param reason why it failed, one line per item for a list
   */
  public record Notice(String before, String name, String after, String reason) {
    public Notice {
      Objects.requireNonNull(before, "before");
      Objects.requireNonNull(name, "name");
      Objects.requireNonNull(after, "after");
      Objects.requireNonNull(reason, "reason");
    }
  }

  private final Queue<Notice> noticeQueue = new ConcurrentLinkedQueue<>();

  /**
   * Publishes a failure to be told on a notice card. Can be called from any thread.
   *
   * @param notice the failure
   */
  public void publishNotice(Notice notice) {
    noticeQueue.add(Objects.requireNonNull(notice, "notice"));
  }

  /** Poll one notice; returns null if none. */
  public Notice pollNotice() {
    return noticeQueue.poll();
  }

  /**
   * A workspace that has just been written whole, to be told on a notice card that passes.
   *
   * @param name the name of the workspace
   */
  public record WorkspaceSaved(String name) {
    public WorkspaceSaved {
      Objects.requireNonNull(name, "name");
    }
  }

  private final Queue<WorkspaceSaved> workspaceSavedQueue = new ConcurrentLinkedQueue<>();

  /**
   * Publishes that a workspace has been saved. Can be called from any thread.
   *
   * @param name the name of the workspace
   */
  public void publishWorkspaceSaved(String name) {
    workspaceSavedQueue.add(new WorkspaceSaved(name));
  }

  /** Poll one workspace saved; returns null if none. */
  public WorkspaceSaved pollWorkspaceSaved() {
    return workspaceSavedQueue.poll();
  }

  /**
   * The missions an opened workspace computes again by itself. Their next trajectory is not
   * announced: opening a workspace of eight missions must not pile up eight cards. Their failure
   * is.
   *
   * @param missionIds the missions computed again
   */
  public record RelaunchedMissions(Set<MissionId> missionIds) {
    public RelaunchedMissions {
      missionIds = Set.copyOf(missionIds);
    }
  }

  private final Queue<RelaunchedMissions> relaunchedQueue = new ConcurrentLinkedQueue<>();

  /**
   * Publishes the missions a workspace computes again. Can be called from any thread.
   *
   * @param missionIds the missions computed again
   */
  public void publishRelaunchedMissions(Set<MissionId> missionIds) {
    relaunchedQueue.add(new RelaunchedMissions(missionIds));
  }

  /** Poll one set of missions computed again by a workspace; returns null if none. */
  public RelaunchedMissions pollRelaunchedMissions() {
    return relaunchedQueue.poll();
  }

  // -------------------------------------------------------------------------
  // Mission telemetry focus events
  // -------------------------------------------------------------------------

  /**
   * Request to change the telemetry focus.
   *
   * @param missionId the mission to follow, or {@code null} to clear the focus
   */
  public record MissionTelemetryFocusRequest(MissionId missionId) {}

  private final Queue<MissionTelemetryFocusRequest> telemetryFocusQueue =
      new ConcurrentLinkedQueue<>();

  /**
   * Publishes a telemetry focus request. Can be called from any thread.
   *
   * @param missionId the target mission, or {@code null} to clear the focus
   */
  public void publishTelemetryFocus(MissionId missionId) {
    telemetryFocusQueue.add(new MissionTelemetryFocusRequest(missionId));
  }

  /** Poll one telemetry focus request; returns null if none. */
  public MissionTelemetryFocusRequest pollTelemetryFocus() {
    return telemetryFocusQueue.poll();
  }
}
