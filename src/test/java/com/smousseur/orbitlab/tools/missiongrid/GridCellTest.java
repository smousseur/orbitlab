package com.smousseur.orbitlab.tools.missiongrid;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.window.problem.MissionScheduler;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class GridCellTest {

  @BeforeAll
  static void initialize() {
    OrekitService.get().initialize();
  }

  @Test
  void everyMissionOfTheGridHasANameOfItsOwn() {
    Set<String> ids = new HashSet<>();
    GridCell.all().forEach(cell -> ids.add(cell.id()));

    assertEquals(70, GridCell.base().size());
    assertEquals(5, GridCell.capacities().size());
    assertEquals(2, GridCell.realFlights().size());
    assertEquals(14, GridCell.variants().size());
    assertEquals(91, ids.size());
  }

  /**
   * A launcher that no longer lifts what it is sold for, or that strays from the flights it really
   * made, has to show in every grid.
   */
  @Test
  void thePublishedCapacitiesAndTheRealFlightsFlyWithTheBaseGrid() {
    List<GridCell> flown = GridCell.full();

    assertEquals(77, flown.size());
    assertTrue(flown.containsAll(GridCell.base()));
    assertTrue(flown.containsAll(GridCell.capacities()));
    assertTrue(flown.containsAll(GridCell.realFlights()));
  }

  /** The heaviest load says nothing of a launcher that is sent to an easier orbit than its own. */
  @Test
  void aPublishedCapacityIsFlownToTheOrbitItIsPublishedFor() {
    Map<String, Object> station = wizardValues("A64_Kourou_LEO_250km_51.6deg_20t");
    assertEquals(20_000.0, station.get("PAYLOAD_MASS"));
    assertEquals(250.0, station.get("LEO_PERIGEE_ALT"));
    assertEquals(250.0, station.get("LEO_APOGEE_ALT"));
    assertEquals(51.6, station.get("TARGET_INCLINATION"));

    Map<String, Object> sunSynchronous = wizardValues("A64_Kourou_SSO_500km_15.5t");
    assertEquals(15_500.0, sunSynchronous.get("PAYLOAD_MASS"));
    assertEquals(500.0, sunSynchronous.get("LEO_PERIGEE_ALT"));
    assertEquals(97.4, (double) sunSynchronous.get("TARGET_INCLINATION"), 0.05);

    Map<String, Object> dueEast = wizardValues("FH_Canaveral_LEO_200km_63.8t");
    assertEquals(63_800.0, dueEast.get("PAYLOAD_MASS"));
    assertFalse(dueEast.containsKey("TARGET_INCLINATION"));
  }

  /** How high a launcher climbs depends on where it goes and on what it carries. */
  @Test
  void aRealFlightIsFlownWithItsOwnLoadToItsOwnOrbit() {
    Map<String, Object> ariane = wizardValues("A64_Kourou_LEO_VA267");
    assertEquals(20_000.0, ariane.get("PAYLOAD_MASS"));
    assertEquals(465.0, ariane.get("LEO_PERIGEE_ALT"));
    assertEquals(465.0, ariane.get("LEO_APOGEE_ALT"));
    assertEquals(51.9, ariane.get("TARGET_INCLINATION"));

    Map<String, Object> falcon = wizardValues("FH_Canaveral_LEO_Europa_Clipper");
    assertEquals(5_800.0, falcon.get("PAYLOAD_MASS"));
    assertEquals(200.0, falcon.get("LEO_PERIGEE_ALT"));
    assertFalse(falcon.containsKey("TARGET_INCLINATION"));
  }

  /** A key the factory does not find is a mission that would be shown as refused by mistake. */
  @Test
  void theWizardValuesOfEveryMissionAreComplete() {
    List<String> incomplete = new ArrayList<>();
    GridCell.all()
        .forEach(
            cell -> {
              try {
                MissionScheduler.unplannedSpec(cell.wizardValues(), cell.profile().missionType());
              } catch (RuntimeException e) {
                if (String.valueOf(e.getMessage()).startsWith("Missing wizard value")) {
                  incomplete.add(cell.id() + ": " + e.getMessage());
                }
              }
            });

    assertEquals(List.of(), incomplete);
  }

  private static Map<String, Object> wizardValues(String id) {
    return GridCell.full().stream()
        .filter(cell -> cell.id().equals(id))
        .findFirst()
        .orElseThrow()
        .wizardValues();
  }
}
