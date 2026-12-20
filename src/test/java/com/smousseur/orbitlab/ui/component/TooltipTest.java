package com.smousseur.orbitlab.ui.component;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.input.MouseInput;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Node;
import com.simsilica.lemur.Panel;
import com.simsilica.lemur.component.QuadBackgroundComponent;
import com.simsilica.lemur.event.PickEventSession;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.ShownTooltips;
import com.smousseur.orbitlab.ui.SimulatedPointer;
import com.smousseur.orbitlab.ui.UiLayers;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** When a tooltip opens and closes, what it says, and where it stands. */
class TooltipTest {

  /** A frame, short enough never to open a card that has to wait. */
  private static final float FRAME = 0.016f;

  private static final float ELEMENT = 20f;

  private static HeadlessInterface app;

  private final Node screen = new Node("screen");

  private String title = "Play";

  @BeforeAll
  static void mountTheInterface() throws Exception {
    app = HeadlessInterface.mount();
  }

  @AfterAll
  static void unmountTheInterface() {
    app.stop(true);
  }

  @Test
  void opensOnceThePointerHasStayedForTheDelay() {
    Panel edit = element(600f, 300f, "Edit");
    SimulatedPointer.enter(edit);

    pass(Tooltip.DELAY - 2 * FRAME);
    assertEquals(List.of(), shown());

    pass(3 * FRAME);
    assertEquals(List.of("Edit"), shown());
  }

  @Test
  void opensNothingForAPointerThatOnlyPassesOver() {
    Panel edit = element(600f, 300f, "Edit");
    SimulatedPointer.enter(edit);
    pass(Tooltip.DELAY / 2);

    SimulatedPointer.leave(edit);
    pass(2 * Tooltip.DELAY);

    assertEquals(List.of(), shown());
  }

  @Test
  void startsTheDelayAgainEachTimeThePointerComesBack() {
    Panel edit = element(600f, 300f, "Edit");
    for (int i = 0; i < 4; i++) {
      SimulatedPointer.enter(edit);
      pass(Tooltip.DELAY / 2);
      SimulatedPointer.leave(edit);
    }

    SimulatedPointer.enter(edit);
    pass(FRAME);

    assertEquals(List.of(), shown());
  }

  @Test
  void closesWhenThePointerLeaves() {
    Panel edit = element(600f, 300f, "Edit");
    open(edit);

    SimulatedPointer.leave(edit);

    assertEquals(List.of(), shown());
  }

  @Test
  void opensAtOnceOnTheNextElement() {
    Panel edit = element(600f, 300f, "Edit");
    Panel delete = element(640f, 300f, "Delete");
    open(edit);

    SimulatedPointer.leave(edit);
    pass(Tooltip.DELAY / 2);
    SimulatedPointer.enter(delete);
    pass(FRAME);

    assertEquals(List.of("Delete"), shown());
  }

  @Test
  void makesTheNextElementWaitOnceTheLastCardIsForgotten() {
    Panel edit = element(600f, 300f, "Edit");
    Panel delete = element(640f, 300f, "Delete");
    open(edit);

    SimulatedPointer.leave(edit);
    pass(2 * Tooltip.DELAY);
    SimulatedPointer.enter(delete);
    pass(FRAME);

    assertEquals(List.of(), shown());
  }

  /**
   * A list is built again under a pointer that has not moved, and Lemur tells the old icon late.
   */
  @Test
  void leavesWithItsElementAndOpensAtOnceOnTheOneThatReplacesIt() {
    Panel hide = element(600f, 300f, "Hide from scene");
    open(hide);

    hide.removeFromParent();
    Panel show = element(600f, 300f, "Show in scene");
    SimulatedPointer.leave(hide);
    SimulatedPointer.enter(show);
    pass(FRAME);

    assertEquals(List.of("Show in scene"), shown());
  }

  /**
   * Between two offered modes the picker folds then opens again, and the one pointed at may only
   * come back to the scene after its tooltip has been told of the pointer.
   */
  @Test
  void sharesTheLastCardWithAnElementThatWasOutOfTheSceneWhenPointedAt() {
    Panel fast = element(600f, 300f, "Fast");
    Panel precise = element(640f, 300f, "Precise");
    open(fast);
    SimulatedPointer.leave(fast);

    precise.removeFromParent();
    SimulatedPointer.enter(precise);
    screen.attachChild(precise);
    pass(FRAME);

    assertEquals(List.of("Precise"), shown());
  }

  @Test
  void makesAnElementThatWasOutOfTheSceneWaitOnceTheLastCardIsForgotten() {
    Panel precise = element(640f, 300f, "Precise");
    for (int i = 0; i < 2; i++) {
      precise.removeFromParent();
      SimulatedPointer.enter(precise);
      screen.attachChild(precise);
      pass(FRAME);
      assertEquals(List.of(), shown());

      pass(Tooltip.DELAY);
      assertEquals(List.of("Precise"), shown());
      SimulatedPointer.leave(precise);
      precise.removeFromParent();
      pass(2 * Tooltip.DELAY);
    }
  }

  @Test
  void followsWhatItsElementDoes() {
    Panel play = panel(600f, 300f);
    Tooltip.on(play, () -> title);
    open(play);
    assertEquals(List.of("Play"), shown());

    title = "Pause";
    pass(FRAME);

    assertEquals(List.of("Pause"), shown());
  }

  @Test
  void staysOpenOnAClickAndLeavesItToTheElement() {
    Panel edit = element(600f, 300f, "Edit");
    int[] clicks = {0};
    Hover.on(edit, state -> {}, () -> clicks[0]++);
    open(edit);

    SimulatedPointer.click(edit);
    pass(FRAME);

    assertEquals(1, clicks[0]);
    assertEquals(List.of("Edit"), shown());
  }

  @Test
  void leavesAClickToWhatLiesUnderAnElementThatHasNone() {
    Panel edit = element(600f, 300f, "Edit");

    assertFalse(SimulatedPointer.click(edit));
  }

  /**
   * An offered mode goes when the pointer slides off it with the button held. Lemur then no longer
   * looks for what is under the pointer if that mode listens to its cursor events, and every hover
   * of the interface stays as it was until the button is released.
   */
  @Test
  void leavesThePointerToTheOthersOnceItsElementHasGoneWhilePressed() {
    Panel mode = pickable(element(600f, 300f, "Fast"));
    Hover.on(mode, state -> {}, () -> {});
    Panel delete = pickable(panel(640f, 300f));
    Hover.State[] seen = new Hover.State[1];
    Hover.on(delete, state -> seen[0] = state);
    PickEventSession pointer = pointerOnTheScreen();
    pointer.cursorMoved(610, 290);
    pointer.buttonEvent(MouseInput.BUTTON_LEFT, 610, 290, true);

    mode.removeFromParent();
    pointer.cursorMoved(650, 290);

    assertEquals(Hover.State.HOVERED, seen[0]);
  }

  @Test
  void addsTheDetailUnderTheTitle() {
    Panel precise = panel(600f, 300f);
    Tooltip.on(precise, precise, "Precise", "Slowest, minimizes the propellant load");

    open(precise);

    assertEquals(List.of("Precise", "Slowest, minimizes the propellant load"), shown());
  }

  @Test
  void standsAboveTheMiddleOfItsElementInFrontOfEverything() {
    Panel delete = element(600f, 300f, "Delete");
    Node window = new Node("window");
    window.setLocalTranslation(30f, 40f, UiLayers.DIALOG);
    screen.attachChild(window);
    window.attachChild(delete);

    open(delete);

    Vector3f at = card().getWorldTranslation();
    Vector3f size = card().getSize();
    assertEquals(630f + ELEMENT / 2f, at.x + size.x / 2f, 0.5f);
    assertEquals(340f + Tooltip.GAP, at.y - size.y, 0.5f);
    assertEquals(UiLayers.TOOLTIP, at.z);
  }

  @Test
  void followsTheWindowItsElementBelongsTo() {
    Panel delete = element(600f, 300f, "Delete");
    open(delete);

    delete.move(10f, -20f, 40f);
    pass(FRAME);

    Vector3f at = card().getWorldTranslation();
    assertEquals(610f + ELEMENT / 2f, at.x + card().getSize().x / 2f, 0.5f);
    assertEquals(UiLayers.TOOLTIP, at.z);
  }

  @Test
  void slidesToStayOnScreenAgainstEitherSide() {
    Panel left = element(0f, 300f, "Slowest, minimizes the propellant load");
    open(left);
    assertTrue(card().getWorldTranslation().x >= 0f);
    SimulatedPointer.leave(left);

    Panel right =
        element(
            HeadlessInterface.SCREEN_WIDTH - ELEMENT,
            300f,
            "Slowest, minimizes the propellant load");
    open(right);
    assertTrue(
        card().getWorldTranslation().x + card().getSize().x <= HeadlessInterface.SCREEN_WIDTH);
  }

  /** The zone the pointer is looked for on may be larger than what it names. */
  @Test
  void standsAboveTheAnchorRatherThanTheZone() {
    Panel zone = panel(600f, 300f);
    Panel icon = new Panel(10f, 10f);
    icon.setSize(icon.getPreferredSize());
    icon.setLocalTranslation(40f, -5f, 1f);
    zone.attachChild(icon);
    Tooltip.on(zone, icon, "Fast", "Quickest to compute");

    open(zone);

    Vector3f at = card().getWorldTranslation();
    assertEquals(645f, at.x + card().getSize().x / 2f, 0.5f);
    assertEquals(295f + Tooltip.GAP, at.y - card().getSize().y, 0.5f);
  }

  /** A text laid between two pixels is drawn blurred. */
  @Test
  void standsOnWholePixels() {
    Panel delete = element(600.3f, 300.7f, "Delete");

    open(delete);

    Vector3f at = card().getWorldTranslation();
    assertEquals(Math.round(at.x), at.x, 1e-3f);
    assertEquals(Math.round(at.y), at.y, 1e-3f);
  }

  private void open(Panel element) {
    SimulatedPointer.enter(element);
    pass(Tooltip.DELAY + FRAME);
    assertFalse(shown().isEmpty());
  }

  private void pass(float seconds) {
    int wholeFrames = (int) (seconds / FRAME);
    for (int i = 0; i < wholeFrames; i++) {
      screen.updateLogicalState(FRAME);
    }
    screen.updateLogicalState(seconds - wholeFrames * FRAME);
  }

  private List<String> shown() {
    return ShownTooltips.under(screen);
  }

  private TooltipCard card() {
    return screen.descendantMatches(TooltipCard.class).getFirst();
  }

  /** The pointer as Lemur drives it, which finds by itself the element it is on. */
  private PickEventSession pointerOnTheScreen() {
    screen.setQueueBucket(RenderQueue.Bucket.Gui);
    screen.updateLogicalState(FRAME);
    screen.updateGeometricState();
    ViewPort view = new ViewPort("gui", app.getCamera());
    view.attachScene(screen);
    PickEventSession pointer = new PickEventSession();
    pointer.addCollisionRoot(screen, view);
    return pointer;
  }

  /** Lemur finds an element by what it draws: one without a background is not there for it. */
  private static Panel pickable(Panel panel) {
    panel.setBackground(new QuadBackgroundComponent(ColorRGBA.White));
    panel.setSize(new Vector3f(ELEMENT, ELEMENT, 0f));
    return panel;
  }

  private Panel element(float x, float y, String says) {
    Panel element = panel(x, y);
    Tooltip.on(element, says);
    return element;
  }

  private Panel panel(float x, float y) {
    Panel panel = new Panel(ELEMENT, ELEMENT);
    panel.setSize(panel.getPreferredSize());
    panel.setLocalTranslation(x, y, 1f);
    screen.attachChild(panel);
    return panel;
  }
}
