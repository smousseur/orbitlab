package com.smousseur.orbitlab.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.input.KeyInput;
import com.jme3.input.MouseInput;
import com.jme3.input.event.KeyInputEvent;
import com.jme3.input.event.MouseButtonEvent;
import com.jme3.input.event.MouseMotionEvent;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial.CullHint;
import com.jme3.scene.shape.Quad;
import com.simsilica.lemur.core.GuiComponent;
import com.simsilica.lemur.core.GuiControl;
import com.smousseur.orbitlab.app.HudSurfaces;
import com.smousseur.orbitlab.app.HudWindow;
import com.smousseur.orbitlab.app.HudWindows;
import com.smousseur.orbitlab.app.ScreenRect;
import com.smousseur.orbitlab.app.WindowPlaces;
import com.smousseur.orbitlab.app.WindowPlaces.Place;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The input relay, without a display: the GUI is a bare node tree, a window is a marked node with a
 * quad under it, and the events are built by hand and handed to the listener directly.
 */
class HudInputRelayTest {

  private static final float WIDTH = 300f;
  private static final float HEIGHT = 200f;
  private static final float HEADER = 88f;
  private static final float EPS = 1e-4f;

  private static final int INSIDE_X = 150;
  private static final int INSIDE_Y = 550;

  private final Node guiFrame = new Node("guiFrame");
  private final Node modalNode = new Node("modalNode");
  private final HudWindows windows = new HudWindows(new HudSurfaces());
  private final HudInputRelay relay = new HudInputRelay();
  private final WindowPlaces places = new WindowPlaces();
  private final List<Node> roots = new ArrayList<>();
  private final List<boolean[]> openFlags = new ArrayList<>();

  /** Registers a window: 300x200, top-left corner at the given point. */
  private Node window(String name, float left, float top) {
    return window(name, left, top, false);
  }

  private Node window(String name, float left, float top, boolean companion) {
    Node root = new Node(name);
    GuiControl control = new GuiControl(new GuiComponent[0]);
    control.setPreferredSize(new Vector3f(WIDTH, HEIGHT, 0f));
    root.addControl(control);
    Geometry quad = new Geometry(name + ".quad", new Quad(WIDTH, HEIGHT));
    quad.setLocalTranslation(0f, -HEIGHT, 0f);
    root.attachChild(quad);
    root.setLocalTranslation(left, top, 0f);
    HudWindowRoot.mark(root, name, HEADER, places);
    guiFrame.attachChild(root);
    boolean[] open = {true};
    openFlags.add(open);
    roots.add(root);
    windows.register(
        new HudWindow(
            name,
            () -> open[0],
            () -> ScreenRect.EMPTY,
            () -> {},
            z -> HudWindowRoot.setDepth(root, z),
            () -> open[0] = false,
            companion));
    return root;
  }

  private void close(Node root) {
    openFlags.get(roots.indexOf(root))[0] = false;
  }

  private Node plainQuad(Node parent, float left, float top, float z) {
    Node holder = new Node("holder");
    Geometry quad = new Geometry("quad", new Quad(WIDTH, HEIGHT));
    quad.setLocalTranslation(0f, -HEIGHT, 0f);
    holder.attachChild(quad);
    holder.setLocalTranslation(left, top, z);
    parent.attachChild(holder);
    return holder;
  }

  private void connect() {
    guiFrame.attachChild(modalNode);
    relay.connect(guiFrame, modalNode, windows, places, new Camera(1280, 720));
  }

  private static KeyInputEvent key(int code, boolean pressed, boolean repeating) {
    return new KeyInputEvent(code, ' ', pressed, repeating);
  }

  private void alt(boolean pressed) {
    relay.onKeyEvent(key(KeyInput.KEY_LMENU, pressed, false));
  }

  private MouseButtonEvent button(int index, boolean pressed, int x, int y) {
    guiFrame.updateGeometricState();
    MouseButtonEvent event = new MouseButtonEvent(index, pressed, x, y);
    relay.onMouseButtonEvent(event);
    return event;
  }

  private MouseButtonEvent press(int x, int y) {
    return button(MouseInput.BUTTON_LEFT, true, x, y);
  }

  private MouseButtonEvent release(int x, int y) {
    return button(MouseInput.BUTTON_LEFT, false, x, y);
  }

  private MouseMotionEvent move(int x, int y) {
    MouseMotionEvent event = new MouseMotionEvent(x, y, 0, 0, 0, 0);
    relay.onMouseMotionEvent(event);
    return event;
  }

  private float depthOf(Node root) {
    return root.getLocalTranslation().z;
  }

  @Test
  void atRestItTouchesNothing() {
    Node back = window("back", 100f, 600f);
    window("front", 600f, 600f);
    guiFrame.updateGeometricState();

    alt(true);
    MouseButtonEvent event = press(INSIDE_X, INSIDE_Y);

    assertFalse(event.isConsumed());
    assertFalse(relay.isOverWindowOrModal(INSIDE_X, INSIDE_Y));
    assertEquals(20f, depthOf(back), EPS);
  }

  @Test
  void itWatchesTheRightButtonWithoutTouchingIt() {
    assertFalse(relay.isRightButtonDown());

    MouseButtonEvent beforeConnect = button(MouseInput.BUTTON_RIGHT, true, 1200, 100);
    assertTrue(relay.isRightButtonDown());

    Node back = window("back", 100f, 600f);
    window("front", 600f, 600f);
    connect();
    press(1200, 100);
    release(1200, 100);
    assertTrue(relay.isRightButtonDown(), "the left button does not count");

    MouseButtonEvent released = button(MouseInput.BUTTON_RIGHT, false, INSIDE_X, INSIDE_Y);
    assertFalse(relay.isRightButtonDown(), "released over a window");
    assertFalse(beforeConnect.isConsumed());
    assertFalse(released.isConsumed());
    assertEquals(20f, depthOf(back), EPS);
  }

  @Test
  void aPlainPressRaisesTheWindowAndIsNotConsumed() {
    Node back = window("back", 100f, 600f);
    window("front", 600f, 600f);
    connect();

    MouseButtonEvent pressed = press(INSIDE_X, INSIDE_Y);
    MouseButtonEvent released = release(INSIDE_X, INSIDE_Y);

    assertEquals(40f, depthOf(back), EPS);
    assertFalse(pressed.isConsumed());
    assertFalse(released.isConsumed());
  }

  @Test
  void altPressRaisesTheWindowAndIsConsumedWithItsRelease() {
    Node back = window("back", 100f, 600f);
    window("front", 600f, 600f);
    connect();

    alt(true);
    MouseButtonEvent pressed = press(INSIDE_X, INSIDE_Y);
    MouseButtonEvent released = release(INSIDE_X, INSIDE_Y);

    assertEquals(40f, depthOf(back), EPS);
    assertTrue(pressed.isConsumed());
    assertTrue(released.isConsumed());
  }

  @Test
  void theDraggedWindowFollowsTheCursor() {
    Node root = window("only", 100f, 600f);
    connect();
    float z = depthOf(root);

    alt(true);
    press(INSIDE_X, INSIDE_Y);
    MouseMotionEvent motion = move(250, 500);

    assertEquals(200f, root.getLocalTranslation().x, EPS);
    assertEquals(550f, root.getLocalTranslation().y, EPS);
    assertEquals(z, depthOf(root), EPS);
    assertFalse(motion.isConsumed());
  }

  @Test
  void theWindowComesBackUnderTheCursorAfterABound() {
    Node root = window("only", 100f, 600f);
    connect();

    alt(true);
    press(INSIDE_X, INSIDE_Y);
    move(-5000, 550);
    assertEquals(0f, root.getLocalTranslation().x, EPS);

    move(250, 500);
    assertEquals(200f, root.getLocalTranslation().x, EPS);
    assertEquals(550f, root.getLocalTranslation().y, EPS);
  }

  @Test
  void aDraggedWindowIsKeptWithinTheBounds() {
    window("only", 100f, 600f);
    connect();

    alt(true);
    press(INSIDE_X, INSIDE_Y);
    move(-5000, 500);

    assertEquals(Map.of("only", new Place(0f, 550f)), places.all());
  }

  @Test
  void anAltPressThatDoesNotMoveTheWindowKeepsNothing() {
    window("only", 100f, 600f);
    connect();

    alt(true);
    press(INSIDE_X, INSIDE_Y);
    move(INSIDE_X, INSIDE_Y);
    release(INSIDE_X, INSIDE_Y);

    assertEquals(Map.of(), places.all());
  }

  @Test
  void releasingAltDoesNotStopTheDrag() {
    Node root = window("only", 100f, 600f);
    connect();

    alt(true);
    press(INSIDE_X, INSIDE_Y);
    alt(false);
    move(250, 500);

    assertEquals(200f, root.getLocalTranslation().x, EPS);
  }

  @Test
  void aWindowClosedDuringTheDragStopsAndItsReleaseIsStillConsumed() {
    Node root = window("only", 100f, 600f);
    connect();

    alt(true);
    press(INSIDE_X, INSIDE_Y);
    close(root);
    move(250, 500);
    MouseButtonEvent released = release(250, 500);

    assertEquals(100f, root.getLocalTranslation().x, EPS);
    assertEquals(600f, root.getLocalTranslation().y, EPS);
    assertTrue(released.isConsumed());
  }

  @Test
  void anOrphanReleaseIsLeftAlone() {
    window("only", 100f, 600f);
    connect();

    assertFalse(release(INSIDE_X, INSIDE_Y).isConsumed());
  }

  @Test
  void aSecondPressWithoutReleaseStartsClean() {
    Node root = window("only", 100f, 600f);
    connect();

    alt(true);
    press(INSIDE_X, INSIDE_Y);
    alt(false);
    MouseButtonEvent second = press(INSIDE_X, INSIDE_Y);
    move(250, 500);
    MouseButtonEvent released = release(250, 500);

    assertFalse(second.isConsumed());
    assertEquals(100f, root.getLocalTranslation().x, EPS);
    assertEquals(600f, root.getLocalTranslation().y, EPS);
    assertFalse(released.isConsumed());
  }

  @Test
  void repeatsAndTheRightAltAreIgnored() {
    window("only", 100f, 600f);
    connect();

    relay.onKeyEvent(key(KeyInput.KEY_RMENU, true, false));
    assertFalse(press(INSIDE_X, INSIDE_Y).isConsumed());
    release(INSIDE_X, INSIDE_Y);

    relay.onKeyEvent(key(KeyInput.KEY_LMENU, true, true));
    assertFalse(press(INSIDE_X, INSIDE_Y).isConsumed());
  }

  @Test
  void noKeyIsEverConsumed() {
    connect();

    for (int code : new int[] {KeyInput.KEY_LMENU, KeyInput.KEY_ESCAPE}) {
      KeyInputEvent down = key(code, true, false);
      KeyInputEvent up = key(code, false, false);
      relay.onKeyEvent(down);
      relay.onKeyEvent(up);
      assertFalse(down.isConsumed());
      assertFalse(up.isConsumed());
    }
  }

  @Test
  void aHiddenWindowIsSkipped() {
    Node back = window("back", 100f, 600f);
    Node front = window("front", 100f, 600f);
    front.setCullHint(CullHint.Always);
    connect();

    press(INSIDE_X, INSIDE_Y);

    assertEquals(40f, depthOf(back), EPS);
  }

  @Test
  void aModalIsUntouchable() {
    Node root = window("only", 100f, 600f);
    plainQuad(modalNode, 100f, 600f, 201f);
    connect();
    float z = depthOf(root);

    alt(true);
    MouseButtonEvent event = press(INSIDE_X, INSIDE_Y);

    assertFalse(event.isConsumed());
    assertEquals(z, depthOf(root), EPS);
    assertTrue(relay.isOverWindowOrModal(INSIDE_X, INSIDE_Y));
  }

  /** The user goes from the wizard to its help and back, each click left to what it lands on. */
  @Test
  void aPressOnTheModalOrOnTheCompanionPutsItInFrontOfTheOther() {
    Node help = window("help", 300f, 600f, true);
    plainQuad(modalNode, 100f, 600f, 201f);
    connect();
    windows.modalUp(() -> new ScreenRect(100f, 400f, 400f, 600f));

    MouseButtonEvent onTheHelp = press(500, INSIDE_Y);
    release(500, INSIDE_Y);
    assertTrue(depthOf(help) > 201f);

    MouseButtonEvent onTheModal = press(INSIDE_X, INSIDE_Y);
    release(INSIDE_X, INSIDE_Y);
    assertTrue(depthOf(help) < 201f);

    assertFalse(onTheHelp.isConsumed());
    assertFalse(onTheModal.isConsumed());
  }

  @Test
  void whatIsNeitherWindowNorModalIsLeftAlone() {
    Node root = window("only", 100f, 600f);
    plainQuad(guiFrame, 100f, 600f, 140f);
    connect();
    float z = depthOf(root);

    alt(true);
    MouseButtonEvent event = press(INSIDE_X, INSIDE_Y);

    assertFalse(event.isConsumed());
    assertEquals(z, depthOf(root), EPS);
    assertFalse(relay.isOverWindowOrModal(INSIDE_X, INSIDE_Y));
  }

  @Test
  void otherButtonsAreLeftAlone() {
    Node back = window("back", 100f, 600f);
    window("front", 600f, 600f);
    connect();

    alt(true);
    MouseButtonEvent right = button(MouseInput.BUTTON_RIGHT, true, INSIDE_X, INSIDE_Y);
    MouseButtonEvent middle = button(MouseInput.BUTTON_MIDDLE, true, INSIDE_X, INSIDE_Y);

    assertFalse(right.isConsumed());
    assertFalse(middle.isConsumed());
    assertEquals(20f, depthOf(back), EPS);
  }

  @Test
  void theWheelConditionCoversWindowsAndModals() {
    window("only", 100f, 600f);
    plainQuad(modalNode, 700f, 600f, 201f);
    connect();
    guiFrame.updateGeometricState();

    assertTrue(relay.isOverWindowOrModal(INSIDE_X, INSIDE_Y));
    assertTrue(relay.isOverWindowOrModal(750, 550));
    assertFalse(relay.isOverWindowOrModal(1200, 100));
  }
}
