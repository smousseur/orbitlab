package com.smousseur.orbitlab.ui.mission.display;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.scene.Node;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.Panel;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.MissionStatus;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.operation.MissionSpec;
import com.smousseur.orbitlab.simulation.mission.vehicle.LaunchConfiguration;
import com.smousseur.orbitlab.simulation.mission.vehicle.Spacecraft;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Launchers;
import com.smousseur.orbitlab.ui.CutName;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.ShownTooltips;
import com.smousseur.orbitlab.ui.SimulatedPointer;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The MISSIONS panel says why it is empty, and offers to hide nothing while it is. */
class MissionDisplayPanelWidgetTest {

  private static final String EMPTY = "No computed mission yet";

  private static HeadlessInterface app;

  private ApplicationContext context;
  private MissionDisplayPanelWidget panel;
  private final Node screen = new Node("screen");

  @BeforeAll
  static void mountTheInterface() throws Exception {
    OrekitService.get().initialize();
    app = HeadlessInterface.mount();
  }

  @AfterAll
  static void unmountTheInterface() {
    app.stop(true);
  }

  @BeforeEach
  void openThePanel() {
    context = new ApplicationContext((bucket, model) -> {}, new Node("root"), new Node("gui"));
    panel = new MissionDisplayPanelWidget(context);
    panel.attachTo(screen);
  }

  @Test
  void anEmptyPanelSaysSoWithoutHideAll() {
    panel.update();

    assertTrue(texts().contains(EMPTY), texts()::toString);
    assertFalse(texts().contains("Hide all"), texts()::toString);
  }

  /** The panel lists the missions ready to be shown: one still computing or failed is not one. */
  @Test
  void aPanelWithNoReadyMissionIsEmpty() {
    context.missionContext().addMission(mission("LEO-001", MissionStatus.FAILED));
    context.missionContext().addMission(mission("LEO-002", MissionStatus.COMPUTING));

    panel.update();

    assertTrue(texts().contains(EMPTY), texts()::toString);
    assertFalse(texts().contains("Hide all"), texts()::toString);
  }

  @Test
  void aReadyMissionTakesThePlaceOfTheSentence() {
    panel.update();
    context.missionContext().addMission(mission("LEO-001", MissionStatus.READY));

    panel.update();

    assertFalse(texts().contains(EMPTY), texts()::toString);
    assertTrue(texts().contains("LEO-001"), texts()::toString);
    assertTrue(texts().contains("Hide all"), texts()::toString);
  }

  /** Hidden, they are still there to be shown again: the panel is not empty. */
  @Test
  void readyMissionsAllHiddenKeepTheFooter() {
    MissionEntry hidden = mission("LEO-001", MissionStatus.READY);
    hidden.setVisible(false);
    context.missionContext().addMission(hidden);

    panel.update();

    assertFalse(texts().contains(EMPTY), texts()::toString);
    assertTrue(texts().contains("Hide all"), texts()::toString);
  }

  @Test
  void theSentenceComesBackWhenTheLastReadyMissionLeaves() {
    MissionEntry ready = mission("LEO-001", MissionStatus.READY);
    context.missionContext().addMission(ready);
    panel.update();

    context.missionContext().removeMission(ready.id());
    panel.update();

    assertTrue(texts().contains(EMPTY), texts()::toString);
    assertFalse(texts().contains("Hide all"), texts()::toString);
  }

  /** The row is drawn narrower than the window, and its highlight narrower than the row. */
  @Test
  void aLongNameIsCutInsideTheHighlightOfItsRow() {
    context.missionContext().addMission(mission(CutName.LONG, MissionStatus.READY));
    layOut();

    Label name = CutName.in(screen, CutName.LONG);

    Panel row = rowOf(name);
    assertTrue(
        CutName.rightOf(name) < highlightEnd(row),
        () -> "the name ends at " + CutName.rightOf(name) + ", the row at " + highlightEnd(row));
    assertEquals(DisplayRow.HEIGHT, row.getSize().y);
  }

  @Test
  void aCutNameIsToldInFullUnderThePointer() {
    context.missionContext().addMission(mission(CutName.LONG, MissionStatus.READY));
    layOut();

    Panel row = rowOf(CutName.in(screen, CutName.LONG));

    assertEquals(List.of(CutName.LONG), ShownTooltips.saidBy(row));
  }

  @Test
  void aNameThatFitsLeavesThePointerAlone() {
    context.missionContext().addMission(mission("LEO-001", MissionStatus.READY));
    layOut();

    Label name =
        screen.descendantMatches(Label.class).stream()
            .filter(label -> "LEO-001".equals(label.getText()))
            .findFirst()
            .orElseThrow();

    assertFalse(SimulatedPointer.targets(screen).contains(rowOf(name)));
  }

  private void layOut() {
    panel.update();
    screen.updateLogicalState(0.016f);
    screen.updateGeometricState();
  }

  /** The name stands over the name of the body, and the two of them in the row. */
  private static Panel rowOf(Label name) {
    return (Panel) name.getParent().getParent();
  }

  /** The padding of a row is outside of its background. */
  private static float highlightEnd(Panel row) {
    return row.getWorldTranslation().x + row.getSize().x - DisplayRow.RIGHT_PAD;
  }

  private List<String> texts() {
    return screen.descendantMatches(Label.class).stream().map(Label::getText).toList();
  }

  private static MissionEntry mission(String name, MissionStatus status) {
    MissionEntry entry =
        new MissionEntry(
            MissionSpec.EarthOrbit.dueEast(
                name,
                LaunchConfiguration.fullyLoaded(Launchers.FALCON_HEAVY, Spacecraft.LEGACY),
                400_000.0,
                400_000.0,
                "Kourou",
                5.23,
                -52.77,
                0.0,
                null));
    entry.mission().setStatus(status);
    return entry;
  }
}
