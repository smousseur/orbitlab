package com.smousseur.orbitlab.ui.mission.detail;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.simsilica.lemur.Label;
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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** The header of the detail screen: the name of the mission gives way, never its status. */
class MissionDetailViewTest {

  private static final float WIDTH = 720f;
  private static final float PAD_X = 32f;

  private static HeadlessInterface app;

  @BeforeAll
  static void mountTheInterface() throws Exception {
    OrekitService.get().initialize();
    app = HeadlessInterface.mount();
  }

  @AfterAll
  static void unmountTheInterface() {
    app.stop(true);
  }

  @ParameterizedTest
  @EnumSource(MissionStatus.class)
  void aLongNameLeavesTheStatusInTheWindow(MissionStatus status) {
    MissionDetailView view = view(CutName.LONG, status);

    Label name = CutName.in(view.getNode(), CutName.LONG);
    Label shownStatus = label(view, "[ " + status.name() + " ]");

    assertTrue(CutName.rightOf(name) < shownStatus.getWorldTranslation().x);
    assertTrue(CutName.rightOf(shownStatus) <= WIDTH - PAD_X, () -> "ends out of the content");
  }

  @Test
  void aCutNameIsToldInFullUnderThePointer() {
    MissionDetailView view = view(CutName.LONG, MissionStatus.DRAFT);

    assertEquals(
        List.of(CutName.LONG), ShownTooltips.saidBy(CutName.in(view.getNode(), CutName.LONG)));
  }

  @Test
  void aNameThatFitsIsWrittenInFullAndLeavesThePointerAlone() {
    MissionDetailView view = view("LEO-001", MissionStatus.DRAFT);

    assertFalse(SimulatedPointer.targets(view.getNode()).contains(label(view, "LEO-001")));
  }

  private static MissionDetailView view(String name, MissionStatus status) {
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
    MissionDetailView view = new MissionDetailView(entry, WIDTH, 460f);
    view.getNode().updateLogicalState(0.016f);
    view.getNode().updateGeometricState();
    return view;
  }

  private static Label label(MissionDetailView view, String text) {
    return view.getNode().descendantMatches(Label.class).stream()
        .filter(label -> text.equals(label.getText()))
        .findFirst()
        .orElseThrow(() -> new AssertionError("nothing reads " + text));
  }
}
