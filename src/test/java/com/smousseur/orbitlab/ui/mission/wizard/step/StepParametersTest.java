package com.smousseur.orbitlab.ui.mission.wizard.step;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.font.BitmapFont;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.TextField;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.converters.TimeConverter;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.window.LaunchWindow;
import com.smousseur.orbitlab.simulation.mission.window.LaunchWindowCandidate;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.SimulatedPointer;
import com.smousseur.orbitlab.ui.UiKit;
import com.smousseur.orbitlab.ui.form.FormStyles;
import com.smousseur.orbitlab.ui.mission.wizard.FormField;
import com.smousseur.orbitlab.ui.mission.wizard.MissionProfile;
import com.smousseur.orbitlab.ui.mission.wizard.SiteCoordinates;
import com.smousseur.orbitlab.ui.mission.wizard.step.planning.PlanningInputs;
import com.smousseur.orbitlab.ui.mission.wizard.step.planning.PlanningModel;
import com.smousseur.orbitlab.ui.mission.wizard.step.planning.PlanningState;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.orekit.time.AbsoluteDate;

/** The PARAMETERS step as the user meets it: what it says, what it refuses, what it publishes. */
class StepParametersTest {

  private static final String AT_THE_DATE = "the mission leaves at this date";
  private static final String DATE_REFUSAL = "expected: yyyy-MM-dd HH:mm:ss";
  private static final String SEARCHING = "searching the launch windows...";
  private static final String LATER = "Later";
  private static final String TARGET_PLANE = "TARGET PLANE (RAAN)";
  private static final String MISSION_DURATION = "MISSION DURATION";

  /** Day, abbreviated month and UTC time, as the line below the date and the list write them. */
  private static final String WHEN = "\\d{2} [A-Z][a-z]{2} \\d{2}:\\d{2} UTC";

  private static final Pattern LEAVES =
      Pattern.compile("Leaves (" + WHEN + ") - window open \\d+ min");
  private static final Pattern NEXT_WINDOW =
      Pattern.compile("Next window (" + WHEN + ") - confirmed at creation");
  private static final Pattern ENTRY = Pattern.compile("\\((?:o| )\\) (" + WHEN + ")");

  private static HeadlessInterface app;

  /**
   * The first launch date the lists were measured from at their design: from Kourou, every date
   * measured gave three lunar windows, while some from Canaveral gave two.
   */
  private static final String MEASURED_DATE = "2026-12-20 10:00:00";

  private final ApplicationContext context = new ApplicationContext(null, new Node(), new Node());
  private double latitude = 28.5624;
  private double longitude = -80.577;
  private StepParameters step;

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
  void buildTheStep() {
    step =
        new StepParameters(
            context,
            () -> latitude,
            () -> Optional.of(new SiteCoordinates(latitude, longitude, 3.0)),
            Runnable::run);
    show(MissionProfile.LEO);
  }

  /** Moves the pad to Kourou, and the launch date to the one the lists were measured from. */
  private void fromKourouOnTheMeasuredDate() {
    latitude = 5.236;
    longitude = -52.769;
    step.applyValues(Map.of(FormField.LAUNCH_DATE.key(), MEASURED_DATE));
    frame();
  }

  @Test
  void aMissionWithoutANodeLeavesAtItsDate() {
    assertTrue(texts().contains(AT_THE_DATE), texts().toString());
    assertFalse(texts().contains(LATER), texts().toString());
  }

  @Test
  void aMissionWithANodeSaysWhenItLeavesAndHowLongItsWindowStaysOpen() {
    step.applyValues(Map.of(FormField.TARGET_RAAN.key(), 45.0));
    frame();

    assertTrue(departure(LEAVES).isPresent(), texts().toString());
  }

  @Test
  void aLunarMissionSaysItsDepartureIsAnEstimate() {
    fromKourouOnTheMeasuredDate();
    show(MissionProfile.LUNAR);

    assertTrue(departure(NEXT_WINDOW).isPresent(), texts().toString());
  }

  @Test
  void aGeostationaryMissionLeavesAtItsDateWhateverNodeWasTypedOnAnotherCard() {
    step.applyValues(Map.of(FormField.TARGET_RAAN.key(), 45.0));
    show(MissionProfile.GEO);

    assertTrue(texts().contains(AT_THE_DATE), texts().toString());
    assertFalse(texts().contains(LATER), texts().toString());
  }

  @Test
  void aCardSwitchSaysASearchRunsRatherThanTheDepartureOfTheLastCard() {
    List<Runnable> searches = new ArrayList<>();
    step =
        new StepParameters(
            context,
            () -> latitude,
            () -> Optional.of(new SiteCoordinates(latitude, longitude, 3.0)),
            searches::add);
    show(MissionProfile.LEO);
    step.applyValues(Map.of(FormField.TARGET_RAAN.key(), 45.0));
    frame();
    assertTrue(texts().contains(SEARCHING), texts().toString());
    while (!searches.isEmpty()) {
      searches.removeFirst().run();
    }
    frame();
    assertTrue(departure(LEAVES).isPresent(), texts().toString());

    show(MissionProfile.POLAR);

    assertTrue(texts().contains(SEARCHING), texts().toString());
    assertFalse(texts().contains(LATER), texts().toString());
  }

  @ParameterizedTest
  @EnumSource(
      value = MissionProfile.class,
      names = {"LEO", "LUNAR"})
  void theListOffersThreeWindowsAndMarksTheOneTheMissionLeavesAt(MissionProfile profile) {
    fromKourouOnTheMeasuredDate();
    show(profile);
    step.applyValues(Map.of(FormField.TARGET_RAAN.key(), 120.0));
    frame();

    List<String> entries = openTheList();

    assertEquals(PlanningModel.OPPORTUNITIES_SHOWN, entries.size(), entries.toString());
    assertTrue(entries.getFirst().startsWith("(o) "), entries.toString());
    assertTrue(
        entries.stream().skip(1).allMatch(entry -> entry.startsWith("( ) ")), entries.toString());
    Pattern sentence = profile == MissionProfile.LUNAR ? NEXT_WINDOW : LEAVES;
    assertEquals(departure(sentence).orElseThrow(), when(entries.getFirst()));
  }

  /**
   * The list starts again from the chosen window, which comes back at its head: measured at the
   * design of this list on 90 Earth and 57 lunar choices, held here on one of each.
   */
  @ParameterizedTest
  @EnumSource(
      value = MissionProfile.class,
      names = {"LEO", "LUNAR"})
  void aChosenWindowIsWrittenIntoTheDateAndComesBackFirst(MissionProfile profile) {
    fromKourouOnTheMeasuredDate();
    show(profile);
    step.applyValues(
        Map.of(FormField.TARGET_RAAN.key(), 120.0, FormField.TARGET_INCLINATION.key(), "51.6"));
    frame();
    List<String> before = openTheList();
    String chosen = when(before.get(1));

    choose(before.get(1));
    frame();

    assertEquals(chosen, whenOf((String) step.getValues().get(FormField.LAUNCH_DATE.key())));
    List<String> after = openTheList();
    assertEquals("(o) " + chosen, after.getFirst(), after.toString());
    Pattern sentence = profile == MissionProfile.LUNAR ? NEXT_WINDOW : LEAVES;
    assertEquals(chosen, departure(sentence).orElseThrow());
  }

  @Test
  void aDateTypedAfterAChoiceIsSearchedFromAsAnyOther() {
    step.applyValues(Map.of(FormField.TARGET_RAAN.key(), 45.0));
    frame();
    choose(openTheList().get(1));
    frame();

    step.applyValues(
        Map.of(
            FormField.TARGET_RAAN.key(), 45.0, FormField.LAUNCH_DATE.key(), "2027-01-01 00:00:00"));
    frame();

    assertTrue(
        departure(LEAVES).filter(day -> day.contains(" Jan ")).isPresent(), texts().toString());
  }

  /** Years away from the machine's date, which is where the clock of a new context starts. */
  @Test
  void theDateOpensOnTheSimulationClock() {
    String simulated = "2035-06-15 08:30:00";
    context.clock().seek(TimeConverter.parseUtcDate(simulated).orElseThrow());

    buildTheStep();

    assertEquals(simulated, step.getValues().get(FormField.LAUNCH_DATE.key()));
  }

  @Test
  void theDateOpensInTheFormatOfTheApplication() {
    String date = (String) step.getValues().get(FormField.LAUNCH_DATE.key());

    assertTrue(date.matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}"), date);
  }

  @Test
  void everyRefusedFieldIsMarkedAtOnce() {
    step.applyValues(
        Map.of(
            FormField.LAUNCH_DATE.key(), "tomorrow",
            FormField.MISSION_HORIZON_DAYS.key(), "45",
            FormField.TARGET_INCLINATION.key(), "12",
            FormField.TARGET_RAAN.key(), "east"));

    assertEquals(4, step.validate().size());
    frame();
    assertTrue(texts().contains(DATE_REFUSAL), texts().toString());
    assertTrue(texts().contains("expected: 1 minute to 30 days"), texts().toString());
    assertTrue(
        texts().contains("unreachable - this site reaches 28.563 to 151.437 deg"),
        texts().toString());
    assertTrue(texts().contains("expected: a number of degrees"), texts().toString());
  }

  @Test
  void theListIsShownOnlyWhenThereAreWindowsToChooseFrom() {
    assertFalse(texts().contains(LATER), "no node");

    step.applyValues(Map.of(FormField.TARGET_RAAN.key(), 45.0));
    frame();
    assertTrue(texts().contains(LATER), "a node");

    step.applyValues(
        Map.of(FormField.TARGET_RAAN.key(), 45.0, FormField.TARGET_INCLINATION.key(), "12"));
    frame();
    assertTrue(
        texts().contains("target plane unreadable, or out of this site's reach"),
        texts().toString());
    assertFalse(texts().contains(LATER), "a plane the site cannot reach");

    step.applyValues(Map.of(FormField.TARGET_RAAN.key(), "east"));
    frame();
    assertFalse(texts().contains(LATER), "a node that cannot be read");

    fromKourouOnTheMeasuredDate();
    show(MissionProfile.LUNAR);
    assertTrue(texts().contains(LATER), "the Moon");
  }

  @Test
  void aPlaneTheSiteCannotReachIsNamedBelowTheDate() {
    step.applyValues(
        Map.of(FormField.TARGET_RAAN.key(), 45.0, FormField.TARGET_INCLINATION.key(), "12"));
    frame();

    assertTrue(
        texts().contains("target plane unreadable, or out of this site's reach"),
        texts().toString());
  }

  @Test
  void aDateTheFieldWouldRefuseIsNamedGreyUntilNextPaintsItRed() {
    step.applyValues(
        Map.of(FormField.TARGET_RAAN.key(), 45.0, FormField.LAUNCH_DATE.key(), "tomorrow"));
    frame();

    assertEquals(FormStyles.TEXT_LO, label(DATE_REFUSAL).getColor());
    assertFalse(texts().contains(LATER), texts().toString());

    step.validate();
    frame();

    assertEquals(FormStyles.DANGER, label(DATE_REFUSAL).getColor());
  }

  /**
   * The line below the date clips rather than wraps, and it must end before the mission duration
   * beside it: every sentence the step can write there, at its widest.
   */
  @Test
  void everySentenceEndsBeforeTheMissionDuration() {
    step.getNode().updateGeometricState();
    float room = column(MISSION_DURATION) - label(AT_THE_DATE).getWorldTranslation().x;

    BitmapFont font = UiKit.ibmPlexMono(11);
    for (String sentence : sentences()) {
      assertTrue(font.getLineWidth(sentence) <= room, sentence + " in " + room + " px");
    }
  }

  @Test
  void aNodeTypedOnOneEarthCardIsStillThereOnTheNext() {
    step.applyValues(Map.of(FormField.TARGET_RAAN.key(), 120.0));
    frame();

    show(MissionProfile.POLAR);

    assertEquals(120.0, step.getValues().get(FormField.TARGET_RAAN.key()));
    assertTrue(fields().contains("120"), fields().toString());
  }

  @Test
  void opensOnTheNumbersOfTheMissionWithAllTheirDecimals() {
    step.applyValues(
        Map.of(
            FormField.TARGET_INCLINATION.key(), 51.6416,
            FormField.TARGET_RAAN.key(), 0.0005,
            FormField.MISSION_HORIZON_DAYS.key(), 0.0009));
    frame();

    assertTrue(fields().containsAll(List.of("51.6416", "0.0005", "0.0009")), fields().toString());
    assertEquals(51.6416, step.getValues().get(FormField.TARGET_INCLINATION.key()));
  }

  /** On every card an absent inclination is the free plane of the site, never the card's own. */
  @Test
  void aMissionLeftOnTheFreePlaneOpensOnItWhateverTheCardProposes() {
    show(MissionProfile.MEO);
    assertTrue(fields().contains("55.000"), fields().toString());

    step.applyValues(Map.of());
    frame();

    assertTrue(fields().contains("28.563"), fields().toString());
    assertEquals(List.of(), step.validate());
  }

  @ParameterizedTest
  @EnumSource(MissionProfile.class)
  void theTargetPlaneStandsOnTheEarthCardsOnly(MissionProfile profile) {
    show(profile);

    assertEquals(
        MissionProfile.earthOrbitProfiles().contains(profile),
        texts().contains(TARGET_PLANE),
        texts().toString());
  }

  @Test
  void theTargetPlaneStandsUnderTheMissionDuration() {
    step.applyValues(Map.of(FormField.TARGET_RAAN.key(), 120.0));
    frame();
    step.getNode().updateGeometricState();

    List<TextField> typed = all(TextField.class);
    TextField node = field("120");
    TextField duration = typed.getLast();

    assertEquals(
        duration.getWorldTranslation().x, node.getWorldTranslation().x, 0.5f, "x of the node");
  }

  @ParameterizedTest
  @EnumSource(
      value = MissionProfile.class,
      names = {"LEO", "MEO"})
  void anInclinationTheNewSiteCannotReachIsMarkedWithoutWaitingForNext(MissionProfile profile) {
    show(profile);
    step.applyValues(Map.of(FormField.TARGET_INCLINATION.key(), "30"));
    frame();
    assertTrue(texts().stream().noneMatch(text -> text.startsWith("unreachable")));

    latitude = 45.965;
    frame();

    assertTrue(
        texts().contains("unreachable - this site reaches 45.965 to 134.035 deg"),
        texts().toString());
  }

  @ParameterizedTest
  @ValueSource(strings = {"0.001", "1", "30"})
  void takesADurationOfAMinuteToAMonth(String days) {
    step.applyValues(Map.of(FormField.MISSION_HORIZON_DAYS.key(), days));

    assertEquals(List.of(), step.validate());
    assertEquals(days, step.getValues().get(FormField.MISSION_HORIZON_DAYS.key()));
  }

  @ParameterizedTest
  @ValueSource(strings = {"0.0001", "0", "-1", "30.01", "a week", "NaN"})
  void refusesAnyOtherDuration(String days) {
    step.applyValues(Map.of(FormField.MISSION_HORIZON_DAYS.key(), days));

    assertEquals(List.of("expected: 1 minute to 30 days"), step.validate());
  }

  @Test
  void whatTheWizardComputesIsNotPublishedAsAChoice() {
    Map<String, Object> values = step.getValues();

    assertFalse(values.containsKey(FormField.MISSION_HORIZON_DAYS.key()));
    assertFalse(values.containsKey(FormField.TARGET_INCLINATION.key()));
  }

  @Test
  void theProposedInclinationIsAcceptedOnceItIsTheUsers() {
    SimulatedPointer.click(autoSwitches().getFirst());
    frame();

    assertEquals(28.563, step.getValues().get(FormField.TARGET_INCLINATION.key()));
    assertEquals(List.of(), step.validate());
  }

  @Test
  void anInclinationTheNewSiteReachesIsNotRefusedAnyMore() {
    step.applyValues(Map.of(FormField.TARGET_INCLINATION.key(), "12"));
    assertEquals(1, step.validate().size());
    frame();
    assertTrue(texts().stream().anyMatch(text -> text.startsWith("unreachable")));

    latitude = 5.236;
    frame();

    assertTrue(texts().stream().noneMatch(text -> text.startsWith("unreachable")));
  }

  @Test
  void theInclinationOnAutoFollowsTheSite() {
    assertTrue(fields().contains("28.563"), fields().toString());

    latitude = 5.236;
    frame();

    assertTrue(fields().contains("5.236"), fields().toString());
  }

  @Test
  void theDurationOnAutoFollowsTheOrbit() {
    List<String> before = fields();
    step.applyValues(
        Map.of(FormField.LEO_PERIGEE_ALT.key(), 1500L, FormField.LEO_APOGEE_ALT.key(), 1500L));
    frame();

    assertNotEquals(before.getLast(), fields().getLast());
    assertFalse(step.getValues().containsKey(FormField.MISSION_HORIZON_DAYS.key()));
  }

  /** With the list of windows beside the date as well, on every card that awaits a window. */
  @ParameterizedTest
  @EnumSource(MissionProfile.class)
  void everyCardLeavesRoomAboveTheFooter(MissionProfile profile) {
    show(profile);
    float blank = roomAboveTheFooter();

    step.applyValues(Map.of(FormField.TARGET_RAAN.key(), 120.0));
    frame();
    assertEquals(profile != MissionProfile.GEO, texts().contains(LATER), texts().toString());
    float awaited = roomAboveTheFooter();

    assertTrue(
        Math.min(blank, awaited) >= 20f,
        profile + " leaves " + blank + " px, and " + awaited + " px with a window awaited");
  }

  private float roomAboveTheFooter() {
    Vector3f used = new Vector3f();
    step.getNode().getLayout().calculatePreferredSize(used);
    return FormStyles.CONTENT_HEIGHT - used.y;
  }

  /**
   * What the step can write below the date, each at its widest. An Earth window has been measured
   * open for minutes; a hundred of them is a margin.
   */
  private static List<String> sentences() {
    List<String> sentences = new ArrayList<>();
    PlanningState.Windows longest = new PlanningState.Windows(List.of(windowOpenFor(6_000.0)));
    sentences.add(LaunchDateHelp.sentence(longest, false));
    sentences.add(LaunchDateHelp.sentence(longest, true));
    sentences.add(LaunchDateHelp.sentence(new PlanningState.Searching(), false));
    sentences.add(LaunchDateHelp.sentence(new PlanningState.Failed(), false));
    PlanningModel model = new PlanningModel(Runnable::run, (request, floor) -> List.of());
    for (PlanningInputs.Gap gap : PlanningInputs.Gap.values()) {
      if (gap != PlanningInputs.Gap.NONE) {
        model.refresh(PlanningInputs.missing(gap), instant("2026-12-21 05:50:03"));
        sentences.add(LaunchDateHelp.sentence(model.state(), false));
      }
    }
    sentences.add(DATE_REFUSAL);
    sentences.add("outside ephemeris coverage: 1990-01-01 to 2100-12-30");
    return sentences;
  }

  private static LaunchWindow windowOpenFor(double seconds) {
    AbsoluteDate best = instant("2026-12-21 05:50:03");
    return new LaunchWindow(
        best.shiftedBy(-seconds / 2),
        LaunchWindowCandidate.of(best, 0.0),
        best.shiftedBy(seconds / 2));
  }

  private static AbsoluteDate instant(String date) {
    return TimeConverter.parseUtcDate(date).orElseThrow();
  }

  /** A date of the field, as the list would write it. */
  private static String whenOf(String date) {
    AbsoluteDate at = instant(date);
    LaunchWindow instant = new LaunchWindow(at, LaunchWindowCandidate.of(at, 0.0), at);
    return when(LaunchDateHelp.listEntry(instant, false));
  }

  private static String when(String entry) {
    Matcher match = ENTRY.matcher(entry);
    assertTrue(match.matches(), entry);
    return match.group(1);
  }

  /** The day and time the line below the date gives for the departure, when it gives one. */
  private Optional<String> departure(Pattern sentence) {
    return texts().stream()
        .map(sentence::matcher)
        .filter(Matcher::matches)
        .map(match -> match.group(1))
        .findFirst();
  }

  /** Opens the list of windows, unless it is open, and reads its lines from top to bottom. */
  private List<String> openTheList() {
    if (entries().isEmpty()) {
      Spatial box = label(LATER).getParent();
      SimulatedPointer.enter(box);
      SimulatedPointer.click(box);
    }
    return entries();
  }

  private List<String> entries() {
    return texts().stream().filter(text -> ENTRY.matcher(text).matches()).toList();
  }

  private void choose(String entry) {
    Spatial row = label(entry).getParent();
    SimulatedPointer.enter(row);
    SimulatedPointer.click(row);
  }

  private void show(MissionProfile profile) {
    context.missionContext().setSelectedMissionType(profile.missionType());
    step.setProfile(profile);
    frame();
  }

  private void frame() {
    step.update(0.016f);
    step.getNode().updateLogicalState(0.016f);
  }

  private List<String> texts() {
    List<String> found = new ArrayList<>();
    for (Label label : all(Label.class)) {
      found.add(label.getText());
    }
    return found;
  }

  private Label label(String text) {
    return all(Label.class).stream()
        .filter(label -> text.equals(label.getText()))
        .findFirst()
        .orElseThrow(() -> new AssertionError("no label reads " + text + " in " + texts()));
  }

  /** The left edge of a column of the page, found by its heading. */
  private float column(String heading) {
    return label(heading).getParent().getParent().getWorldTranslation().x;
  }

  private List<String> fields() {
    return all(TextField.class).stream().map(TextField::getText).toList();
  }

  private TextField field(String text) {
    return all(TextField.class).stream()
        .filter(field -> text.equals(field.getText()))
        .findFirst()
        .orElseThrow();
  }

  /** The "Auto" switches of the page, from top to bottom. */
  private List<Spatial> autoSwitches() {
    return all(Label.class).stream()
        .filter(label -> "Auto".equals(label.getText()))
        .<Spatial>map(Spatial::getParent)
        .toList();
  }

  private <T extends Spatial> List<T> all(Class<T> type) {
    List<T> found = new ArrayList<>();
    step.getNode()
        .depthFirstTraversal(
            spatial -> {
              if (type.isInstance(spatial)) {
                found.add(type.cast(spatial));
              }
            });
    return found;
  }
}
