package com.smousseur.orbitlab.ui.mission.wizard.step;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.simsilica.lemur.Label;
import com.simsilica.lemur.TextField;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.SimulatedPointer;
import com.smousseur.orbitlab.ui.form.FormStyles;
import com.smousseur.orbitlab.ui.mission.wizard.FormField;
import com.smousseur.orbitlab.ui.mission.wizard.SiteCoordinates;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Which coordinates the site step takes, and what it shows and gives when it does not. */
class StepLaunchSiteTest {

  private static final String LATITUDE_REFUSAL = "expected: -90 to 90, N positive";
  private static final String LONGITUDE_REFUSAL = "expected: -180 to 180, E positive";
  private static final String ALTITUDE_REFUSAL = "expected: a number of meters";

  private static final float COLUMN_WIDTH = 240f;

  private static HeadlessInterface app;

  private StepLaunchSite step;
  private TextField latitude;
  private TextField longitude;
  private TextField altitude;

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
    step = new StepLaunchSite();
    List<TextField> fields = step.getNode().descendantMatches(TextField.class);
    latitude = fields.get(0);
    longitude = fields.get(1);
    altitude = fields.get(2);
  }

  @Test
  void theSiteItOpensOnCanBeUsed() {
    assertEquals(List.of(), step.validate());
    assertEquals(Optional.of(new SiteCoordinates(5.236, -52.769, 14d)), step.currentSite());
  }

  @ParameterizedTest
  @ValueSource(strings = {"-90", "90", "0", " 28.562 "})
  void takesALatitudeUpToThePoles(String text) {
    latitude.setText(text);

    assertEquals(List.of(), step.validate());
    assertEquals(Double.parseDouble(text.trim()), step.currentLatitude());
    assertTrue(step.currentSite().isPresent());
  }

  @ParameterizedTest
  @ValueSource(strings = {"-90.001", "90.001", "123", "north", "", "10,5", "NaN"})
  void refusesAnyOtherLatitudeAndGivesNoSite(String text) {
    latitude.setText(text);

    assertEquals(List.of(LATITUDE_REFUSAL), step.validate());
    assertEquals(0d, step.currentLatitude());
    assertEquals(Optional.empty(), step.currentSite());
  }

  @ParameterizedTest
  @ValueSource(strings = {"-180", "180", "0", "63.305"})
  void takesALongitudeUpToTheDateLine(String text) {
    longitude.setText(text);

    assertEquals(List.of(), step.validate());
    assertTrue(step.currentSite().isPresent());
  }

  @ParameterizedTest
  @ValueSource(strings = {"-180.001", "180.001", "west", "", "10,5", "NaN"})
  void refusesAnyOtherLongitudeAndGivesNoSite(String text) {
    longitude.setText(text);

    assertEquals(List.of(LONGITUDE_REFUSAL), step.validate());
    assertEquals(Optional.empty(), step.currentSite());
  }

  @ParameterizedTest
  @ValueSource(strings = {"-430", "0", "8848.5"})
  void takesAnyAltitude(String text) {
    altitude.setText(text);

    assertEquals(List.of(), step.validate());
    assertTrue(step.currentSite().isPresent());
  }

  @ParameterizedTest
  @ValueSource(strings = {"high", "", "10,5", "NaN", "Infinity"})
  void refusesAnAltitudeThatIsNoNumberAndGivesNoSite(String text) {
    altitude.setText(text);

    assertEquals(List.of(ALTITUDE_REFUSAL), step.validate());
    assertEquals(Optional.empty(), step.currentSite());
  }

  @Test
  void marksEveryRefusedFieldAtOnce() {
    refuseAll();

    assertEquals(List.of(LATITUDE_REFUSAL, LONGITUDE_REFUSAL, ALTITUDE_REFUSAL), step.validate());

    for (TextField field : List.of(latitude, longitude, altitude)) {
      assertEquals(FormStyles.DANGER, field.getColor());
    }
    assertEquals(FormStyles.DANGER, label(LATITUDE_REFUSAL).getColor());
    assertEquals(FormStyles.DANGER, label(LONGITUDE_REFUSAL).getColor());
    assertEquals(FormStyles.DANGER, label(ALTITUDE_REFUSAL).getColor());
  }

  @Test
  void takesTheMarksOffWhenACosmodromeIsPicked() {
    refuseAll();
    step.validate();

    SimulatedPointer.click(SimulatedPointer.targets(step.getNode()).getFirst());
    SimulatedPointer.click(label("Cape Canaveral - USA").getParent());

    assertEquals("28.562", latitude.getText());
    for (TextField field : List.of(latitude, longitude, altitude)) {
      assertEquals(FormStyles.TEXT_PRIMARY, field.getColor());
    }
    assertEquals(List.of(), step.validate());
  }

  /** A reason longer than its column would wrap onto a second line. */
  @ParameterizedTest
  @CsvSource({
    "'" + LATITUDE_REFUSAL + "'",
    "'" + LONGITUDE_REFUSAL + "'",
    "'" + ALTITUDE_REFUSAL + "'"
  })
  void hasRoomForEachReasonInItsColumn(String reason) {
    refuseAll();
    step.validate();

    float width = label(reason).getPreferredSize().x;

    assertTrue(width <= COLUMN_WIDTH, reason + " takes " + width + " px");
  }

  @Test
  void aRefusalMovesNoField() {
    layOut();
    assertEquals(0f, latitude.getWorldTranslation().x);
    assertEquals(COLUMN_WIDTH + 16f, longitude.getWorldTranslation().x);
    assertEquals(2 * (COLUMN_WIDTH + 16f), altitude.getWorldTranslation().x);

    refuseAll();
    step.validate();
    layOut();

    assertEquals(0f, latitude.getWorldTranslation().x);
    assertEquals(COLUMN_WIDTH + 16f, longitude.getWorldTranslation().x);
    assertEquals(2 * (COLUMN_WIDTH + 16f), altitude.getWorldTranslation().x);
  }

  @Test
  void publishesNumbers() {
    Map<String, Object> values = step.getValues();

    assertEquals("Kourou - French Guiana", values.get(FormField.LAUNCH_SITE_NAME.key()));
    assertEquals(5.236, values.get(FormField.LAUNCH_SITE_LAT.key()));
    assertEquals(-52.769, values.get(FormField.LAUNCH_SITE_LONG.key()));
    assertEquals(14d, assertInstanceOf(Double.class, values.get(FormField.LAUNCH_SITE_ALT.key())));
  }

  @Test
  void opensOnTheCoordinatesOfTheMissionWithAllTheirDecimals() {
    Map<String, Object> pad =
        Map.of(
            FormField.LAUNCH_SITE_LAT.key(), 28.5721234567,
            FormField.LAUNCH_SITE_LONG.key(), -80.0000001,
            FormField.LAUNCH_SITE_ALT.key(), 3.25);

    step.applyValues(pad);

    Map<String, Object> values = step.getValues();
    pad.forEach((field, value) -> assertEquals(value, values.get(field), field));
  }

  private void refuseAll() {
    latitude.setText("123");
    longitude.setText("west");
    altitude.setText("");
  }

  private void layOut() {
    step.getNode().updateLogicalState(0.016f);
    step.getNode().updateGeometricState();
  }

  private Label label(String text) {
    return step.getNode().descendantMatches(Label.class).stream()
        .filter(label -> label.getText().equals(text))
        .findFirst()
        .orElseThrow(() -> new AssertionError("no label reads " + text));
  }
}
