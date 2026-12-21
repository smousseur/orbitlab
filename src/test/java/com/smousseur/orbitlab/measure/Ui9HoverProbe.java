package com.smousseur.orbitlab.measure;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.jme3.collision.CollisionResults;
import com.jme3.input.MouseInput;
import com.jme3.input.event.MouseButtonEvent;
import com.jme3.input.event.MouseMotionEvent;
import com.jme3.math.Ray;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.GuiGlobals;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.Panel;
import com.simsilica.lemur.component.TbtQuadBackgroundComponent;
import com.simsilica.lemur.event.MouseEventControl;
import com.smousseur.orbitlab.engine.events.EventBus;
import com.smousseur.orbitlab.engine.events.ScenarioBrowserMode;
import com.smousseur.orbitlab.simulation.mission.scenario.ScenarioStore;
import com.smousseur.orbitlab.simulation.mission.scenario.model.ScenarioFile;
import com.smousseur.orbitlab.states.mission.ScenarioAppState;
import com.smousseur.orbitlab.ui.form.FormStyles;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;

/**
 * Moves a real pointer over every element that answers it. Each one is photographed at rest, under
 * the pointer and once it has left; what the pointer changed is measured. Then come the elements
 * whose state changes while the pointer is on them: the date being edited, an arrow of the
 * pagination that has just been clicked, a list closed by a choice.
 *
 * <p>A probe, not a test: run with {@code -Dorbitlab.probe=true --tests '*Ui9HoverProbe*'}. The
 * report and the images go to {@code build/ui9-hover/}. A figure is reported; it fails when an
 * element does not light up, or does not go back to what it was.
 */
@EnabledIfSystemProperty(named = "orbitlab.probe", matches = "true")
class Ui9HoverProbe {

  private static final Path OUT = Path.of("build", "ui9-hover");

  /** Three pages of the scenario browser: an arrow clicked once stays usable, then no more. */
  private static final int SCENARIOS = 20;

  @Test
  void lightsWhatThePointerIsOn(@TempDir Path scenarios) throws Exception {
    HoverApp app = new HoverApp(scenarios);
    app.play();
    assertEquals(List.of(), app.failures);
  }

  private static final class HoverApp extends InterfaceProbeApp {

    private final List<String> failures = new ArrayList<>();

    private final Path scenarioFolder;
    private final List<String> lines = new ArrayList<>();

    private float pointerX;
    private float pointerY;
    private int photos;
    private Spatial pointed;
    private Spatial list;
    private BufferedImage rest;

    HoverApp(Path scenarioFolder) {
      super(OUT);
      this.scenarioFolder = scenarioFolder;
    }

    @Override
    void script() {
      ScenarioStore store = new ScenarioStore(scenarioFolder);
      for (int i = 1; i <= SCENARIOS; i++) {
        String savedAt = String.format(Locale.ROOT, "2026-12-%02dT10:00:00Z", i);
        store.write(
            "scenario-" + i,
            new ScenarioFile(ScenarioFile.CURRENT_FORMAT_VERSION, savedAt, savedAt, List.of()));
      }
      stateManager.attach(new ScenarioAppState(context, store));

      then(
          () -> {
            inputManager.setCursorVisible(true);
            GuiGlobals.getInstance().setCursorEventsEnabled(true);
            leave();
          });
      scriptHud();
      scriptDate();
      scriptMenu();
      scriptManagement();
      scriptScenarios();
      scriptWizard();
    }

    // -------------------------------------------------------------------------------------------
    // Script
    // -------------------------------------------------------------------------------------------

    private void scriptHud() {
      openMissionPanel();
      lights("panel, cross", () -> wearing(displayPanel(), "icon-close", "MISSIONS"));
      lights(
          "panel, telemetry on",
          () -> wearing(displayPanel(), "icon-action-telemetry", "Geostationary relay"));
      lights(
          "panel, telemetry off",
          () -> wearing(displayPanel(), "icon-action-telemetry-white", "Ocean altimeter"));
      lights(
          "panel, visibility on",
          () -> wearing(displayPanel(), "icon-action-view", "Geostationary relay"));
      lights(
          "panel, visibility off",
          () -> wearing(displayPanel(), "icon-action-view-white", "Ocean altimeter"));
      lights("panel, next page", () -> wearing(displayPanel(), "icon-pager-next", "MISSIONS"));
      lights("capsule, step back", () -> glyph("glyph-step-bw"));
      lights("capsule, play", () -> glyph("glyph-play"));
      lights("capsule, step forward", () -> glyph("glyph-step-fw"));
      lights("capsule, slower", () -> written(capsule(), "-"));
      lights("capsule, faster", () -> written(capsule(), "+"));
      lights("capsule, date", this::date);
      lights("timeline, start", () -> written(missionTimeline(), "|< START"));
    }

    /** The click takes away what listens to the pointer: the frame of the field has to stay. */
    private void scriptDate() {
      then(() -> pointAt(date()));
      then(
          () -> press(true),
          () -> check("the date wears its frame once clicked", wornBy(capsule(), "btn-active")));
      then(
          () -> press(false),
          () -> check("and once the button is released", wornBy(capsule(), "btn-active")));
      then(
          this::leave,
          () -> {
            check("and once the pointer has left", wornBy(capsule(), "btn-active"));
            capture("date-edited");
          });
      then(
          () -> GuiGlobals.getInstance().requestFocus(null),
          () -> check("not once the edition is over", !wornBy(capsule(), "btn-active")));
    }

    private void scriptMenu() {
      then(() -> click(context.guiGraph().getMissionPanelNode(), "ORBITLAB"));
      lights("menu, entry", () -> written(menu(), "Quit"));
      then(() -> context.hudSurfaces().dismissTopmost());
      then(() -> click(context.guiGraph().getMissionPanelNode(), "WINDOWS"));
      lights("menu, entry ticked", () -> written(menu(), "Missions"));
      then(() -> context.hudSurfaces().dismissTopmost());
    }

    private void scriptManagement() {
      then(() -> publish(new EventBus.UiNavigationEvent.OpenMissionManagement()));
      lights("management, cross", () -> wearing(management(), "icon-close", "MISSION MANAGEMENT"));
      lights("management, row", () -> written(management(), "Coastal imager"));
      staysLit("management, chosen row", () -> written(management(), "Geostationary relay"));
      lights("management, edit", () -> inTheRow("icon-action-edit-white"));
      lights("management, compute", () -> inTheRow("icon-action-compute-white"));
      lights("management, delete", () -> inTheRow("icon-action-delete-white"));
      scriptModes();
      then(() -> context.hudSurfaces().dismissTopmost());
    }

    /** The frame of the modes opens under the pointer, and stays open as it goes along. */
    private void scriptModes() {
      then(
          () -> pointAt(listenerOver(inTheRow("mode-fast-white"))),
          () -> {
            check("the modes open", offers("mode-balanced-white") && offers("mode-precise-white"));
            capture("modes-open");
          });
      then(
          () -> pointAt(listenerOver(inTheRow("mode-precise-white"))),
          () -> {
            check("and stay open up to the last one", offers("mode-precise-white"));
            capture("modes-pointed");
          });
      then(
          this::clickHere,
          () -> {
            check("a choice closes them", !offers("mode-balanced-white"));
            check("on the mode that was chosen", offers("mode-precise-white"));
            capture("modes-chosen");
          });
      then(
          () -> pointAt(listenerOver(inTheRow("mode-precise-white"))),
          () -> check("they open again on that mode", offers("mode-balanced-white")));
      then(this::leave, () -> check("leaving closes them", !offers("mode-balanced-white")));
    }

    private Geometry inTheRow(String texture) {
      return wearing(management(), texture, "Coastal imager");
    }

    /** Whether a mode is on screen in the row of a mission: no other row is open meanwhile. */
    private boolean offers(String texture) {
      float row = written(management(), "Coastal imager").getWorldBound().getCenter().y;
      return all(management(), Geometry.class).stream()
          .filter(geometry -> texture.equals(textureOf(geometry)))
          .anyMatch(geometry -> Math.abs(geometry.getWorldBound().getCenter().y - row) < 15f);
    }

    private void scriptScenarios() {
      then(
          () ->
              publish(
                  new EventBus.UiNavigationEvent.OpenScenarioBrowser(ScenarioBrowserMode.OPEN)));
      then(() -> click(modal(), "scenario-1"));
      lights("scenarios, row", () -> written(modal(), "scenario-10"));
      staysLit("scenarios, chosen row", () -> written(modal(), "scenario-1"));
      then(
          () -> {
            pointed = listenerOver(wearing(modal(), "icon-pager-next", "Page"));
            pointAt(pointed);
          },
          () -> check("the arrow lights up", wornBy(pointed, "icon-pager-next-hover")));
      then(
          this::clickHere,
          () -> {
            check("the page turns", written(modal(), "2") != null);
            check("the arrow stays lit once clicked", wornBy(pointed, "icon-pager-next-hover"));
          });
      then(
          this::clickHere,
          () -> check("not on the last page", wornBy(pointed, "icon-pager-next-disabled")));
      then(
          () -> {
            leave();
            context.hudSurfaces().dismissTopmost();
          });
    }

    private void scriptWizard() {
      then(() -> publish(new EventBus.UiNavigationEvent.OpenMissionWizard()));
      lights("wizard, card", () -> written(modal(), "Geostationary Orbit"));
      staysLit("wizard, chosen card", () -> written(modal(), "Low Earth Orbit"));
      lights("wizard, closed tab", () -> written(modal(), "MOON"));
      staysLit("wizard, open tab", () -> written(modal(), "EARTH"));
      then(() -> click(modal(), "SITE"));
      lights("wizard, list", this::site);
      scriptList();
      then(() -> click(modal(), "LAUNCHER"));
      lights("wizard, launcher card", () -> first(modal(), "card-launcher"));
    }

    /** A list stays lit as long as it is open, wherever the pointer is. */
    private void scriptList() {
      then(
          () -> {
            pointed = listenerOver(site());
            pointAt(pointed);
            clickHere();
          },
          () -> {
            Node owner = pointed.getParent();
            list = owner.getChild(owner.getQuantity() - 1);
          });
      then(this::leave, () -> check("an open list stays lit", wearsTheOpenEdge(pointed)));
      Spatial[] trigger = new Spatial[1];
      then(() -> trigger[0] = pointed);
      lights("wizard, choice of a list", () -> all(list, Label.class).getLast());
      then(
          () -> {
            pointAt(listenerOver(all(list, Label.class).getLast()));
            clickHere();
          },
          () -> {
            check("a choice closes the list", list.getParent() == null);
            check("which is not lit any more", !wearsTheOpenEdge(trigger[0]));
          });
      then(this::leave);
    }

    private static boolean wearsTheOpenEdge(Spatial box) {
      return ((Panel) box).getBackground() instanceof TbtQuadBackgroundComponent edge
          && FormStyles.ACCENT_BRIGHT.equals(edge.getColor());
    }

    /** Photographs an element the pointer is to light up, and reads what it changes. */
    private void lights(String name, Supplier<Spatial> element) {
      pointed(
          name,
          element,
          lit -> {
            Change change = Change.between(rest, lit, area());
            lines.add(String.format(Locale.ROOT, "%-28s %s%n", name, change));
            check(name + " lights up", change.share() > 0);
          });
    }

    /** Photographs an element the pointer is to leave as it is: it is lit already. */
    private void staysLit(String name, Supplier<Spatial> element) {
      pointed(
          name,
          element,
          lit -> check(name + " keeps its look", Change.between(rest, lit, area()).share() == 0));
    }

    private void pointed(
        String name, Supplier<Spatial> element, Consumer<BufferedImage> underThePointer) {
      String file =
          String.format(Locale.ROOT, "%02d-%s", ++photos, name.replaceAll("[^a-z]+", "-"));
      then(() -> pointed = listenerOver(element.get()), () -> rest = capture(file + "-1-rest"));
      then(() -> pointAt(pointed), () -> underThePointer.accept(capture(file + "-2-lit")));
      then(
          this::leave,
          () ->
              check(
                  name + " goes back to what it was",
                  Change.between(rest, capture(file + "-3-left"), area()).share() == 0));
    }

    // -------------------------------------------------------------------------------------------
    // Elements
    // -------------------------------------------------------------------------------------------

    private Spatial date() {
      return all(capsule(), Label.class).stream()
          .filter(label -> label.getText().matches("\\d{4}-\\d{2}-\\d{2} .*"))
          .findFirst()
          .orElseThrow();
    }

    private Spatial glyph(String texture) {
      return first(capsule(), texture);
    }

    private Spatial site() {
      return written(modal(), "Kourou - French Guiana");
    }

    private static Geometry first(Spatial surface, String texture) {
      return all(surface, Geometry.class).stream()
          .filter(geometry -> texture.equals(textureOf(geometry)))
          .findFirst()
          .orElseThrow(() -> new IllegalStateException("nothing wears " + texture));
    }

    private static boolean wornBy(Spatial element, String texture) {
      return all(element, Geometry.class).stream()
          .anyMatch(geometry -> texture.equals(textureOf(geometry)));
    }

    /** What answers the pointer where an element is drawn, as Lemur finds it: from the front. */
    private Spatial listenerOver(Spatial drawn) {
      Vector3f center = drawn.getWorldBound().getCenter();
      CollisionResults hits = new CollisionResults();
      guiNode.collideWith(
          new Ray(new Vector3f(center.x, center.y, 1000f), new Vector3f(0, 0, -1f)), hits);
      for (Spatial target = hits.getClosestCollision().getGeometry();
          target != null;
          target = target.getParent()) {
        if (target.getControl(MouseEventControl.class) != null) {
          return target;
        }
      }
      throw new IllegalStateException("nothing answers the pointer over " + drawn);
    }

    private Rectangle area() {
      return pixels(Rect.laidOut(pointed));
    }

    // -------------------------------------------------------------------------------------------
    // Pointer
    // -------------------------------------------------------------------------------------------

    private void pointAt(Spatial element) {
      Rect box = Rect.laidOut(listenerOver(element));
      moveTo((box.left() + box.right()) / 2f, (box.bottom() + box.top()) / 2f);
    }

    /** Takes the pointer to a corner of the screen where nothing answers it. */
    private void leave() {
      moveTo(WIDTH - 2f, HEIGHT / 2f);
    }

    private void moveTo(float x, float y) {
      MouseMotionEvent event =
          new MouseMotionEvent((int) x, (int) y, (int) (x - pointerX), (int) (y - pointerY), 0, 0);
      pointerX = x;
      pointerY = y;
      asTheWindowWould(() -> inputManager.onMouseMotionEvent(event));
    }

    private void clickHere() {
      press(true);
      press(false);
    }

    private void press(boolean down) {
      asTheWindowWould(
          () ->
              inputManager.onMouseButtonEvent(
                  new MouseButtonEvent(
                      MouseInput.BUTTON_LEFT, down, (int) pointerX, (int) pointerY)));
    }

    // -------------------------------------------------------------------------------------------
    // Report
    // -------------------------------------------------------------------------------------------

    private void check(String what, boolean holds) {
      if (!holds) {
        failures.add(what);
        lines.add(String.format(Locale.ROOT, "FAILED  %s%n", what));
      }
    }

    @Override
    String report() {
      return String.join("", lines);
    }
  }

  /**
   * What the pointer changed in an element.
   *
   * @param share the part of its pixels that changed, from 0 to 1
   * @param ground the contrast between its most common colour before and after
   * @param strongest the contrast of the pixel that changed most
   */
  private record Change(double share, double ground, double strongest) {

    static Change between(BufferedImage before, BufferedImage after, Rectangle area) {
      int changed = 0;
      double strongest = 1;
      for (int y = area.y; y < area.y + area.height; y++) {
        for (int x = area.x; x < area.x + area.width; x++) {
          int was = before.getRGB(x, y) & 0xFFFFFF;
          int is = after.getRGB(x, y) & 0xFFFFFF;
          if (was != is) {
            changed++;
            strongest = Math.max(strongest, PixelReading.ratio(was, is));
          }
        }
      }
      return new Change(
          (double) changed / (area.width * area.height),
          PixelReading.ratio(
              PixelReading.contrast(before, area).background(),
              PixelReading.contrast(after, area).background()),
          strongest);
    }

    @Override
    public String toString() {
      return String.format(
          Locale.ROOT,
          "%3.0f %% of it changes, its ground by %.2f, its strongest pixel by %.2f",
          100 * share,
          ground,
          strongest);
    }
  }
}
