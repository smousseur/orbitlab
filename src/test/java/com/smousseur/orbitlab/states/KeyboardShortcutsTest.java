package com.smousseur.orbitlab.states;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import com.jme3.app.Application;
import com.jme3.app.state.BaseAppState;
import com.jme3.input.KeyInput;
import com.jme3.scene.Node;
import com.simsilica.lemur.GuiGlobals;
import com.simsilica.lemur.TextField;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.HudSurface;
import com.smousseur.orbitlab.app.view.ViewMode;
import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.states.camera.CameraTransitionAppState;
import com.smousseur.orbitlab.states.camera.ViewModeAppState;
import com.smousseur.orbitlab.states.time.SimulationClockAppState;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.SimulatedKeyboard;
import com.smousseur.orbitlab.ui.SimulatedKeyboard.Layout;
import com.smousseur.orbitlab.ui.UiLayers;
import com.smousseur.orbitlab.ui.form.FormStyles;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.orekit.time.AbsoluteDate;

/** When the keys of the clock and of the view answer, and which key slows the clock down. */
class KeyboardShortcutsTest {

  private static final double SPEED = 4.0;

  /** What a shortcut can change. */
  private record Scene(boolean playing, double speed, AbsoluteDate date, ViewMode view) {}

  private static HeadlessInterface app;

  private ApplicationContext context;
  private SimulatedKeyboard keyboard;
  private List<BaseAppState> states = List.of();

  /** The depth of the surface on screen, {@code null} while there is none. */
  private Float openLayer;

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
  void lookAtTheEarthOnAnAmericanKeyboard() {
    context = new ApplicationContext(null, new Node("root"), new Node("gui"));
    context.setCameraTransition(new CameraTransitionAppState(context));
    context
        .hudSurfaces()
        .register(new HudSurface("open", () -> openLayer, () -> openLayer != null, () -> {}));
    plug(Layout.QWERTY);
  }

  @AfterEach
  void leaveTheKeyboard() {
    GuiGlobals.getInstance().requestFocus(null);
    unplug();
  }

  @ParameterizedTest
  @ValueSource(
      ints = {
        KeyInput.KEY_SPACE,
        KeyInput.KEY_EQUALS,
        KeyInput.KEY_ADD,
        KeyInput.KEY_MINUS,
        KeyInput.KEY_SUBTRACT,
        KeyInput.KEY_BACK,
        KeyInput.KEY_LEFT,
        KeyInput.KEY_RIGHT,
        KeyInput.KEY_R
      })
  void aShortcutAnswersOnTheSceneAndNeitherInAFieldNorBehindAModal(int key) {
    Scene before = scene();

    TextField field = typeInAField("Moon");
    keyboard.type(key);
    assertEquals(before, scene(), "typed in a field");

    GuiGlobals.getInstance().requestFocus(null);
    openLayer = UiLayers.MODAL;
    keyboard.type(key);
    assertEquals(before, scene(), "behind a modal");

    openLayer = null;
    String text = field.getText();
    keyboard.type(key);
    assertNotEquals(before, scene(), "on the scene");
    assertEquals(text, field.getText(), "a field that was left");
  }

  /** What makes the keys above worth muting: the field does receive them. */
  @Test
  void aFieldStillReceivesWhatIsTyped() {
    TextField field = typeInAField("Moon");

    keyboard.type(KeyInput.KEY_SPACE);
    keyboard.type(KeyInput.KEY_R);

    assertEquals("Moon r", field.getText());
  }

  @Test
  void aConfirmationMutesTheShortcutsToo() {
    Scene before = scene();
    openLayer = UiLayers.DIALOG;

    keyboard.type(KeyInput.KEY_SPACE);

    assertEquals(before, scene());
  }

  @ParameterizedTest
  @ValueSource(floats = {UiLayers.WINDOW, UiLayers.MENU_DROPDOWN, UiLayers.TRACK_LIST})
  void aFreeWindowOrAMenuMutesNothing(float layer) {
    Scene before = scene();
    openLayer = layer;

    keyboard.type(KeyInput.KEY_SPACE);

    assertNotEquals(before, scene());
  }

  @Test
  void theKeyThatWritesAMinusSignHalvesTheSpeedOnAFrenchKeyboard() {
    plug(Layout.AZERTY);

    keyboard.type(KeyInput.KEY_MINUS);
    assertEquals(SPEED, context.clock().speed(), "it writes a parenthesis there");

    keyboard.type(KeyInput.KEY_6);
    assertEquals(SPEED / 2, context.clock().speed());
  }

  @Test
  void theKeyThatWritesAMinusSignHalvesTheSpeedOnAnAmericanKeyboard() {
    keyboard.type(KeyInput.KEY_6);
    assertEquals(SPEED, context.clock().speed(), "it writes a digit there");

    keyboard.type(KeyInput.KEY_MINUS);
    assertEquals(SPEED / 2, context.clock().speed());
  }

  /** The numeric pad writes a minus sign too: it must not count twice. */
  @Test
  void theNumericPadHalvesTheSpeedOnce() {
    keyboard.type(KeyInput.KEY_SUBTRACT);

    assertEquals(SPEED / 2, context.clock().speed());
  }

  private void plug(Layout layout) {
    unplug();
    keyboard = new SimulatedKeyboard(layout);
    Application application = keyboard.application();
    HeadlessInterface.hear(application);
    states = List.of(new SimulationClockAppState(context), new ViewModeAppState(context));
    states.forEach(state -> state.initialize(app.getStateManager(), application));
    context.clock().pause();
    context.clock().setSpeed(SPEED);
    context.focusView().viewPlanet(SolarSystemBody.EARTH);
  }

  private void unplug() {
    states.forEach(BaseAppState::cleanup);
    states = List.of();
  }

  private Scene scene() {
    return new Scene(
        context.clock().isPlaying(),
        context.clock().speed(),
        context.clock().now(),
        context.focusView().getMode());
  }

  private static TextField typeInAField(String text) {
    TextField field = new TextField(text, FormStyles.STYLE);
    GuiGlobals.getInstance().requestFocus(field);
    return field;
  }
}
