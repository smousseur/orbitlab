package com.smousseur.orbitlab.ui.help;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.font.BitmapFont;
import com.jme3.input.MouseInput;
import com.jme3.input.event.MouseButtonEvent;
import com.jme3.input.event.MouseMotionEvent;
import com.jme3.math.Vector2f;
import com.jme3.renderer.Camera;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.Button;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.event.MouseEventControl;
import com.smousseur.orbitlab.app.HelpTopic;
import com.smousseur.orbitlab.app.HudSurfaces;
import com.smousseur.orbitlab.app.HudWindow;
import com.smousseur.orbitlab.app.HudWindows;
import com.smousseur.orbitlab.app.ScreenRect;
import com.smousseur.orbitlab.app.WindowPlaces;
import com.smousseur.orbitlab.ui.AppStyles;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.HudInputRelay;
import com.smousseur.orbitlab.ui.UiKit;
import com.smousseur.orbitlab.ui.UiLayers;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

/** The window of the help, with the texts the application shows. */
class HelpPanelTest {

  private static final String LINK = "General help >";

  /** What is left under the title bar of the wizard, the tallest window, on a 720 px screen. */
  private static final float TALLEST = 664f;

  private static HeadlessInterface app;

  private final Node guiFrame = new Node("guiFrame");
  private final Node modalNode = new Node("modalNode");

  private final WindowPlaces places = new WindowPlaces();

  private HelpPanel panel;
  private int linked;
  private int closed;

  @BeforeAll
  static void mountTheInterface() throws Exception {
    app = HeadlessInterface.mount();
  }

  @AfterAll
  static void unmountTheInterface() {
    app.stop(true);
  }

  @BeforeEach
  void openThePanel() {
    guiFrame.attachChild(modalNode);
    panel = new HelpPanel(places, () -> linked++, () -> closed++);
    panel.attachTo(modalNode);
    panel.place(new Vector2f(864f, 676f));
  }

  static Stream<HelpText> texts() {
    return Arrays.stream(HelpTopic.values()).map(HelpTexts::of);
  }

  @ParameterizedTest
  @EnumSource(HelpTopic.class)
  void everyTopicHasAText(HelpTopic topic) {
    assertDoesNotThrow(() -> HelpTexts.of(topic));
  }

  @ParameterizedTest
  @MethodSource("texts")
  void everyTextFitsTheScreen(HelpText text) {
    panel.show(text, LINK);

    assertTrue(panel.height() <= TALLEST, text.name() + " takes " + panel.height() + " px");
  }

  /**
   * The windows that stay open beside the mission timeline, and the general help reached from it.
   * Taller, their pages would lie over the end of the timeline, where its cross is.
   */
  @ParameterizedTest
  @EnumSource(
      value = HelpTopic.class,
      names = {"GENERAL", "MISSIONS_PANEL", "TELEMETRY", "TIME_CAPSULE", "MISSION_TIMELINE"})
  void thePagesReadOverTheMissionTimelineStandAboveIt(HelpTopic topic) {
    float roomAboveTheTimeline = 720f - AppStyles.HUD_TOP_OFFSET_PX - 158f;

    panel.show(HelpTexts.of(topic), "< Mission timeline");

    assertTrue(panel.height() <= roomAboveTheTimeline, topic + " takes " + panel.height() + " px");
  }

  /** Taller, it would go back up to the band, over the title bar and the cross of its window. */
  @Test
  void theHelpOfTheManagementHoldsUnderItsTitleBar() {
    panel.show(HelpTexts.of(HelpTopic.MISSION_MANAGEMENT), LINK);

    assertTrue(panel.height() <= 639f, "it takes " + panel.height() + " px");
  }

  /** A gesture is written on one line, and would run into its effect. */
  @ParameterizedTest
  @MethodSource("texts")
  void everyGestureHoldsInItsColumn(HelpText text) {
    BitmapFont font = UiKit.sora(12);
    for (HelpText.Section section : text.sections()) {
      for (HelpText.Row row : section.rows()) {
        float width = font.getLineWidth(row.gesture());
        assertTrue(
            width <= HelpPanel.GESTURE_WIDTH - 6f, row.gesture() + " takes " + width + " px");
      }
    }
  }

  /** The fonts leave out in silence a character they do not hold. */
  @ParameterizedTest
  @MethodSource("texts")
  void everyCharacterIsDrawn(HelpText text) {
    panel.show(text, "< " + text.name());

    for (Label label : modalNode.descendantMatches(Label.class)) {
      for (char character : label.getText().toCharArray()) {
        assertNotNull(
            label.getFont().getCharSet().getCharacter(character),
            "no '" + character + "' for \"" + label.getText() + "\"");
      }
    }
  }

  @Test
  void theTextIsReplacedAndNotAddedTo() {
    panel.show(HelpTexts.general(), null);
    int alone = modalNode.descendantMatches(Label.class).size();

    panel.show(texts().filter(text -> text != HelpTexts.general()).findFirst().orElseThrow(), LINK);
    panel.show(HelpTexts.general(), null);

    assertEquals(alone, modalNode.descendantMatches(Label.class).size());
  }

  @Test
  void theLinkIsThereOnlyWhenAskedForAndRunsItsAction() {
    panel.show(HelpTexts.general(), null);
    assertTrue(buttons().isEmpty());

    panel.show(HelpTexts.general(), LINK);
    buttons().getFirst().click();

    assertEquals(1, linked);
    assertEquals(0, closed);
  }

  /** The top edge stays where it is, and the height follows the text. */
  @Test
  void anotherTextLeavesTheTopEdgeWhereItWas() {
    for (HelpText text : texts().toList()) {
      panel.show(text, LINK);

      assertEquals(676f, panel.area().top());
      assertEquals(676f - panel.height(), panel.area().bottom());
      assertFalse(panel.isMoved());
    }
  }

  /** Lemur hands what nobody consumed to what lies behind: a timeline would zoom, or be clicked. */
  @Test
  void neitherTheWheelNorAButtonGoesThrough() {
    panel.show(HelpTexts.general(), null);
    Spatial root = root();

    MouseMotionEvent wheel = new MouseMotionEvent(900, 600, 0, 0, 0, 120);
    root.getControl(MouseEventControl.class).mouseMoved(wheel, root, root);
    assertTrue(wheel.isConsumed());

    for (int button : new int[] {MouseInput.BUTTON_LEFT, MouseInput.BUTTON_RIGHT}) {
      MouseButtonEvent press = new MouseButtonEvent(button, true, 900, 600);
      root.getControl(MouseEventControl.class).mouseButtonEvent(press, root, root);
      assertTrue(press.isConsumed());
    }
  }

  /** The user's move, and not the change of depth of a window brought to the front. */
  @Test
  void aChangeOfDepthIsNotAMove() {
    panel.setDepth(UiLayers.HELP_OVER_MODAL);
    assertFalse(panel.isMoved());
    assertEquals(UiLayers.HELP_OVER_MODAL, root().getLocalTranslation().z);

    panel.place(new Vector2f(16f, 676f));
    assertEquals(UiLayers.HELP_OVER_MODAL, root().getLocalTranslation().z);

    root().move(0f, -1f, 0f);
    assertTrue(panel.isMoved());
  }

  /** The camera asks the relay before it zooms or turns. */
  @Test
  void theWheelOverThePanelDoesNotZoomTheScene() {
    panel.show(HelpTexts.general(), null);
    HudInputRelay relay = relayOver(new HudWindows(new HudSurfaces()));

    assertTrue(relay.isOverWindowOrModal(900f, 600f));
    assertFalse(relay.isOverWindowOrModal(600f, 600f), "beside the panel the scene still answers");
  }

  @Test
  void aClickOnThePanelLeavesTheFocusWhereItWas() {
    panel.show(HelpTexts.general(), null);
    HudWindows windows = new HudWindows(new HudSurfaces());
    for (String name : List.of(HudWindow.TELEMETRY, HudWindow.MISSION_TIMELINE)) {
      windows.register(
          new HudWindow(name, () -> true, () -> ScreenRect.EMPTY, () -> {}, depth -> {}, () -> {}));
    }
    windows.register(
        new HudWindow(
            HudWindow.HELP, () -> true, panel::area, () -> {}, panel::setDepth, () -> {}, true));
    windows.bringToFront(HudWindow.TELEMETRY);
    long requests = windows.requests();

    relayOver(windows)
        .onMouseButtonEvent(new MouseButtonEvent(MouseInput.BUTTON_LEFT, true, 900, 600));

    assertEquals(Optional.of(HudWindow.TELEMETRY), windows.focused());
    assertEquals(requests, windows.requests());
    assertEquals(
        UiLayers.WINDOW + 2 * UiLayers.WINDOW_STEP,
        root().getLocalTranslation().z,
        "in front of the two others");
  }

  private HudInputRelay relayOver(HudWindows windows) {
    guiFrame.updateLogicalState(0.016f);
    guiFrame.updateGeometricState();
    HudInputRelay relay = new HudInputRelay();
    relay.connect(guiFrame, modalNode, windows, places, new Camera(1280, 720));
    return relay;
  }

  private Spatial root() {
    return modalNode.getChild(0);
  }

  private List<Button> buttons() {
    return modalNode.descendantMatches(Button.class);
  }
}
