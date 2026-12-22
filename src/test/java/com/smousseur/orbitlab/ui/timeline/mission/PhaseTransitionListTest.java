package com.smousseur.orbitlab.ui.timeline.mission;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.input.MouseInput;
import com.jme3.input.event.MouseButtonEvent;
import com.jme3.input.event.MouseMotionEvent;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector2f;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.event.MouseEventControl;
import com.smousseur.orbitlab.app.ScreenRect;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.SimulatedPointer;
import com.smousseur.orbitlab.ui.UiLayers;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.orekit.time.AbsoluteDate;

/** The list of the transitions of a group: what it says, what closes it, and where it stands. */
class PhaseTransitionListTest {

  private static final Vector2f SCREEN = new Vector2f(1280f, 720f);
  private static final ScreenRect WINDOW = new ScreenRect(340f, 80f, 940f, 152f);
  private static final Vector2f CARD = new Vector2f(260f, 190f);
  private static final AbsoluteDate LAUNCH = AbsoluteDate.J2000_EPOCH;

  private static HeadlessInterface app;

  private final Node gui = new Node("gui");
  private final List<AbsoluteDate> chosen = new ArrayList<>();
  private final PhaseTransitionList list = new PhaseTransitionList(gui, chosen::add);

  @BeforeAll
  static void mountTheInterface() throws Exception {
    app = HeadlessInterface.mount();
  }

  @AfterAll
  static void unmountTheInterface() {
    app.stop(true);
  }

  @BeforeEach
  void openIt() {
    list.open(
        List.of(row("S1 separation", "T+3 min 01 s", 181.0), row("Transfert", "T+3 min 03 s", 183)),
        400f,
        WINDOW,
        SCREEN);
  }

  @Test
  void saysEachTransitionInOrder() {
    assertEquals(
        List.of("S1 separation", "T+3 min 01 s", "Transfert", "T+3 min 03 s"),
        gui.descendantMatches(Label.class).stream().map(Label::getText).toList());
  }

  @Test
  void aClickOnARowChoosesItsExactDateAndClosesTheList() {
    SimulatedPointer.click(at(1f).getLast());

    assertEquals(List.of(LAUNCH.shiftedBy(183.0)), chosen);
    assertFalse(list.isOpen());
  }

  @Test
  void aPressAnywhereElseClosesItAndDoesNothingMore() {
    Spatial catcher = catcher();
    MouseButtonEvent press = new MouseButtonEvent(MouseInput.BUTTON_LEFT, true, 0, 0);
    catcher.getControl(MouseEventControl.class).mouseButtonEvent(press, catcher, catcher);

    assertTrue(press.isConsumed());
    assertFalse(list.isOpen());
    assertEquals(List.of(), chosen);
  }

  /** A click between the rows and the edge would otherwise reach what is behind, and close it. */
  @Test
  void aClickOnItsMarginLeavesItOpen() {
    assertTrue(SimulatedPointer.click(at(UiLayers.TRACK_LIST).getFirst()));

    assertTrue(list.isOpen());
  }

  /** Lemur hands a move nobody keeps on to what is behind: the track would open its tooltip. */
  @Test
  void theMovesBesideItAreKeptFromTheTrack() {
    Spatial catcher = catcher();
    MouseMotionEvent move = new MouseMotionEvent(0, 0, 0, 0, 0, 0);
    catcher.getControl(MouseEventControl.class).mouseMoved(move, catcher, catcher);

    assertTrue(move.isConsumed());
  }

  @Test
  void openingItAgainReplacesItsRows() {
    list.open(List.of(row("Trim", "T+48 min 55 s", 2935.0)), 400f, WINDOW, SCREEN);

    assertEquals(
        List.of("Trim", "T+48 min 55 s"),
        gui.descendantMatches(Label.class).stream().map(Label::getText).toList());
  }

  @Test
  void standsAboveTheWindowWithItsSwatchesOverTheGroup() {
    assertEquals(new Vector2f(382f, 346f), PhaseTransitionList.place(400f, WINDOW, CARD, SCREEN));
  }

  @Test
  void standsUnderAWindowTooHighForIt() {
    ScreenRect high = new ScreenRect(340f, 608f, 940f, 680f);

    assertEquals(604f, PhaseTransitionList.place(400f, high, CARD, SCREEN).y);
  }

  @Test
  void neverLeavesTheScreen() {
    ScreenRect right = new ScreenRect(680f, 80f, 1280f, 152f);
    assertEquals(1020f, PhaseTransitionList.place(1266f, right, CARD, SCREEN).x);
    assertEquals(0f, PhaseTransitionList.place(4f, WINDOW, CARD, SCREEN).x);

    Vector2f tall = new Vector2f(260f, 640f);
    assertEquals(640f, PhaseTransitionList.place(400f, WINDOW, tall, SCREEN).y);
  }

  private Spatial catcher() {
    return at(UiLayers.TRACK_LIST_CATCHER).getFirst();
  }

  /** What answers the pointer at a depth, from the top of the list down. */
  private List<Spatial> at(float z) {
    return SimulatedPointer.targets(gui).stream()
        .filter(target -> target.getLocalTranslation().z == z)
        .toList();
  }

  private static PhaseTransitionList.Row row(String name, String offset, double seconds) {
    return new PhaseTransitionList.Row(ColorRGBA.White, name, offset, LAUNCH.shiftedBy(seconds));
  }
}
