package com.smousseur.orbitlab.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.input.KeyInput;
import com.jme3.input.MouseInput;
import com.jme3.input.event.MouseButtonEvent;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.Button;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.Panel;
import com.simsilica.lemur.TextField;
import com.simsilica.lemur.component.QuadBackgroundComponent;
import com.simsilica.lemur.event.KeyAction;
import com.simsilica.lemur.event.MouseEventControl;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.HudWindow;
import com.smousseur.orbitlab.app.ScreenRect;
import com.smousseur.orbitlab.app.converters.TimeConverter;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.ui.form.WindowDragHandler;
import com.smousseur.orbitlab.ui.timeline.TimelineWidget;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The time capsule is a free window with no header of its own, closed by its own cross. */
class TimeCapsuleWindowTest {

  private static final float EPS = 0.01f;

  /** Top bound of a free window: the screen less the menu band. */
  private static final float TOP_BOUND =
      HeadlessInterface.SCREEN_HEIGHT - WindowDragHandler.TopBound.FREE_WINDOW.reserve();

  private static HeadlessInterface app;

  private final Node gui = new Node("gui");
  private final AtomicInteger closes = new AtomicInteger();
  private TimelineWidget capsule;
  private Node root;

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
  void openTheCapsule() {
    ApplicationContext context =
        new ApplicationContext((bucket, model) -> {}, new Node("root"), gui);
    capsule = new TimelineWidget(context, closes::incrementAndGet);
    capsule.layoutBottomCenter(HeadlessInterface.SCREEN_WIDTH, HeadlessInterface.SCREEN_HEIGHT);
    capsule.setVisible(true);
    root =
        (Node)
            context.guiGraph().getTimelineNode().getChildren().stream()
                .filter(child -> HudWindowRoot.containing(child).orElse(null) == child)
                .findFirst()
                .orElseThrow(() -> new AssertionError("the capsule is not marked as a window"));
    settle();
  }

  @AfterEach
  void closeTheCapsule() {
    capsule.close();
  }

  /** It has no body apart from a header, so the drag bound keeps all of it on screen. */
  @Test
  void itsWholeHeightIsItsHeader() {
    assertEquals(HudWindow.TIMELINE, HudWindowRoot.nameOf(root));
    assertEquals(TimelineWidget.CAPSULE_HEIGHT, HudWindowRoot.headerHeightOf(root), EPS);
  }

  @Test
  void itsCrossStandsRightOfTheDateAndClosesIt() {
    Panel cross = crossZone();
    Label utc =
        root.descendantMatches(Label.class).stream()
            .filter(label -> "UTC".equals(label.getText()))
            .findFirst()
            .orElseThrow();

    assertTrue(left(cross) >= right(utc), "the cross is right of the date");
    assertTrue(right(cross) <= right(root), "the cross is within the capsule");

    click(cross);

    assertEquals(1, closes.get());
  }

  @Test
  void itReopensWhereItWasLeft() {
    root.setLocalTranslation(100f, 300f, root.getLocalTranslation().z);
    capsule.setVisible(false);
    capsule.setVisible(true);
    settle();

    assertEquals(100f, left(root), EPS);
    assertEquals(300f, top(root), EPS);
  }

  @Test
  void aRefusedDateIsExplainedAboveTheCapsuleWithinItsWidth() {
    ScreenRect drawn = refuseADate();

    assertWithinTheWidth(drawn);
    assertTrue(drawn.top() > top(root), "the card is above the capsule");
    assertEquals(top(root) - TimelineWidget.CAPSULE_HEIGHT, drawn.bottom(), EPS);
  }

  /** Against the menu band there is no room above: the card goes under the capsule. */
  @Test
  void againstTheBandARefusedDateIsExplainedUnderTheCapsule() {
    root.setLocalTranslation(root.getLocalTranslation().x, TOP_BOUND, root.getLocalTranslation().z);
    settle();

    ScreenRect drawn = refuseADate();

    assertWithinTheWidth(drawn);
    assertEquals(TOP_BOUND, drawn.top(), EPS, "nothing is drawn above the capsule");
    assertTrue(drawn.bottom() < TOP_BOUND - TimelineWidget.CAPSULE_HEIGHT, "the card is under it");
  }

  private ScreenRect refuseADate() {
    Label date =
        root.descendantMatches(Label.class).stream()
            .filter(label -> TimeConverter.parseUtcDate(label.getText()).isPresent())
            .findFirst()
            .orElseThrow();
    Panel box =
        root.descendantMatches(Panel.class).stream()
            .filter(panel -> panel != root && panel != date && !(panel instanceof Button))
            .filter(panel -> panel.getControl(MouseEventControl.class) != null)
            .filter(panel -> left(panel) <= left(date) && right(panel) >= left(date))
            .findFirst()
            .orElseThrow();
    click(box);

    TextField field = root.descendantMatches(TextField.class).getFirst();
    field.setText("not a date");
    KeyAction enter = new KeyAction(KeyInput.KEY_RETURN);
    field.getActionMap().get(enter).keyAction(null, enter);

    capsule.update(0.016f);
    settle();
    return capsule.drawnArea();
  }

  private void assertWithinTheWidth(ScreenRect drawn) {
    assertEquals(left(root), drawn.left(), EPS, "left edge");
    assertEquals(right(root), drawn.right(), EPS, "right edge");
  }

  private Panel crossZone() {
    return root.descendantMatches(Panel.class).stream()
        .filter(panel -> panel.getControl(MouseEventControl.class) != null)
        .filter(
            panel ->
                panel.descendantMatches(Panel.class).stream()
                    .anyMatch(icon -> "icon-close".equals(drawingOf(icon))))
        .findFirst()
        .orElseThrow(() -> new AssertionError("the capsule has no cross"));
  }

  private void settle() {
    gui.updateLogicalState(0.016f);
    gui.updateGeometricState();
  }

  private static String drawingOf(Panel panel) {
    return panel.getBackground() instanceof QuadBackgroundComponent skin
            && skin.getTexture() != null
        ? HeadlessInterface.drawing(skin.getTexture())
        : "";
  }

  /** A press and a release at the same place, handed to the target's mouse control. */
  private static void click(Spatial target) {
    MouseEventControl control = target.getControl(MouseEventControl.class);
    for (boolean pressed : new boolean[] {true, false}) {
      control.mouseButtonEvent(
          new MouseButtonEvent(MouseInput.BUTTON_LEFT, pressed, 0, 0), target, target);
    }
  }

  private static float left(Spatial element) {
    return element.getWorldTranslation().x;
  }

  private static float right(Spatial element) {
    return left(element) + ((Panel) element).getSize().x;
  }

  private static float top(Spatial element) {
    return element.getWorldTranslation().y;
  }
}
