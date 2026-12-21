package com.smousseur.orbitlab.measure;

import com.jme3.font.BitmapText;
import com.jme3.input.KeyInput;
import com.jme3.input.event.KeyInputEvent;
import com.jme3.scene.Geometry;
import com.jme3.scene.Spatial;
import com.jme3.scene.Spatial.CullHint;
import com.simsilica.lemur.Button;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.TextField;
import com.simsilica.lemur.core.GuiControl;
import com.simsilica.lemur.event.MouseEventControl;
import com.smousseur.orbitlab.app.converters.TimeConverter;
import com.smousseur.orbitlab.engine.events.EventBus;
import com.smousseur.orbitlab.engine.events.ScenarioBrowserMode;
import com.smousseur.orbitlab.simulation.mission.MissionStatus;
import com.smousseur.orbitlab.simulation.mission.MissionType;
import com.smousseur.orbitlab.simulation.mission.OptimizationType;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.operation.MissionFactory;
import com.smousseur.orbitlab.simulation.mission.scenario.ScenarioSession;
import com.smousseur.orbitlab.simulation.mission.scenario.ScenarioStore;
import com.smousseur.orbitlab.simulation.mission.scenario.model.ScenarioFile;
import com.smousseur.orbitlab.simulation.mission.window.problem.MissionScheduler;
import com.smousseur.orbitlab.states.mission.ScenarioAppState;
import com.smousseur.orbitlab.ui.UiLayers;
import com.smousseur.orbitlab.ui.component.NoticeCard;
import com.smousseur.orbitlab.ui.component.NoticeQueue;
import com.smousseur.orbitlab.ui.component.TextFit;
import com.smousseur.orbitlab.ui.mission.wizard.WizardPrefill;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import org.orekit.time.AbsoluteDate;

/**
 * Plays what a user goes through from an empty list to a mission worth computing, and every way it
 * can go wrong: what the windows propose, what they lose, and whether a failure is said.
 *
 * <p>A probe, not a test: run with {@code -Dorbitlab.probe=true --tests '*Ui10JourneyProbe*'}, and
 * with {@code -Dorbitlab.probe.set=<name> -Dorbitlab.probe.against=<name>} to keep the images and
 * to compare them, see {@link ProbeAlbum}.
 *
 * <p>The windows are the real ones, but nothing computes: the missions already computed are made
 * up, and a computation that fails is one that says it has. Each situation keeps its name, its
 * image and its question from one run to the next. When the way to it changes, the gestures change
 * and nothing else does.
 */
@EnabledIfSystemProperty(named = "orbitlab.probe", matches = "true")
class Ui10JourneyProbe {

  @Test
  void playTheJourney(@TempDir Path scenarios) throws Exception {
    ProbeAlbum album = ProbeAlbum.open("ui10", "journey");
    Journey journey = new Journey(album.directory(), scenarios);
    try {
      journey.play();
    } finally {
      journey.giveTheFolderBack();
    }
    System.out.print(album.compare());
  }

  private static final class Journey extends InterfaceProbeApp {

    private static final String DATE = "2026-12-20 10:00:00";
    private static final String FAILURE = "The upper stage runs dry before the target orbit";
    private static final String NEW_MISSION = "+ New mission";
    private static final String COMPUTED = "Radar mapper";
    private static final String RELAY = "Geostationary relay";
    private static final String UNTOUCHED = "Ocean altimeter";
    private static final String SHATTERED = "Shattered search";
    private static final String MOON = "Moon flyby";
    private static final String BEHIND_THE_MOON = "Behind the Moon";
    private static final String WAITING = "Waiting its turn";
    private static final String SCENARIO = "evening session";
    private static final String LONG_NAME =
        "Sun-synchronous observation demonstrator of the northern coasts and polar seas";
    private static final String ANNOUNCED = "Sea ice survey";
    private static final int FAILURES = 4;

    /** How far the management window is moved, in pixels, to show the panel it opens over. */
    private static final float OFF_THE_PANEL = 60f;

    /** How the interface may word a failure; the status of a mission, in capitals, is not one. */
    private static final Pattern SAYS_SO =
        Pattern.compile(
            "[Cc]annot|[Cc]ould not|[Uu]nable|[Ff]ailed|[Rr]ejected|[Nn]ot (restored|saved|opened)"
                + "|[Ll]eft out|[Ss]et aside");

    private final ProbeVerdicts verdicts = new ProbeVerdicts();
    private final Path scenarios;
    private final AtomicBoolean shattered = new AtomicBoolean();

    private ScenarioAppState scenarioState;
    private Runnable folderBack = () -> {};

    Journey(Path out, Path scenarios) {
      super(out);
      this.scenarios = scenarios;
    }

    @Override
    void script() {
      scriptEmpty();
      scriptCreation();
      scriptLosses();
      scriptCreationError();
      scriptScenarios();
      scriptNotices();
      scriptSearch();
    }

    @Override
    String report() {
      return verdicts.report();
    }

    // -------------------------------------------------------------------------------------------
    // Script
    // -------------------------------------------------------------------------------------------

    private void scriptEmpty() {
      then(
          () -> {
            startAfresh();
          });
      openMissionPanel();
      then(() -> publish(new EventBus.UiNavigationEvent.OpenMissionManagement()));
      then(
          () -> management().move(OFF_THE_PANEL, 0f, 0f),
          () -> {
            String name = "01-empty-windows";
            capture(name);
            management().move(-OFF_THE_PANEL, 0f, 0f);
            verdicts.ask(
                name,
                "does the empty list name the next step?",
                reads(management(), "Create your first mission"),
                true,
                "L1");
            verdicts.ask(
                name,
                "does the empty panel say why it is?",
                reads(displayPanel(), "No computed mission yet"),
                true,
                "L5");
            verdicts.ask(
                name,
                "is \"Hide all\" gone from the empty panel?",
                !reads(displayPanel(), "Hide all"),
                true,
                "L5");
            verdicts.note(name, "list " + texts(management()) + ", panel " + texts(displayPanel()));
          });
    }

    private void scriptCreation() {
      then(() -> click(management(), NEW_MISSION));
      then(() -> click(modal(), "PARAMETERS"));
      then(() -> launchDate().setText(DATE));
      then(() -> click(modal(), "LAUNCHER"));
      then(() -> click(modal(), "Create"));
      then(
          () -> await(() -> entries().size() == 1 && isDraft(entries().getFirst()), 60),
          () -> {
            String name = "02-created";
            capture(name);
            verdicts.ask(
                name,
                "is the mission just created selected?",
                reads(management(), "[ DRAFT ]"),
                true,
                "L1");
          });
      for (int i = 2; i <= 8; i++) {
        String mission = "Mission " + i;
        then(() -> create(mission, MissionType.LEO, Map.of()));
      }
      then(
          () -> await(() -> entries().size() == 8 && isDraft(entries().getLast()), 60),
          () -> {
            String name = "03-eighth-created";
            capture(name);
            verdicts.ask(
                name,
                "is the eighth mission on the page shown?",
                row("Mission 8").isPresent(),
                true,
                "L1");
          });
      then(
          () -> {
            MissionEntry failed = entry("Mission 3");
            failed.mission().setStatus(MissionStatus.FAILED);
            failed.setLastError(FAILURE);
          },
          () -> {
            String name = "04-failed-unselected";
            capture(name);
            verdicts.ask(
                name,
                "is the reason of an unselected failure on screen?",
                texts(guiNode).stream().anyMatch(text -> text.contains("runs dry")),
                true,
                "L5");
          });
    }

    /** What is done to a mission that has a trajectory, and whether it still has it afterwards. */
    private void scriptLosses() {
      then(
          () -> {
            startAfresh();
            for (String mission : List.of(COMPUTED, UNTOUCHED)) {
              context
                  .missionContext()
                  .addMission(SyntheticMissions.ready(mission, MissionType.LEO, launch()));
            }
            context
                .missionContext()
                .addMission(SyntheticMissions.ready(RELAY, MissionType.GEO, launch()));
          });
      then(() -> hover(modeCell("fast", COMPUTED), true));
      then(() -> click(modeCell("balanced", COMPUTED)));
      then(this::confirmIfAsked);
      then(
          () -> hover(management(), false),
          () -> {
            String name = "05-mode-changed";
            capture(name);
            verdicts.ask(
                name,
                "does a mission keep its trajectory when its mode changes?",
                entry(COMPUTED).getEphemeris().isPresent(),
                true,
                "L2");
          });
      then(() -> click(iconOf(UNTOUCHED, "icon-action-edit-white").getParent()));
      then(() -> click(modal(), "LAUNCHER"));
      then(() -> click(modal(), "Update"));
      then(this::confirmIfAsked);
      then(() -> await(this::nothingIsUpdating, 60));
      then(
          () -> await(this::nothingIsUpdating, 60),
          () -> {
            String name = "06-updated-unchanged";
            capture(name);
            verdicts.ask(
                name,
                "does a mission keep its trajectory through an unchanged \"Update\"?",
                entry(UNTOUCHED).getEphemeris().isPresent(),
                true,
                "L2");
          });
      then(() -> hover(modeCell("fast", RELAY), true), () -> capture("07-geo-modes"));
      then(
          () -> {
            Spatial balanced = modeCell("balanced", RELAY);
            if (balanced.getControl(MouseEventControl.class) != null) {
              click(balanced);
            }
          });
      then(this::confirmIfAsked);
      then(
          () -> hover(management(), false),
          () ->
              verdicts.ask(
                  "07-geo-modes",
                  "can \"Balanced\" be chosen for a geostationary mission?",
                  entry(RELAY).getChosenOptimizationType() == OptimizationType.BALANCED,
                  false,
                  "L2"));
      then(
          () -> click(row(COMPUTED).orElseThrow()),
          () -> {
            String name = "17-result-of-another-mode";
            capture(name);
            verdicts.ask(
                name,
                "does the footer say which mode the result comes from?",
                reads(management(), "Result computed in Fast"),
                true,
                "L2");
          });
      then(() -> click(iconOf(COMPUTED, "icon-action-edit-white").getParent()));
      then(() -> click(modal(), "PARAMETERS"));
      then(() -> missionName(COMPUTED).setText(COMPUTED + " II"));
      then(() -> click(modal(), "LAUNCHER"));
      then(
          () -> click(modal(), "Update"),
          () -> {
            String name = "18-updated-after-a-change";
            capture(name);
            verdicts.ask(
                name,
                "does an \"Update\" ask before it erases a trajectory?",
                reads(guiNode, "Discard the trajectory of \"" + COMPUTED + "\"?")
                    && entry(COMPUTED).getEphemeris().isPresent(),
                true,
                "L2");
          });
      then(this::confirmIfAsked);
      then(
          () -> await(this::nothingIsUpdating, 60),
          () ->
              verdicts.note(
                  "18-updated-after-a-change",
                  "once answered: "
                      + entry(COMPUTED + " II").mission().getStatus()
                      + " in "
                      + entry(COMPUTED + " II").getOptimizationType()));
      scriptLongName();
    }

    /**
     * The footer with the most it can say on its first line: a long name, and a result of another
     * mode than the one chosen, which makes its main button "Compute".
     */
    private void scriptLongName() {
      then(
          () -> {
            MissionEntry mission = SyntheticMissions.ready(LONG_NAME, MissionType.LEO, launch());
            mission.chooseOptimizationType(OptimizationType.PRECISE);
            context.missionContext().addMission(mission);
            context.missionContext().setSelectedMissionId(mission.id());
          },
          () -> {
            String name = "19-long-name";
            capture(name);
            Label shown =
                all(management(), Label.class).stream()
                    .filter(label -> label.getText().startsWith("Sun-synchronous"))
                    .filter(label -> label.getText().endsWith("..."))
                    .findFirst()
                    .orElse(null);
            Button main =
                all(management(), Button.class).stream()
                    .filter(button -> List.of("Compute", "Watch").contains(button.getText()))
                    .findFirst()
                    .orElse(null);
            Rect identity = shown == null ? null : Rect.drawn(shown.getParent());
            // The list's column headers say TYPE as well, higher up.
            Rect attributes =
                all(management(), Label.class).stream()
                    .filter(label -> "TYPE".equals(label.getText()))
                    .map(label -> Rect.drawn(label.getParent()))
                    .min(Comparator.comparingDouble(Rect::top))
                    .orElse(null);
            Rect button = main == null ? null : Rect.drawn(main);
            verdicts.ask(
                name,
                "is a long name cut before the main button?",
                identity != null && button != null && identity.right() < button.left(),
                true,
                "L4");
            verdicts.note(
                name,
                "identity line "
                    + identity
                    + ", attributes line "
                    + attributes
                    + ", main button "
                    + button);
          });
      then(
          () -> {
            MissionEntry mission = lunarOrbitFromKourou();
            mission.mission().setStatus(MissionStatus.CREATING);
            context.missionContext().addMission(mission);
            context.missionContext().setSelectedMissionId(mission.id());
          },
          () -> {
            String name = "20-lunar-search";
            capture(name);
            Rect attributes =
                all(management(), Label.class).stream()
                    .filter(label -> "TYPE".equals(label.getText()))
                    .map(label -> Rect.drawn(label.getParent()))
                    .min(Comparator.comparingDouble(Rect::top))
                    .orElse(null);
            Rect button =
                all(management(), Button.class).stream()
                    .filter(candidate -> "Compute".equals(candidate.getText()))
                    .findFirst()
                    .map(Rect::drawn)
                    .orElse(null);
            verdicts.note(name, "attributes line " + attributes + ", main button " + button);
          });
    }

    /**
     * The widest second line of the footer: the longest type, the launch date worded as the
     * earliest one, and the longest site name.
     */
    private MissionEntry lunarOrbitFromKourou() {
      Map<String, Object> values = new HashMap<>();
      values.put("MISSION_NAME", "Lunar orbiter");
      values.put("LAUNCH_SITE_NAME", "Kourou - French Guiana");
      values.put("LAUNCH_SITE_LAT", 5.236);
      values.put("LAUNCH_SITE_LONG", -52.769);
      values.put("LAUNCH_SITE_ALT", 14.0);
      values.put("LAUNCHER_TYPE", "FALCON_HEAVY");
      values.put("PAYLOAD_TYPE", "LUNAR_ORBITER");
      values.put("PAYLOAD_MASS", 2_000.0);
      values.put("LUNAR_ORBIT_ALT", 100.0);
      MissionEntry mission =
          new MissionEntry(MissionFactory.specFromWizardValues(values, MissionType.LUNAR_ORBIT));
      mission.setScheduledDate(launch());
      return mission;
    }

    /**
     * An error nobody planned for, in the middle of the search for a launch window. No value of the
     * wizard leads to one, so the line the search logs is made to fail instead: the error leaves
     * from the search itself.
     */
    private void scriptCreationError() {
      String name = "08-creation-error";
      ShatteringAppender appender = new ShatteringAppender(shattered);
      Logger search = (Logger) LogManager.getLogger(MissionScheduler.class);
      then(
          () -> {
            startAfresh();
            appender.start();
            search.addAppender(appender);
            create(SHATTERED, MissionType.LEO, Map.of("TARGET_RAAN", 120.0));
          });
      then(() -> await(shattered::get, 60));
      then(
          () -> search.removeAppender(appender),
          () -> {
            capture(name);
            verdicts.ask(
                name,
                "what becomes of a mission whose search breaks down?",
                shattered.get() ? entry(SHATTERED).mission().getStatus().name() : "not measured",
                MissionStatus.FAILED.name(),
                "L1");
          });
    }

    private void scriptScenarios() {
      Path good = scenarios.resolve("good");
      Path unreadable = scenarios.resolve("unreadable");
      Path blocked = scenarios.resolve("blocked");
      then(
          () -> {
            startAfresh();
            context
                .missionContext()
                .addMission(SyntheticMissions.ready(COMPUTED, MissionType.LEO, launch()));
            context
                .missionContext()
                .addMission(SyntheticMissions.ready(UNTOUCHED, MissionType.LEO, launch()));
            writeScenarios(good);
            refuseListing(unreadable);
            store(blocked, "a file where the folder should be");
          });

      closeNotices();
      then(
          () -> openScenarios(unreadable, ScenarioBrowserMode.OPEN),
          () -> {
            failure("09-scenario-folder", "unreadable scenario folder");
            verdicts.note("09-scenario-folder", "list " + texts(modal()));
          });
      then(this::giveTheFolderBack);

      closeNotices();
      then(() -> openScenarios(blocked, ScenarioBrowserMode.SAVE));
      then(() -> scenarioName().setText(SCENARIO));
      then(
          () -> click(modal(), "Save"),
          () -> failure("10-scenario-not-saved", "scenario that could not be saved"));

      closeNotices();
      then(() -> openScenarios(good, ScenarioBrowserMode.OPEN));
      then(() -> click(modal(), "broken"));
      then(() -> click(modal(), "Open"));
      then(
          this::confirmIfAsked,
          () -> failure("11-scenario-not-opened", "scenario that could not be opened"));

      closeNotices();
      then(() -> openScenarios(good, ScenarioBrowserMode.OPEN));
      then(() -> click(modal(), "half known"));
      then(() -> click(modal(), "Open"));
      then(this::confirmIfAsked);
      then(
          this::deleteWhatTheScenarioReplaces,
          () -> {
            failure("12-mission-rejected", "mission rejected at opening");
            verdicts.note(
                "12-mission-rejected", "missions restored: " + entries().size() + " of 2");
          });

      closeNotices();
      then(
          () ->
              context
                  .missionContext()
                  .addMission(new MissionEntry(entries().getFirst().mission())));
      then(() -> openScenarios(good, ScenarioBrowserMode.SAVE));
      then(() -> scenarioName().setText(SCENARIO));
      then(
          () -> click(modal(), "Save"),
          () -> {
            failure("13-mission-left-out", "mission left out at saving");
            int saved = new ScenarioStore(good).read(SCENARIO).missions().size();
            verdicts.note(
                "13-mission-left-out", "missions saved: " + saved + " of " + entries().size());
          });
    }

    /**
     * The cards themselves, with missions that compute nothing: what a success offers, what the
     * wizard greys, how many stand at once, what ESC leaves, and how a long name is cut.
     */
    private void scriptNotices() {
      closeNotices();
      then(
          () -> {
            startAfresh();
            MissionEntry followed = SyntheticMissions.ready(UNTOUCHED, MissionType.LEO, launch());
            context.missionContext().addMission(followed);
            context.missionContext().setTelemetryFocusMissionId(followed.id());
            context
                .missionContext()
                .addMission(SyntheticMissions.mission(COMPUTED, MissionType.LEO, launch()));
          });
      then(
          () -> SyntheticMissions.compute(entry(COMPUTED), launch()),
          () -> {
            String name = "21-ready-announced";
            capture(name);
            Optional<NoticeCard> card = notice(COMPUTED + " is ready");
            verdicts.ask(
                name,
                "does a card announce the computed mission, with \"Watch\"?",
                card.isPresent() && watch(card.get()).isPresent(),
                true,
                "L5");
          });
      then(
          () -> notice(COMPUTED + " is ready").flatMap(Journey::watch).ifPresent(Button::click),
          () -> {
            String name = "21-ready-announced";
            boolean followed =
                entry(COMPUTED).id().equals(context.missionContext().getTelemetryFocusMissionId());
            verdicts.ask(
                name,
                "after \"Watch\", is the mission followed and its card gone?",
                followed && notices().isEmpty(),
                true,
                "L5");
            verdicts.note(name, "followed: " + followed + ", cards left: " + notices().size());
          });

      then(
          () ->
              context
                  .missionContext()
                  .addMission(SyntheticMissions.mission(ANNOUNCED, MissionType.LEO, launch())));
      then(() -> SyntheticMissions.compute(entry(ANNOUNCED), launch()));
      then(() -> publish(new EventBus.UiNavigationEvent.OpenMissionManagement()));
      String cards = "22-cards-and-the-wizard";
      then(
          () -> click(management(), NEW_MISSION),
          () -> {
            capture(cards);
            verdicts.ask(
                cards,
                "are the cards out of sight while the wizard is open?",
                notices().isEmpty(),
                true,
                "L5");
          });
      then(
          () -> click(modal(), "Cancel"),
          () ->
              verdicts.ask(
                  cards,
                  "is the card back once it is closed, with \"Watch\" active?",
                  announced(),
                  "active",
                  "L5"));
      then(
          () -> openScenarios(scenarios.resolve("good"), ScenarioBrowserMode.OPEN),
          () ->
              verdicts.ask(
                  cards,
                  "is \"Watch\" greyed while the scenario browser is open?",
                  announced(),
                  "greyed",
                  "L5"));
      then(() -> click(modal(), "Cancel"));

      String[] standing = new String[1];
      then(
          () -> {
            startAfresh();
            for (int i = 1; i <= FAILURES; i++) {
              context
                  .missionContext()
                  .addMission(SyntheticMissions.mission("Failure " + i, MissionType.LEO, launch()));
            }
          });
      then(
          () -> {
            for (int i = 1; i <= FAILURES; i++) {
              MissionEntry failed = entry("Failure " + i);
              failed.mission().setStatus(MissionStatus.FAILED);
              failed.setLastError(FAILURE);
            }
          },
          () -> {
            capture("23-four-failures");
            standing[0] = String.valueOf(notices().size());
            verdicts.note("23-four-failures", "cards: " + titles());
          });
      then(
          () -> closeNotice(notices().getFirst()),
          () -> {
            boolean fourthIn = notice("Failure " + FAILURES + " failed").isPresent();
            verdicts.ask(
                "23-four-failures",
                "do four failures stand as three cards, the fourth coming in once one is closed?",
                standing[0] + (fourthIn ? ", then the fourth" : ", the fourth still waiting"),
                NoticeQueue.MAX_SHOWN + ", then the fourth",
                "L5");
            verdicts.note("23-four-failures", "cards after one is closed: " + titles());
          });

      int[] beforeEscape = new int[1];
      then(
          () -> {
            beforeEscape[0] = notices().size();
            escape(true);
          });
      then(
          () -> escape(false),
          () -> {
            String name = "24-after-escape";
            capture(name);
            verdicts.ask(
                name,
                "do the cards stay after ESC?",
                beforeEscape[0] > 0 && notices().size() == beforeEscape[0],
                true,
                "L5");
            verdicts.note(
                name, "cards " + beforeEscape[0] + " before, " + notices().size() + " after");
          });

      closeNotices();
      then(
          () -> {
            startAfresh();
            context
                .missionContext()
                .addMission(SyntheticMissions.mission(LONG_NAME, MissionType.LEO, launch()));
          });
      then(
          () -> {
            MissionEntry failed = entry(LONG_NAME);
            failed.mission().setStatus(MissionStatus.FAILED);
            failed.setLastError(FAILURE);
          },
          () -> {
            String name = "25-long-name-on-a-card";
            capture(name);
            String title =
                notices().stream()
                    .flatMap(card -> texts(card).stream())
                    .filter(text -> text.endsWith(" failed"))
                    .findFirst()
                    .orElse("");
            boolean width =
                notices().stream().allMatch(card -> card.getSize().x == NoticeCard.WIDTH);
            verdicts.ask(
                name,
                "is a long name cut in the title of its card?",
                title.endsWith(TextFit.MARK + " failed") && width,
                true,
                "L5");
            verdicts.note(
                name, "title \"" + title + "\", cards " + NoticeCard.WIDTH + " px wide: " + width);
          });
      closeNotices();
    }

    /**
     * The search for a lunar window holds the only creation thread for about a minute, and two
     * missions are created behind it: one with nothing to search, and one that has to wait. Last,
     * since no other window can be searched before it is over.
     *
     * <p>How long the search has run is on the last image, which may differ by a second or two from
     * one run to the next.
     */
    private void scriptSearch() {
      String name = "14-created-behind-a-search";
      then(
          () -> {
            startAfresh();
            create(MOON, MissionType.LUNAR_FLYBY, Map.of());
          });
      then(() -> await(() -> entries().size() == 1, 60));
      then(() -> create(BEHIND_THE_MOON, MissionType.LEO, Map.of()));
      // What picking another card does, in a wizard opened meanwhile.
      then(
          () -> context.missionContext().setSelectedMissionType(MissionType.GEO),
          () -> {
            capture(name);
            verdicts.ask(
                name,
                "is a mission created behind a search in the list at once?",
                row(BEHIND_THE_MOON).isPresent(),
                true,
                "L1");
          });
      then(
          () -> create(WAITING, MissionType.LEO, Map.of("TARGET_RAAN", 120.0)),
          () -> {
            String waiting = "15-waiting-behind-a-search";
            capture(waiting);
            verdicts.ask(
                waiting,
                "does a search that waits for another one say so?",
                reads(management(), "Waiting for another search..."),
                true,
                "L1");
          });
      then(
          () -> click(row(MOON).orElseThrow()),
          () -> {
            String running = "16-search-running";
            capture(running);
            verdicts.ask(
                running,
                "does a search that runs say so?",
                texts(management()).stream()
                    .anyMatch(text -> text.startsWith("Looking for a launch window...")),
                true,
                "L1");
          });
      then(() -> await(() -> entry(MOON).mission().getStatus() != MissionStatus.CREATING, 200));
      then(
          () -> await(() -> isDraft(entry(WAITING)), 60),
          () -> {
            verdicts.ask(
                name,
                "is it there once the search is over, with its type?",
                entries().stream()
                    .filter(entry -> BEHIND_THE_MOON.equals(entry.mission().getName()))
                    .flatMap(entry -> entry.spec().stream())
                    .map(spec -> spec.type().name())
                    .findFirst()
                    .orElse("lost"),
                MissionType.LEO.name(),
                "L1");
            verdicts.note(
                name,
                "lunar window found: "
                    + entry(MOON).getScheduledDate().map(AbsoluteDate::toString).orElse("none")
                    + ", then RAAN 120 at "
                    + entry(WAITING).getScheduledDate().map(AbsoluteDate::toString).orElse("none"));
          });
    }

    // -------------------------------------------------------------------------------------------
    // Gestures
    // -------------------------------------------------------------------------------------------

    /** Empties the session; the windows stay as they are. */
    private void startAfresh() {
      entries().forEach(entry -> context.missionContext().removeMission(entry.id()));
      context.missionContext().setSelectedMissionId(null);
      context.missionContext().setTelemetryFocusMissionId(null);
    }

    /** What the last step of the wizard sends when "Create" is clicked. */
    private void create(String mission, MissionType type, Map<String, Object> more) {
      boolean lunar = type == MissionType.LUNAR_FLYBY;
      Map<String, Object> values = new HashMap<>();
      values.put("MISSION_NAME", mission);
      values.put("LAUNCH_SITE_NAME", lunar ? "Cape Canaveral" : "Kourou - French Guiana");
      values.put("LAUNCH_SITE_LAT", lunar ? 28.5 : 5.23);
      values.put("LAUNCH_SITE_LONG", lunar ? -80.6 : -52.77);
      values.put("LAUNCH_SITE_ALT", 0.0);
      values.put("LAUNCHER_TYPE", "FALCON_HEAVY");
      values.put("PAYLOAD_TYPE", "EARTH_OBS_SAT");
      values.put("PAYLOAD_MASS", 2_000.0);
      values.put("LEO_PERIGEE_ALT", 400.0);
      values.put("LEO_APOGEE_ALT", 400.0);
      values.put("LUNAR_PERILUNE_ALT", 200.0);
      values.put("LAUNCH_DATE", DATE);
      values.putAll(more);
      context.missionContext().setSelectedMissionType(type);
      publish(new EventBus.UiNavigationEvent.CreateMission(type, values));
      publish(new EventBus.UiNavigationEvent.OpenMissionManagement());
    }

    /** Says yes to the confirmation on screen, if this version of the interface asks one. */
    private void confirmIfAsked() {
      boolean asked =
          context.guiGraph().getModalNode().getChildren().stream()
              .anyMatch(
                  child ->
                      child.getLocalTranslation().z == UiLayers.DIALOG
                          && child.getControl(GuiControl.class) != null);
      if (asked) {
        all(dialog(), Button.class).stream()
            .filter(button -> !"Cancel".equals(button.getText()))
            .findFirst()
            .orElseThrow()
            .click();
      }
    }

    private void openScenarios(Path folder, ScenarioBrowserMode mode) {
      if (scenarioState != null) {
        stateManager.detach(scenarioState);
      }
      scenarioState = new ScenarioAppState(context, new ScenarioStore(folder));
      stateManager.attach(scenarioState);
      publish(new EventBus.UiNavigationEvent.OpenScenarioBrowser(mode));
    }

    /** Deleting the missions a scenario replaces belongs to a state that is not mounted here. */
    private void deleteWhatTheScenarioReplaces() {
      for (EventBus.MissionActionRequest request = context.eventBus().pollMissionAction();
          request != null;
          request = context.eventBus().pollMissionAction()) {
        if (request.action() == EventBus.MissionAction.DELETE) {
          context.missionContext().removeMission(request.missionId());
        }
      }
    }

    private void await(BooleanSupplier done, int seconds) {
      long limit = System.nanoTime() + seconds * 1_000_000_000L;
      while (!done.getAsBoolean() && System.nanoTime() < limit) {
        try {
          Thread.sleep(20);
        } catch (InterruptedException e) {
          throw new IllegalStateException(e);
        }
      }
    }

    // -------------------------------------------------------------------------------------------
    // Scenario files
    // -------------------------------------------------------------------------------------------

    /** One that is no scenario at all, and one of two missions whose first launcher is unknown. */
    private void writeScenarios(Path folder) {
      ScenarioStore store = new ScenarioStore(folder);
      ScenarioFile session =
          ScenarioSession.capture(entries(), WizardPrefill::fromEntry, context.clock().now())
              .file();
      // The list shows when a scenario was saved, which would change the image at every run.
      store.write(
          "half known",
          new ScenarioFile(
              ScenarioFile.CURRENT_FORMAT_VERSION, START, session.clockDate(), session.missions()));
      try {
        Path file = store.pathFor("half known");
        Files.writeString(file, Files.readString(file).replaceFirst("FALCON_HEAVY", "SATURN_V"));
      } catch (IOException e) {
        throw new UncheckedIOException(e);
      }
      store(store.pathFor("broken"), "not a scenario");
    }

    private static void store(Path file, String text) {
      try {
        Files.writeString(file, text);
      } catch (IOException e) {
        throw new UncheckedIOException(e);
      }
    }

    private void refuseListing(Path folder) {
      try {
        Files.createDirectories(folder);
        AclFileAttributeView view = Files.getFileAttributeView(folder, AclFileAttributeView.class);
        if (view == null) {
          Files.setPosixFilePermissions(folder, PosixFilePermissions.fromString("---------"));
          folderBack =
              () -> {
                try {
                  Files.setPosixFilePermissions(
                      folder, PosixFilePermissions.fromString("rwx------"));
                } catch (IOException e) {
                  throw new UncheckedIOException(e);
                }
              };
          return;
        }
        List<AclEntry> before = view.getAcl();
        List<AclEntry> refusing = new ArrayList<>(before);
        refusing.addFirst(
            AclEntry.newBuilder()
                .setType(AclEntryType.DENY)
                // Not the principal of the user's name: Windows resolves it to the computer's
                // account, which bears the same name, and the folder stays readable.
                .setPrincipal(Files.getOwner(folder))
                .setPermissions(AclEntryPermission.LIST_DIRECTORY)
                .build());
        view.setAcl(refusing);
        folderBack =
            () -> {
              try {
                view.setAcl(before);
              } catch (IOException e) {
                throw new UncheckedIOException(e);
              }
            };
      } catch (IOException e) {
        throw new UncheckedIOException(e);
      }
    }

    /** Lets the folder be read again, without which it could not even be deleted. */
    void giveTheFolderBack() {
      folderBack.run();
      folderBack = () -> {};
    }

    // -------------------------------------------------------------------------------------------
    // Reading
    // -------------------------------------------------------------------------------------------

    private void failure(String name, String what) {
      capture(name);
      List<String> said =
          texts(guiNode).stream().filter(text -> SAYS_SO.matcher(text).find()).toList();
      verdicts.ask(name, "is this said on screen: " + what + "?", !said.isEmpty(), true, "L5");
      verdicts.note(name, said.isEmpty() ? "nothing says so" : "said: " + said);
    }

    private Optional<NoticeCard> notice(String title) {
      return notices().stream().filter(card -> reads(card, title)).findFirst();
    }

    /** Whether the card of the mission announced ready is there, and offers "Watch". */
    private String announced() {
      return notice(ANNOUNCED + " is ready")
          .flatMap(Journey::watch)
          .map(watch -> watch.isEnabled() ? "active" : "greyed")
          .orElse("no card");
    }

    private List<String> titles() {
      return notices().stream().map(card -> texts(card).stream().findFirst().orElse("")).toList();
    }

    private static Optional<Button> watch(NoticeCard card) {
      return all(card, Button.class).stream()
          .filter(button -> "Watch".equals(button.getText().strip()))
          .findFirst();
    }

    private void escape(boolean pressed) {
      asTheWindowWould(
          () ->
              inputManager.onKeyEvent(
                  new KeyInputEvent(KeyInput.KEY_ESCAPE, (char) 27, pressed, false)));
    }

    private List<MissionEntry> entries() {
      return List.copyOf(context.missionContext().getMissions());
    }

    private MissionEntry entry(String mission) {
      return entries().stream()
          .filter(entry -> mission.equals(entry.mission().getName()))
          .findFirst()
          .orElseThrow(() -> new IllegalStateException("no mission is called " + mission));
    }

    private static boolean isDraft(MissionEntry entry) {
      return entry.mission().getStatus() == MissionStatus.DRAFT;
    }

    private boolean nothingIsUpdating() {
      return entries().stream()
          .noneMatch(entry -> entry.mission().getStatus() == MissionStatus.UPDATING);
    }

    private AbsoluteDate launch() {
      return TimeConverter.parseUtcDate(DATE).orElseThrow();
    }

    /**
     * The row of a mission in the list. Its name alone is not enough to tell it: the footer writes
     * that of the selected mission too, but has no icon beside it.
     */
    private Optional<Spatial> row(String mission) {
      return all(management(), Label.class).stream()
          .filter(label -> mission.equals(label.getText()))
          .<Spatial>map(Label::getParent)
          .filter(row -> icon(row, "icon-action-delete-white").isPresent())
          .findFirst();
    }

    private static Optional<Geometry> icon(Spatial surface, String texture) {
      return all(surface, Geometry.class).stream()
          .filter(geometry -> texture.equals(textureOf(geometry)))
          .findFirst();
    }

    private Geometry iconOf(String mission, String texture) {
      return row(mission).flatMap(row -> icon(row, texture)).orElseThrow();
    }

    private Spatial modeCell(String mode, String mission) {
      return iconOf(mission, "mode-" + mode + "-white").getParent().getParent();
    }

    private TextField missionName(String name) {
      return all(modal(), TextField.class).stream()
          .filter(field -> name.equals(field.getText()))
          .findFirst()
          .orElseThrow();
    }

    private TextField launchDate() {
      return all(modal(), TextField.class).stream()
          .filter(field -> TimeConverter.parseUtcDate(field.getText()).isPresent())
          .findFirst()
          .orElseThrow();
    }

    private TextField scenarioName() {
      return all(modal(), TextField.class).getFirst();
    }

    private static boolean reads(Spatial surface, String text) {
      return texts(surface).contains(text);
    }

    /** All that is written on a surface and drawn. */
    private static List<String> texts(Spatial surface) {
      return all(surface, BitmapText.class).stream()
          .filter(text -> text.getCullHint() != CullHint.Always)
          .map(text -> Optional.ofNullable(text.getText()).orElse("").strip())
          .filter(text -> !text.isEmpty())
          .toList();
    }
  }

  /** Throws in the thread that logs, at the line that says which launch window was found. */
  private static final class ShatteringAppender extends AbstractAppender {

    private final AtomicBoolean shattered;

    ShatteringAppender(AtomicBoolean shattered) {
      super("shattering", null, null, false, Property.EMPTY_ARRAY);
      this.shattered = shattered;
    }

    @Override
    public void append(LogEvent event) {
      if (event.getMessage().getFormattedMessage().startsWith("Launch window for")) {
        shattered.set(true);
        throw new IllegalStateException("broken on purpose, in the middle of the search");
      }
    }
  }
}
