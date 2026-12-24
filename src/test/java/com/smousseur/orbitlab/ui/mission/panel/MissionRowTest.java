package com.smousseur.orbitlab.ui.mission.panel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.math.ColorRGBA;
import com.jme3.scene.Geometry;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.Panel;
import com.simsilica.lemur.component.QuadBackgroundComponent;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.MissionId;
import com.smousseur.orbitlab.simulation.mission.MissionStatus;
import com.smousseur.orbitlab.simulation.mission.MissionType;
import com.smousseur.orbitlab.simulation.mission.OptimizationType;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.operation.MissionFactory;
import com.smousseur.orbitlab.simulation.mission.progress.MissionProgress;
import com.smousseur.orbitlab.ui.CutName;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.ShownTooltips;
import com.smousseur.orbitlab.ui.SimulatedPointer;
import com.smousseur.orbitlab.ui.form.FormStyles;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** What the icons of a row do, and when the mission leaves them nothing to do. */
class MissionRowTest {

  private static final List<String> DRAWINGS =
      List.of(
          "icon-action-edit-white",
          "mode-fast-white",
          "icon-action-compute-white",
          "icon-action-delete-white");

  private static HeadlessInterface app;

  private final List<String> asked = new ArrayList<>();
  private MissionEntry mission;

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
  void composeAMission() {
    compose(MissionType.LEO, "EARTH_OBS_SAT", 10_000);
  }

  @Test
  void everyIconAsksForItsOwnAction() {
    MissionRow row = row();

    DRAWINGS.forEach(name -> SimulatedPointer.enter(target(row, name)));
    SimulatedPointer.click(target(row, "icon-action-edit-white"));
    SimulatedPointer.click(target(row, "mode-balanced-white"));
    SimulatedPointer.click(target(row, "icon-action-compute-white"));
    SimulatedPointer.click(target(row, "icon-action-delete-white"));

    assertEquals(List.of("edit", "BALANCED", "compute", "delete"), asked);
  }

  @Test
  void showsTheChosenMode() {
    mission.chooseOptimizationType(OptimizationType.PRECISE);

    assertEquals(FormStyles.WARNING, tint(row(), "mode-precise-white"));
  }

  @Test
  void balancedIsGreyOnAMissionItChangesNothingTo() {
    compose(MissionType.GEO, "GEO_SAT", 2_000);
    MissionRow row = row();
    SimulatedPointer.enter(target(row, "mode-fast-white"));

    assertEquals(FormStyles.DISABLED_ICON, tint(row, "mode-balanced-white"));
    assertEquals(FormStyles.TEXT_SECONDARY, tint(row, "mode-precise-white"));
  }

  @Test
  void onlyTheBinTurnsRedUnderThePointer() {
    MissionRow row = row();

    DRAWINGS.forEach(name -> SimulatedPointer.enter(target(row, name)));

    assertEquals(FormStyles.ACCENT_BRIGHT, tint(row, "icon-action-edit-white"));
    assertEquals(FormStyles.ACCENT_BRIGHT, tint(row, "icon-action-compute-white"));
    assertEquals(FormStyles.DANGER, tint(row, "icon-action-delete-white"));
  }

  @Test
  void aComputingMissionCanOnlyBeStopped() {
    mission.mission().setStatus(MissionStatus.COMPUTING);
    MissionRow row = row();

    for (String name :
        List.of("icon-action-edit-white", "mode-fast-white", "icon-action-delete-white")) {
      assertEquals(FormStyles.DISABLED_ICON, tint(row, name), name);
    }
    Spatial stop = target(row, "icon-action-stop-white");
    assertEquals(List.of(row.getNode(), stop), SimulatedPointer.targets(row.getNode()));
    SimulatedPointer.click(stop);
    assertEquals(List.of("stop"), asked);
  }

  /** Neither a dead arrow beside the square, nor a square beside a mission at rest. */
  @Test
  void theSquareStandsWhereComputeWas() {
    float compute = laidOutAt("icon-action-compute-white");
    assertThrows(AssertionError.class, () -> drawing(row(), "icon-action-stop-white"));

    mission.mission().setStatus(MissionStatus.COMPUTING);

    assertEquals(compute, laidOutAt("icon-action-stop-white"));
    assertThrows(AssertionError.class, () -> drawing(row(), "icon-action-compute-white"));
  }

  /** How far from the left edge of the row a drawing stands. */
  private float laidOutAt(String name) {
    MissionRow row = laidOut();
    float x = drawing(row, name).getWorldTranslation().x;
    assertTrue(x > 0, () -> name + " is not laid out");
    return x;
  }

  @Test
  void aMissionWhoseWindowIsSearchedCanOnlyBeDeleted() {
    for (MissionStatus searching : List.of(MissionStatus.CREATING, MissionStatus.UPDATING)) {
      asked.clear();
      mission.mission().setStatus(searching);
      MissionRow row = row();

      for (String name : DRAWINGS.subList(0, 3)) {
        assertEquals(FormStyles.DISABLED_ICON, tint(row, name), () -> searching + ", " + name);
      }
      Spatial bin = target(row, "icon-action-delete-white");
      assertEquals(
          List.of(row.getNode(), bin), SimulatedPointer.targets(row.getNode()), searching::name);
      SimulatedPointer.click(bin);
      assertEquals(List.of("delete"), asked, searching::name);
    }
  }

  @Test
  void aSearchTurnsInGreyWhileItWaitsAndInAmberWhileItRuns() {
    for (MissionStatus searching : List.of(MissionStatus.CREATING, MissionStatus.UPDATING)) {
      mission.mission().setStatus(searching);
      MissionProgress progress = new MissionProgress();
      mission.setProgress(progress);
      MissionRow row = row();

      row.update(0.3f);
      assertEquals(FormStyles.TEXT_LO, spinner(row), searching::name);
      progress.start();
      row.update(0.3f);
      assertEquals(FormStyles.WARNING, spinner(row), searching::name);
      assertTrue(texts(row).contains(searching.name()), () -> "shown: " + texts(row));
    }
  }

  @Test
  void aMissionAtRestHasNoSpinner() {
    assertEquals(List.of(), spinners(row()));
  }

  /** The columns are read as a table: the name ends before the type, with air between them. */
  @Test
  void aLongNameIsCutToItsColumn() {
    compose(CutName.LONG, MissionType.LEO, "EARTH_OBS_SAT", 10_000);
    MissionRow row = laidOut();

    Label name = CutName.in(row.getNode(), CutName.LONG);

    Label type =
        row.getNode().descendantMatches(Label.class).stream()
            .filter(label -> "LEO".equals(label.getText()))
            .findFirst()
            .orElseThrow();
    float gap = type.getWorldTranslation().x - CutName.rightOf(name);
    assertTrue(gap >= 10f, () -> "between the name and the type: " + gap);
    assertEquals(MissionRow.HEIGHT, row.getNode().getSize().y);
  }

  /** Looked for on the whole row, which keeps its highlight and its click under the name. */
  @Test
  void aCutNameIsToldInFullUnderThePointer() {
    compose(CutName.LONG, MissionType.LEO, "EARTH_OBS_SAT", 10_000);
    MissionRow row = laidOut();

    assertEquals(List.of(CutName.LONG), ShownTooltips.saidBy(row.getNode()));
    assertFalse(
        SimulatedPointer.targets(row.getNode()).contains(CutName.in(row.getNode(), CutName.LONG)));
    SimulatedPointer.click(row.getNode());
    assertEquals(List.of("select"), asked);
  }

  @Test
  void aNameThatFitsIsWrittenInFullWithoutTooltip() {
    MissionRow row = laidOut();

    assertTrue(texts(row).contains("Coastal imager"), () -> "shown: " + texts(row));
    assertEquals(List.of(), ShownTooltips.saidBy(row.getNode()));
  }

  private MissionRow laidOut() {
    MissionRow row = row();
    row.getNode().updateLogicalState(0.016f);
    row.getNode().updateGeometricState();
    return row;
  }

  private void compose(MissionType type, String payload, double mass) {
    compose("Coastal imager", type, payload, mass);
  }

  private void compose(String name, MissionType type, String payload, double mass) {
    Map<String, Object> form = new HashMap<>();
    form.put("MISSION_NAME", name);
    form.put("LAUNCH_SITE_NAME", "Kourou - French Guiana");
    form.put("LAUNCH_SITE_LAT", 5.236);
    form.put("LAUNCH_SITE_LONG", -52.769);
    form.put("LAUNCH_SITE_ALT", 14d);
    form.put("LAUNCHER_TYPE", "FALCON_HEAVY");
    form.put("PAYLOAD_TYPE", payload);
    form.put("PAYLOAD_MASS", mass);
    form.put("LEO_PERIGEE_ALT", 400d);
    form.put("LEO_APOGEE_ALT", 400d);
    form.put("GTO_PARKING_ALT", 300d);
    mission = new MissionEntry(MissionFactory.specFromWizardValues(form, type));
  }

  private MissionRow row() {
    return new MissionRow(
        mission, new MissionListView.ColumnLayout(220f, 90f, 130f, 216f), false, new Recorder());
  }

  /** What answers the pointer where a drawing is: the drawing itself, or the cell around it. */
  private static Spatial target(MissionRow row, String name) {
    Spatial drawing = drawing(row, name);
    List<Spatial> targets = SimulatedPointer.targets(row.getNode());
    Spatial target = targets.contains(drawing) ? drawing : drawing.getParent();
    assertTrue(targets.contains(target), name);
    return target;
  }

  private static ColorRGBA tint(MissionRow row, String name) {
    return ((QuadBackgroundComponent) drawing(row, name).getBackground()).getColor();
  }

  private static ColorRGBA spinner(MissionRow row) {
    List<Geometry> spinners = spinners(row);
    assertEquals(1, spinners.size(), "spinners in the row");
    return (ColorRGBA) spinners.getFirst().getMaterial().getParam("Color").getValue();
  }

  private static List<Geometry> spinners(MissionRow row) {
    return row.getNode().descendantMatches(Geometry.class, "spinner");
  }

  private static List<String> texts(MissionRow row) {
    return row.getNode().descendantMatches(Label.class).stream().map(Label::getText).toList();
  }

  private static Panel drawing(MissionRow row, String name) {
    return row.getNode().descendantMatches(Panel.class).stream()
        .filter(
            panel ->
                panel.getBackground() instanceof QuadBackgroundComponent skin
                    && skin.getTexture() != null
                    && name.equals(HeadlessInterface.drawing(skin.getTexture())))
        .findFirst()
        .orElseThrow(() -> new AssertionError("no element is drawn with " + name));
  }

  private final class Recorder implements MissionListView.RowListener {

    @Override
    public void onSelect(MissionId missionId) {
      asked.add("select");
    }

    @Override
    public void onEdit(MissionId missionId) {
      asked.add("edit");
    }

    @Override
    public void onCompute(MissionId missionId) {
      asked.add("compute");
    }

    @Override
    public void onStop(MissionId missionId) {
      asked.add("stop");
    }

    @Override
    public void onSetMode(MissionId missionId, OptimizationType type) {
      asked.add(type.name());
    }

    @Override
    public void onDelete(MissionId missionId) {
      asked.add("delete");
    }
  }
}
