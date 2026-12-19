package com.smousseur.orbitlab.measure;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.jme3.collision.CollisionResults;
import com.jme3.font.BitmapText;
import com.jme3.input.InputManager;
import com.jme3.input.KeyInput;
import com.jme3.input.event.KeyInputEvent;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Ray;
import com.jme3.math.Vector3f;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.Button;
import com.simsilica.lemur.GuiGlobals;
import com.simsilica.lemur.TextField;
import com.smousseur.orbitlab.engine.events.EventBus;
import com.smousseur.orbitlab.engine.events.ScenarioBrowserMode;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.scenario.ScenarioStore;
import com.smousseur.orbitlab.simulation.mission.scenario.model.ScenarioFile;
import com.smousseur.orbitlab.states.mission.ScenarioAppState;
import com.smousseur.orbitlab.states.time.SimulationClockAppState;
import com.smousseur.orbitlab.ui.UiLayers;
import com.smousseur.orbitlab.ui.form.ConfirmDialog;
import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import org.orekit.time.AbsoluteDate;

/**
 * Presses the keys and clicks the buttons a headless test cannot: what Space, Enter and Tab do once
 * a button has been clicked, how far a button without a box answers, what a click on a disabled
 * button does, and what a confirmation makes of a very long name.
 *
 * <p>A probe, not a test: run with {@code -Dorbitlab.probe=true --tests '*Ui9ButtonInputProbe*'}.
 * The report goes to {@code build/ui9-buttons/}. Unlike the probes that measure, it fails when one
 * of its checks does not hold: each is a behaviour, not a figure.
 */
@EnabledIfSystemProperty(named = "orbitlab.probe", matches = "true")
class Ui9ButtonInputProbe {

  private static final Path OUT = Path.of("build", "ui9-buttons");

  /** How many times Tab is pressed on the parameters step: enough to leave its fields. */
  private static final int TABS = 12;

  private static final String LONG_NAME =
      "Geostationary relay for the southern hemisphere, second flight";

  /** What a confirmation leaves to its question: its width less its two paddings. */
  private static final float QUESTION_ROOM = 380f - 2 * 24f;

  @Test
  void pressTheKeysAndClickTheButtons(@TempDir Path scenarios) throws Exception {
    InputApp app = new InputApp(scenarios);
    app.play();
    assertEquals(List.of(), app.failures);
  }

  private static final class InputApp extends InterfaceProbeApp {

    private final List<String> failures = new ArrayList<>();

    private final Path scenarioFolder;
    private final List<String> lines = new ArrayList<>();
    private final Set<Spatial> focused = new HashSet<>();

    private AbsoluteDate before;
    private Button clicked;
    private ColorRGBA colour;
    private ConfirmDialog dialog;
    private int clicks;

    InputApp(Path scenarioFolder) {
      super(OUT);
      this.scenarioFolder = scenarioFolder;
    }

    @Override
    void script() {
      ScenarioStore store = new ScenarioStore(scenarioFolder);
      store.write(
          "scenario-1",
          new ScenarioFile(ScenarioFile.CURRENT_FORMAT_VERSION, START, START, List.of()));
      stateManager.attachAll(
          new SimulationClockAppState(context), new ScenarioAppState(context, store));

      scriptKeysAfterAClick();
      scriptTextButtons();
      scriptTab();
      scriptLongName();
      scriptDisabledButton();
    }

    // -------------------------------------------------------------------------------------------
    // Script
    // -------------------------------------------------------------------------------------------

    /**
     * START moves the clock to the start of the mission and pauses it. A key that clicks it again
     * shows there: the clock is moved away before each of the two Enter keys, and Space has to
     * play.
     */
    private void scriptKeysAfterAClick() {
      then(() -> {});
      then(
          () -> clickAndRemember(button(missionTimeline(), "|< START")),
          () -> {
            check("START pauses the clock", !context.clock().isPlaying());
            checkKeepsItsColour("START");
          });
      then(this::moveTheClockAway);
      press(KeyInput.KEY_RETURN, '\r');
      then(() -> {}, () -> check("Enter does not click START again", stayedPut()));
      then(this::moveTheClockAway);
      press(KeyInput.KEY_NUMPADENTER, '\r');
      then(() -> {}, () -> check("numpad Enter does not click START again", stayedPut()));
      press(KeyInput.KEY_SPACE, ' ');
      then(() -> {}, () -> check("Space plays", context.clock().isPlaying()));
      press(KeyInput.KEY_SPACE, ' ');
      then(() -> {}, () -> check("a second Space pauses", !context.clock().isPlaying()));
    }

    /** The buttons without a box: nothing shows how far they answer, and it has to be all of it. */
    private void scriptTextButtons() {
      then(
          () -> publish(new EventBus.UiNavigationEvent.OpenMissionDisplay()),
          () -> {
            checkAnswersAllOver(displayPanel(), "Manage");
            checkAnswersAllOver(displayPanel(), "Hide all");
            check("Hide all is offered", button(displayPanel(), "Hide all").isEnabled());
          });
      then(
          () -> {
            click(button(displayPanel(), "Hide all"));
            applyVisibilityRequests();
          },
          () -> {
            check(
                "Hide all hides every mission",
                context.missionContext().getMissions().stream().noneMatch(MissionEntry::isVisible));
            check(
                "Hide all is disabled once none is left",
                !button(displayPanel(), "Hide all").isEnabled());
          });
      then(
          () -> clickAndRemember(button(displayPanel(), "Manage")),
          () -> {
            checkKeepsItsColour("Manage");
            checkAnswersAllOver(management(), "Details >");
          });
      then(
          () -> click(button(management(), "Details >")),
          () -> checkAnswersAllOver(management(), "< Back"));
      then(() -> context.hudSurfaces().dismissTopmost());
    }

    /** Tab goes from field to field, and a field validates what it holds when it is left. */
    private void scriptTab() {
      then(() -> publish(new EventBus.UiNavigationEvent.OpenMissionWizard()));
      then(() -> click(modal(), "PARAMETERS"));
      then(
          () -> GuiGlobals.getInstance().requestFocus(all(modal(), TextField.class).getFirst()),
          this::readFocus);
      for (int i = 0; i < TABS; i++) {
        press(KeyInput.KEY_TAB, '\t');
        then(() -> {}, this::readFocus);
      }
      then(
          () -> {},
          () ->
              check(
                  "Tab reaches another element every time, " + focused.size() + " in all",
                  focused.size() == TABS + 1));
      then(() -> click(button(modal(), "Cancel")));
    }

    /** Nothing limits a name: the question cuts it, and says so, rather than leave the dialog. */
    private void scriptLongName() {
      then(
          () -> {
            dialog = ConfirmDialog.forLossOf("Delete", LONG_NAME);
            dialog.attachTo(context.guiGraph().getModalNode());
            dialog.update(cam);
          },
          () -> {
            BitmapText drawn = all(dialog(), BitmapText.class).getFirst();
            String question = drawn.getText();
            float width = drawn.getFont().getLineWidth(question);
            lines.add(String.format(Locale.ROOT, "  %s on %.0f px%n", question, width));
            check(
                "a name too long is cut, not the question",
                question.matches("Delete \".+\\.\\.\\.\"\\?"));
            check("the question stays inside its dialog", width <= QUESTION_ROOM);
            capture("dialog-long-name");
          });
      then(() -> dialog.close());
    }

    private void scriptDisabledButton() {
      then(
          () ->
              publish(
                  new EventBus.UiNavigationEvent.OpenScenarioBrowser(ScenarioBrowserMode.OPEN)));
      then(
          () -> {
            button(modal(), "Open").addClickCommands(source -> clicks++);
            click(button(modal(), "Open"));
          },
          () -> check("Open does not answer while no scenario is chosen", clicks == 0));
      then(() -> click(modal(), "scenario-1"));
      then(
          () -> click(button(modal(), "Open")),
          () -> {
            check("Open answers once one is chosen", clicks == 1);
            check("it asks before replacing the missions", dialogShown());
          });
    }

    // -------------------------------------------------------------------------------------------
    // Gestures
    // -------------------------------------------------------------------------------------------

    private void clickAndRemember(Button button) {
      clicked = button;
      colour = drawnColour(button);
      click(button);
    }

    /** Does what the state that renders the missions would: it needs a scene, and has none here. */
    private void applyVisibilityRequests() {
      for (var request = context.eventBus().pollMissionAction();
          request != null;
          request = context.eventBus().pollMissionAction()) {
        MissionEntry entry =
            context.missionContext().findMission(request.missionId()).orElseThrow();
        entry.setVisible(!entry.isVisible());
      }
    }

    private void moveTheClockAway() {
      context.clock().seek(followed.mission().getInitialDate());
      before = context.clock().now();
    }

    private void press(int code, char character) {
      then(() -> key(code, character, true));
      then(() -> key(code, character, false));
    }

    /**
     * Hands a key to the input manager as the window would. It refuses events outside the moment it
     * polls its devices, and an off-screen surface has no keyboard to poll.
     */
    @SuppressWarnings("PMD.AvoidAccessibilityAlteration")
    private void key(int code, char character, boolean pressed) {
      try {
        Field permitted = InputManager.class.getDeclaredField("eventsPermitted");
        permitted.setAccessible(true);
        permitted.setBoolean(inputManager, true);
        inputManager.onKeyEvent(new KeyInputEvent(code, character, pressed, false));
        permitted.setBoolean(inputManager, false);
      } catch (ReflectiveOperationException e) {
        throw new IllegalStateException(e);
      }
    }

    private static Button button(Spatial surface, String text) {
      return all(surface, Button.class).stream()
          .filter(button -> text.equals(button.getText().strip()))
          .findFirst()
          .orElseThrow(() -> new IllegalStateException("no button reads \"" + text + '"'));
    }

    // -------------------------------------------------------------------------------------------
    // Readings
    // -------------------------------------------------------------------------------------------

    /** The button last clicked still has the keyboard focus: nothing has to show it. */
    private void checkKeepsItsColour(String name) {
      boolean focusedOn = GuiGlobals.getInstance().getFocusManagerState().getFocus() == clicked;
      check(name + " has the focus once clicked", focusedOn);
      check(name + " keeps its colour once clicked", colour.equals(drawnColour(clicked)));
    }

    private static ColorRGBA drawnColour(Button button) {
      return all(button, BitmapText.class).getFirst().getColor().clone();
    }

    /** Looks for a button under its own four corners, as the pointer does. */
    private void checkAnswersAllOver(Spatial surface, String name) {
      Button button = button(surface, name);
      Rect box = Rect.laidOut(button);
      boolean everywhere = true;
      for (float x : new float[] {box.left() + 1f, box.right() - 1f}) {
        for (float y : new float[] {box.bottom() + 1f, box.top() - 1f}) {
          CollisionResults hits = new CollisionResults();
          guiNode.collideWith(new Ray(new Vector3f(x, y, 1000f), new Vector3f(0, 0, -1f)), hits);
          everywhere &=
              hits.size() > 0 && button.hasChild(hits.getClosestCollision().getGeometry());
        }
      }
      check(
          String.format(
              Locale.ROOT,
              "%s answers over its %.0f x %.0f px",
              name,
              box.right() - box.left(),
              box.top() - box.bottom()),
          everywhere);
    }

    private boolean stayedPut() {
      return before.equals(context.clock().now()) && !context.clock().isPlaying();
    }

    private boolean dialogShown() {
      return context.guiGraph().getModalNode().getChildren().stream()
          .anyMatch(child -> child.getLocalTranslation().z == UiLayers.DIALOG);
    }

    private void readFocus() {
      Spatial focus = GuiGlobals.getInstance().getFocusManagerState().getFocus();
      focused.add(focus);
      lines.add(String.format(Locale.ROOT, "  focus on %s%n", nameOf(focus)));
    }

    private static String nameOf(Spatial focus) {
      return switch (focus) {
        case null -> "nothing";
        case TextField field -> "the field \"" + field.getText() + '"';
        case Button button when !button.getText().isBlank() ->
            "the button \"" + button.getText().strip() + '"';
        case Button button -> "a button " + button.getElementId();
        default -> focus.toString();
      };
    }

    private void check(String what, boolean holds) {
      lines.add(String.format(Locale.ROOT, "%-7s %s%n", holds ? "ok" : "FAILED", what));
      if (!holds) {
        failures.add(what);
      }
    }

    @Override
    String report() {
      return String.join("", lines);
    }
  }
}
