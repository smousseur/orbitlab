package com.smousseur.orbitlab.measure;

import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.control.AbstractControl;
import com.simsilica.lemur.Button;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.event.CursorEventControl;
import com.simsilica.lemur.event.MouseEventControl;
import com.smousseur.orbitlab.app.HudWindow;
import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.engine.events.EventBus;
import com.smousseur.orbitlab.states.scene.BreadcrumbWidgetAppState;
import com.smousseur.orbitlab.ui.AppStyles;
import com.smousseur.orbitlab.ui.UiLayers;
import com.smousseur.orbitlab.ui.form.WindowDragHandler;
import com.smousseur.orbitlab.ui.form.WindowHeader;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/**
 * The menus at the top of the screen, and the windows that stand next to them: how much room the
 * menus take closed and open, where the breadcrumb starts, and how high a window can go.
 *
 * <p>A probe, not a test: run with {@code -Dorbitlab.probe=true --tests '*Ui16MenuBarProbe*'}, and
 * with {@code -Dorbitlab.probe.set=<name> -Dorbitlab.probe.against=<name>} to keep the images and
 * to compare them, see {@link ProbeAlbum}.
 *
 * <p>A menu that does not exist yet, or no longer does, is noted and left out of the images: the
 * same script runs before the work and after it.
 */
@EnabledIfSystemProperty(named = "orbitlab.probe", matches = "true")
class Ui16MenuBarProbe {

  @Test
  void lookAtTheBar() throws Exception {
    ProbeAlbum album = ProbeAlbum.open("ui16", "bar");
    new Bar(album.directory()).play();
    System.out.print(album.compare());
  }

  private static final class Bar extends InterfaceProbeApp {

    private static final List<String> TITLES = List.of("ORBITLAB", "WINDOWS", "SHOW");

    /** The tallest menu the design allows once open, ORBITLAB with its four entries and a rule. */
    private static final float TALLEST_MENU = 157f;

    private final ProbeVerdicts verdicts = new ProbeVerdicts();

    private float tallestMenu;
    private Vector3f telemetryAt;

    Bar(Path out) {
      super(out);
    }

    @Override
    void script() {
      stateManager.attach(new BreadcrumbWidgetAppState(context));
      scriptClosed();
      scriptMenus();
      scriptShowStaysOpen();
      scriptBreadcrumb();
      scriptWindows();
      scriptClickOutside();
    }

    @Override
    String report() {
      return verdicts.report();
    }

    // -------------------------------------------------------------------------------------------
    // Script
    // -------------------------------------------------------------------------------------------

    private void scriptClosed() {
      then(
          () -> {},
          () -> {
            String name = "01-bar-closed";
            capture(name);
            float below = 0f;
            for (Button title : titles()) {
              Rect drawn = Rect.drawn(title);
              below =
                  Math.max(below, fromTop(drawn.bottom()) - AppStyles.BREADCRUMB_BAND_HEIGHT_PX);
              verdicts.note(name, title.getText() + " " + drawn);
            }
            verdicts.ask(
                name,
                "height the closed menus take under the band",
                px(Math.max(0f, below)),
                px(0f),
                "L1");
          });
    }

    private void scriptMenus() {
      for (int i = 0; i < TITLES.size(); i++) {
        String title = TITLES.get(i);
        String name =
            String.format(Locale.ROOT, "%02d-%s-open", i + 2, title.toLowerCase(Locale.ROOT));
        then(
            () -> clickTitle(title),
            () -> {
              if (!isMenuOpen()) {
                verdicts.note(name, "no menu " + title);
                return;
              }
              capture(name);
              Rect drawn = Rect.drawn(menu());
              tallestMenu = Math.max(tallestMenu, drawn.top() - drawn.bottom());
              verdicts.note(name, title + " menu " + drawn + ", entries " + entries());
            });
        then(this::dismissMenu);
      }
      then(
          () -> {},
          () ->
              verdicts.ask(
                  "02..04-open",
                  "height of the tallest open menu",
                  px(tallestMenu),
                  px(TALLEST_MENU),
                  "L1"));
      then(() -> clickTitle("ORBITLAB"));
      then(
          () -> hoverTitle("WINDOWS"),
          () -> {
            String name = "05-hover-switch";
            boolean switched = isMenuOpen() && entries().contains("Telemetry");
            boolean exists = titleNamed("WINDOWS") != null;
            if (exists) {
              capture(name);
            }
            verdicts.ask(
                name,
                "does passing over WINDOWS, ORBITLAB being open, open WINDOWS?",
                switched && !entries().contains("Quit"),
                true,
                "L1");
          });
      then(
          () -> {
            leaveTitle("WINDOWS");
            dismissMenu();
          });
    }

    private void scriptShowStaysOpen() {
      then(() -> clickTitle(titleNamed("SHOW") != null ? "SHOW" : "ORBITLAB"));
      then(
          () -> clickEntry("Trajectories", "Show trajectories"),
          () -> {
            String name = "06-show-after-a-choice";
            boolean open = isMenuOpen();
            if (open) {
              capture(name);
            }
            verdicts.ask(name, "does the menu stay open after ticking a box?", open, true, "L1");
          });
      then(
          () -> {
            if (!isMenuOpen()) {
              clickTitle(titleNamed("SHOW") != null ? "SHOW" : "ORBITLAB");
            }
          });
      then(() -> clickEntry("Trajectories", "Show trajectories"));
      then(
          () -> {
            if (isMenuOpen()) {
              dismissMenu();
            }
          },
          () ->
              verdicts.note(
                  "06-show-after-a-choice",
                  "trajectories back to " + context.displaySettings().isTrajectoriesVisible()));
    }

    private void scriptBreadcrumb() {
      then(
          () -> context.focusView().viewPlanet(SolarSystemBody.MOON),
          () -> {
            String name = "07-longest-breadcrumb";
            capture(name);
            Rect row = breadcrumbRow();
            float titlesRight = 0f;
            float titlesLeft = Float.MAX_VALUE;
            for (Button title : titles()) {
              Rect drawn = Rect.drawn(title);
              titlesRight = Math.max(titlesRight, drawn.right());
              titlesLeft = Math.min(titlesLeft, drawn.left());
            }
            verdicts.note(name, "breadcrumb " + row + ", titles from x " + titlesLeft);
            verdicts.ask(
                name,
                "does the breadcrumb start right of the menus?",
                row.left() >= titlesRight,
                true,
                "L1");
            verdicts.note(
                name,
                String.format(
                    Locale.ROOT,
                    "menus and breadcrumb span x %.0f..%.0f",
                    titlesLeft,
                    row.right()));
          });
      then(() -> context.focusView().reset());
    }

    private void scriptWindows() {
      then(
          () -> {
            Spatial window = telemetry();
            telemetryAt = window.getLocalTranslation().clone();
            window.move(-WIDTH, HEIGHT, 0f);
            WindowDragHandler.clamp(window, WIDTH, HEIGHT, WindowHeader.HEIGHT);
          },
          () -> {
            String name = "08-telemetry-in-the-corner";
            capture(name);
            float top = fromTop(telemetry().getWorldTranslation().y);
            verdicts.ask(
                name,
                "does a free window stop under the band?",
                top >= AppStyles.BREADCRUMB_BAND_HEIGHT_PX,
                true,
                "L1");
            verdicts.note(name, "telemetry top at " + px(top) + " from the top");
          });
      then(
          () -> {
            telemetry().setLocalTranslation(telemetryAt);
            publish(new EventBus.UiNavigationEvent.OpenMissionManagement());
          },
          () -> {
            String name = "09-management-as-it-opens";
            capture(name);
            verdicts.ask(
                name,
                "management top from the top",
                px(fromTop(management().getWorldTranslation().y)),
                px(45f),
                "L1");
          });
      then(() -> context.hudSurfaces().dismissTopmost());
      openMissionPanel();
      then(
          () -> {},
          () -> {
            String name = "10-missions-panel";
            capture(name);
            verdicts.ask(
                name,
                "MISSIONS panel top from the top",
                px(fromTop(displayPanel().getWorldTranslation().y)),
                px(AppStyles.HUD_TOP_OFFSET_PX),
                "L1");
            verdicts.ask(
                name,
                "is the panel open?",
                context.hudWindows().isOpen(HudWindow.MISSION_PANEL),
                true,
                "L1");
          });
    }

    private void scriptClickOutside() {
      then(() -> clickTitle("SHOW"));
      then(
          () -> {
            if (isMenuOpen()) {
              click(catcher());
            }
          },
          () -> {
            String name = "11-after-a-click-outside";
            capture(name);
            verdicts.ask(
                name, "does a click outside the open menu close it?", !isMenuOpen(), true, "UI-16");
          });
      then(this::dismissMenu);
      then(() -> clickTitle("ORBITLAB"));
      then(
          () -> {
            for (Geometry geometry : besideTheEntries()) {
              click(hitBy(geometry));
            }
          },
          () ->
              verdicts.ask(
                  "11-after-a-click-outside",
                  "does a click in the menu beside its entries leave it open?",
                  isMenuOpen(),
                  true,
                  "UI-16"));
      then(this::dismissMenu);
    }

    // -------------------------------------------------------------------------------------------
    // Gestures
    // -------------------------------------------------------------------------------------------

    /**
     * What a click on this geometry reaches, by Lemur's own rule: its first ancestor that listens
     * to the mouse or the cursor, or else whatever is drawn behind it, here the catcher.
     */
    private Spatial hitBy(Geometry geometry) {
      for (Spatial spatial = geometry; spatial != null; spatial = spatial.getParent()) {
        if (listensTo(spatial.getControl(MouseEventControl.class))
            || listensTo(spatial.getControl(CursorEventControl.class))) {
          return spatial;
        }
      }
      return catcher();
    }

    private static boolean listensTo(AbstractControl control) {
      return control != null && control.isEnabled();
    }

    private void clickTitle(String text) {
      Button title = titleNamed(text);
      if (title != null) {
        title.click();
      }
    }

    private void hoverTitle(String text) {
      Button title = titleNamed(text);
      if (title != null) {
        hover(title, true);
      }
    }

    /**
     * The synthetic pointer never leaves on its own: without this, the title it passed over would
     * stay lit in every later image, which no real pointer does.
     */
    private void leaveTitle(String text) {
      Button title = titleNamed(text);
      if (title != null) {
        hover(title, false);
      }
    }

    private void clickEntry(String... texts) {
      if (!isMenuOpen()) {
        return;
      }
      for (String text : texts) {
        if (entries().contains(text)) {
          click(menu(), text);
          return;
        }
      }
    }

    private void dismissMenu() {
      if (isMenuOpen()) {
        context.hudSurfaces().dismissTopmost();
      }
    }

    // -------------------------------------------------------------------------------------------
    // Readings
    // -------------------------------------------------------------------------------------------

    /** The outside-click catcher, laid behind an open menu. */
    private Spatial catcher() {
      return context.guiGraph().getMissionPanelNode().getChildren().stream()
          .filter(child -> child.getLocalTranslation().z == UiLayers.MENU_CATCHER)
          .findFirst()
          .orElseThrow();
    }

    /** The parts of the open menu that are not an entry: its frame and its rules. */
    private List<Geometry> besideTheEntries() {
      List<Geometry> beside = new ArrayList<>();
      if (isMenuOpen()) {
        menu()
            .depthFirstTraversal(
                spatial -> {
                  if (spatial instanceof Geometry geometry
                      && !(hitBy(geometry) instanceof Button)) {
                    beside.add(geometry);
                  }
                });
      }
      return beside;
    }

    private List<Button> titles() {
      return all(context.guiGraph().getMissionPanelNode(), Button.class).stream()
          .filter(button -> TITLES.contains(button.getText()))
          .filter(button -> button.getLocalTranslation().z == UiLayers.MENU_TITLE)
          .toList();
    }

    private Button titleNamed(String text) {
      return titles().stream()
          .filter(button -> text.equals(button.getText()))
          .findFirst()
          .orElse(null);
    }

    private boolean isMenuOpen() {
      Node node = context.guiGraph().getMissionPanelNode();
      return node.getChildren().stream()
          .anyMatch(child -> child.getLocalTranslation().z == UiLayers.MENU_DROPDOWN);
    }

    private List<String> entries() {
      if (!isMenuOpen()) {
        return List.of();
      }
      return all(menu(), Button.class).stream().map(Label::getText).toList();
    }

    private Rect breadcrumbRow() {
      List<Label> elements =
          all(context.guiGraph().getBreadcrumbNode(), Label.class).stream()
              .filter(label -> !label.getText().isBlank())
              .toList();
      float left = Float.MAX_VALUE;
      float right = 0f;
      float bottom = Float.MAX_VALUE;
      float top = 0f;
      for (Label element : elements) {
        Rect laid = Rect.laidOut(element);
        left = Math.min(left, laid.left());
        right = Math.max(right, laid.right());
        bottom = Math.min(bottom, laid.bottom());
        top = Math.max(top, laid.top());
      }
      return new Rect(left, bottom, right, top);
    }

    private static float fromTop(float y) {
      return HEIGHT - y;
    }

    private static String px(float value) {
      return String.format(Locale.ROOT, "%.0f px", value);
    }
  }
}
