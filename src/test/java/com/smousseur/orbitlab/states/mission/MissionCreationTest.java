package com.smousseur.orbitlab.states.mission;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.smousseur.orbitlab.app.converters.TimeConverter;
import com.smousseur.orbitlab.engine.events.EventBus;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.flight.AtmosphereModel;
import com.smousseur.orbitlab.simulation.mission.MissionStatus;
import com.smousseur.orbitlab.simulation.mission.MissionType;
import com.smousseur.orbitlab.simulation.mission.context.MissionContext;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemeris;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemerisPoint;
import com.smousseur.orbitlab.simulation.mission.ephemeris.TrajectoryArc;
import com.smousseur.orbitlab.simulation.mission.operation.MissionSpec;
import com.smousseur.orbitlab.simulation.mission.progress.MissionProgress;
import com.smousseur.orbitlab.simulation.mission.window.problem.MissionScheduler.Schedule;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.orekit.time.AbsoluteDate;

/**
 * What becomes of a mission between "Create" and the end of the search for its launch window. The
 * search is made up and its queue is run by hand, so that each test chooses when a turn comes.
 */
class MissionCreationTest {

  private static final String TYPED = "2026-12-20 10:00:00";
  private static final String FOUND = "2026-12-23 04:30:00";

  private final MissionContext missions = new MissionContext();
  private final EventBus bus = new EventBus();
  private final Deque<Runnable> queue = new ArrayDeque<>();
  private final List<String> searched = new ArrayList<>();

  private MissionCreation.WindowSearch search =
      (entry, values, requested) -> new Schedule(date(FOUND), null);

  private final MissionCreation creation =
      new MissionCreation(
          missions,
          (entry, values, requested) -> {
            searched.add(entry.mission().getName());
            return search.search(entry, values, requested);
          },
          queue::add,
          bus);

  @BeforeAll
  static void readOrekitData() {
    OrekitService.get().initialize();
  }

  @Test
  void aMissionIsListedAndSelectedBeforeItsWindowIsFound() {
    create("Moon", MissionType.LUNAR_FLYBY);

    MissionEntry moon = mission("Moon");
    assertEquals(MissionStatus.CREATING, moon.mission().getStatus());
    assertEquals(Optional.of(date(TYPED)), moon.getScheduledDate());
    assertEquals(moon.id(), missions.getSelectedMissionId());
  }

  @Test
  void aMissionHasTheTypeItWasAskedWithWhateverIsPickedSince() {
    missions.setSelectedMissionType(MissionType.GEO);

    create("Imager", MissionType.LEO);

    assertEquals(MissionType.LEO, mission("Imager").spec().orElseThrow().type());
  }

  @Test
  void aMissionWithNoWindowToSearchDoesNotWaitBehindTheMoon() {
    create("Moon", MissionType.LUNAR_FLYBY);

    create("Imager", MissionType.LEO);
    create("Relay", MissionType.GEO, Map.of("PAYLOAD_TYPE", "GEO_SAT"));

    assertEquals(1, queue.size());
    for (String name : List.of("Imager", "Relay")) {
      assertEquals(MissionStatus.DRAFT, mission(name).mission().getStatus(), name);
      assertEquals(Optional.of(date(TYPED)), mission(name).getScheduledDate(), name);
    }
  }

  @Test
  void aTargetNodeAndTheMoonHaveAWindowToSearch() {
    create("Node", MissionType.LEO, Map.of("TARGET_RAAN", 120.0));
    create("Flyby", MissionType.LUNAR_FLYBY);
    create("Orbiter", MissionType.LUNAR_ORBIT);

    assertEquals(3, queue.size());
    for (String name : List.of("Node", "Flyby", "Orbiter")) {
      assertEquals(MissionStatus.CREATING, mission(name).mission().getStatus(), name);
    }
  }

  @Test
  void twoMissionsWaitingForTheirWindowDoNotShareAName() {
    create("Twin", MissionType.LUNAR_FLYBY);
    create("Twin", MissionType.LUNAR_FLYBY);

    assertEquals(List.of("Twin", "Twin (2)"), names());
  }

  @Test
  void theWindowFoundReplacesTheTypedDate() {
    create("Moon", MissionType.LUNAR_FLYBY);

    nextTurn();

    MissionEntry moon = mission("Moon");
    assertEquals(MissionStatus.DRAFT, moon.mission().getStatus());
    assertEquals(Optional.of(date(FOUND)), moon.getScheduledDate());
    assertEquals(Optional.empty(), moon.getProgress());
  }

  /** An idle queue may be done with a search before the render thread has gone any further. */
  @Test
  void aSearchMayBeOverBeforeTheClickIs() {
    MissionCreation immediate = new MissionCreation(missions, search, Runnable::run, bus);

    immediate.create(MissionType.LUNAR_FLYBY, form("Moon", Map.of()));
    assertEquals(MissionStatus.DRAFT, mission("Moon").mission().getStatus());
    assertEquals(Optional.of(date(FOUND)), mission("Moon").getScheduledDate());

    immediate.update(mission("Moon").id(), form("Moon", Map.of()));
    assertEquals(MissionStatus.DRAFT, mission("Moon").mission().getStatus());
    assertEquals(Optional.of(date(FOUND)), mission("Moon").getScheduledDate());
  }

  /** No mission is listed to carry the failure, so it is told on a card of its own. */
  @Test
  void aMissionThatCannotBeComposedIsToldAndNotListed() {
    create("Saturn", MissionType.LEO, Map.of("LAUNCHER_TYPE", "SATURN_V"));

    assertEquals(List.of(), names());
    EventBus.Notice notice = bus.pollNotice();
    assertEquals("Could not create \"Saturn\"", notice.before() + notice.name() + notice.after());
    assertEquals("Saturn", notice.name());
    assertTrue(notice.reason().contains("SATURN_V"), notice.reason());
    assertNull(bus.pollNotice());
  }

  @Test
  void aMissionWithoutAWindowFailsWithTheReasonAndKeepsItsDate() {
    search = (entry, values, requested) -> new Schedule(requested, "the Moon is out of reach");
    create("Moon", MissionType.LUNAR_FLYBY);

    nextTurn();

    MissionEntry moon = mission("Moon");
    assertEquals(MissionStatus.FAILED, moon.mission().getStatus());
    assertEquals(Optional.of("the Moon is out of reach"), moon.getLastError());
    assertEquals(Optional.of(date(TYPED)), moon.getScheduledDate());
    assertEquals(Optional.empty(), moon.getProgress());
  }

  @Test
  void anErrorNobodyPlannedForFailsTheMissionAndNotTheQueue() {
    create("Broken", MissionType.LUNAR_FLYBY);
    create("Next", MissionType.LUNAR_FLYBY);
    MissionCreation.WindowSearch working = search;

    search =
        (entry, values, requested) -> {
          throw new IllegalStateException("no ephemeris for that day");
        };
    nextTurn();
    search = working;
    nextTurn();

    MissionEntry broken = mission("Broken");
    assertEquals(MissionStatus.FAILED, broken.mission().getStatus());
    assertEquals(Optional.of("no ephemeris for that day"), broken.getLastError());
    assertEquals(Optional.empty(), broken.getProgress());
    assertEquals(MissionStatus.DRAFT, mission("Next").mission().getStatus());
  }

  @Test
  void searchesAreServedInTheOrderTheyWereAsked() {
    create("First", MissionType.LUNAR_FLYBY);
    create("Second", MissionType.LEO, Map.of("TARGET_RAAN", 120.0));
    create("Third", MissionType.LUNAR_ORBIT);

    everyTurn();

    assertEquals(List.of("First", "Second", "Third"), searched);
  }

  @Test
  void aSearchWaitsForItsTurnThenRuns() {
    List<MissionProgress.State> during = new ArrayList<>();
    search =
        (entry, values, requested) -> {
          during.add(state("First"));
          during.add(state("Second"));
          return new Schedule(requested, null);
        };
    create("First", MissionType.LUNAR_FLYBY);
    create("Second", MissionType.LUNAR_FLYBY);

    nextTurn();

    assertEquals(List.of(MissionProgress.State.RUNNING, MissionProgress.State.QUEUED), during);
  }

  @Test
  void aMissionDeletedBeforeItsTurnIsNotSearched() {
    create("First", MissionType.LUNAR_FLYBY);
    create("Second", MissionType.LUNAR_FLYBY);
    create("Third", MissionType.LUNAR_FLYBY);
    missions.removeMission(mission("Second").id());

    everyTurn();

    assertEquals(List.of("First", "Third"), searched);
    assertEquals(List.of("First", "Third"), names());
  }

  @Test
  void aMissionDeletedDuringItsSearchDoesNotComeBack() {
    create("First", MissionType.LUNAR_FLYBY);
    create("Second", MissionType.LUNAR_FLYBY);
    MissionCreation.WindowSearch working = search;
    search =
        (entry, values, requested) -> {
          missions.removeMission(entry.id());
          return new Schedule(requested, null);
        };

    nextTurn();
    search = working;
    nextTurn();

    assertEquals(List.of("Second"), names());
    assertEquals(MissionStatus.DRAFT, mission("Second").mission().getStatus());
  }

  @Test
  void aSessionEmptiedDuringASearchStaysEmpty() {
    create("First", MissionType.LUNAR_FLYBY);
    create("Second", MissionType.LUNAR_FLYBY);
    List.copyOf(missions.getMissions()).forEach(entry -> missions.removeMission(entry.id()));

    everyTurn();

    assertEquals(List.of(), names());
    assertEquals(List.of(), searched);
  }

  @Test
  void valuesThatComposeNothingCreateNothing() {
    create("Unknown", MissionType.LEO, Map.of("LAUNCHER_TYPE", "SATURN_V"));
    create("Undated", MissionType.LEO, Map.of("LAUNCH_DATE", "some day"));

    assertEquals(List.of(), names());
  }

  @Test
  void anUpdateIsAppliedAndSelectedBeforeItsWindowIsFound() {
    create("Moon", MissionType.LUNAR_FLYBY);
    create("Imager", MissionType.LEO);
    MissionEntry imager = computed("Imager");
    missions.setSelectedMissionId(null);

    creation.update(
        imager.id(),
        form("Mapper", Map.of("TARGET_RAAN", 120.0, "LAUNCH_DATE", "2026-12-21 08:00:00")));

    assertEquals("Mapper", imager.mission().getName());
    assertEquals(MissionStatus.UPDATING, imager.mission().getStatus());
    assertEquals(Optional.of(date("2026-12-21 08:00:00")), imager.getScheduledDate());
    assertEquals(Optional.empty(), imager.getEphemeris());
    assertEquals(MissionProgress.State.QUEUED, state("Mapper"));
    assertEquals(imager.id(), missions.getSelectedMissionId());

    everyTurn();

    assertEquals(MissionStatus.DRAFT, imager.mission().getStatus());
    assertEquals(Optional.of(date(FOUND)), imager.getScheduledDate());
  }

  @Test
  void anUpdateWithNoWindowToSearchIsADraftAtOnce() {
    create("Imager", MissionType.LEO);
    MissionEntry imager = mission("Imager");

    creation.update(imager.id(), form("Imager", Map.of("LAUNCH_DATE", "2026-12-21 08:00:00")));

    assertTrue(queue.isEmpty());
    assertEquals("Imager", imager.mission().getName(), "its own name is not taken");
    assertEquals(MissionStatus.DRAFT, imager.mission().getStatus());
    assertEquals(Optional.of(date("2026-12-21 08:00:00")), imager.getScheduledDate());
  }

  /** The wizard has no field for the air a mission flies in, so its values cannot carry it. */
  @Test
  void anUpdateKeepsTheAtmosphereOfTheMission() {
    create("Imager", MissionType.LEO);
    MissionEntry imager = mission("Imager");
    imager.applySpec(imager.spec().orElseThrow().withAtmosphere(AtmosphereModel.NONE));

    creation.update(imager.id(), form("Mapper", Map.of()));

    MissionSpec updated = imager.spec().orElseThrow();
    assertEquals("Mapper", updated.name());
    assertEquals(AtmosphereModel.NONE, updated.atmosphere());
  }

  @Test
  void anUpdateThatComposesNothingFailsWithTheReason() {
    create("Imager", MissionType.LEO);
    MissionEntry imager = mission("Imager");

    creation.update(imager.id(), form("Imager", Map.of("LAUNCHER_TYPE", "SATURN_V")));

    assertEquals(MissionStatus.FAILED, imager.mission().getStatus());
    assertTrue(imager.getLastError().orElse("").contains("SATURN_V"), imager.getLastError()::get);
  }

  private void create(String name, MissionType type) {
    create(name, type, Map.of());
  }

  private void create(String name, MissionType type, Map<String, Object> more) {
    creation.create(type, form(name, more));
  }

  private static Map<String, Object> form(String name, Map<String, Object> more) {
    Map<String, Object> form = new HashMap<>();
    form.put("MISSION_NAME", name);
    form.put("LAUNCH_SITE_NAME", "Cape Canaveral");
    form.put("LAUNCH_SITE_LAT", 28.5);
    form.put("LAUNCH_SITE_LONG", -80.6);
    form.put("LAUNCH_SITE_ALT", 0.0);
    form.put("LAUNCHER_TYPE", "FALCON_HEAVY");
    form.put("PAYLOAD_TYPE", "LUNAR_ORBITER");
    form.put("PAYLOAD_MASS", 2_000.0);
    form.put("LEO_PERIGEE_ALT", 400.0);
    form.put("LEO_APOGEE_ALT", 400.0);
    form.put("GTO_PARKING_ALT", 400.0);
    form.put("LUNAR_PERILUNE_ALT", 200.0);
    form.put("LUNAR_ORBIT_ALT", 100.0);
    form.put("LAUNCH_DATE", TYPED);
    form.putAll(more);
    return form;
  }

  private MissionEntry computed(String name) {
    MissionEntry entry = mission(name);
    entry.setEphemeris(new MissionEphemeris(List.of(point(0.0), point(60.0))));
    entry.mission().setStatus(MissionStatus.READY);
    return entry;
  }

  private static MissionEphemerisPoint point(double seconds) {
    return new MissionEphemerisPoint(
        date(TYPED).shiftedBy(seconds),
        new Vector3D(6_778_137.0, 7_600.0 * seconds, 0.0),
        new Vector3D(0.0, 7_600.0, 0.0),
        "Coasting",
        false,
        10_000.0,
        400_000.0,
        TrajectoryArc.earth());
  }

  private void nextTurn() {
    queue.remove().run();
  }

  private void everyTurn() {
    while (!queue.isEmpty()) {
      nextTurn();
    }
  }

  private MissionProgress.State state(String name) {
    return mission(name).getProgress().orElseThrow().state();
  }

  private MissionEntry mission(String name) {
    return missions.getMissions().stream()
        .filter(entry -> name.equals(entry.mission().getName()))
        .findFirst()
        .orElseThrow(() -> new AssertionError(name + " is not among " + names()));
  }

  private List<String> names() {
    return missions.getMissions().stream().map(entry -> entry.mission().getName()).toList();
  }

  private static AbsoluteDate date(String text) {
    return TimeConverter.parseUtcDate(text).orElseThrow();
  }
}
