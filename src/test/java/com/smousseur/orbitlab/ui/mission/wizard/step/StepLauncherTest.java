package com.smousseur.orbitlab.ui.mission.wizard.step;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.simsilica.lemur.Label;
import com.simsilica.lemur.Panel;
import com.simsilica.lemur.TextField;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Payloads;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.PayloadModel;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.SimulatedPointer;
import com.smousseur.orbitlab.ui.form.FormStyles;
import com.smousseur.orbitlab.ui.mission.wizard.FormField;
import com.smousseur.orbitlab.ui.mission.wizard.MissionProfile;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Which mass the launcher step takes, what its deorbit switch publishes, and where things stand.
 */
class StepLauncherTest {

  private static final String MASS_REFUSAL = "expected: more than 0 kg";
  private static final String DEORBIT = "Deorbit at end of mission";

  /** What the window leaves to a step: its content pane, less the insets above and below. */
  private static final float ROOM = FormStyles.CONTENT_HEIGHT - 28f - 16f;

  private static HeadlessInterface app;

  private StepLauncher step;
  private TextField mass;

  @BeforeAll
  static void mountTheInterface() throws Exception {
    app = HeadlessInterface.mount();
  }

  @AfterAll
  static void unmountTheInterface() {
    app.stop(true);
  }

  @BeforeEach
  void openTheStep() {
    step = new StepLauncher(MissionProfile.LEO);
    mass = step.getNode().descendantMatches(TextField.class).getFirst();
  }

  @Test
  void theMassItOpensOnCanBeUsed() {
    assertEquals("10000", mass.getText());
    assertEquals(List.of(), step.validate());
    assertEquals(10_000d, step.getValues().get(FormField.PAYLOAD_MASS.key()));
  }

  @ParameterizedTest
  @ValueSource(strings = {"0.1", "10000", " 750 "})
  void takesAnyMassAboveZero(String text) {
    mass.setText(text);

    assertEquals(List.of(), step.validate());
    assertEquals(
        Double.parseDouble(text.trim()), step.getValues().get(FormField.PAYLOAD_MASS.key()));
  }

  @ParameterizedTest
  @ValueSource(strings = {"0", "-1", "heavy", "", "10,5", "NaN"})
  void refusesAnyOtherMassAndMarksIt(String text) {
    mass.setText(text);

    assertEquals(List.of(MASS_REFUSAL), step.validate());

    assertEquals(FormStyles.DANGER, mass.getColor());
    assertEquals(FormStyles.DANGER, label(MASS_REFUSAL).getColor());
  }

  @ParameterizedTest
  @CsvSource({"1500.5, 1500.5", "0.4, 0.4", "8000.0, 8000", "0.0001, 0.0001"})
  void opensOnTheMassOfTheMissionWithAllItsDecimals(double kilograms, String shown) {
    step.applyValues(Map.of(FormField.PAYLOAD_MASS.key(), kilograms));

    assertEquals(shown, mass.getText());
    assertEquals(kilograms, step.getValues().get(FormField.PAYLOAD_MASS.key()));
  }

  @Test
  void rewritesTheMassAndTakesItsMarkOffWhenAPayloadIsPicked() {
    mass.setText("heavy");
    step.validate();

    pickPayload("GEO communications satellite");

    assertEquals("2000", mass.getText());
    assertEquals(FormStyles.TEXT_PRIMARY, mass.getColor());
    assertEquals(List.of(), step.validate());
  }

  @ParameterizedTest
  @CsvSource({
    "LEO, EARTH_OBS_SAT GEO_SAT",
    "POLAR, EARTH_OBS_SAT GEO_SAT",
    "SSO, EARTH_OBS_SAT GEO_SAT",
    "MEO, GEO_SAT",
    "GEO, GEO_SAT",
    "LUNAR, LUNAR_PROBE LUNAR_ORBITER",
    "LUNAR_ORBIT, LUNAR_ORBITER"
  })
  void offersThePayloadsThatFlyTheCard(MissionProfile card, String payloads) {
    step.setProfile(card);

    assertEquals(List.of(payloads.split(" ")), offered());
  }

  @Test
  void replacesAPayloadTheCardCannotFlyAndPutsItBackWithItsMass() {
    mass.setText("9000");

    step.setProfile(MissionProfile.MEO);
    assertEquals("GEO_SAT", payload());
    assertEquals("2000", mass.getText());

    step.setProfile(MissionProfile.LEO);
    assertEquals("EARTH_OBS_SAT", payload());
    assertEquals("9000", mass.getText());
  }

  @Test
  void keepsThePayloadPickedByHandOnEveryCardItFlies() {
    pickPayload("GEO communications satellite");
    mass.setText("1500");

    step.setProfile(MissionProfile.GEO);
    step.setProfile(MissionProfile.LEO);

    assertEquals("GEO_SAT", payload());
    assertEquals("1500", mass.getText());
  }

  /** At 90 kg the station-keeping tank of the observation satellite is enough for a high orbit. */
  @Test
  void offersThePayloadOfAReopenedMissionOnItsOwnCardOnly() {
    step.setProfile(MissionProfile.MEO);

    step.applyValues(
        Map.of(FormField.PAYLOAD_TYPE.key(), "EARTH_OBS_SAT", FormField.PAYLOAD_MASS.key(), 90.0));
    assertEquals("EARTH_OBS_SAT", payload());
    assertEquals(List.of("EARTH_OBS_SAT", "GEO_SAT"), offered());

    step.setProfile(MissionProfile.GEO);
    assertEquals("GEO_SAT", payload());
    assertEquals(List.of("GEO_SAT"), offered());

    step.setProfile(MissionProfile.MEO);
    assertEquals("EARTH_OBS_SAT", payload());
    assertEquals("90", mass.getText());
  }

  @Test
  void publishesTheDeorbitOnlyWhileItsSwitchIsOn() {
    assertFalse(publishesDeorbit());

    SimulatedPointer.click(deorbitSwitch());
    assertEquals(Boolean.TRUE, step.getValues().get(FormField.DEORBIT.key()));

    SimulatedPointer.click(deorbitSwitch());
    assertFalse(publishesDeorbit());
  }

  @Test
  void keepsTheSwitchAsItWasThroughAProfileThatDoesNotOfferIt() {
    SimulatedPointer.click(deorbitSwitch());

    step.setProfile(MissionProfile.GEO);
    assertFalse(shows(DEORBIT));
    assertFalse(publishesDeorbit());

    step.setProfile(MissionProfile.LEO);
    assertTrue(shows(DEORBIT));
    assertTrue(publishesDeorbit());
  }

  @Test
  void opensOnTheDeorbitOfTheMissionItIsGiven() {
    step.applyValues(Map.of(FormField.DEORBIT.key(), Boolean.TRUE));
    assertTrue(publishesDeorbit());

    step.applyValues(Map.of());
    assertFalse(publishesDeorbit());
  }

  @Test
  void takesTheRefusalOfTheMissionBackWhenAnythingItDependsOnChanges() {
    step.showRefusal("no coast");
    SimulatedPointer.click(deorbitSwitch());
    assertFalse(shows("no coast"));

    step.showRefusal("no coast");
    pickPayload("GEO communications satellite");
    assertFalse(shows("no coast"));

    step.showRefusal("no coast");
    SimulatedPointer.click(SimulatedPointer.targets(step.getNode()).get(1));
    assertFalse(shows("no coast"));

    step.showRefusal("no coast");
    step.setProfile(MissionProfile.LUNAR);
    assertFalse(shows("no coast"));
  }

  @Test
  void standsTheSwitchUnderTheRefusalOfTheMass() {
    mass.setText("heavy");
    step.validate();
    layOut();

    assertTrue(top(deorbitSwitch()) >= bottom(label(MASS_REFUSAL)));
  }

  /** The longest refusal a mission is given today takes four lines. */
  @Test
  void hasRoomForFiveLinesOfRefusalAboveTheFooter() {
    step.showRefusal("mission ".repeat(60).trim());
    layOut();

    Label refusal =
        step.getNode().descendantMatches(Label.class).stream()
            .filter(label -> label.getText().startsWith("mission"))
            .findFirst()
            .orElseThrow();
    assertEquals(5, refusal.getText().lines().count());
    assertTrue(bottom(refusal) <= ROOM, "ends at " + bottom(refusal) + " of " + ROOM);
  }

  private boolean publishesDeorbit() {
    return step.getValues().containsKey(FormField.DEORBIT.key());
  }

  private Panel deorbitSwitch() {
    return (Panel) label(DEORBIT).getParent();
  }

  private Object payload() {
    return step.getValues().get(FormField.PAYLOAD_TYPE.key());
  }

  private void pickPayload(String name) {
    togglePayloadList();
    SimulatedPointer.click(label(name).getParent());
  }

  /** The ids of the payloads in the list, in the order of the catalog. */
  private List<String> offered() {
    togglePayloadList();
    List<String> ids =
        Payloads.all().stream()
            .filter(payload -> shows(payload.displayName()))
            .map(PayloadModel::id)
            .toList();
    togglePayloadList();
    return ids;
  }

  private void togglePayloadList() {
    // The two launcher cards come first.
    SimulatedPointer.click(SimulatedPointer.targets(step.getNode()).get(2));
  }

  private boolean shows(String text) {
    return step.getNode().descendantMatches(Label.class).stream()
        .anyMatch(label -> label.getText().equals(text));
  }

  private Label label(String text) {
    return step.getNode().descendantMatches(Label.class).stream()
        .filter(label -> label.getText().equals(text))
        .findFirst()
        .orElseThrow(() -> new AssertionError("no label reads " + text));
  }

  private void layOut() {
    step.getNode().updateLogicalState(0.016f);
    step.getNode().updateGeometricState();
  }

  /** How far an element starts under the top of the step, in pixels. */
  private static float top(Panel element) {
    return -element.getWorldTranslation().y;
  }

  private static float bottom(Panel element) {
    return top(element) + element.getSize().y;
  }
}
