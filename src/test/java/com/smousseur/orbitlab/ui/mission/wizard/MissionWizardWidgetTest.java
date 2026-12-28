package com.smousseur.orbitlab.ui.mission.wizard;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.renderer.Camera;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.GuiGlobals;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.TextField;
import com.simsilica.lemur.event.MouseEventControl;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.converters.TimeConverter;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.MissionType;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.operation.MissionFactory;
import com.smousseur.orbitlab.simulation.mission.operation.MissionSpec;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Launchers;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.SimulatedPointer;
import com.smousseur.orbitlab.ui.form.FormStyles;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Where the Next and the confirmation button lead when a value of the form cannot be used, and when
 * the form of an existing mission counts as changed.
 */
class MissionWizardWidgetTest {

  private static final String SITE = "LAUNCH SITE";
  private static final String PARAMETERS = "PARAMETERS LEO";
  private static final String LAUNCHER = "LAUNCHER & PAYLOAD";
  private static final String WINDOW_LIST = "Later";

  private static HeadlessInterface app;

  private final List<Map<String, Object>> submitted = new ArrayList<>();
  private int cancelled;
  private Node screen;
  private MissionWizardWidget wizard;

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
  void openOnANewMission() {
    open(null);
  }

  @Test
  void nextLeavesASiteThatCanBeUsed() {
    wizard.goToStep(MissionWizardStep.SITE);

    next();

    assertTrue(shows(PARAMETERS));
  }

  @Test
  void nextStaysOnASiteThatCannotAndMarksIt() {
    wizard.goToStep(MissionWizardStep.SITE);
    type("5.236", "123");

    next();

    assertTrue(shows(SITE));
    assertMarked("123");
  }

  @Test
  void nextStaysOnTheParametersWithTheNodeMarked() {
    open(Map.of(FormField.TARGET_RAAN.key(), "north"));
    wizard.goToStep(MissionWizardStep.PARAMETERS);

    next();

    assertMarked("north");
  }

  @Test
  void createSubmitsTheFormOnceWhenAllOfItCanBeUsed() {
    wizard.goToStep(MissionWizardStep.LAUNCHER);

    next();

    assertEquals(1, submitted.size());
    assertEquals(5.236, submitted.getFirst().get(FormField.LAUNCH_SITE_LAT.key()));
  }

  @Test
  void createGoesBackToTheFirstRefusedStepWithEveryFieldMarked() {
    wizard.goToStep(MissionWizardStep.SITE);
    type("5.236", "123");
    wizard.goToStep(MissionWizardStep.LAUNCHER);
    type("10000", "heavy");

    next();

    assertTrue(shows(SITE));
    assertMarked("123");
    wizard.goToStep(MissionWizardStep.LAUNCHER);
    assertMarked("heavy");
    assertEquals(List.of(), submitted);
  }

  @Test
  void createGoesBackToTheParametersWithTheNodeMarked() {
    open(Map.of(FormField.TARGET_RAAN.key(), "north"));
    wizard.goToStep(MissionWizardStep.LAUNCHER);
    type("10000", "heavy");

    next();

    assertMarked("north");
    assertEquals(List.of(), submitted);
  }

  @Test
  void createStaysOnTheLauncherWhenOnlyItsMassIsRefused() {
    wizard.goToStep(MissionWizardStep.LAUNCHER);
    type("10000", "heavy");

    next();

    assertTrue(shows(LAUNCHER));
    assertMarked("heavy");
    assertEquals(List.of(), submitted);
  }

  @Test
  void createSaysWhyAMissionWhoseFieldsAreRightCannotBeFlown() {
    wizard.goToStep(MissionWizardStep.LAUNCHER);
    SimulatedPointer.click(label("Deorbit at end of mission").getParent());
    SimulatedPointer.click(label("Earth observation satellite").getParent());
    SimulatedPointer.click(label("GEO communications satellite").getParent());

    next();

    assertTrue(shows(LAUNCHER));
    assertTrue(
        labels().stream()
            .anyMatch(label -> label.getText().startsWith("The payload carries a disposal")));
    assertEquals(List.of(), submitted);
  }

  @ParameterizedTest
  @MethodSource("everyCardAndLauncher")
  void createAcceptsEveryCardOnTheChoicesItOpensOn(MissionProfile card, String launcherId) {
    pick(card);
    wizard.goToStep(MissionWizardStep.LAUNCHER);
    frame();
    clickOn(Launchers.byId(launcherId).displayName().toUpperCase(Locale.ROOT));

    next();

    assertEquals(1, submitted.size(), "the mission is refused");
    assertEquals(launcherId, submitted.getFirst().get(FormField.LAUNCHER_TYPE.key()));
  }

  static Stream<Arguments> everyCardAndLauncher() {
    return Arrays.stream(MissionProfile.values())
        .flatMap(
            card -> Launchers.all().stream().map(launcher -> Arguments.of(card, launcher.id())));
  }

  /** The farther the site is from the equator, the more the satellite has to turn its orbit. */
  @ParameterizedTest
  @ValueSource(strings = {"Cape Canaveral - USA", "Tanegashima - Japan", "Vandenberg - USA"})
  void createAcceptsTheGeoItOpensOnFromTheOtherSites(String site) {
    pick(MissionProfile.GEO);
    pickSite(site);
    wizard.goToStep(MissionWizardStep.LAUNCHER);

    next();

    assertEquals(1, submitted.size(), "the mission is refused");
  }

  /** The one site too far from the equator for the satellite the wizard proposes. */
  @Test
  void createSaysTheMassThatFliesAGeoFromBaikonur() {
    pick(MissionProfile.GEO);
    pickSite("Baikonur - Kazakhstan");
    wizard.goToStep(MissionWizardStep.LAUNCHER);

    next();

    assertEquals(List.of(), submitted);
    type("2000", massAdvised());

    next();

    assertEquals(1, submitted.size(), "the mass the refusal advises is refused");
  }

  /** The deorbit is what a satellite made for a high orbit cannot fly from a low one. */
  @Test
  void createAcceptsEveryCardGoneThroughWithTheDeorbitOn() {
    wizard.goToStep(MissionWizardStep.LAUNCHER);
    SimulatedPointer.click(label("Deorbit at end of mission").getParent());

    for (MissionProfile card :
        List.of(MissionProfile.MEO, MissionProfile.GEO, MissionProfile.LEO)) {
      submitted.clear();
      pick(card);
      wizard.goToStep(MissionWizardStep.LAUNCHER);

      next();

      assertEquals(1, submitted.size(), () -> card + " is refused");
    }
    assertEquals(Boolean.TRUE, submitted.getFirst().get(FormField.DEORBIT.key()));
  }

  @Test
  void aReopenedMissionPutBackOnItsCardIsUnchanged() {
    open(
        WizardPrefill.fromEntry(
            mission(MissionProfile.LEO, Map.of(FormField.PAYLOAD_MASS.key(), 1_500.5))));

    pick(MissionProfile.MEO);
    assertTrue(wizard.isModified());

    pick(MissionProfile.LEO);
    assertFalse(wizard.isModified());
  }

  /** The wizard does not offer this satellite for a new MEO, but at 90 kg it flies one. */
  @Test
  void aReopenedMissionKeepsAPayloadItsCardDoesNotOffer() {
    MissionEntry entry =
        mission(
            MissionProfile.MEO,
            Map.of(
                FormField.PAYLOAD_TYPE.key(), "EARTH_OBS_SAT", FormField.PAYLOAD_MASS.key(), 90.0));

    assertSameMission(entry.spec().orElseThrow(), renamed(entry));
  }

  @ParameterizedTest
  @EnumSource(MissionProfile.class)
  void aReopenedMissionIsUnchangedWhateverIsLookedAt(MissionProfile profile) {
    open(WizardPrefill.fromEntry(mission(profile)), profile.missionType());
    assertFalse(wizard.isModified());

    for (MissionWizardStep step : MissionWizardStep.values()) {
      wizard.goToStep(step);
      frame();
      assertFalse(wizard.isModified(), step::name);
    }
    wizard.goToStep(MissionWizardStep.PARAMETERS);
    frame();
    if (shows(WINDOW_LIST)) {
      SimulatedPointer.click(label(WINDOW_LIST).getParent());
      frame();
      assertTrue(labels().size() > 1, "the list is open");
      assertFalse(wizard.isModified(), "the launch windows have been looked at");
    }
  }

  @Test
  void roundingAValueForTheFormIsNotAChange() {
    MissionEntry entry = mission(MissionProfile.LEO);
    Map<String, Object> values = WizardPrefill.fromEntry(entry);
    values.put(FormField.LEO_PERIGEE_ALT.key(), 412.37);
    values.put(FormField.LEO_APOGEE_ALT.key(), 655.62);

    open(values);

    assertFalse(wizard.isModified());
  }

  @Test
  void aValueChangedThenPutBackIsNotAChange() {
    open(WizardPrefill.fromEntry(mission(MissionProfile.LEO)));
    wizard.goToStep(MissionWizardStep.SITE);

    type("5.236", "7.5");
    frame();
    assertTrue(wizard.isModified());

    type("7.5", "5.236");
    frame();
    assertFalse(wizard.isModified());
  }

  /** Read as the value it falls back on, an entry nobody can use would be lost without a word. */
  @ParameterizedTest
  @EnumSource(MissionProfile.class)
  void anythingTypedInAnyFieldIsAChangeEvenWhenItCannotBeRead(MissionProfile profile) {
    open(WizardPrefill.fromEntry(mission(profile)), profile.missionType());
    Set<TextField> fields = fieldsOfEveryStep();
    assertTrue(fields.size() >= 8, () -> fields.size() + " fields have been found");

    for (TextField field : fields) {
      String opened = field.getText();

      field.setText(opened + "?");
      assertTrue(wizard.isModified(), () -> "typed after \"" + opened + "\"");

      field.setText(opened);
      assertFalse(wizard.isModified(), () -> "back to \"" + opened + "\"");
    }
  }

  /**
   * Those a pointer can reach: the others are read only, and follow what is typed elsewhere. The
   * launch window page holds none, its date being an echo of the one on the fields page.
   */
  private Set<TextField> fieldsOfEveryStep() {
    Set<TextField> fields = new LinkedHashSet<>();
    for (MissionWizardStep step : MissionWizardStep.values()) {
      wizard.goToStep(step);
      frame();
      fields.addAll(screen.descendantMatches(TextField.class));
    }
    fields.removeIf(field -> field.getControl(MouseEventControl.class) == null);
    return fields;
  }

  @Test
  void anAltitudeStillBeingTypedIsAChange() {
    open(WizardPrefill.fromEntry(mission(MissionProfile.POLAR)));
    wizard.goToStep(MissionWizardStep.PARAMETERS);
    TextField altitude = altitudeOf(MissionProfile.POLAR);

    GuiGlobals.getInstance().requestFocus(altitude);
    frame();
    altitude.setText("650");
    frame();

    assertTrue(wizard.isModified());
  }

  @Test
  void anAltitudeIsTakenWhenItsStepIsLeftByTheStepper() {
    open(WizardPrefill.fromEntry(mission(MissionProfile.POLAR)));
    wizard.goToStep(MissionWizardStep.PARAMETERS);
    TextField altitude = altitudeOf(MissionProfile.POLAR);
    GuiGlobals.getInstance().requestFocus(altitude);
    frame();
    altitude.setText("650");
    frame();

    wizard.goToStep(MissionWizardStep.LAUNCHER);
    frame();
    next();

    assertEquals(1, submitted.size());
    assertEquals(650L, submitted.getFirst().get(FormField.LEO_PERIGEE_ALT.key()));
  }

  private TextField altitudeOf(MissionProfile profile) {
    String shown = Long.toString(Math.round(profile.altitudes().defaultKm()));
    return screen.descendantMatches(TextField.class).stream()
        .filter(field -> shown.equals(field.getText()))
        .findFirst()
        .orElseThrow();
  }

  @Test
  void updateShowsTheValueThatCannotBeReadRatherThanLeaving() {
    open(WizardPrefill.fromEntry(mission(MissionProfile.LEO)));
    wizard.goToStep(MissionWizardStep.SITE);
    type("14", "1O0");
    wizard.goToStep(MissionWizardStep.LAUNCHER);

    next();

    assertEquals(0, cancelled);
    assertEquals(List.of(), submitted);
    assertTrue(shows(SITE));
    assertMarked("1O0");
  }

  @Test
  void aNewNameIsAChange() {
    open(WizardPrefill.fromEntry(mission(MissionProfile.LEO)));
    wizard.goToStep(MissionWizardStep.PARAMETERS);

    type("Reopened", "Renamed");
    frame();

    assertTrue(wizard.isModified());
  }

  @Test
  void updateLeavesLikeCancelWhenNothingHasChanged() {
    open(WizardPrefill.fromEntry(mission(MissionProfile.LEO)));
    wizard.goToStep(MissionWizardStep.LAUNCHER);

    next();

    assertEquals(1, cancelled);
    assertEquals(List.of(), submitted);
  }

  @Test
  void updateSubmitsAFormThatHasChanged() {
    open(WizardPrefill.fromEntry(mission(MissionProfile.LEO)));
    wizard.goToStep(MissionWizardStep.LAUNCHER);
    type("10000", "9000");

    next();

    assertEquals(0, cancelled);
    assertEquals(1, submitted.size());
  }

  /** Values a field would round, or a card replace by its own, all typed at Kourou. */
  @ParameterizedTest
  @CsvSource({
    "LEO, PAYLOAD_MASS, 1500.5",
    "LEO, PAYLOAD_MASS, 0.4",
    "LEO, LAUNCH_SITE_LAT, 28.5721234567",
    "LEO, LAUNCH_SITE_LONG, -52.7690001234",
    "LEO, TARGET_INCLINATION, 51.6416",
    "LEO, TARGET_INCLINATION, 5.24",
    "MEO, TARGET_INCLINATION, 5.24",
    "MEO, TARGET_INCLINATION, 5.236",
    "LEO, TARGET_RAAN, 123.45678",
    "LEO, MISSION_HORIZON_DAYS, 0.0009",
    "LUNAR, MISSION_HORIZON_DAYS, 6.5",
  })
  void renamingAReopenedMissionChangesNothingElse(
      MissionProfile profile, String field, double value) {
    MissionEntry entry = mission(profile, Map.of(field, value));

    assertSameMission(entry.spec().orElseThrow(), renamed(entry));
  }

  /** Within a twentieth of a degree of the sun-synchronous plane, and in or out of its band. */
  @ParameterizedTest
  @CsvSource({"550, 97.593", "700, 98.15"})
  void aLowOrbitCloseToSunSynchronousKeepsItsOwnTarget(double km, double inclination) {
    MissionEntry entry =
        mission(
            MissionProfile.LEO,
            Map.of(
                FormField.LEO_PERIGEE_ALT.key(), km,
                FormField.LEO_APOGEE_ALT.key(), km,
                FormField.TARGET_INCLINATION.key(), inclination));

    assertSameMission(entry.spec().orElseThrow(), renamed(entry));
  }

  /** The site the wizard opens on is not the one of the mission, whose latitude makes the plane. */
  @Test
  void aCardWithoutAutoReopensOnTheFreePlaneOfTheMissionsOwnSite() {
    MissionEntry entry =
        mission(
            MissionProfile.MEO,
            Map.of(
                FormField.LAUNCH_SITE_LAT.key(), 28.5,
                FormField.TARGET_INCLINATION.key(), 28.5));

    assertSameMission(entry.spec().orElseThrow(), renamed(entry));
  }

  @ParameterizedTest
  @EnumSource(MissionProfile.class)
  void whatWasOnAutoIsReopenedOnAuto(MissionProfile profile) {
    open(WizardPrefill.fromEntry(mission(profile)), profile.missionType());

    Map<String, Object> values = wizard.getAllValues();

    assertFalse(values.containsKey(FormField.MISSION_HORIZON_DAYS.key()));
    assertEquals(
        profile.inclinationMode() == MissionProfile.InclinationMode.EXPLICIT
            || profile.inclinationMode() == MissionProfile.InclinationMode.DERIVED,
        values.containsKey(FormField.TARGET_INCLINATION.key()));
  }

  /** Reopens a mission, gives it another name and confirms. */
  private MissionSpec renamed(MissionEntry entry) {
    MissionType type = entry.spec().orElseThrow().type();
    open(WizardPrefill.fromEntry(entry), type);
    wizard.goToStep(MissionWizardStep.PARAMETERS);
    frame();
    type("Reopened", "Renamed");
    wizard.goToStep(MissionWizardStep.LAUNCHER);

    next();

    assertEquals(1, submitted.size(), "the form is refused");
    return MissionFactory.specFromWizardValues(submitted.getFirst(), type);
  }

  /** To the bit: a value one rounding away is another mission. */
  private static void assertSameMission(MissionSpec created, MissionSpec updated) {
    assertEquals(created.latitude(), updated.latitude());
    assertEquals(created.longitude(), updated.longitude());
    assertEquals(created.altitude(), updated.altitude());
    assertEquals(created.horizon(), updated.horizon());
    assertEquals(created.configuration().payloadId(), updated.configuration().payloadId());
    assertEquals(
        created.configuration().payload().dryMass(), updated.configuration().payload().dryMass());
    if (created instanceof MissionSpec.EarthOrbit orbit) {
      MissionSpec.EarthOrbit after = assertInstanceOf(MissionSpec.EarthOrbit.class, updated);
      assertEquals(orbit.perigeeAltitude(), after.perigeeAltitude());
      assertEquals(orbit.apogeeAltitude(), after.apogeeAltitude());
      assertEquals(orbit.launchPlane(), after.launchPlane());
      assertEquals(orbit.targetRaan(), after.targetRaan());
    }
    assertArrayEquals(
        created.configuration().propellantLoads(), updated.configuration().propellantLoads());
  }

  private MissionEntry mission(MissionProfile profile) {
    return mission(profile, Map.of());
  }

  /**
   * The mission a card creates when only a vehicle that can fly it is chosen.
   *
   * @param more the values of the form to replace, or to add to it
   */
  private MissionEntry mission(MissionProfile profile, Map<String, Object> more) {
    Map<String, Object> form = new HashMap<>();
    form.put(FormField.MISSION_PROFILE.key(), profile.name());
    form.put(FormField.MISSION_NAME.key(), "Reopened");
    form.put(FormField.LAUNCH_DATE.key(), "2026-12-20 10:00:00");
    if (profile.inclinationMode() == MissionProfile.InclinationMode.EXPLICIT) {
      form.put(FormField.TARGET_INCLINATION.key(), profile.initialInclinationDeg(0.0, 0.0));
    }
    if (profile == MissionProfile.MEO) {
      form.put(FormField.LAUNCHER_TYPE.key(), "ARIANE_64");
    }
    if (profile == MissionProfile.MEO || profile == MissionProfile.GEO) {
      form.put(FormField.PAYLOAD_TYPE.key(), "GEO_SAT");
      form.put(FormField.PAYLOAD_MASS.key(), 2_000.0);
    }
    open(form, profile.missionType());
    Map<String, Object> values = new HashMap<>(wizard.getAllValues());
    assertEquals(
        profile,
        MissionProfile.of(MissionFactory.specFromWizardValues(values, profile.missionType())));
    values.putAll(more);
    MissionEntry entry =
        new MissionEntry(MissionFactory.specFromWizardValues(values, profile.missionType()));
    entry.setScheduledDate(TimeConverter.parseUtcDate("2026-12-20 10:00:00").orElseThrow());
    return entry;
  }

  private void open(Map<String, Object> initialValues) {
    open(initialValues, MissionType.LEO);
  }

  private void open(Map<String, Object> initialValues, MissionType type) {
    ApplicationContext context =
        new ApplicationContext((bucket, model) -> {}, new Node("root"), new Node("gui"));
    context.missionContext().setSelectedMissionType(type);
    cancelled = 0;
    submitted.clear();
    screen = new Node("screen");
    wizard = new MissionWizardWidget(context, initialValues, Runnable::run);
    wizard.setOnSubmit(submitted::add);
    wizard.setOnCancel(() -> cancelled++);
    wizard.attachTo(screen);
    frame();
  }

  /** Presses the button that is Next, and Create on the last step. */
  private void next() {
    frame();
    wizard.goNext();
    frame();
  }

  private void pick(MissionProfile card) {
    wizard.goToStep(MissionWizardStep.MISSION);
    frame();
    if (card.domain() == MissionDomain.LUNAR) {
      clickOn("MOON");
      frame();
    }
    clickOn(card.title());
    frame();
  }

  private void pickSite(String site) {
    wizard.goToStep(MissionWizardStep.SITE);
    frame();
    clickOn("Kourou - French Guiana");
    frame();
    clickOn(site);
    assertEquals(site, wizard.getAllValues().get(FormField.LAUNCH_SITE_NAME.key()));
  }

  /** The mass the refusal on screen asks for. */
  private String massAdvised() {
    Pattern advice = Pattern.compile("Lower its mass to (\\d+) kg or less");
    return labels().stream()
        .map(label -> advice.matcher(label.getText().replace('\n', ' ')))
        .filter(Matcher::find)
        .map(match -> match.group(1))
        .findFirst()
        .orElseThrow(() -> new AssertionError("no mass is advised on screen"));
  }

  /** Clicks the element that answers the pointer around a text. */
  private void clickOn(String text) {
    Spatial element = label(text);
    while (element.getControl(MouseEventControl.class) == null) {
      element = element.getParent();
    }
    SimulatedPointer.click(element);
  }

  private void frame() {
    wizard.update(0.016f, new Camera(1280, 800));
    screen.updateLogicalState(0.016f);
    screen.updateGeometricState();
  }

  private void type(String current, String typed) {
    field(current).setText(typed);
  }

  private void assertMarked(String text) {
    assertEquals(FormStyles.DANGER, field(text).getColor());
  }

  /** The field on screen that holds a text. */
  private TextField field(String text) {
    return screen.descendantMatches(TextField.class).stream()
        .filter(field -> field.getText().equals(text))
        .findFirst()
        .orElseThrow(() -> new AssertionError("no field on screen holds " + text));
  }

  private boolean shows(String text) {
    return labels().stream().anyMatch(label -> label.getText().equals(text));
  }

  private Label label(String text) {
    return labels().stream()
        .filter(label -> label.getText().equals(text))
        .findFirst()
        .orElseThrow(() -> new AssertionError("no label on screen reads " + text));
  }

  private List<Label> labels() {
    return screen.descendantMatches(Label.class);
  }
}
