package com.smousseur.orbitlab.measure;

import com.jme3.font.BitmapText;
import com.jme3.scene.Geometry;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.Button;
import com.simsilica.lemur.TextField;
import com.smousseur.orbitlab.app.HudWindow;
import com.smousseur.orbitlab.app.converters.TimeConverter;
import com.smousseur.orbitlab.app.dataset.DatasetFailureCause;
import com.smousseur.orbitlab.app.dataset.DatasetFile;
import com.smousseur.orbitlab.app.dataset.DatasetInstallEvent.Phase;
import com.smousseur.orbitlab.app.dataset.DatasetInstallOutcome;
import com.smousseur.orbitlab.app.dataset.DatasetProgress.Snapshot;
import com.smousseur.orbitlab.engine.events.EventBus;
import com.smousseur.orbitlab.engine.events.ScenarioBrowserMode;
import com.smousseur.orbitlab.simulation.mission.scenario.ScenarioStore;
import com.smousseur.orbitlab.simulation.mission.scenario.model.ScenarioFile;
import com.smousseur.orbitlab.states.mission.ScenarioAppState;
import com.smousseur.orbitlab.states.scene.BreadcrumbWidgetAppState;
import com.smousseur.orbitlab.ui.UiLayers;
import com.smousseur.orbitlab.ui.boot.DatasetBootScreen;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;

/**
 * Photographs every screen of the interface and measures what its style guide sets a figure for:
 * how far the texts and the icons stand out, how tall the buttons are drawn, whether a unit sits on
 * the line of its value, and how many hovers, fonts and colours the code writes by hand.
 *
 * <p>A probe, not a test: run with {@code -Dorbitlab.probe=true --tests '*Ui9StyleBaselineProbe*'}.
 * The report and the images go to {@code build/ui9-baseline/}; the directory is to be copied aside
 * before a change, and compared after it.
 *
 * <p>Elements are found by what they say or by the icon they wear, never by their place, so the
 * figures stay comparable once the screens have been laid out again. A figure that misses its
 * target is <b>reported</b>, not failed.
 *
 * <p>Two runs give the same report and the same images, but for the spinner of a running
 * computation, which turns.
 */
@EnabledIfSystemProperty(named = "orbitlab.probe", matches = "true")
class Ui9StyleBaselineProbe {

  private static final Path OUT = Path.of("build", "ui9-baseline");
  private static final Path SOURCES = Path.of("src", "main", "java");
  private static final Path INTERFACE = SOURCES.resolve("com/smousseur/orbitlab/ui");

  /** Below these, a text or a symbol is hard to read: the thresholds of WCAG 2, level AA. */
  private static final double TEXT_TARGET = 4.5;

  private static final double SYMBOL_TARGET = 3.0;

  /** What a text field is drawn with, its edge alone when it can only be read. */
  private static final Set<String> FIELD_SKINS = Set.of("input", "button-edge");

  /** How far, in pixels, a label can be from the field it names. */
  private static final float LABEL_GAP = 24f;

  /** Handlers of the pointer entering an element that do not redraw it. */
  private static final Set<String> HOVERS_WITHOUT_A_LOOK =
      Set.of(
          "ModalBackdrop.java",
          "IconTooltip.java",
          "SceneHoverSensor.java",
          "BillboardIconView.java");

  @Test
  void measureTheStyleAndPhotographEveryScreen(@TempDir Path scenarios) throws Exception {
    new StyleApp(scenarios).play();
  }

  /** The contrast of one element, as the screen it was read on showed it. */
  private record Reading(String screen, String name, double ratio) {}

  private static final class StyleApp extends InterfaceProbeApp {

    /** The mission of the selected row. */
    private static final String SELECTED = "Geostationary relay";

    private static final String DATE = "2026-12-20 10:00:00";

    /** A mission that neither the telemetry nor the scene shows. */
    private static final String NOT_SHOWN = "Ocean altimeter";

    private final Path scenarioFolder;

    private final List<Reading> texts = new ArrayList<>();
    private final List<Reading> symbols = new ArrayList<>();
    private final List<Reading> named = new ArrayList<>();
    private final List<Reading> pointed = new ArrayList<>();
    private final List<String> heights = new ArrayList<>();
    private final List<String> gaps = new ArrayList<>();
    private final Set<String> fields = new TreeSet<>();
    private final Map<String, Set<String>> fonts = new TreeMap<>();

    private String screen;
    private BufferedImage image;
    private Spatial list;
    private DatasetBootScreen boot;

    StyleApp(Path scenarioFolder) {
      super(OUT);
      this.scenarioFolder = scenarioFolder;
    }

    @Override
    void script() {
      ScenarioStore store = new ScenarioStore(scenarioFolder);
      for (int i = 1; i <= 9; i++) {
        String savedAt = String.format(Locale.ROOT, "2026-12-%02dT10:00:00Z", i);
        store.write(
            "scenario-" + i,
            new ScenarioFile(ScenarioFile.CURRENT_FORMAT_VERSION, savedAt, savedAt, List.of()));
      }
      stateManager.attachAll(
          new ScenarioAppState(context, store), new BreadcrumbWidgetAppState(context));

      scriptHud();
      scriptMenu();
      scriptManagement();
      scriptScenarios();
      scriptWizard();
      scriptMenuWithNothingFollowed();
      scriptBoot();
    }

    // -------------------------------------------------------------------------------------------
    // Script
    // -------------------------------------------------------------------------------------------

    private void scriptHud() {
      screen(
          "hud",
          () -> publish(new EventBus.UiNavigationEvent.OpenMissionDisplay()),
          () ->
              List.of(
                  context.guiGraph().getMissionPanelNode(),
                  context.guiGraph().getBreadcrumbNode(),
                  telemetry(),
                  capsule(),
                  missionTimeline()),
          () -> {
            symbol(displayPanel(), "close cross", "icon-close", "MISSIONS");
            symbol(displayPanel(), "telemetry, off", "icon-action-telemetry-white", NOT_SHOWN);
            symbol(displayPanel(), "visibility, off", "icon-action-view-white", NOT_SHOWN);
            gap(telemetry(), "km");
            gap(telemetry(), "m/s");
            gap(telemetry(), "kg");
          });
      screen(
          "hud-before-the-mission",
          () -> context.clock().seek(followed.mission().getInitialDate().shiftedBy(-3600.0)),
          () -> List.of(missionTimeline()),
          () -> symbol(missionTimeline(), "chevron", "glyph-before", "|< START"));
      then(() -> context.clock().seek(followed.mission().getInitialDate().shiftedBy(600.0)));
    }

    private void scriptMenu() {
      screen("menu", this::openMenu, () -> List.of(menu()), () -> {});
      screen(
          "dialog-quit",
          () -> click(menu(), "Quit"),
          this::dialogOnly,
          () -> dialogHeights("Quit"));
      then(() -> context.hudSurfaces().dismissTopmost());
    }

    private void scriptManagement() {
      screen(
          "management",
          () -> publish(new EventBus.UiNavigationEvent.OpenMissionManagement()),
          () -> List.of(management()),
          () -> {
            Spatial window = management();
            height(window, "+ New mission");
            symbol(window, "delete, enabled", "icon-action-delete-white", "Coastal imager");
            symbol(window, "delete, on the selected row", "icon-action-delete-white", SELECTED);
            symbol(window, "delete, disabled", "icon-action-delete-white", "Polar survey");
            symbol(window, "compute, enabled", "icon-action-compute-white", "Coastal imager");
            symbol(window, "compute, on the selected row", "icon-action-compute-white", SELECTED);
            symbol(window, "compute, disabled", "icon-action-compute-white", "Polar survey");
            symbol(window, "edit, enabled", "icon-action-edit-white", "Coastal imager");
            symbol(window, "edit, on the selected row", "icon-action-edit-white", SELECTED);
            symbol(window, "edit, disabled", "icon-action-edit-white", "Polar survey");
            symbol(window, "mode, current", "mode-fast-white", "Coastal imager");
            symbol(window, "mode, disabled", "mode-fast-white", "Polar survey");
            symbol(window, "close cross", "icon-close", "MISSION MANAGEMENT");
          });
      screen(
          "management-modes",
          () -> hover(modeOf("Coastal imager"), true),
          () -> List.of(management()),
          () -> symbol(management(), "mode, offered", "mode-precise-white", "Coastal imager"));
      screen(
          "dialog-delete",
          () ->
              click(
                  wearing(management(), "icon-action-delete-white", "Coastal imager").getParent()),
          this::dialogOnly,
          () -> {});
      then(() -> context.hudSurfaces().dismissTopmost());
      screen(
          "management-details",
          () -> click(management(), "Details >"),
          () -> List.of(management()),
          () -> {});
      then(() -> context.hudWindows().sendToBack(HudWindow.MISSION_MANAGEMENT));
    }

    private void scriptScenarios() {
      screen(
          "scenarios-open",
          () -> openScenarios(ScenarioBrowserMode.OPEN),
          this::modalOnly,
          () -> {
            text(modal(), "Open, disabled", "Open");
            text(modal(), "Cancel beside it", "Cancel");
            height(modal(), "Open");
          });
      screen(
          "scenarios-open-chosen",
          () -> click(modal(), "scenario-2"),
          this::modalOnly,
          () -> text(modal(), "Open, enabled", "Open"));
      screen(
          "dialog-replace",
          () -> click(modal(), "Open"),
          this::dialogOnly,
          () -> {
            dialogHeights("Replace");
            text(dialog(), "label on a red button", "Replace");
          });
      then(() -> context.hudSurfaces().dismissTopmost());
      then(() -> context.hudSurfaces().dismissTopmost());
      screen(
          "scenarios-save",
          () -> openScenarios(ScenarioBrowserMode.SAVE),
          this::modalOnly,
          () -> {});
      then(() -> click(modal(), "scenario-2"));
      screen("dialog-overwrite", () -> click(modal(), "Save"), this::dialogOnly, () -> {});
      then(() -> context.hudSurfaces().dismissTopmost());
      then(() -> context.hudSurfaces().dismissTopmost());
    }

    private void scriptWizard() {
      screen(
          "wizard-mission",
          () -> publish(new EventBus.UiNavigationEvent.OpenMissionWizard()),
          this::modalOnly,
          () -> {
            text(modal(), "label on a blue button", "Next");
            text(modal(), "badge of the chosen card", "AVAILABLE");
            symbol(modal(), "its tick", "icon-check-white", "Low Earth Orbit");
            height(modal(), "Next");
            height(modal(), "Cancel");
          });
      screen("wizard-mission-moon", () -> click(modal(), "MOON"), this::modalOnly, () -> {});
      then(() -> click(modal(), "EARTH"));
      screen(
          "wizard-site",
          () -> click(modal(), "SITE"),
          this::modalOnly,
          () -> {
            gap(modal(), "deg");
            gap(modal(), "m");
          });
      screen("wizard-site-list", this::openList, this::listOnly, () -> {});
      then(() -> toggleList(modal()));
      then(() -> click(modal(), "PARAMETERS"));
      screen(
          "wizard-parameters",
          () -> launchDate().setText(DATE),
          this::modalOnly,
          () -> {
            symbol(modal(), "switch on", "switch-track", "Auto");
            text(modal(), "switch on, word", "Auto");
            text(modal(), "help text", "the mission leaves at this date");
            gap(modal(), "km");
            gap(modal(), "deg");
            gap(modal(), "UTC");
            gap(modal(), "days");
          });
      screen(
          "wizard-parameters-typed",
          () -> click(modal(), "Auto"),
          this::modalOnly,
          () -> {
            symbol(modal(), "switch off", "switch-track", "Auto");
            text(modal(), "switch off, word", "Auto");
          });
      then(() -> click(modal(), "Auto"));
      screen(
          "wizard-planning",
          () -> click(modal(), "Launch window >"),
          this::modalOnly,
          () -> gap(modal(), "UTC"));
      screen(
          "wizard-planning-node",
          () -> emptyField(modal()).setText("120"),
          this::modalOnly,
          () -> gap(modal(), "deg"));
      screen(
          "wizard-launcher",
          () -> click(modal(), "LAUNCHER"),
          this::modalOnly,
          () -> {
            text(modal(), "label on the last button", "Create");
            height(modal(), "Create");
            gap(modal(), "kg");
          });
      screen("wizard-launcher-list", this::openList, this::listOnly, () -> {});
      then(() -> toggleList(modal()));
      screen(
          "dialog-discard",
          () -> context.hudSurfaces().dismissTopmost(),
          this::dialogOnly,
          () -> {});
      then(() -> click(dialog(), "Discard"));
    }

    private void scriptMenuWithNothingFollowed() {
      then(() -> context.missionContext().setTelemetryFocusMissionId(null));
      screen(
          "menu-nothing-followed",
          this::openMenu,
          () -> List.of(menu()),
          () -> {
            text(menu(), "menu entry, disabled", "Telemetry");
            text(menu(), "menu entry, enabled", "Quit");
          });
      then(() -> context.hudSurfaces().dismissTopmost());
    }

    /** The start-up card stands alone on the window, before anything else is attached. */
    private void scriptBoot() {
      DatasetFile moon =
          new DatasetFile("ephemeris/MOON.bin", 2_000_000_000L, "0".repeat(64), List.of());
      DatasetInstallOutcome.Failed failed =
          new DatasetInstallOutcome.Failed(
              DatasetFailureCause.NETWORK, moon, "HTTP 503 from the release server");
      screen(
          "boot-progress",
          () -> {
            guiNode.getChildren().forEach(child -> child.setCullHint(Spatial.CullHint.Always));
            boot = new DatasetBootScreen();
            boot.center(WIDTH, HEIGHT);
            boot.attachTo(guiNode);
            boot.showProgress(downloading(moon, null));
          },
          this::bootOnly,
          () -> height(bootOnly().getFirst(), "Cancel"));
      screen(
          "boot-failure",
          () -> boot.showFailure(downloading(moon, failed), failed),
          this::bootOnly,
          () -> {});
    }

    private static Snapshot downloading(DatasetFile file, DatasetInstallOutcome outcome) {
      return new Snapshot(
          Phase.DOWNLOADING,
          file,
          11,
          21,
          701_152_537L,
          2_800_000_000L,
          7_567_283_506L,
          38_000_000.0,
          Duration.ofSeconds(125),
          null,
          outcome);
    }

    /**
     * Plays an action, photographs the screen it leads to, reads all that is written on it, then
     * photographs it again with the pointer over everything at once.
     */
    private void screen(
        String name, Runnable action, Supplier<List<? extends Spatial>> surfaces, Runnable more) {
      then(
          action,
          () -> {
            screen = name;
            image = capture(name);
            surfaces.get().forEach(this::readAll);
            more.run();
          });
      then(
          () -> surfaces.get().forEach(surface -> hover(surface, true)),
          () -> {
            image = capture("hovered/" + name);
            surfaces.get().forEach(this::readButtons);
          });
      then(() -> surfaces.get().forEach(surface -> hover(surface, false)));
    }

    // -------------------------------------------------------------------------------------------
    // Surfaces
    // -------------------------------------------------------------------------------------------

    /** What the pointer opens the modes of a mission with. */
    private Spatial modeOf(String mission) {
      return wearing(management(), "mode-fast-white", mission).getParent().getParent();
    }

    private void openMenu() {
      click(context.guiGraph().getMissionPanelNode(), "ORBITLAB");
    }

    private List<Spatial> modalOnly() {
      return List.of(modal());
    }

    private List<Spatial> dialogOnly() {
      return List.of(dialog());
    }

    /** The wizard proposes the computer's own date, which would change the image at every run. */
    private TextField launchDate() {
      return all(modal(), TextField.class).stream()
          .filter(field -> TimeConverter.parseUtcDate(field.getText()).isPresent())
          .findFirst()
          .orElseThrow();
    }

    private void openList() {
      list = toggleList(modal());
    }

    /** An open list alone: it covers part of the step it belongs to. */
    private List<Spatial> listOnly() {
      return List.of(list);
    }

    private List<Spatial> bootOnly() {
      return List.of(childAt(guiNode, UiLayers.MODAL));
    }

    private void openScenarios(ScenarioBrowserMode mode) {
      publish(new EventBus.UiNavigationEvent.OpenScenarioBrowser(mode));
    }

    // -------------------------------------------------------------------------------------------
    // Readings
    // -------------------------------------------------------------------------------------------

    private void readAll(Spatial surface) {
      for (BitmapText text : all(surface, BitmapText.class)) {
        if (!text.getText().isBlank()) {
          texts.add(new Reading(screen, text.getText().strip(), contrast(text)));
          fonts.computeIfAbsent(family(text), key -> new TreeSet<>()).add(screen);
        }
      }
      for (Geometry geometry : all(surface, Geometry.class)) {
        String texture = textureOf(geometry);
        if (isSymbol(texture)) {
          symbols.add(new Reading(screen, texture, standingOut(geometry)));
        }
      }
      all(surface, TextField.class).forEach(field -> field(surface, field));
    }

    /**
     * The height of a text field as it is drawn, and how far its left edge stands from that of the
     * label above it. A field that ends a slider row has no label of its own to line up with.
     */
    private void field(Spatial surface, TextField field) {
      List<Geometry> skins =
          all(field, Geometry.class).stream()
              .filter(geometry -> FIELD_SKINS.contains(textureOf(geometry)))
              .toList();
      if (skins.isEmpty()) {
        return;
      }
      Rect skin = Rect.drawn(skins.getFirst());
      String offset =
          all(surface, Geometry.class).stream()
              .filter(geometry -> textureOf(geometry).startsWith("lbl-"))
              .map(Rect::drawn)
              .filter(icon -> icon.bottom() >= skin.top() && icon.bottom() - skin.top() < LABEL_GAP)
              .map(icon -> skin.left() - icon.left())
              .filter(left -> Math.abs(left) < LABEL_GAP)
              .map(left -> String.format(Locale.ROOT, "%+.0f px from its label", left))
              .findFirst()
              .orElse("");
      fields.add(
          String.format(
              Locale.ROOT,
              "  %-24s %-20s %3.0f px  %s%n",
              screen,
              field.getText().strip(),
              skin.top() - skin.bottom(),
              offset));
    }

    private void readButtons(Spatial surface) {
      for (Button button : all(surface, Button.class)) {
        for (BitmapText text : all(button, BitmapText.class)) {
          if (!text.getText().isBlank()) {
            pointed.add(new Reading(screen, text.getText().strip(), contrast(text)));
          }
        }
      }
    }

    private void text(Spatial surface, String label, String text) {
      named.add(new Reading(screen, label, contrast(written(surface, text))));
    }

    private void symbol(Spatial surface, String label, String texture, String beside) {
      named.add(new Reading(screen, label, standingOut(wearing(surface, texture, beside))));
    }

    private double contrast(Spatial element) {
      return PixelReading.contrast(image, pixels(Rect.drawn(element))).ratio();
    }

    /** A symbol against what surrounds it: a round one fills its own square, halo included. */
    private double standingOut(Geometry symbol) {
      Rectangle area = pixels(Rect.drawn(symbol));
      area.grow(2, 2);
      return PixelReading.contrast(image, area).ratio();
    }

    private void dialogHeights(String verb) {
      height(dialog(), "Cancel");
      height(dialog(), verb);
    }

    /** The height of a button's skin: what the layout reserves for it is another matter. */
    private void height(Spatial surface, String text) {
      Spatial button = written(surface, text);
      while (!(button instanceof Button)) {
        button = button.getParent();
      }
      Rect skin =
          all(button, Geometry.class).stream()
              .filter(geometry -> "button-fill".equals(textureOf(geometry)))
              .map(Rect::drawn)
              .findFirst()
              .orElseThrow();
      heights.add(
          String.format(
              Locale.ROOT, "  %-24s %-16s %3.0f px%n", screen, text, skin.top() - skin.bottom()));
    }

    /**
     * How far a unit stands from the line its value is written on. Read on the unit's first letter,
     * which never goes below the line as a <i>g</i> or a <i>y</i> does.
     */
    private void gap(Spatial surface, String unitText) {
      for (BitmapText unit : all(surface, BitmapText.class)) {
        if (!unitText.equals(unit.getText().strip())) {
          continue;
        }
        BitmapText value =
            all(surface, BitmapText.class).stream()
                .filter(text -> text.getText().strip().matches("[-0-9.: ]+"))
                .filter(text -> Rect.drawn(text).right() <= Rect.drawn(unit).left())
                .min(nearestTo(unit))
                .orElseThrow();
        Rect whole = Rect.drawn(unit);
        float letter = (whole.right() - whole.left()) / unitText.length();
        Rect first = new Rect(whole.left(), whole.bottom(), whole.left() + letter, whole.top());
        int line = PixelReading.inkBottom(image, pixels(Rect.drawn(value)));
        gaps.add(
            String.format(
                Locale.ROOT,
                "  %-24s %9s %-5s %+3d px   (%+d with the letters that go below)%n",
                screen,
                value.getText().strip(),
                unitText,
                PixelReading.inkBottom(image, pixels(first)) - line,
                PixelReading.inkBottom(image, pixels(whole)) - line));
      }
    }

    /**
     * Whether an image is a symbol, rather than a skin or the picture of a launcher or a planet.
     */
    private static boolean isSymbol(String texture) {
      return texture.matches("(icon|mode|glyph|lbl)-.*|slider-thumb|switch-track")
          && !texture.matches("icon-(mission|launcher|tooltip).*");
    }

    private static String family(BitmapText text) {
      String page = textureOf(text.getFont().getPage(0));
      return page.replaceAll("-[0-9].*", "");
    }

    // -------------------------------------------------------------------------------------------
    // Report
    // -------------------------------------------------------------------------------------------

    @Override
    String report() {
      StringBuilder text = new StringBuilder();
      text.append(String.format(Locale.ROOT, "contrast of the elements a lot moves%n"));
      named.forEach(reading -> text.append(line(reading)));
      text.append(String.format(Locale.ROOT, "%nheight of the buttons, as drawn%n"));
      heights.forEach(text::append);
      text.append(
          String.format(Locale.ROOT, "%nunit below (+) or above (-) the line of its value%n"));
      gaps.forEach(text::append);
      text.append(String.format(Locale.ROOT, "%nheight of the fields, as drawn%n"));
      fields.forEach(text::append);
      text.append(String.format(Locale.ROOT, "%nfonts on screen%n"));
      fonts.forEach(
          (family, screens) ->
              text.append(
                  String.format(Locale.ROOT, "  %-24s on %d screens%n", family, screens.size())));
      SourceCounts.read().appendTo(text);
      below(text, "texts", texts, TEXT_TARGET);
      below(text, "symbols", symbols, SYMBOL_TARGET);
      text.append(String.format(Locale.ROOT, "%nbuttons under the pointer%n"));
      distinct(pointed).forEach(reading -> text.append(line(reading)));
      return text.toString();
    }

    /** The readings that differ by their name or their figure, the lowest first. */
    private static List<Reading> distinct(List<Reading> readings) {
      Map<String, Reading> distinct = new TreeMap<>();
      for (Reading reading : readings) {
        distinct.putIfAbsent(
            String.format(Locale.ROOT, "%05.2f %s", reading.ratio(), reading.name()), reading);
      }
      return List.copyOf(distinct.values());
    }

    private static void below(
        StringBuilder text, String kind, List<Reading> readings, double target) {
      List<Reading> distinct = distinct(readings);
      List<Reading> low = distinct.stream().filter(r -> r.ratio() < target).toList();
      text.append(
          String.format(
              Locale.ROOT,
              "%n%s under %.1f, disabled ones included: %d of %d%n",
              kind,
              target,
              low.size(),
              distinct.size()));
      low.forEach(reading -> text.append(line(reading)));
    }

    private static String line(Reading reading) {
      return String.format(
          Locale.ROOT, "  %-24s %-32s %5.2f%n", reading.screen(), reading.name(), reading.ratio());
    }
  }

  /** What the production sources write by hand, and the shared components are to take over. */
  private record SourceCounts(
      int hovers,
      int hoverFiles,
      int hoversWithALook,
      List<String> palettes,
      Map<String, Integer> literals,
      int unused) {

    private static final Pattern HOVER = Pattern.compile("void mouseEntered\\(");
    private static final Pattern COLOUR = Pattern.compile("new ColorRGBA\\(");
    private static final Pattern OFFERED = Pattern.compile("public static final ColorRGBA ");
    private static final Pattern CONSTANT = Pattern.compile("static final ColorRGBA (\\w+)");

    static SourceCounts read() {
      Map<Path, String> sources = new TreeMap<>();
      try (Stream<Path> files = Files.walk(SOURCES)) {
        for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
          sources.put(file, Files.readString(file));
        }
      } catch (IOException e) {
        throw new UncheckedIOException(e);
      }
      int hovers = 0;
      int hoverFiles = 0;
      int withALook = 0;
      List<String> palettes = new ArrayList<>();
      Map<String, Integer> literals = new TreeMap<>();
      for (Map.Entry<Path, String> source : sources.entrySet()) {
        String name = source.getKey().getFileName().toString();
        int count = count(HOVER, source.getValue());
        hovers += count;
        hoverFiles += count > 0 ? 1 : 0;
        withALook += HOVERS_WITHOUT_A_LOOK.contains(name) ? 0 : count;
        if (count(OFFERED, source.getValue()) > 0) {
          palettes.add(name);
        }
        int colours = count(COLOUR, source.getValue());
        if (colours > 0 && source.getKey().startsWith(INTERFACE)) {
          literals.put(name, colours);
        }
      }
      return new SourceCounts(hovers, hoverFiles, withALook, palettes, literals, unused(sources));
    }

    /** How many colours of the palette nothing reads. */
    private static int unused(Map<Path, String> sources) {
      String everything = String.join("\n", sources.values());
      String palette =
          sources.entrySet().stream()
              .filter(source -> source.getKey().endsWith("FormStyles.java"))
              .map(Map.Entry::getValue)
              .findFirst()
              .orElse("");
      Matcher constant = CONSTANT.matcher(palette);
      int unused = 0;
      while (constant.find()) {
        if (count(Pattern.compile("\\b" + constant.group(1) + "\\b"), everything) == 1) {
          unused++;
        }
      }
      return unused;
    }

    private static int count(Pattern pattern, String text) {
      return (int) pattern.matcher(text).results().count();
    }

    void appendTo(StringBuilder text) {
      text.append(
          String.format(
              Locale.ROOT,
              "%nwritten by hand in the sources%n"
                  + "  hovers that change a look  %d (of %d handlers in %d files)%n"
                  + "  palettes  %d %s%n"
                  + "  colours of the palette that nothing reads  %d%n"
                  + "  colours built in the interface, by file%n",
              hoversWithALook,
              hovers,
              hoverFiles,
              palettes.size(),
              palettes,
              unused));
      literals.forEach(
          (file, count) -> text.append(String.format(Locale.ROOT, "    %-32s %3d%n", file, count)));
    }
  }
}
