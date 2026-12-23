package com.smousseur.orbitlab.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.Panel;
import com.simsilica.lemur.component.QuadBackgroundComponent;
import com.simsilica.lemur.component.TbtQuadBackgroundComponent;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.ScreenRect;
import com.smousseur.orbitlab.engine.events.WorkspaceBrowserMode;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.ui.about.AboutDialog;
import com.smousseur.orbitlab.ui.help.HelpPanel;
import com.smousseur.orbitlab.ui.help.HelpTexts;
import com.smousseur.orbitlab.ui.mission.display.MissionDisplayPanelWidget;
import com.smousseur.orbitlab.ui.mission.panel.MissionPanelWidget;
import com.smousseur.orbitlab.ui.mission.wizard.MissionWizardWidget;
import com.smousseur.orbitlab.ui.mission.workspace.WorkspaceBrowserWidget;
import com.smousseur.orbitlab.ui.telemetry.TelemetryWidget;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** The title and the cross stand at the same place in every window that has a header. */
class WindowHeadersTest {

  private static final Camera SCREEN = new Camera(1280, 720);

  private static final float EPS = 0.01f;

  private static HeadlessInterface app;

  private AutoCloseable opened;

  @BeforeAll
  static void mountTheInterface() throws Exception {
    OrekitService.get().initialize();
    app = HeadlessInterface.mount();
  }

  @AfterAll
  static void unmountTheInterface() {
    app.stop(true);
  }

  @AfterEach
  void closeTheWindow() throws Exception {
    opened.close();
  }

  /** The windows, each opened the way its state opens it. */
  enum Window {
    MANAGEMENT("MISSION MANAGEMENT") {
      @Override
      AutoCloseable open(ApplicationContext context) {
        MissionPanelWidget widget = new MissionPanelWidget(context);
        widget.attachTo(context.guiGraph().getMissionPanelNode());
        widget.update(0.016f, SCREEN);
        return widget;
      }
    },
    MISSIONS("MISSIONS") {
      @Override
      AutoCloseable open(ApplicationContext context) {
        MissionDisplayPanelWidget widget = new MissionDisplayPanelWidget(context);
        widget.attachTo(context.guiGraph().getMissionPanelNode());
        widget.layoutTopLeft(SCREEN.getWidth(), SCREEN.getHeight(), AppStyles.HUD_TOP_OFFSET_PX);
        return widget;
      }
    },
    TELEMETRY("TELEMETRY") {
      @Override
      AutoCloseable open(ApplicationContext context) {
        TelemetryWidget widget = new TelemetryWidget(context, mission -> {}, () -> {});
        widget.layoutTopRight(SCREEN.getWidth(), SCREEN.getHeight());
        return widget;
      }
    },
    WIZARD("NEW MISSION") {
      @Override
      AutoCloseable open(ApplicationContext context) {
        MissionWizardWidget widget = new MissionWizardWidget(context, null, Runnable::run);
        widget.attachTo(context.guiGraph().getModalNode());
        widget.update(0.016f, SCREEN);
        return widget;
      }
    },
    WORKSPACES("OPEN WORKSPACE") {
      @Override
      AutoCloseable open(ApplicationContext context) {
        WorkspaceBrowserWidget widget = new WorkspaceBrowserWidget(WorkspaceBrowserMode.OPEN);
        widget.attachTo(context.guiGraph().getModalNode());
        widget.update(0.016f, SCREEN);
        return widget;
      }
    },
    HELP("HELP - GENERAL") {
      @Override
      AutoCloseable open(ApplicationContext context) {
        HelpPanel panel = new HelpPanel(context.windowPlaces(), () -> {}, () -> {});
        panel.show(HelpTexts.general(), null);
        panel.place(new Vector2f(864f, 676f));
        panel.attachTo(context.guiGraph().getModalNode());
        return panel;
      }
    },
    ABOUT("ABOUT") {
      @Override
      AutoCloseable open(ApplicationContext context) {
        AboutDialog dialog = new AboutDialog("1.0.0", () -> {});
        dialog.attachTo(context.guiGraph().getModalNode());
        dialog.update(SCREEN);
        return dialog;
      }
    };

    private final String title;

    Window(String title) {
      this.title = title;
    }

    abstract AutoCloseable open(ApplicationContext context);
  }

  @ParameterizedTest
  @EnumSource(Window.class)
  void theBandCoversTheTopOfTheWindowAndItsRoundedCorners(Window window) {
    Panel band = band(open(window));

    ScreenRect drawn = HudWindowRoot.drawnArea(rootOf(band));
    assertEquals(drawn.left(), left(band), EPS);
    assertEquals(drawn.right(), left(band) + band.getSize().x, EPS);
    assertEquals(drawn.top(), top(band), EPS);
    assertEquals(36f, band.getSize().y, EPS);
  }

  @ParameterizedTest
  @EnumSource(Window.class)
  void theTitleStandsAtTheSamePlace(Window window) {
    Node gui = open(window);
    Panel band = band(gui);
    Label title =
        gui.descendantMatches(Label.class).stream()
            .filter(label -> window.title.equals(label.getText()))
            .findFirst()
            .orElseThrow(() -> new AssertionError("no text reads " + window.title));

    assertEquals(16f, left(title) - left(band), EPS);
    assertEquals(middle(band), middle(title), EPS);
    assertEquals(UiKit.sora(13), title.getFont());
  }

  @ParameterizedTest
  @EnumSource(Window.class)
  void theCrossStandsAtTheSamePlace(Window window) {
    Node gui = open(window);
    Panel band = band(gui);
    Panel cross = drawnWith(gui, "icon-close");

    assertEquals(
        16f, left(band) + band.getSize().x - left(cross) - cross.getSize().x, EPS, "right margin");
    assertEquals(middle(band), middle(cross), EPS);
  }

  /**
   * The menu bar opens the help on every window it can be reached from. The wizard and the
   * workspace browser cover it, and wear a "?" of their own; the About window has nothing to
   * explain.
   */
  @ParameterizedTest
  @EnumSource(Window.class)
  void onlyTheModalsToExplainWearAQuestionMark(Window window) {
    Node gui = open(window);
    Panel band = band(gui);
    List<Label> marks =
        gui.descendantMatches(Label.class).stream()
            .filter(label -> "?".equals(label.getText()))
            .toList();

    boolean modal = window == Window.WIZARD || window == Window.WORKSPACES;
    assertEquals(modal ? 1 : 0, marks.size());
    for (Label mark : marks) {
      Panel cross = drawnWith(gui, "icon-close");
      float middle = left(mark) + mark.getSize().x / 2f;
      assertEquals(left(cross) + cross.getSize().x / 2f - 24f, middle, 0.5f, "beside the cross");
      assertEquals(middle(band), middle(mark), 0.5f);
    }
  }

  /** Further in front, a part would be drawn over the next window, and would take its clicks. */
  @ParameterizedTest
  @EnumSource(Window.class)
  void noPartStandsFurtherInFrontThanTheLayersAllow(Window window) {
    Node gui = open(window);
    Node root = (Node) rootOf(band(gui));

    for (Geometry part : root.descendantMatches(Geometry.class)) {
      float depth = part.getWorldTranslation().z - root.getWorldTranslation().z;
      assertTrue(depth <= UiLayersTest.WINDOW_PART_DEPTH, part + " stands " + depth + " in front");
    }
  }

  /** A window keeps on screen the band it was marked with, which has to be the one it draws. */
  @ParameterizedTest
  @EnumSource(
      value = Window.class,
      names = {"MANAGEMENT", "MISSIONS", "TELEMETRY"})
  void theBandKeptOnScreenIsTheHeader(Window window) {
    Panel band = band(open(window));
    Spatial root = rootOf(band);

    assertEquals(
        top(band) - band.getSize().y,
        root.getWorldTranslation().y - HudWindowRoot.headerHeightOf(root),
        EPS);
  }

  private Node open(Window window) {
    Node gui = new Node("gui");
    opened = window.open(new ApplicationContext((bucket, model) -> {}, new Node("root"), gui));
    gui.updateLogicalState(0.016f);
    gui.updateGeometricState();
    return gui;
  }

  private static Panel band(Node gui) {
    return drawnWith(gui, "window-header");
  }

  /** The window an element belongs to: its highest ancestor that Lemur lays out. */
  private static Spatial rootOf(Spatial element) {
    Spatial root = element;
    while (root.getParent() instanceof Panel parent) {
      root = parent;
    }
    return root;
  }

  private static Panel drawnWith(Node gui, String drawing) {
    return gui.descendantMatches(Panel.class).stream()
        .filter(panel -> drawing.equals(drawingOf(panel)))
        .findFirst()
        .orElseThrow(() -> new AssertionError("no element is drawn with " + drawing));
  }

  private static String drawingOf(Panel panel) {
    return switch (panel.getBackground()) {
      case QuadBackgroundComponent skin when skin.getTexture() != null ->
          HeadlessInterface.drawing(skin.getTexture());
      case TbtQuadBackgroundComponent skin when skin.getTexture() != null ->
          HeadlessInterface.drawing(skin.getTexture());
      case null, default -> "";
    };
  }

  private static float left(Panel element) {
    return element.getWorldTranslation().x;
  }

  private static float top(Panel element) {
    return element.getWorldTranslation().y;
  }

  private static float middle(Panel element) {
    Vector3f size = element.getSize();
    return top(element) - size.y / 2f;
  }
}
