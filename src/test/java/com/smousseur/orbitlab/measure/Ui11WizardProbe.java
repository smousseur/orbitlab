package com.smousseur.orbitlab.measure;

import com.jme3.font.BitmapText;
import com.jme3.math.Vector3f;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.Container;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.TextField;
import com.simsilica.lemur.event.MouseEventControl;
import com.smousseur.orbitlab.app.converters.TimeConverter;
import com.smousseur.orbitlab.engine.events.EventBus;
import com.smousseur.orbitlab.simulation.mission.MissionType;
import com.smousseur.orbitlab.simulation.mission.context.MissionContext;
import com.smousseur.orbitlab.ui.form.FormStyles;
import com.smousseur.orbitlab.ui.mission.wizard.FormField;
import com.smousseur.orbitlab.ui.mission.wizard.MissionProfile;
import com.smousseur.orbitlab.ui.mission.wizard.SiteCoordinates;
import com.smousseur.orbitlab.ui.mission.wizard.step.StepParameters;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/**
 * The launch window in the mission wizard, as UI-11 is to change it: where the target node is
 * typed, when the way to the launch windows is offered, what the line under the date promises, how
 * much room each card leaves above the footer, and whether an inclination a new site cannot reach
 * is marked as soon as the site changes.
 *
 * <p>A probe, not a test: run with {@code -Dorbitlab.probe=true -Dorbitlab.probe.set=<set> --tests
 * '*Ui11WizardProbe*'}, and with {@code -Dorbitlab.probe.against=<set>} to compare, see {@link
 * ProbeAlbum}. The report is written beside the images.
 *
 * <p>The node is typed wherever it stands on screen, behind the launch window button or on the
 * parameters page, so the same script runs before the node moves and after. A page that no longer
 * exists is noted, not photographed.
 */
@EnabledIfSystemProperty(named = "orbitlab.probe", matches = "true")
class Ui11WizardProbe {

  @Test
  void lookAtTheLaunchWindowInTheWizard() throws Exception {
    ProbeAlbum album = ProbeAlbum.open("ui11", "wizard");
    new Wizard(album.directory()).play();
    String comparison = album.compare();
    Files.writeString(album.directory().resolve("compare.txt"), comparison, StandardCharsets.UTF_8);
    System.out.print(comparison);
  }

  private static final class Wizard extends InterfaceProbeApp {

    /** The launch date typed on every run: the wizard proposes the computer's own. */
    private static final String DATE = "2026-12-20 10:00:00";

    private static final String KOUROU = "Kourou - French Guiana";
    private static final String CANAVERAL = "Cape Canaveral - USA";
    private static final String BAIKONUR = "Baikonur - Kazakhstan";
    private static final List<String> SITES =
        List.of(KOUROU, CANAVERAL, BAIKONUR, "Vandenberg - USA", "Tanegashima - Japan");

    private static final String WINDOW_BUTTON = "Launch window >";
    private static final String PLANNING_TITLE = "LAUNCH WINDOW";
    private static final String BACK = "< Back";
    private static final String INCLINATION_LABEL = "TARGET INCLINATION";

    /** What the label of the node carries, whatever the rest of its wording becomes. */
    private static final String NODE_MARK = "RAAN";

    /** An inclination Kourou reaches and neither Canaveral nor Baikonur does. */
    private static final String LOW_INCLINATION = "10";

    private static final String NODE = "120";

    /** The least room a card must leave above the footer, in pixels. */
    private static final float FOOTER_ROOM = 20f;

    /** The pad {@code StepParametersTest.everyCardLeavesRoomAboveTheFooter} measures from. */
    private static final SiteCoordinates MARGIN_SITE = new SiteCoordinates(28.5624, -80.577, 3.0);

    /** How far, across, a label stands from the field it names: its icon comes first. */
    private static final float LABEL_REACH = 48f;

    /** How far below a field the line that helps it stands. */
    private static final float HELP_REACH = 30f;

    private static final Pattern TIME = Pattern.compile(".*\\d{1,2}:\\d{2}.*");

    private static final String L1 = "L1";
    private static final String L2 = "L2";

    private final ProbeVerdicts verdicts = new ProbeVerdicts();
    private final List<String> margins = new ArrayList<>();
    private final Map<MissionProfile, Boolean> nodeOnParameters =
        new EnumMap<>(MissionProfile.class);
    private final Map<String, Boolean> markedOnSiteChange = new HashMap<>();
    private final Map<String, Boolean> sentence = new HashMap<>();
    private final Map<String, Integer> later = new HashMap<>();
    private final Map<String, Boolean> planningReached = new HashMap<>();
    private final Map<String, Boolean> quiet = new HashMap<>();

    private boolean leoButtonWithoutNode;
    private boolean lunarButton;
    private boolean refusedInPlace;
    private int roomyCards;

    Wizard(Path out) {
      super(out);
    }

    @Override
    void script() {
      then(() -> {}, this::measureMargins);
      scriptCards();
      scriptNode();
      scriptLeoSiteChange();
      scriptMeoSiteChange();
      then(() -> {}, this::askEverything);
    }

    @Override
    String report() {
      return verdicts.report()
          + String.format(
              Locale.ROOT,
              "%nroom above the footer: %.0f px less the preferred height of the page%n",
              FormStyles.CONTENT_HEIGHT)
          + String.join("", margins);
    }

    // -------------------------------------------------------------------------------------------
    // Script
    // -------------------------------------------------------------------------------------------

    private void scriptCards() {
      openWizard();
      photograph(
          "01-leo-parameters",
          () -> {},
          () -> {
            leoButtonWithoutNode = shows(WINDOW_BUTTON);
            nodeOnParameters.put(MissionProfile.LEO, nodeOnScreen());
            quiet.put("LEO without a node", isQuiet());
            noteDateHelp("01-leo-parameters");
          });
      List<MissionProfile> others =
          List.of(MissionProfile.POLAR, MissionProfile.SSO, MissionProfile.MEO, MissionProfile.GEO);
      for (int i = 0; i < others.size(); i++) {
        MissionProfile profile = others.get(i);
        String name =
            String.format(
                Locale.ROOT, "%02d-%s-parameters", i + 2, profile.name().toLowerCase(Locale.ROOT));
        chooseCard(profile);
        photograph(
            name,
            () -> {},
            () -> {
              nodeOnParameters.put(profile, nodeOnScreen());
              verdicts.note(name, "launch window button " + yesNo(shows(WINDOW_BUTTON)));
              if (profile == MissionProfile.GEO) {
                quiet.put("GEO", isQuiet());
                noteDateHelp(name);
              }
            });
      }
      chooseCard(MissionProfile.LUNAR);
      photograph(
          "06-lunar-parameters",
          () -> {},
          () -> {
            lunarButton = shows(WINDOW_BUTTON);
            nodeOnParameters.put(MissionProfile.LUNAR, nodeOnScreen());
            sentence.put("Moon", startsWith("Next window"));
            later.put("Moon", laterDates());
            noteDateHelp("06-lunar-parameters");
          });
      then(this::openPlanning, () -> photographPlanning("07-lunar-planning", "Moon"));
      closeWizard();
    }

    /** The node typed blank, then 120, then abc, wherever it stands; and Next on abc. */
    private void scriptNode() {
      openWizard();
      photograph("08-leo-node-blank", this::goToNode, () -> noteWhere("08-leo-node-blank"));
      photograph(
          "09-leo-node-120", () -> nodeField().setText(NODE), () -> noteWhere("09-leo-node-120"));
      photograph(
          "10-leo-parameters-node-120",
          this::backToFields,
          () -> {
            sentence.put("LEO", startsWith("Leaves"));
            later.put("LEO", laterDates());
            noteDateHelp("10-leo-parameters-node-120");
          });
      then(
          this::openPlanning,
          () -> photographPlanning("11-leo-planning-node-120", "LEO with a node"));
      then(this::backToFields);
      then(this::goToNode);
      photograph(
          "12-leo-node-abc", () -> nodeField().setText("abc"), () -> noteWhere("12-leo-node-abc"));
      photograph(
          "13-leo-next-abc-from-the-node",
          this::pressNext,
          () -> noteRefusal("13-leo-next-abc-from-the-node"));
      then(this::backToFields);
      photograph(
          "14-leo-next-abc",
          this::pressNext,
          () -> {
            refusedInPlace = onFieldsPage() && nodeOnScreen() && isRed(nodeField());
            noteRefusal("14-leo-next-abc");
          });
      closeWizard();
    }

    /** BUG-8 on the card whose inclination is proposed: Auto off, 10 typed under Kourou. */
    private void scriptLeoSiteChange() {
      openWizard();
      then(() -> click(autoSwitchOf(inclinationField())));
      photograph(
          "15-bug8-leo-10-kourou",
          () -> inclinationField().setText(LOW_INCLINATION),
          () -> noteInclination("15-bug8-leo-10-kourou"));
      chooseSite(CANAVERAL);
      photograph(
          "16-bug8-leo-10-canaveral",
          () -> click(modal(), "PARAMETERS"),
          () -> {
            markedOnSiteChange.put("LEO", isRed(inclinationField()));
            noteInclination("16-bug8-leo-10-canaveral");
          });
      then(this::goToNode);
      photograph(
          "17-bug8-leo-node-120",
          () -> nodeField().setText(NODE),
          () -> noteWhere("17-bug8-leo-node-120"));
      photograph(
          "18-bug8-leo-next",
          this::pressNext,
          () -> {
            noteWhere("18-bug8-leo-next");
            noteInclination("18-bug8-leo-next");
          });
      chooseSite(BAIKONUR);
      photograph(
          "19-bug8-leo-baikonur",
          () -> click(modal(), "PARAMETERS"),
          () -> noteInclination("19-bug8-leo-baikonur"));
      closeWizard();
    }

    /** BUG-8 on a card whose inclination is asked for. */
    private void scriptMeoSiteChange() {
      openWizard();
      chooseCard(MissionProfile.MEO);
      then(
          () -> inclinationField().setText(LOW_INCLINATION),
          () -> noteInclination("MEO at Kourou"));
      chooseSite(CANAVERAL);
      photograph(
          "20-bug8-meo-10-canaveral",
          () -> click(modal(), "PARAMETERS"),
          () -> {
            markedOnSiteChange.put("MEO", isRed(inclinationField()));
            noteInclination("20-bug8-meo-10-canaveral");
          });
      closeWizard();
    }

    private void askEverything() {
      verdicts.ask(
          "01-leo-parameters",
          "1. LEO without a node shows the Launch window button",
          leoButtonWithoutNode,
          false,
          L1);
      verdicts.ask(
          "06-lunar-parameters", "2. the Moon card shows the button", lunarButton, true, L1);
      verdicts.ask(
          "01..04-parameters",
          "3. node on the parameters page of LEO, POLAR, SSO, MEO",
          countNode(
                  MissionProfile.LEO, MissionProfile.POLAR, MissionProfile.SSO, MissionProfile.MEO)
              + " of 4",
          "4 of 4",
          L1);
      verdicts.ask(
          "05, 06-parameters",
          "4. node on the parameters page of GEO and the Moon",
          countNode(MissionProfile.GEO, MissionProfile.LUNAR) + " of 2",
          "0 of 2",
          L1);
      verdicts.ask(
          "14-leo-next-abc",
          "5. abc refused where it is typed, the page unchanged",
          refusedInPlace,
          true,
          L1);
      verdicts.ask(
          "16, 20-bug8",
          "6. inclination red as soon as the site changes",
          describe(markedOnSiteChange, "LEO", "MEO"),
          "LEO yes, MEO yes",
          L1);
      int cards = MissionProfile.values().length;
      verdicts.ask(
          "margins",
          "7. cards leaving 20 px or more above the footer",
          roomyCards + " of " + cards,
          cards + " of " + cards,
          L1);
      verdicts.ask(
          "07, 11-planning",
          "8. the launch window page can still be reached",
          planningReached.containsValue(true),
          false,
          L2);
      verdicts.ask(
          "06, 10-parameters",
          "9. with a node, Leaves under the date (Moon: Next window)",
          describe(sentence, "LEO", "Moon"),
          "LEO yes, Moon yes",
          L2);
      verdicts.ask(
          "06, 10-parameters",
          "10. a Later list of three windows",
          String.format(
              Locale.ROOT,
              "LEO %d, Moon %d",
              later.getOrDefault("LEO", 0),
              later.getOrDefault("Moon", 0)),
          "LEO 3, Moon 3",
          L2);
      verdicts.ask(
          "01, 05-parameters",
          "11. without a node, and on GEO, no sentence nor list",
          !quiet.containsValue(false),
          true,
          L2);
      verdicts.note("planning", "reached " + planningReached);
      verdicts.note("quiet", "no sentence nor list " + quiet);
    }

    // -------------------------------------------------------------------------------------------
    // Margins
    // -------------------------------------------------------------------------------------------

    private void measureMargins() {
      margins.add(
          String.format(Locale.ROOT, "  %-12s %12s %18s%n", "card", "no window", "window awaited"));
      for (MissionProfile profile : MissionProfile.values()) {
        float blank = room(profile, false);
        boolean windowed = profile != MissionProfile.GEO;
        float awaited = windowed ? room(profile, true) : blank;
        if (Math.min(blank, awaited) >= FOOTER_ROOM) {
          roomyCards++;
        }
        margins.add(
            String.format(
                Locale.ROOT,
                "  %-12s %9.0f px %18s%n",
                profile.name(),
                blank,
                windowed ? String.format(Locale.ROOT, "%.0f px", awaited) : "-"));
      }
    }

    /**
     * What a card leaves above the footer, computed as {@code StepParametersTest} computes it: the
     * step opened on LEO, the card shown, then 468 px less the preferred height of the page. A node
     * typed makes an Earth card await a window, as a lunar one always does.
     */
    private static float room(MissionProfile profile, boolean nodeTyped) {
      MissionContext missions = new MissionContext();
      StepParameters step =
          new StepParameters(missions, MARGIN_SITE::latitude, () -> Optional.of(MARGIN_SITE));
      show(step, missions, MissionProfile.LEO);
      show(step, missions, profile);
      if (nodeTyped) {
        step.applyValues(Map.of(FormField.TARGET_RAAN.key(), Double.parseDouble(NODE)));
        frame(step);
      }
      Container page = (Container) step.getNode().getLayout().getChildren().iterator().next();
      Vector3f used = new Vector3f();
      page.getLayout().calculatePreferredSize(used);
      return FormStyles.CONTENT_HEIGHT - used.y;
    }

    private static void show(StepParameters step, MissionContext missions, MissionProfile profile) {
      missions.setSelectedMissionType(profile.missionType());
      step.setProfile(profile);
      frame(step);
    }

    private static void frame(StepParameters step) {
      step.update(0.016f);
      step.getNode().updateLogicalState(0.016f);
    }

    // -------------------------------------------------------------------------------------------
    // Gestures
    // -------------------------------------------------------------------------------------------

    /** Photographs what an action leads to, then reads it. */
    private void photograph(String name, Runnable action, Runnable reading) {
      then(
          action,
          () -> {
            capture(name);
            reading.run();
          });
    }

    /** A new mission on LEO from Kourou, on its parameters page, at the fixed date. */
    private void openWizard() {
      then(
          () -> {
            context.missionContext().setSelectedMissionType(MissionType.LEO);
            publish(new EventBus.UiNavigationEvent.OpenMissionWizard());
          });
      then(() -> click(modal(), "PARAMETERS"));
      then(() -> launchDate().setText(DATE));
    }

    /** Closes the wizard as its cross does, and discards what it held. */
    private void closeWizard() {
      then(() -> context.hudSurfaces().dismissTopmost());
      then(
          () -> {
            if (hasDialog()) {
              click(dialog(), "Discard");
            }
          });
    }

    private void chooseCard(MissionProfile profile) {
      then(() -> click(modal(), "MISSION"));
      then(() -> click(modal(), profile.domain().label()));
      then(() -> click(modal(), profile.subtitle()));
      then(() -> click(modal(), "PARAMETERS"));
    }

    /** Picks a site from the list of the site step, the way the pointer does. */
    private void chooseSite(String site) {
      then(() -> click(modal(), "SITE"));
      then(() -> click(modal(), shownSite()));
      then(() -> click(modal(), site));
    }

    /** Brings the field of the node on screen: behind the launch window button, when it is. */
    private void goToNode() {
      if (!nodeOnScreen() && shows(WINDOW_BUTTON)) {
        click(modal(), WINDOW_BUTTON);
      }
    }

    private void openPlanning() {
      if (shows(WINDOW_BUTTON)) {
        click(modal(), WINDOW_BUTTON);
      }
    }

    private void backToFields() {
      if (shows(PLANNING_TITLE)) {
        click(modal(), BACK);
      }
    }

    private void pressNext() {
      click(modal(), "Next");
    }

    private void photographPlanning(String name, String situation) {
      boolean reached = shows(PLANNING_TITLE);
      planningReached.put(situation, reached);
      if (reached) {
        capture(name);
        verdicts.note(name, "axis: " + axisCaption());
      } else {
        verdicts.note(name, "no launch window page to show");
      }
    }

    // -------------------------------------------------------------------------------------------
    // Readings
    // -------------------------------------------------------------------------------------------

    private void noteWhere(String name) {
      verdicts.note(
          name,
          "page "
              + page()
              + ", node "
              + (nodeOnScreen() ? "'" + nodeField().getText() + "'" : "not on screen")
              + ", date help '"
              + (onFieldsPage() ? helpBelow(launchDate()) : "-")
              + "'");
    }

    private void noteRefusal(String name) {
      boolean onScreen = nodeOnScreen();
      verdicts.note(
          name,
          "page "
              + page()
              + ", node "
              + (onScreen
                  ? "'"
                      + nodeField().getText()
                      + "' red "
                      + yesNo(isRed(nodeField()))
                      + ", help '"
                      + helpBelow(nodeField())
                      + "'"
                  : "not on screen"));
    }

    private void noteInclination(String name) {
      if (!shows(INCLINATION_LABEL)) {
        verdicts.note(name, "page " + page() + ", no inclination on screen");
        return;
      }
      TextField inclination = inclinationField();
      verdicts.note(
          name,
          "page "
              + page()
              + ", inclination '"
              + inclination.getText()
              + "' red "
              + yesNo(isRed(inclination))
              + ", help '"
              + helpBelow(inclination)
              + "'");
    }

    private void noteDateHelp(String name) {
      verdicts.note(name, "date help '" + helpBelow(launchDate()) + "'");
    }

    /** The line the planning page writes on its axis when it has no window to draw. */
    private String axisCaption() {
      return texts().stream()
          .filter(text -> text.contains("unreadable") || text.contains("no opportunity"))
          .findFirst()
          .orElse("windows drawn");
    }

    private String page() {
      if (shows(PLANNING_TITLE)) {
        return "LAUNCH WINDOW";
      }
      return texts().stream()
          .filter(text -> text.startsWith("PARAMETERS "))
          .findFirst()
          .orElse("?");
    }

    private boolean onFieldsPage() {
      return !shows(PLANNING_TITLE) && texts().stream().anyMatch(t -> t.startsWith("PARAMETERS "));
    }

    private boolean nodeOnScreen() {
      return texts().stream().anyMatch(text -> text.contains(NODE_MARK));
    }

    private boolean shows(String text) {
      return texts().contains(text);
    }

    private boolean startsWith(String prefix) {
      return texts().stream().anyMatch(text -> text.startsWith(prefix));
    }

    /** No sentence of departure and no list of later windows. */
    private boolean isQuiet() {
      return !startsWith("Leaves") && !startsWith("Next window") && !startsWith("Later");
    }

    /** How many times are written below a heading starting with Later, none without one. */
    private int laterDates() {
      Optional<BitmapText> heading =
          written().stream().filter(text -> text.getText().strip().startsWith("Later")).findFirst();
      if (heading.isEmpty()) {
        return 0;
      }
      float top = heading.get().getWorldTranslation().y;
      return (int)
          written().stream()
              .filter(text -> text.getWorldTranslation().y < top)
              .filter(text -> TIME.matcher(text.getText()).matches())
              .count();
    }

    /** What the wizard writes, its fields left out. */
    private List<String> texts() {
      return written().stream()
          .map(text -> text.getText().strip())
          .filter(text -> !text.isEmpty())
          .toList();
    }

    private List<BitmapText> written() {
      return all(modal(), BitmapText.class).stream().filter(text -> !insideField(text)).toList();
    }

    private static boolean insideField(Spatial element) {
      for (Spatial parent = element; parent != null; parent = parent.getParent()) {
        if (parent instanceof TextField) {
          return true;
        }
      }
      return false;
    }

    private String shownSite() {
      return all(modal(), Label.class).stream()
          .map(Label::getText)
          .filter(SITES::contains)
          .findFirst()
          .orElseThrow(() -> new IllegalStateException("no site shown"));
    }

    /** The field of the launch date: on the fields page, the one date that can be typed. */
    private TextField launchDate() {
      return all(modal(), TextField.class).stream()
          .filter(field -> TimeConverter.parseUtcDate(field.getText()).isPresent())
          .findFirst()
          .orElseThrow(() -> new IllegalStateException("no launch date on screen"));
    }

    private TextField nodeField() {
      return fieldBelow(text -> text.contains(NODE_MARK));
    }

    private TextField inclinationField() {
      return fieldBelow(INCLINATION_LABEL::equals);
    }

    /** The field right below a label, found by place since the label names it by place too. */
    private TextField fieldBelow(Predicate<String> label) {
      BitmapText name =
          written().stream()
              .filter(text -> label.test(text.getText().strip()))
              .findFirst()
              .orElseThrow(() -> new IllegalStateException("no such label on screen"));
      Vector3f at = name.getWorldTranslation();
      return all(modal(), TextField.class).stream()
          .filter(field -> field.getWorldTranslation().y < at.y)
          .filter(field -> Math.abs(field.getWorldTranslation().x - at.x) < LABEL_REACH)
          .min(Comparator.comparingDouble(field -> at.y - field.getWorldTranslation().y))
          .orElseThrow(() -> new IllegalStateException("no field below " + name.getText()));
    }

    /** The line written right below a field, or an empty text when there is none. */
    private String helpBelow(TextField field) {
      Vector3f at = field.getWorldTranslation();
      float bottom = at.y - field.getSize().y;
      return written().stream()
          .filter(text -> !text.getText().isBlank())
          .filter(text -> Math.abs(text.getWorldTranslation().x - at.x) < LABEL_REACH)
          .filter(text -> text.getWorldTranslation().y <= bottom + 1f)
          .filter(text -> text.getWorldTranslation().y > bottom - HELP_REACH)
          .max(Comparator.comparingDouble(text -> text.getWorldTranslation().y))
          .map(text -> text.getText().strip())
          .orElse("");
    }

    /** What the pointer presses to take the Auto switch beside a field. */
    private Spatial autoSwitchOf(TextField field) {
      Label word =
          all(modal(), Label.class).stream()
              .filter(label -> "Auto".equals(label.getText()))
              .min(nearestTo(field))
              .orElseThrow(() -> new IllegalStateException("no Auto switch"));
      for (Spatial target = word; target != null; target = target.getParent()) {
        if (target.getControl(MouseEventControl.class) != null) {
          return target;
        }
      }
      throw new IllegalStateException("the Auto switch does not listen");
    }

    private static boolean isRed(TextField field) {
      return FormStyles.DANGER.equals(field.getColor());
    }

    private boolean hasDialog() {
      try {
        dialog();
        return true;
      } catch (IllegalStateException none) {
        return false;
      }
    }

    private int countNode(MissionProfile... profiles) {
      int count = 0;
      for (MissionProfile profile : profiles) {
        if (Boolean.TRUE.equals(nodeOnParameters.get(profile))) {
          count++;
        }
      }
      return count;
    }

    private static String describe(Map<String, Boolean> answers, String... keys) {
      return List.of(keys).stream()
          .map(key -> key + " " + (answers.containsKey(key) ? yesNo(answers.get(key)) : "?"))
          .collect(Collectors.joining(", "));
    }

    private static String yesNo(boolean answer) {
      return answer ? "yes" : "no";
    }
  }
}
