package com.smousseur.orbitlab.measure;

import com.jme3.input.KeyInput;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.TextField;
import com.simsilica.lemur.core.GuiControl;
import com.simsilica.lemur.event.CursorEventControl;
import com.simsilica.lemur.event.CursorMotionEvent;
import com.simsilica.lemur.event.KeyAction;
import com.simsilica.lemur.event.MouseEventControl;
import com.smousseur.orbitlab.app.converters.TimeConverter;
import com.smousseur.orbitlab.engine.events.EventBus;
import com.smousseur.orbitlab.engine.events.ScenarioBrowserMode;
import com.smousseur.orbitlab.ui.UiLayers;
import com.smousseur.orbitlab.ui.form.WindowDragHandler;
import com.smousseur.orbitlab.ui.mission.scenario.ScenarioBrowserWidget;
import com.smousseur.orbitlab.ui.timeline.mission.MissionTimelineWidget;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/**
 * Measures how deep each window of the interface really is, and photographs the two overlaps a
 * window order has to settle: the mission management window against the bottom band, and an open
 * wizard list against the confirmation dialog.
 *
 * <p>A probe, not a test: run with {@code -Dorbitlab.probe=true --tests
 * '*Ui6WindowBaselineProbe*'}. The report and the images go to {@code build/ui6-baseline/}.
 *
 * <p>The surfaces are mounted by the production app states, on synthetic missions, and driven by
 * the events a user would cause, so each one stands where it stands in the application. Depths are
 * read on every geometry, through its world {@code z}: that is what the GUI bucket sorts on. Each
 * surface is read in its most loaded state, tooltips and lists open.
 *
 * <p>The verdict is fixed beforehand, per band of the layer scale to come: a free window and the
 * time capsule have 20 units to themselves, a modal 200. A band that does not hold is
 * <b>reported</b>, not failed: what to do about it is a decision, not a defect of the measurement.
 */
@EnabledIfSystemProperty(named = "orbitlab.probe", matches = "true")
class Ui6WindowBaselineProbe {

  private static final Path OUT = Path.of("build", "ui6-baseline");

  /** The room a family of surfaces has before the next one starts. */
  private enum Band {
    FREE_WINDOW("free windows", 20f, 0f),
    CAPSULE("time capsule", 20f, 0f),
    MODAL("modals", 200f, UiLayers.MODAL - UiLayers.MODAL_BACKDROP);

    private final String label;
    private final float room;

    /** What the surface's root already stands in front of its band's base. */
    private final float rootOffset;

    Band(String label, float room, float rootOffset) {
      this.label = label;
      this.room = room;
      this.rootOffset = rootOffset;
    }
  }

  /** One surface in one state; {@code min} and {@code max} are relative to its root. */
  private record Depth(
      String surface,
      String state,
      Band band,
      float base,
      float min,
      float max,
      int geometries,
      String highest) {

    float inBand() {
      return max + band.rootOffset;
    }
  }

  @Test
  void measureDepthsAndPhotographTheOverlaps() throws Exception {
    new BaselineApp().play();
  }

  private static final class BaselineApp extends InterfaceProbeApp {

    private final List<Depth> depths = new ArrayList<>();
    private final List<String> overlaps = new ArrayList<>();

    private ScenarioBrowserWidget scenarios;
    private Spatial openList;

    BaselineApp() {
      super(OUT);
    }

    @Override
    void script() {
      scriptPermanentSurfaces();
      scriptManagementWindow();
      scriptScenarios();
      scriptWizard();
    }

    @Override
    public void simpleUpdate(float tpf) {
      if (scenarios != null) {
        scenarios.update(tpf, cam);
      }
      super.simpleUpdate(tpf);
    }

    // -------------------------------------------------------------------------------------------
    // Script
    // -------------------------------------------------------------------------------------------

    private void scriptPermanentSurfaces() {
      then(
          () -> publish(new EventBus.UiNavigationEvent.OpenMissionDisplay()),
          () -> measure("display panel", "full page", Band.FREE_WINDOW, displayPanel()));
      then(
          () -> hover(displayPanel(), true),
          () -> measure("display panel", "every tooltip", Band.FREE_WINDOW, displayPanel()));
      then(
          () -> hover(displayPanel(), false),
          () -> measure("telemetry", "followed mission", Band.FREE_WINDOW, telemetry()));
      then(() -> {}, () -> measure("time capsule", "running date", Band.CAPSULE, capsule()));
      then(this::enterDate);
      then(
          this::rejectDate, () -> measure("time capsule", "refused date", Band.CAPSULE, capsule()));
      then(() -> runKey(dateField(), KeyInput.KEY_ESCAPE));
      then(
          () -> {},
          () -> measure("mission timeline", "playhead", Band.FREE_WINDOW, missionTimeline()));
      then(
          this::openLongestTooltip,
          () -> measure("mission timeline", "tooltip", Band.FREE_WINDOW, missionTimeline()));
      then(
          () -> context.clock().seek(followed.mission().getInitialDate().shiftedBy(-3600.0)),
          () ->
              measure("mission timeline", "tooltip + badge", Band.FREE_WINDOW, missionTimeline()));
      then(
          () -> {
            closeTimelineTooltip();
            context.clock().seek(followed.mission().getInitialDate().shiftedBy(600.0));
          });
    }

    private void scriptManagementWindow() {
      then(
          () -> publish(new EventBus.UiNavigationEvent.OpenMissionManagement()),
          () -> {
            measure("management", "full page", Band.FREE_WINDOW, management());
            capture("1a-management-centred");
            reportBottomBand("1a, management as it opens");
          });
      then(
          () -> {
            Spatial window = management();
            Rect header = Rect.laidOut(partsFromTop(window).getFirst());
            window.move(0f, -HEIGHT, 0f);
            WindowDragHandler.clamp(window, WIDTH, HEIGHT, header.top() - header.bottom());
          },
          () -> {
            capture("1b-management-lowest");
            reportBottomBand("1b, management dragged as low as it goes");
          });
      then(
          () -> hover(management(), true),
          () -> measure("management", "every tooltip", Band.FREE_WINDOW, management()));
      then(
          () -> {
            hover(management(), false);
            click(management(), "Details >");
          },
          () -> measure("management", "details", Band.FREE_WINDOW, management()));
      then(() -> context.hudSurfaces().dismissTopmost());
    }

    private void scriptScenarios() {
      for (ScenarioBrowserMode mode : ScenarioBrowserMode.values()) {
        String name = mode.name().toLowerCase(Locale.ROOT);
        then(
            () -> openScenarios(mode),
            () -> measure("scenarios", name + ", full page", Band.MODAL, modal()));
        then(
            () -> hover(modal(), true),
            () -> measure("scenarios", name + ", hovered", Band.MODAL, modal()));
        then(
            () -> {
              scenarios.close();
              scenarios = null;
            });
      }
    }

    private void scriptWizard() {
      then(
          () -> publish(new EventBus.UiNavigationEvent.OpenMissionWizard()),
          () -> measure("wizard", "mission", Band.MODAL, modal()));
      then(() -> click(modal(), "SITE"), () -> measure("wizard", "site", Band.MODAL, modal()));
      scriptListUnderDialog("site", "2b-list-and-dialog-site");
      then(
          () -> click(modal(), "PARAMETERS"),
          () -> measure("wizard", "parameters", Band.MODAL, modal()));
      then(
          () -> click(modal(), "Launch window >"),
          () -> measure("wizard", "planning, no node", Band.MODAL, modal()));
      then(
          () -> emptyField(modal()).setText("120"),
          () -> measure("wizard", "planning, node typed", Band.MODAL, modal()));
      then(
          () -> click(modal(), "LAUNCHER"),
          () -> measure("wizard", "launcher", Band.MODAL, modal()));
      scriptListUnderDialog("launcher", "2a-list-and-dialog-launcher");
    }

    private void scriptListUnderDialog(String stepName, String image) {
      then(
          () -> openList = toggleList(modal()),
          () -> measure("wizard", stepName + ", list open", Band.MODAL, modal()));
      then(
          () -> context.hudSurfaces().dismissTopmost(),
          () -> {
            capture(image);
            reportListAgainstDialog(stepName);
          });
      then(
          () -> {
            context.hudSurfaces().dismissTopmost();
            toggleList(modal());
          });
    }

    // -------------------------------------------------------------------------------------------
    // Gestures
    // -------------------------------------------------------------------------------------------

    private TextField dateField() {
      return all(capsule(), TextField.class).getFirst();
    }

    private static void runKey(TextField field, int keyCode) {
      KeyAction key = new KeyAction(keyCode);
      field.getActionMap().get(key).keyAction(null, key);
    }

    /** Clicks the date: the target is a transparent panel lying over the label, not the label. */
    private void enterDate() {
      String now = TimeConverter.formatDate(context.clock().now());
      Label date =
          all(capsule(), Label.class).stream()
              .filter(label -> now.equals(label.getText()))
              .findFirst()
              .orElseThrow();
      Spatial target =
          ((Node) capsule())
              .getChildren().stream()
                  .filter(child -> child.getControl(MouseEventControl.class) != null)
                  .filter(child -> !Rect.laidOut(child).intersection(Rect.laidOut(date)).isEmpty())
                  .findFirst()
                  .orElseThrow();
      click(target);
    }

    private void rejectDate() {
      TextField field = dateField();
      field.setText("not a date");
      runKey(field, KeyInput.KEY_RETURN);
    }

    /** Sweeps the track and stops where the tooltip lists the most transitions. */
    private void openLongestTooltip() {
      Spatial track = track();
      float left = track.getWorldTranslation().x;
      float busiest = left;
      int mostLabels = 0;
      for (int offset = 0; offset < MissionTimelineWidget.TRACK_WIDTH; offset += 2) {
        float x = left + offset;
        moveCursor(track, x);
        int labels = all(missionTimeline(), Label.class).size();
        if (labels > mostLabels) {
          mostLabels = labels;
          busiest = x;
        }
      }
      moveCursor(track, busiest);
    }

    private void closeTimelineTooltip() {
      Spatial track = track();
      track
          .getControl(CursorEventControl.class)
          .cursorExited(new CursorMotionEvent(guiViewPort, track, 0f, 0f, 0, 0, null), track, null);
    }

    private void moveCursor(Spatial track, float x) {
      track
          .getControl(CursorEventControl.class)
          .cursorMoved(new CursorMotionEvent(guiViewPort, track, x, 0f, 0, 0, null), track, null);
    }

    private Spatial track() {
      return all(missionTimeline(), Spatial.class).stream()
          .filter(spatial -> spatial.getControl(CursorEventControl.class) != null)
          .findFirst()
          .orElseThrow();
    }

    private void openScenarios(ScenarioBrowserMode mode) {
      List<ScenarioBrowserWidget.Row> rows = new ArrayList<>();
      for (int i = 1; i <= 24; i++) {
        rows.add(
            new ScenarioBrowserWidget.Row(
                "scenario-" + i, String.format(Locale.ROOT, "2026-12-%02d 10:00", i), 1 + i % 5));
      }
      scenarios = new ScenarioBrowserWidget(mode);
      scenarios.attachTo(context.guiGraph().getModalNode());
      scenarios.setRows(rows, "scenario-2");
    }

    // -------------------------------------------------------------------------------------------
    // Readings
    // -------------------------------------------------------------------------------------------

    private void measure(String surface, String state, Band band, Spatial root) {
      List<Geometry> geometries = all(root, Geometry.class);
      if (geometries.isEmpty()) {
        throw new IllegalStateException(surface + " draws nothing in state " + state);
      }
      float base = root.getWorldTranslation().z;
      Comparator<Geometry> byDepth = Comparator.comparingDouble(g -> g.getWorldTranslation().z);
      Geometry lowest = geometries.stream().min(byDepth).orElseThrow();
      Geometry highest = geometries.stream().max(byDepth).orElseThrow();
      depths.add(
          new Depth(
              surface,
              state,
              band,
              base,
              lowest.getWorldTranslation().z - base,
              highest.getWorldTranslation().z - base,
              geometries.size(),
              pathTo(highest, root)));
      capture("states/" + (surface + '-' + state).replaceAll("[^a-z]+", "-"));
    }

    /** The elements that raise {@code leaf} above {@code root}, each with what it adds. */
    private static String pathTo(Spatial leaf, Spatial root) {
      List<String> path = new ArrayList<>();
      for (Spatial s = leaf; s != root; s = s.getParent()) {
        float z = s.getLocalTranslation().z;
        boolean named = s instanceof Label label && !label.getText().isBlank();
        if (z != 0f || named) {
          path.addFirst(
              String.format(
                  Locale.ROOT,
                  "%s%s %+.3f",
                  s.getClass().getSimpleName(),
                  named ? " \"" + ((Label) s).getText() + '"' : "",
                  z));
        }
      }
      return String.join(" > ", path);
    }

    private void reportBottomBand(String scene) {
      Rect whole = Rect.drawn(management());
      Rect footer = Rect.drawn(partsFromTop(management()).getLast());
      overlaps.add(String.format(Locale.ROOT, "%n%s%n", scene));
      overlaps.add(String.format(Locale.ROOT, "  management        %s%n", whole));
      overlaps.add(String.format(Locale.ROOT, "  its footer        %s%n", footer));
      Map<String, Spatial> bands = new TreeMap<>();
      bands.put("time capsule", capsule());
      bands.put("mission timeline", missionTimeline());
      for (Map.Entry<String, Spatial> band : bands.entrySet()) {
        Rect rect = Rect.drawn(band.getValue());
        overlaps.add(
            String.format(
                Locale.ROOT,
                "  %-17s %s%n    under management: %s%n    under its footer: %s%n",
                band.getKey(),
                rect,
                whole.intersection(rect),
                footer.intersection(rect)));
      }
    }

    /**
     * A window's direct parts, header first. Ordered by place, not by rank: the window's own
     * background is a child like the others and sits anywhere among them.
     */
    private static List<Spatial> partsFromTop(Spatial window) {
      return ((Node) window)
          .getChildren().stream()
              .filter(child -> child.getControl(GuiControl.class) != null)
              .sorted(Comparator.comparingDouble(child -> -child.getWorldTranslation().y))
              .toList();
    }

    private void reportListAgainstDialog(String stepName) {
      float[] list = depthRange(openList);
      float[] dialog = depthRange(dialog());
      String order;
      if (list[0] > dialog[1]) {
        order = "the whole list is drawn over the dialog";
      } else if (dialog[0] > list[1]) {
        order = "the whole dialog is drawn over the list";
      } else {
        order = "the two are interleaved";
      }
      Rect listRect = Rect.drawn(openList);
      Rect dialogRect = Rect.drawn(dialog());
      overlaps.add(
          String.format(
              Locale.ROOT,
              "%nlist against dialog, %s step%n"
                  + "  list    z %.3f..%.3f   %s%n"
                  + "  dialog  z %.3f..%.3f   %s%n"
                  + "  common  %s%n  %s%n",
              stepName,
              list[0],
              list[1],
              listRect,
              dialog[0],
              dialog[1],
              dialogRect,
              listRect.intersection(dialogRect),
              order));
    }

    private static float[] depthRange(Spatial surface) {
      float min = Float.POSITIVE_INFINITY;
      float max = Float.NEGATIVE_INFINITY;
      for (Geometry geometry : all(surface, Geometry.class)) {
        float z = geometry.getWorldTranslation().z;
        min = Math.min(min, z);
        max = Math.max(max, z);
      }
      return new float[] {min, max};
    }

    @Override
    String report() {
      StringBuilder text = new StringBuilder();
      text.append(
          String.format(
              Locale.ROOT,
              "%-17s %-22s %7s %8s %8s %6s  %s%n",
              "surface",
              "state",
              "base z",
              "min",
              "max",
              "geoms",
              "highest element"));
      for (Depth d : depths) {
        text.append(
            String.format(
                Locale.ROOT,
                "%-17s %-22s %7.1f %8.3f %8.3f %6d  %s%n",
                d.surface(),
                d.state(),
                d.base(),
                d.min(),
                d.max(),
                d.geometries(),
                d.highest()));
      }
      text.append(String.format(Locale.ROOT, "%nverdict by band%n"));
      Map<Band, List<Depth>> byBand = depths.stream().collect(Collectors.groupingBy(Depth::band));
      for (Band band : Band.values()) {
        Depth deepest =
            byBand.get(band).stream().max(Comparator.comparingDouble(Depth::inBand)).orElseThrow();
        text.append(
            String.format(
                Locale.ROOT,
                "  %-13s %8.3f of %3.0f  %s  (%s, %s)%n",
                band.label,
                deepest.inBand(),
                band.room,
                deepest.inBand() < band.room ? "holds" : "DOES NOT HOLD",
                deepest.surface(),
                deepest.state()));
      }
      return text.append(String.join("", overlaps)).toString();
    }
  }
}
