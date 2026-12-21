package com.smousseur.orbitlab.engine.events;

import com.smousseur.orbitlab.simulation.mission.MissionId;
import com.smousseur.orbitlab.simulation.mission.MissionType;
import java.util.Map;
import java.util.Objects;
import java.util.Queue;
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

  public void publishOpenMissionDisplay(UiNavigationEvent.OpenMissionDisplay display) {
    openMissionDisplay.add(display);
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
          UiNavigationEvent.OpenMissionDisplay,
          UiNavigationEvent.OpenMissionManagement,
          UiNavigationEvent.OpenMissionWizard,
          UiNavigationEvent.OpenScenarioBrowser,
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
     * Request to open the scenario browser, in one of its two modes.
     *
     * <p>The mode travels with the event rather than being asked of the window afterwards: the two
     * menu entries are the only thing that decides it, and the window is built and destroyed on
     * each opening.
     *
     * @param mode whether the browser opens to read a scenario or to write one
     */
    record OpenScenarioBrowser(ScenarioBrowserMode mode) implements UiNavigationEvent {
      public OpenScenarioBrowser {
        Objects.requireNonNull(mode, "mode");
      }
    }

    record OpenMissionDisplay() implements UiNavigationEvent {}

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
  }

  private final Queue<UiNavigationEvent.OpenMissionWizard> openWizardQueue =
      new ConcurrentLinkedQueue<>();
  private final Queue<UiNavigationEvent.CreateMission> createMissionQueue =
      new ConcurrentLinkedQueue<>();
  private final Queue<UiNavigationEvent.UpdateMission> updateMissionQueue =
      new ConcurrentLinkedQueue<>();
  private final Queue<UiNavigationEvent.OpenMissionManagement> openManagementQueue =
      new ConcurrentLinkedQueue<>();
  private final Queue<UiNavigationEvent.OpenScenarioBrowser> openScenarioQueue =
      new ConcurrentLinkedQueue<>();
  private final Queue<UiNavigationEvent.OpenMissionDisplay> openMissionDisplay =
      new ConcurrentLinkedQueue<>();
  private final Queue<UiNavigationEvent.WatchMission> watchMissionQueue =
      new ConcurrentLinkedQueue<>();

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
      case UiNavigationEvent.OpenScenarioBrowser s -> openScenarioQueue.add(s);
      case UiNavigationEvent.OpenMissionDisplay d -> openMissionDisplay.add(d);
      case UiNavigationEvent.WatchMission w -> watchMissionQueue.add(w);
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

  /** Poll one open-scenario-browser request; returns null if none. */
  public UiNavigationEvent.OpenScenarioBrowser pollOpenScenarioBrowser() {
    return openScenarioQueue.poll();
  }

  public UiNavigationEvent.OpenMissionDisplay pollOpenMissionDisplay() {
    return openMissionDisplay.poll();
  }

  /** Poll one watch-mission request; returns null if none. */
  public UiNavigationEvent.WatchMission pollWatchMission() {
    return watchMissionQueue.poll();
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
