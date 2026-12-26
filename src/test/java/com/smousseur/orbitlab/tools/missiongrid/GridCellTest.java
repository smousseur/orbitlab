package com.smousseur.orbitlab.tools.missiongrid;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.OptimizationType;
import com.smousseur.orbitlab.simulation.mission.window.problem.MissionScheduler;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class GridCellTest {

  @BeforeAll
  static void initialize() {
    OrekitService.get().initialize();
  }

  @Test
  void theGridHoldsSeventyMissionsAndEighteenVariantsUnderDistinctNames() {
    Set<String> ids = new HashSet<>();
    everyCell().forEach(cell -> ids.add(cell.id()));

    assertEquals(70, GridCell.base().size());
    assertEquals(18, GridCell.variants().size());
    assertEquals(88, ids.size());
  }

  @Test
  void theBaseGridIsFlownInFastOnly() {
    assertTrue(GridCell.base().stream().allMatch(cell -> cell.mode() == OptimizationType.FAST));
  }

  /** A key the factory does not find is a mission that would be shown as refused by mistake. */
  @Test
  void theWizardValuesOfEveryMissionAreComplete() {
    List<String> incomplete = new ArrayList<>();
    everyCell()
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

  private static Stream<GridCell> everyCell() {
    return Stream.concat(GridCell.base().stream(), GridCell.variants().stream());
  }
}
