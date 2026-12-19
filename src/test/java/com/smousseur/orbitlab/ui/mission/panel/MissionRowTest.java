package com.smousseur.orbitlab.ui.mission.panel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.math.ColorRGBA;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.Panel;
import com.simsilica.lemur.component.QuadBackgroundComponent;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.MissionId;
import com.smousseur.orbitlab.simulation.mission.MissionStatus;
import com.smousseur.orbitlab.simulation.mission.MissionType;
import com.smousseur.orbitlab.simulation.mission.OptimizationType;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.operation.MissionFactory;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.SimulatedPointer;
import com.smousseur.orbitlab.ui.form.FormStyles;
import java.util.ArrayList;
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
    Map<String, Object> form =
        Map.of(
            "MISSION_NAME", "Coastal imager",
            "LAUNCH_SITE_NAME", "Kourou - French Guiana",
            "LAUNCH_SITE_LAT", 5.236,
            "LAUNCH_SITE_LONG", -52.769,
            "LAUNCH_SITE_ALT", 14d,
            "LAUNCHER_TYPE", "FALCON_HEAVY",
            "PAYLOAD_TYPE", "EARTH_OBS_SAT",
            "PAYLOAD_MASS", 10_000d,
            "LEO_PERIGEE_ALT", 400d,
            "LEO_APOGEE_ALT", 400d);
    mission = new MissionEntry(MissionFactory.specFromWizardValues(form, MissionType.LEO));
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
  void onlyTheBinTurnsRedUnderThePointer() {
    MissionRow row = row();

    DRAWINGS.forEach(name -> SimulatedPointer.enter(target(row, name)));

    assertEquals(FormStyles.ACCENT_BRIGHT, tint(row, "icon-action-edit-white"));
    assertEquals(FormStyles.ACCENT_BRIGHT, tint(row, "icon-action-compute-white"));
    assertEquals(FormStyles.DANGER, tint(row, "icon-action-delete-white"));
  }

  @Test
  void aBusyMissionLeavesEveryIconInert() {
    for (MissionStatus busy :
        List.of(MissionStatus.COMPUTING, MissionStatus.CREATING, MissionStatus.UPDATING)) {
      mission.mission().setStatus(busy);
      MissionRow row = row();

      for (String name : DRAWINGS) {
        assertEquals(FormStyles.DISABLED_ICON, tint(row, name), () -> busy + ", " + name);
      }
      assertEquals(List.of(row.getNode()), SimulatedPointer.targets(row.getNode()), busy::name);
    }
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
    public void onSetMode(MissionId missionId, OptimizationType type) {
      asked.add(type.name());
    }

    @Override
    public void onDelete(MissionId missionId) {
      asked.add("delete");
    }
  }
}
