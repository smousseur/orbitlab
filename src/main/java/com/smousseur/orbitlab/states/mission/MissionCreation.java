package com.smousseur.orbitlab.states.mission;

import com.smousseur.orbitlab.app.converters.TimeConverter;
import com.smousseur.orbitlab.engine.events.EventBus;
import com.smousseur.orbitlab.simulation.mission.MissionId;
import com.smousseur.orbitlab.simulation.mission.MissionStatus;
import com.smousseur.orbitlab.simulation.mission.MissionType;
import com.smousseur.orbitlab.simulation.mission.context.MissionContext;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.operation.MissionSpec;
import com.smousseur.orbitlab.simulation.mission.progress.MissionProgress;
import com.smousseur.orbitlab.simulation.mission.window.problem.MissionScheduler;
import com.smousseur.orbitlab.ui.mission.wizard.FormField;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.Executor;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.orekit.time.AbsoluteDate;

/**
 * Turns the values of the wizard into a mission of the session, new or edited.
 *
 * <p>The mission is composed, listed and selected at once, on the render thread. Finding its launch
 * window is the only part that can take long, over a minute for the Moon, so it alone goes to the
 * queue: the mission shows as being created, or updated, until its turn has passed. A mission with
 * no window to search is a draft right away and waits for nobody.
 *
 * <p>The queue is expected to run one search at a time, in the order they were asked.
 */
final class MissionCreation {
  private static final Logger logger = LogManager.getLogger(MissionCreation.class);

  private final MissionContext missions;
  private final WindowSearch search;
  private final Executor queue;
  private final EventBus bus;

  /** What finds the date of a mission, run on the queue. */
  @FunctionalInterface
  interface WindowSearch {

    /**
     * @param entry the mission to date, already composed from {@code values}
     * @param values the values of the wizard
     * @param requested the typed date, taken as the earliest one
     * @return the date to fly at, or why there is none
     */
    MissionScheduler.Schedule search(
        MissionEntry entry, Map<String, Object> values, AbsoluteDate requested);
  }

  /** The values of the wizard once checked, and the launch date read from them. */
  private record Request(String name, Map<String, Object> values, AbsoluteDate launchDate) {}

  /**
   * @param missions the session the missions are added to
   * @param search what finds the date of a mission
   * @param queue what runs the searches
   * @param bus where a mission that could not be created is told
   */
  MissionCreation(MissionContext missions, WindowSearch search, Executor queue, EventBus bus) {
    this.missions = Objects.requireNonNull(missions, "missions");
    this.search = Objects.requireNonNull(search, "search");
    this.queue = Objects.requireNonNull(queue, "queue");
    this.bus = Objects.requireNonNull(bus, "bus");
  }

  /**
   * Adds a mission to the session and selects it. Values that compose nothing create nothing, and
   * no mission is listed to carry the failure: it is told on a card of its own. A date that cannot
   * be read creates nothing either, and is only logged, since the wizard never sends one.
   *
   * @param type the type of the mission
   * @param values the values of the wizard
   */
  void create(MissionType type, Map<String, Object> values) {
    Request request = read(values, null).orElse(null);
    if (request == null) {
      return;
    }
    MissionEntry entry;
    try {
      entry = new MissionEntry(MissionScheduler.unplannedSpec(request.values(), type));
    } catch (RuntimeException e) {
      logger.error("Mission '{}' could not be created", request.name(), e);
      bus.publishNotice(
          new EventBus.Notice(
              "Could not create \"", request.name(), "\"", MissionEntry.describeFailure(e)));
      return;
    }
    // Listed before its search is queued: an idle queue starts at once, and a search skips a
    // mission that is not in the session.
    missions.addMission(entry);
    missions.setSelectedMissionId(entry.id());
    settle(entry, request, MissionStatus.CREATING);
    logger.info("Mission '{}' created [{}]", request.name(), entry.id().shortForm());
  }

  /**
   * Re-specifies a mission of the session and selects it. It keeps its identity, its color and its
   * place in the list; what was computed for it is lost. Values that compose nothing leave it as it
   * was, failed with the reason.
   *
   * <p>The type comes from the mission, never from the values: the wizard locks it. So does the
   * atmosphere, which no field of the wizard shows.
   *
   * @param missionId the mission to update
   * @param values the values of the wizard
   */
  void update(MissionId missionId, Map<String, Object> values) {
    MissionEntry entry = missions.findMission(missionId).orElse(null);
    if (entry == null) {
      logger.warn("Mission update ignored: mission [{}] no longer exists", missionId.shortForm());
      return;
    }
    MissionSpec current = entry.spec().orElse(null);
    if (current == null) {
      logger.warn("Mission update ignored: mission [{}] carries no spec", missionId.shortForm());
      return;
    }
    Request request = read(values, missionId).orElse(null);
    if (request == null) {
      return;
    }
    missions.setSelectedMissionId(missionId);
    try {
      MissionSpec edited =
          MissionScheduler.unplannedSpec(request.values(), current.type())
              .withAtmosphere(current.atmosphere());
      if (!entry.applySpec(edited)) {
        return;
      }
    } catch (RuntimeException e) {
      fail(entry, e);
      return;
    }
    settle(entry, request, MissionStatus.UPDATING);
    logger.info("Mission '{}' updated [{}]", request.name(), missionId.shortForm());
  }

  /** Reads the date, and gives the mission a name no other one of the session has. */
  private Optional<Request> read(Map<String, Object> values, MissionId edited) {
    String requestedName = String.valueOf(values.get(FormField.MISSION_NAME.key()));
    String name = availableName(requestedName, edited);

    Object rawDate = values.get(FormField.LAUNCH_DATE.key());
    AbsoluteDate launchDate = TimeConverter.parseUtcDate(String.valueOf(rawDate)).orElse(null);
    if (launchDate == null) {
      logger.error("Mission '{}' ignored: unusable launch date '{}'", name, rawDate);
      return Optional.empty();
    }
    if (!name.equals(requestedName)) {
      logger.warn("Mission name '{}' is already in use, taking '{}'", requestedName, name);
    }
    Map<String, Object> named = new HashMap<>(values);
    named.put(FormField.MISSION_NAME.key(), name);
    return Optional.of(new Request(name, Map.copyOf(named), launchDate));
  }

  /** Dates the mission as typed, and queues the search of its window when it has one. */
  private void settle(MissionEntry entry, Request request, MissionStatus searching) {
    entry.setScheduledDate(request.launchDate());
    if (!MissionScheduler.hasWindowToSearch(entry.spec().orElseThrow())) {
      entry.mission().setStatus(MissionStatus.DRAFT);
      return;
    }
    MissionProgress progress = new MissionProgress();
    entry.mission().setStatus(searching);
    entry.setProgress(progress);
    queue.execute(() -> findWindow(entry, request, progress));
  }

  private void findWindow(MissionEntry entry, Request request, MissionProgress progress) {
    if (missions.findMission(entry.id()).isEmpty()) {
      logger.info("Mission '{}' is gone, its launch window is not searched", request.name());
      return;
    }
    progress.start();
    try {
      MissionScheduler.Schedule schedule =
          search.search(entry, request.values(), request.launchDate());
      entry.setScheduledDate(schedule.date());
      if (schedule.refused()) {
        fail(entry, schedule.refusal());
      } else {
        entry.mission().setStatus(MissionStatus.DRAFT);
      }
    } catch (RuntimeException e) {
      fail(entry, e);
    } finally {
      // Last: the display reads the progress only while the status says a search is under way, and
      // this volatile write is also what publishes the new status to the render thread.
      entry.setProgress(null);
    }
  }

  private static void fail(MissionEntry entry, RuntimeException error) {
    logger.error(
        "Mission '{}' [{}] could not be prepared",
        entry.mission().getName(),
        entry.id().shortForm(),
        error);
    fail(entry, MissionEntry.describeFailure(error));
  }

  private static void fail(MissionEntry entry, String reason) {
    // Status first: the status is a plain field, and the volatile write of the error publishes
    // both. The other way round, the render thread could show the reason beside a stale status.
    entry.mission().setStatus(MissionStatus.FAILED);
    entry.setLastError(reason);
  }

  /**
   * Returns {@code requested} if no mission carries it, otherwise the first free {@code "requested
   * (n)"} variant. Purely cosmetic: a mission is told apart by its {@link MissionId}.
   *
   * @param edited a mission whose own name does not count as taken, or {@code null}
   */
  private String availableName(String requested, MissionId edited) {
    String candidate = requested;
    for (int suffix = 2; isTaken(candidate, edited); suffix++) {
      candidate = requested + " (" + suffix + ")";
    }
    return candidate;
  }

  private boolean isTaken(String name, MissionId edited) {
    return missions.getMissions().stream()
        .filter(other -> !other.id().equals(edited))
        .anyMatch(other -> other.mission().getName().equals(name));
  }
}
