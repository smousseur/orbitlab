package com.smousseur.orbitlab.ui.telemetry;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.scene.Node;
import com.simsilica.lemur.Button;
import com.simsilica.lemur.Label;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.FollowedObject;
import com.smousseur.orbitlab.simulation.mission.Mission;
import com.smousseur.orbitlab.simulation.mission.MissionId;
import com.smousseur.orbitlab.simulation.mission.MissionType;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemeris;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemerisPoint;
import com.smousseur.orbitlab.simulation.mission.ephemeris.TrajectoryArc;
import com.smousseur.orbitlab.simulation.mission.operation.MissionFactory;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.stage.StageRole;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.SimulatedPointer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.DoubleStream;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.orekit.time.AbsoluteDate;

/** Under the title, the telemetry says whose figures these are, then the phase of the flight. */
class TelemetryWidgetTest {

  private static final String NAME = "Geostationary relay";

  /** The longest phase a mission of the product goes through. */
  private static final String PHASE = "Lunar orbit insertion";

  /** What the window leaves its texts, between its two margins. */
  private static final float ROOM = 208f;

  private static HeadlessInterface app;

  private final List<MissionId> returned = new ArrayList<>();
  private Node gui;
  private Node layer;
  private TelemetryWidget widget;
  private MissionEntry entry;
  private double altitude = 400_000.0;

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
  void openTheWindow() {
    gui = new Node("gui");
    ApplicationContext context =
        new ApplicationContext((bucket, model) -> {}, new Node("root"), gui);
    layer = context.guiGraph().getTelemetryNode();
    widget = new TelemetryWidget(context, returned::add, () -> {});
    entry = mission(NAME);
  }

  @Test
  void thePhaseStandsUnderTheNameOfTheMission() {
    follow(new FollowedObject.Primary(entry.id()));

    Label name = text(NAME);
    Label phase = text(PHASE.toUpperCase(Locale.ROOT));
    assertTrue(top(phase) >= top(name) + name.getSize().y, "both are on one line");
    assertFits(name);
    assertFits(phase);
  }

  /** The way back and the piece are on one line, which the cross no longer shortens. */
  @Test
  void aPieceIsNamedInFullBesideTheWayBack() {
    follow(new FollowedObject.Debris(entry.id(), StageRole.UPPER, 1));

    Label back = text("< " + NAME);
    Label piece = text("Upper stage");
    assertEquals(top(back), top(piece), 0.01f);
    assertFits(piece);
  }

  @Test
  void theWayBackReturnsToTheMission() {
    follow(new FollowedObject.Debris(entry.id(), StageRole.UPPER, 1));

    SimulatedPointer.click(text("< " + NAME));

    assertEquals(List.of(entry.id()), returned);
  }

  @Test
  void aNameTooLongIsCutAndThePieceIsNot() {
    entry = mission("Sun-synchronous observation demonstrator of the northern coasts");
    follow(new FollowedObject.Debris(entry.id(), StageRole.UPPER, 1));

    Button back = layer.descendantMatches(Button.class).getFirst();
    assertTrue(back.getText().startsWith("< Sun-"), back.getText());
    assertTrue(back.getText().endsWith("..."), back.getText());
    assertFits(text("Upper stage"));
  }

  @Test
  void anAltitudeAsFarAsTheMoonStopsBeforeTheSpeed() {
    altitude = 999_999_900.0;
    follow(new FollowedObject.Primary(entry.id()));

    Label unit = text("km");
    float end = unit.getWorldTranslation().x + unit.getFont().getLineWidth(unit.getText());
    assertEquals("999999.9", layer.descendantMatches(Label.class).get(indexOf(unit) - 1).getText());
    assertTrue(end < text("VEL").getWorldTranslation().x, "the altitude ends at " + end);
    assertFits(text("m/s"));
  }

  private int indexOf(Label label) {
    return layer.descendantMatches(Label.class).indexOf(label);
  }

  private void follow(FollowedObject object) {
    Mission mission = entry.mission();
    AbsoluteDate start = AbsoluteDate.J2000_EPOCH;
    mission.setInitialDate(start);
    MissionEphemeris flight =
        new MissionEphemeris(
            DoubleStream.of(0, 60).mapToObj(t -> point(start.shiftedBy(t))).toList());
    widget.updateFromEphemeris(flight, start.shiftedBy(30), mission, object);
    gui.updateLogicalState(0.016f);
    gui.updateGeometricState();
  }

  private MissionEphemerisPoint point(AbsoluteDate date) {
    return new MissionEphemerisPoint(
        date,
        new Vector3D(6_778_137.0, 0.0, 0.0),
        new Vector3D(0.0, 7_600.0, 0.0),
        PHASE,
        false,
        10_000.0,
        altitude,
        TrajectoryArc.earth());
  }

  private static MissionEntry mission(String name) {
    Map<String, Object> form =
        Map.of(
            "MISSION_NAME", name,
            "LAUNCH_SITE_NAME", "Kourou - French Guiana",
            "LAUNCH_SITE_LAT", 5.236,
            "LAUNCH_SITE_LONG", -52.769,
            "LAUNCH_SITE_ALT", 14d,
            "LAUNCHER_TYPE", "FALCON_HEAVY",
            "PAYLOAD_TYPE", "EARTH_OBS_SAT",
            "PAYLOAD_MASS", 10_000d,
            "LEO_PERIGEE_ALT", 400d,
            "LEO_APOGEE_ALT", 400d);
    return new MissionEntry(MissionFactory.specFromWizardValues(form, MissionType.LEO));
  }

  private Label text(String wanted) {
    return layer.descendantMatches(Label.class).stream()
        .filter(label -> wanted.equals(label.getText()))
        .findFirst()
        .orElseThrow(() -> new AssertionError("no text reads " + wanted));
  }

  private void assertFits(Label label) {
    float start = label.getWorldTranslation().x - text("TELEMETRY").getWorldTranslation().x;
    float end = start + label.getFont().getLineWidth(label.getText());
    assertTrue(start >= 0f && end <= ROOM, label.getText() + " runs from " + start + " to " + end);
  }

  private static float top(Label label) {
    return -label.getWorldTranslation().y;
  }
}
