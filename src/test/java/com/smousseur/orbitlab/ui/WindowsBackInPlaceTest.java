package com.smousseur.orbitlab.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.jme3.input.MouseInput;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.ViewPort;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.core.GuiControl;
import com.simsilica.lemur.event.CursorButtonEvent;
import com.simsilica.lemur.event.CursorEventControl;
import com.simsilica.lemur.event.CursorMotionEvent;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.HudWindow;
import com.smousseur.orbitlab.app.WindowPlaces.Place;
import com.smousseur.orbitlab.engine.events.EventBus;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.states.mission.MissionPanelWidgetAppState;
import com.smousseur.orbitlab.ui.mission.display.MissionDisplayPanelWidget;
import com.smousseur.orbitlab.ui.mission.panel.MissionPanelWidget;
import com.smousseur.orbitlab.ui.telemetry.TelemetryWidget;
import com.smousseur.orbitlab.ui.timeline.TimelineWidget;
import com.smousseur.orbitlab.ui.timeline.mission.MissionTimelineWidget;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** Where each window opens: where the user left it, or where the interface puts it. */
class WindowsBackInPlaceTest {

  private static final int WIDTH = HeadlessInterface.SCREEN_WIDTH;
  private static final int HEIGHT = HeadlessInterface.SCREEN_HEIGHT;
  private static final Camera SCREEN = new Camera(WIDTH, HEIGHT);
  private static final float EPS = 0.01f;

  private static HeadlessInterface app;

  private ApplicationContext context;
  private AutoCloseable opened = () -> {};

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
  void launch() {
    context = new ApplicationContext((bucket, model) -> {}, new Node("root"), new Node("gui"));
  }

  @AfterEach
  void closeTheWindow() throws Exception {
    opened.close();
  }

  /** The windows whose place is kept, with where each first opens. */
  enum Window {
    MANAGEMENT(HudWindow.MISSION_MANAGEMENT, 280f, 675f) {
      @Override
      AutoCloseable open(ApplicationContext context) {
        MissionPanelWidget widget = new MissionPanelWidget(context);
        widget.attachTo(context.guiGraph().getMissionPanelNode());
        widget.update(0.016f, SCREEN);
        return widget;
      }
    },
    MISSIONS(HudWindow.MISSION_PANEL, 16f, 676f) {
      @Override
      AutoCloseable open(ApplicationContext context) {
        MissionDisplayPanelWidget widget = new MissionDisplayPanelWidget(context);
        widget.attachTo(context.guiGraph().getMissionPanelNode());
        widget.layoutTopLeft(WIDTH, HEIGHT, AppStyles.HUD_TOP_OFFSET_PX);
        return widget;
      }
    },
    TELEMETRY(HudWindow.TELEMETRY, 996f, 676f) {
      @Override
      AutoCloseable open(ApplicationContext context) {
        TelemetryWidget widget = new TelemetryWidget(context, mission -> {}, () -> {});
        widget.layoutTopRight(WIDTH, HEIGHT);
        return widget;
      }
    },
    TIMELINE(HudWindow.TIMELINE, 340f, 78f) {
      @Override
      AutoCloseable open(ApplicationContext context) {
        TimelineWidget widget = new TimelineWidget(context, () -> {});
        widget.layoutBottomCenter(WIDTH, HEIGHT);
        widget.setVisible(true);
        return widget;
      }
    },
    MISSION_TIMELINE(HudWindow.MISSION_TIMELINE, 340f, 158f) {
      @Override
      AutoCloseable open(ApplicationContext context) {
        MissionTimelineWidget widget = new MissionTimelineWidget(context, () -> {});
        widget.layoutAboveCapsule(WIDTH, HEIGHT, TimelineWidget.CAPSULE_TOP_PX);
        widget.setVisible(true);
        return widget;
      }
    };

    private final String name;
    private final Place first;

    Window(String name, float x, float y) {
      this.name = name;
      this.first = new Place(x, y);
    }

    abstract AutoCloseable open(ApplicationContext context);
  }

  @ParameterizedTest
  @EnumSource(Window.class)
  void aWindowThatWasNeverMovedOpensWhereTheInterfacePutsIt(Window window) {
    assertEquals(window.first, placeOf(open(window)));
    assertEquals(Map.of(), context.windowPlaces().all());
  }

  @ParameterizedTest
  @EnumSource(Window.class)
  void aWindowMovedInAnotherLaunchOpensWhereItWasLeft(Window window) {
    context.windowPlaces().putBack(Map.of(window.name, new Place(120f, 640f)));

    assertEquals(new Place(120f, 640f), placeOf(open(window)));
  }

  @ParameterizedTest
  @EnumSource(Window.class)
  void aWindowLeftOutOfTheScreenOpensWithItsHeaderOnIt(Window window) {
    context.windowPlaces().putBack(Map.of(window.name, new Place(5_000f, -900f)));

    Spatial root = open(window);

    float width = root.getControl(GuiControl.class).getPreferredSize().x;
    assertEquals(WIDTH - width, root.getLocalTranslation().x, EPS);
    assertEquals(HudWindowRoot.headerHeightOf(root), root.getLocalTranslation().y, EPS);
  }

  @ParameterizedTest
  @EnumSource(Window.class)
  void aWindowIsKeptWhereTheUserPutsIt(Window window) {
    Spatial root = open(window);

    drag(root, -40, -20);

    Place left = new Place(Math.max(0f, window.first.x() - 40f), window.first.y() - 20f);
    assertEquals(left, placeOf(root));
    assertEquals(Map.of(window.name, left), context.windowPlaces().all());
  }

  /** Its widget is built again at each opening, and has nothing to remember by. */
  @Test
  void theManagementOpensAgainWhereItWasClosed() {
    MissionPanelWidgetAppState state = new MissionPanelWidgetAppState(context);
    state.initialize(app.getStateManager(), app);
    opened = state::cleanup;
    openManagement(state);
    drag(root(HudWindow.MISSION_MANAGEMENT), 60, -70);

    context.hudWindows().close(HudWindow.MISSION_MANAGEMENT);
    openManagement(state);

    assertEquals(new Place(340f, 605f), placeOf(root(HudWindow.MISSION_MANAGEMENT)));
  }

  private void openManagement(MissionPanelWidgetAppState state) {
    context.eventBus().publishUiNavigation(new EventBus.UiNavigationEvent.OpenMissionManagement());
    state.update(0.016f);
  }

  private Spatial open(Window window) {
    opened = window.open(context);
    return root(window.name);
  }

  private Spatial root(String window) {
    return Stream.of(
            context.guiGraph().getMissionPanelNode(),
            context.guiGraph().getTelemetryNode(),
            context.guiGraph().getTimelineNode())
        .flatMap(node -> node.getChildren().stream())
        .filter(child -> HudWindowRoot.containing(child).orElse(null) == child)
        .filter(child -> window.equals(HudWindowRoot.nameOf(child)))
        .findFirst()
        .orElseThrow(() -> new AssertionError(window + " is not on screen"));
  }

  private static Place placeOf(Spatial root) {
    Vector3f at = root.getLocalTranslation();
    return new Place(at.x, at.y);
  }

  private static void drag(Spatial root, int dx, int dy) {
    Vector3f from = root.getLocalTranslation().clone();
    ViewPort view = new ViewPort("gui", SCREEN);
    CursorEventControl cursor = root.getControl(CursorEventControl.class);
    press(cursor, view, root, true, from.x, from.y);
    cursor.cursorMoved(
        new CursorMotionEvent(view, root, from.x + dx, from.y + dy, 0, 0, null), root, root);
    press(cursor, view, root, false, from.x + dx, from.y + dy);
  }

  private static void press(
      CursorEventControl cursor, ViewPort view, Spatial root, boolean pressed, float x, float y) {
    cursor.cursorButtonEvent(
        new CursorButtonEvent(MouseInput.BUTTON_LEFT, pressed, view, root, x, y, null), root, root);
  }
}
