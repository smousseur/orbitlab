package com.smousseur.orbitlab.measure;

import com.jme3.renderer.Camera;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.TextField;
import com.simsilica.lemur.event.MouseEventControl;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.converters.TimeConverter;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.MissionType;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.operation.LaunchPlane;
import com.smousseur.orbitlab.simulation.mission.operation.MissionSpec;
import com.smousseur.orbitlab.simulation.mission.window.LaunchWindow;
import com.smousseur.orbitlab.simulation.mission.window.LaunchWindowProblem;
import com.smousseur.orbitlab.simulation.mission.window.LaunchWindowSearch;
import com.smousseur.orbitlab.simulation.mission.window.LaunchWindowSolver;
import com.smousseur.orbitlab.simulation.mission.window.problem.EarthLaunchWindowPlanner;
import com.smousseur.orbitlab.simulation.mission.window.problem.LaunchWindowPlanner;
import com.smousseur.orbitlab.simulation.mission.window.problem.LaunchWindowRequest;
import com.smousseur.orbitlab.simulation.mission.window.problem.LunarLaunchWindowPlanner;
import com.smousseur.orbitlab.simulation.mission.window.problem.LunarLaunchWindowRequest;
import com.smousseur.orbitlab.simulation.mission.window.problem.MissionScheduler;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.SimulatedPointer;
import com.smousseur.orbitlab.ui.mission.wizard.FormField;
import com.smousseur.orbitlab.ui.mission.wizard.MissionProfile;
import com.smousseur.orbitlab.ui.mission.wizard.MissionWizardWidget;
import com.smousseur.orbitlab.ui.mission.wizard.component.SelectableCard;
import com.smousseur.orbitlab.ui.mission.wizard.step.StepLaunchSite;
import com.smousseur.orbitlab.ui.mission.wizard.step.StepMissionType;
import com.smousseur.orbitlab.ui.mission.wizard.step.StepParameters;
import com.smousseur.orbitlab.ui.mission.wizard.step.planning.PlanningInputs;
import com.smousseur.orbitlab.ui.mission.wizard.step.planning.PlanningModel;
import com.smousseur.orbitlab.ui.mission.wizard.step.planning.PlanningState;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.orekit.time.AbsoluteDate;

/**
 * The launch windows of the wizard, without a screen: what the search of the three windows its list
 * shows costs, and whether the first of them is the date the creation of the mission keeps.
 *
 * <p>A probe, not a test: run with {@code -Dorbitlab.probe=true -Dorbitlab.probe.set=<set> --tests
 * '*Ui11WindowSearchProbe*'}. The lunar part flies an ascent for each of its six dates, some ten
 * minutes in all, and runs only with {@code -Dorbitlab.slowTests=true} as well. Each part writes
 * its report to {@code probe-images/ui11/<set>/search/}.
 *
 * <p>Both sides read the real wizard, mounted without a window: the list from the request the
 * launch window page reads, the creation from the values the wizard hands over on Create. A gap can
 * come from the way the inputs are put together as much as from the two computations.
 */
@EnabledIfSystemProperty(named = "orbitlab.probe", matches = "true")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class Ui11WindowSearchProbe {

  private static final Path OUT =
      Path.of(
          "probe-images", "ui11", System.getProperty("orbitlab.probe.set", "current"), "search");

  private static final String START = "2026-12-20 10:00:00";

  private static final String KOUROU = "Kourou - French Guiana";
  private static final String CANAVERAL = "Cape Canaveral - USA";
  private static final List<String> SITES =
      List.of(
          KOUROU, CANAVERAL, "Baikonur - Kazakhstan", "Vandenberg - USA", "Tanegashima - Japan");

  /** The LEO of the design: 400 km circular at 51.6 deg, waiting for a node of 120 deg. */
  private static final Map<String, Object> LEO_400 =
      Map.of(
          FormField.LEO_PERIGEE_ALT.key(),
          400L,
          FormField.LEO_APOGEE_ALT.key(),
          400L,
          FormField.TARGET_INCLINATION.key(),
          51.6,
          FormField.TARGET_RAAN.key(),
          120.0);

  /** The MEO card on its own values, with the same node: without one there is no window. */
  private static final Map<String, Object> MEO_NODE = Map.of(FormField.TARGET_RAAN.key(), 120.0);

  /** The searches timed after the first, each with the date seven minutes later. */
  private static final int REPEATS = 50;

  private static final double REPEAT_SHIFT_S = 7 * 60.0;

  /** Half a frame at 60 Hz: what a search may cost on the render thread. */
  private static final double BUDGET_MS = 8.0;

  private static final double SIDEREAL_DAY_S = 86_164.0905;

  private static final double SWEEP_STEP_S = 6 * 60.0;

  /** Past this gap, the list and the creation do not name the same instant (s). */
  private static final double SAME_INSTANT_S = 2.0;

  private static final List<String> LUNAR_DATES =
      List.of("2026-12-20 10:00:00", "2026-12-27 10:00:00", "2027-01-03 10:00:00");

  private static HeadlessInterface app;
  private static String warmUp;

  @BeforeAll
  static void mountAndWarmUp() throws Exception {
    OrekitService.get().initialize();
    app = HeadlessInterface.mount();
    long start = System.nanoTime();
    OrekitService.get().warmUpFrames();
    long frames = System.nanoTime();
    EarthLaunchWindowPlanner.warmUp();
    long solve = System.nanoTime();
    warmUp =
        String.format(
            Locale.ROOT,
            "warm-up as at start-up: frames %.0f ms, first Earth solve %.0f ms%n%n",
            millis(frames - start),
            millis(solve - frames));
  }

  @AfterAll
  static void unmount() {
    app.stop(true);
  }

  // ---------------------------------------------------------------------------------------------
  // a) cost
  // ---------------------------------------------------------------------------------------------

  @Test
  @Order(1)
  void costOfThreeWindows() {
    StringBuilder report = new StringBuilder(warmUp);
    report.append(
        String.format(
            Locale.ROOT,
            "a) a search of %d windows, the first one then %d more, the date %.0f min later each"
                + " time (ms; nearest-rank percentiles)%n",
            PlanningModel.OPPORTUNITIES_SHOWN,
            REPEATS,
            REPEAT_SHIFT_S / 60.0));
    report.append(
        String.format(
            Locale.ROOT,
            "  %-24s %8s %8s %8s %8s  %-6s %s%n",
            "case",
            "first",
            "median",
            "p95",
            "max",
            "< 8 ms",
            "windows returned; what the first search shows"));
    boolean allWithin = true;
    allWithin &= time(report, "LEO 51.6 Kourou", MissionProfile.LEO, KOUROU, LEO_400);
    allWithin &= time(report, "LEO 51.6 Canaveral", MissionProfile.LEO, CANAVERAL, LEO_400);
    allWithin &= time(report, "MEO default Kourou", MissionProfile.MEO, KOUROU, MEO_NODE);
    allWithin &= time(report, "Moon flyby Kourou", MissionProfile.LUNAR, KOUROU, Map.of());
    allWithin &= time(report, "Moon flyby Canaveral", MissionProfile.LUNAR, CANAVERAL, Map.of());
    report.append(
        String.format(
            Locale.ROOT,
            "%nverdict: p95 under %.0f ms in every case: %s%n",
            BUDGET_MS,
            allWithin ? "yes" : "no"));
    write("a-cost.txt", report.toString());
  }

  private static boolean time(
      StringBuilder report,
      String name,
      MissionProfile profile,
      String site,
      Map<String, Object> values) {
    Form form = new Form(profile, site, values);
    PlanningInputs inputs = form.listInputs();
    if (inputs.gap() != PlanningInputs.Gap.NONE) {
      report.append(String.format(Locale.ROOT, "  %-24s no request: %s%n", name, inputs.gap()));
      return false;
    }
    AbsoluteDate floor = form.floor();
    PlanningModel model = new PlanningModel();
    double first = timed(model, inputs, floor);
    int fewest = windowCount(model.state());
    int most = fewest;
    String shown = describe(model.state()) + branchOf(inputs.request(), floor);
    List<Double> times = new ArrayList<>();
    for (int i = 1; i <= REPEATS; i++) {
      times.add(timed(model, inputs, floor.shiftedBy(i * REPEAT_SHIFT_S)));
      fewest = Math.min(fewest, windowCount(model.state()));
      most = Math.max(most, windowCount(model.state()));
    }
    times.sort(Double::compare);
    double p95 = rank(times, 0.95);
    boolean within = p95 < BUDGET_MS;
    report.append(
        String.format(
            Locale.ROOT,
            "  %-24s %8.1f %8.2f %8.2f %8.2f  %-6s %d..%d windows; first search: %s%n",
            name,
            first,
            rank(times, 0.5),
            p95,
            times.getLast(),
            within ? "yes" : "no",
            fewest,
            most,
            shown));
    return within;
  }

  private static int windowCount(PlanningState state) {
    return state instanceof PlanningState.Windows windows ? windows.windows().size() : 0;
  }

  private static double timed(PlanningModel model, PlanningInputs inputs, AbsoluteDate floor) {
    long start = System.nanoTime();
    model.refresh(inputs, floor);
    return millis(System.nanoTime() - start);
  }

  // ---------------------------------------------------------------------------------------------
  // b) Earth: the list against the creation
  // ---------------------------------------------------------------------------------------------

  @Test
  @Order(2)
  void earthListAgainstCreation() {
    StringBuilder report = new StringBuilder(warmUp);
    report.append(
        String.format(
            Locale.ROOT,
            "b) first window of the list against the date the creation keeps, a date every %.0f"
                + " min over a sidereal day from %s UTC; a gap is over %.0f s%n",
            SWEEP_STEP_S / 60.0,
            START,
            SAME_INSTANT_S));
    sweep(report, "LEO 51.6 Kourou", MissionProfile.LEO, KOUROU, LEO_400);
    sweep(report, "LEO 51.6 Canaveral", MissionProfile.LEO, CANAVERAL, LEO_400);
    sweep(report, "MEO default Kourou", MissionProfile.MEO, KOUROU, MEO_NODE);
    sweep(report, "MEO default Canaveral", MissionProfile.MEO, CANAVERAL, MEO_NODE);
    write("b-earth.txt", report.toString());
  }

  private static void sweep(
      StringBuilder report,
      String name,
      MissionProfile profile,
      String site,
      Map<String, Object> values) {
    Form form = new Form(profile, site, values);
    AbsoluteDate start = TimeConverter.parseUtcDate(START).orElseThrow();
    int dates = (int) Math.floor(SIDEREAL_DAY_S / SWEEP_STEP_S) + 1;
    List<String> gaps = new ArrayList<>();
    List<String> inside = new ArrayList<>();
    int compared = 0;
    int missing = 0;
    double largest = 0.0;
    double largestWithin = 0.0;
    double listMillis = 0.0;
    double creationMillis = 0.0;
    for (int i = 0; i < dates; i++) {
      form.typeDate(TimeConverter.formatDate(start.shiftedBy(i * SWEEP_STEP_S)));
      AbsoluteDate floor = form.floor();

      long listStart = System.nanoTime();
      PlanningModel model = new PlanningModel();
      model.refresh(form.listInputs(), floor);
      listMillis += millis(System.nanoTime() - listStart);
      LaunchWindow listed =
          model.state() instanceof PlanningState.Windows windows
              ? windows.windows().getFirst()
              : null;

      long creationStart = System.nanoTime();
      MissionSpec spec = MissionScheduler.unplannedSpec(form.values(), form.type());
      Optional<LaunchWindow> created =
          spec instanceof MissionSpec.EarthOrbit earthOrbit
              ? EarthLaunchWindowPlanner.nextOpportunity(earthOrbit, floor)
              : Optional.empty();
      creationMillis += millis(System.nanoTime() - creationStart);

      if (listed == null || created.isEmpty()) {
        missing++;
        gaps.add(
            String.format(
                Locale.ROOT,
                "    %s  list %s, creation %s%n",
                TimeConverter.formatDate(floor),
                listed == null ? describe(model.state()) : window(listed, floor),
                created.map(w -> window(w, floor)).orElse("none")));
        continue;
      }
      compared++;
      double gap = listed.date().durationFrom(created.get().date());
      boolean typedInside = contains(listed, floor) || contains(created.get(), floor);
      if (typedInside) {
        inside.add(
            String.format(
                Locale.ROOT,
                "    typed inside an open window %s, gap %+.3f s%n"
                    + "      list     %s%n      creation %s%n",
                TimeConverter.formatDate(floor),
                gap,
                window(listed, floor),
                window(created.get(), floor)));
      }
      if (Math.abs(gap) > SAME_INSTANT_S) {
        largest = Math.max(largest, Math.abs(gap));
        gaps.add(
            String.format(
                Locale.ROOT,
                "    %s  gap %+.0f s, typed inside an open window %s%n"
                    + "      list     %s%n      creation %s%n",
                TimeConverter.formatDate(floor),
                gap,
                yesNo(typedInside),
                window(listed, floor),
                window(created.get(), floor)));
      } else {
        largestWithin = Math.max(largestWithin, Math.abs(gap));
      }
    }
    report.append(
        String.format(
            Locale.ROOT,
            "%n  %s: %d dates, %d compared, %d without a window on one side, %d gaps over %.0f s,"
                + " largest %.0f s; largest agreement %.3f s; %d typed inside an open window;"
                + " list %.1f ms, creation %.1f ms on average%n",
            name,
            dates,
            compared,
            missing,
            gaps.size() - missing,
            SAME_INSTANT_S,
            largest,
            largestWithin,
            inside.size(),
            listMillis / dates,
            creationMillis / dates));
    gaps.forEach(report::append);
    inside.forEach(report::append);
  }

  private static boolean contains(LaunchWindow window, AbsoluteDate date) {
    return date.compareTo(window.opening()) >= 0 && date.compareTo(window.closing()) <= 0;
  }

  /** A window as seen from the typed date: its opening, best and closing, in seconds from it. */
  private static String window(LaunchWindow window, AbsoluteDate floor) {
    return String.format(
        Locale.ROOT,
        "best %s (%+.0f s), open %+.0f..%+.0f s, %.0f m/s",
        TimeConverter.formatDate(window.date()),
        window.date().durationFrom(floor),
        window.opening().durationFrom(floor),
        window.closing().durationFrom(floor),
        window.best().deltaV());
  }

  // ---------------------------------------------------------------------------------------------
  // c) Moon: the list against the creation, ascent flown
  // ---------------------------------------------------------------------------------------------

  @Test
  @Order(3)
  @EnabledIfSystemProperty(named = "orbitlab.slowTests", matches = "true")
  void lunarListAgainstCreation() {
    write(
        "c-lunar.txt",
        warmUp
            + String.format(
                Locale.ROOT,
                "c) lunar flyby: first window of the list against the date the creation keeps%n"));
    for (String site : List.of(KOUROU, CANAVERAL)) {
      for (String date : LUNAR_DATES) {
        append("c-lunar.txt", lunarCase(site, date));
      }
    }
  }

  private static String lunarCase(String site, String date) {
    Form form = new Form(MissionProfile.LUNAR, site, Map.of());
    form.typeDate(date);
    AbsoluteDate floor = form.floor();

    long listStart = System.nanoTime();
    PlanningModel model = new PlanningModel();
    PlanningInputs inputs = form.listInputs();
    model.refresh(inputs, floor);
    double listMillis = millis(System.nanoTime() - listStart);
    LaunchWindow listed =
        model.state() instanceof PlanningState.Windows windows
            ? windows.windows().getFirst()
            : null;
    String branch =
        inputs.gap() == PlanningInputs.Gap.NONE ? branchOf(inputs.request(), floor) : "";

    Map<String, Object> values = form.values();
    MissionType type = form.type();
    long creationStart = System.nanoTime();
    String kept;
    AbsoluteDate keptDate = null;
    try {
      MissionEntry entry = new MissionEntry(MissionScheduler.unplannedSpec(values, type));
      MissionScheduler.Schedule schedule = MissionScheduler.schedule(entry, values, floor);
      if (schedule.refused()) {
        kept = "refused: " + schedule.refusal();
      } else {
        keptDate = schedule.date();
        kept = TimeConverter.formatDate(keptDate) + ", " + planeOf(entry);
      }
    } catch (RuntimeException e) {
      kept = "not created: " + e;
    }
    double creationSeconds = millis(System.nanoTime() - creationStart) / 1000.0;

    String gap =
        listed != null && keptDate != null
            ? String.format(Locale.ROOT, "%+.0f s", keptDate.durationFrom(listed.date()))
            : "-";
    return String.format(
        Locale.ROOT,
        "%n  %s from %s%n    list     %s%s (%.0f ms)%n    creation %s (%.0f s)%n    gap      %s%n",
        site,
        date,
        listed == null
            ? describe(model.state())
            : String.format(
                Locale.ROOT,
                "%s, %.0f m/s",
                TimeConverter.formatDate(listed.date()),
                listed.best().deltaV()),
        branch,
        listMillis,
        kept,
        creationSeconds,
        gap);
  }

  private static String planeOf(MissionEntry entry) {
    LaunchPlane plane =
        entry.spec().orElseThrow() instanceof MissionSpec.Lunar lunar ? lunar.plane() : null;
    return plane == null
        ? "due east"
        : String.format(
            Locale.ROOT,
            "free azimuth, i = %.3f deg %s",
            plane.targetInclinationDeg(),
            plane.nodeBranch());
  }

  // ---------------------------------------------------------------------------------------------
  // Shared
  // ---------------------------------------------------------------------------------------------

  /**
   * Which of its two searches the list drew a lunar request from: due east when one of its windows
   * is under the creation's ceiling, the free azimuth otherwise. The same test as the list's own,
   * run again apart from the timing.
   */
  private static String branchOf(LaunchWindowRequest request, AbsoluteDate floor) {
    if (!(request instanceof LunarLaunchWindowRequest lunar)) {
      return "";
    }
    LaunchWindowProblem dueEast = lunar.toProblem();
    LaunchWindowSearch search =
        LaunchWindowSearch.forOpportunities(
            floor,
            dueEast,
            PlanningModel.OPPORTUNITIES_SHOWN,
            Double.POSITIVE_INFINITY,
            constant(LaunchWindowPlanner.class, "MARGIN"));
    double ceiling = constant(LunarLaunchWindowPlanner.class, "MAX_DELTA_V");
    boolean dueEastOffers =
        new LaunchWindowSolver(dueEast)
            .solve(search).stream().anyMatch(window -> window.best().deltaV() <= ceiling);
    return dueEastOffers ? ", due east" : ", free azimuth";
  }

  private static String describe(PlanningState state) {
    return switch (state) {
      case PlanningState.Idle ignored -> "nothing searched";
      case PlanningState.Unavailable unavailable -> "unavailable: " + unavailable.reason();
      case PlanningState.Windows windows ->
          String.format(
              Locale.ROOT,
              "%d windows, first %s at %.0f m/s",
              windows.windows().size(),
              TimeConverter.formatDate(windows.windows().getFirst().date()),
              windows.windows().getFirst().best().deltaV());
    };
  }

  private static double rank(List<Double> sorted, double fraction) {
    int rank = (int) Math.ceil(fraction * sorted.size());
    return sorted.get(Math.max(0, rank - 1));
  }

  private static double millis(long nanos) {
    return nanos / 1e6;
  }

  private static String yesNo(boolean answer) {
    return answer ? "yes" : "no";
  }

  @SuppressWarnings("PMD.AvoidAccessibilityAlteration")
  private static double constant(Class<?> owner, String name) {
    try {
      Field field = owner.getDeclaredField(name);
      field.setAccessible(true);
      return field.getDouble(null);
    } catch (ReflectiveOperationException e) {
      throw new IllegalStateException(owner.getSimpleName() + " holds no " + name, e);
    }
  }

  private static void write(String file, String text) {
    try {
      Files.createDirectories(OUT);
      Files.writeString(OUT.resolve(file), text, StandardCharsets.UTF_8);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    System.out.print(text);
  }

  /** Adds to a report as each case ends, so that a run cut short keeps what it measured. */
  private static void append(String file, String text) {
    try {
      Files.writeString(OUT.resolve(file), text, StandardCharsets.UTF_8, StandardOpenOption.APPEND);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    System.out.print(text);
  }

  /**
   * The wizard of a new mission, mounted without a window and filled in as the user would: the card
   * and the site picked by the pointer, the parameters typed, the date typed into its field.
   */
  private static final class Form {

    private final ApplicationContext context;
    private final MissionWizardWidget widget;
    private final Node screen = new Node("screen");
    private final StepParameters parameters;

    Form(MissionProfile profile, String site, Map<String, Object> typed) {
      context = new ApplicationContext((bucket, model) -> {}, new Node("root"), new Node("gui"));
      context.missionContext().setSelectedMissionType(profile.missionType());
      widget = new MissionWizardWidget(context, null);
      widget.attachTo(screen);
      parameters = fieldOf(widget, "stepParameters", StepParameters.class);
      pickCard(fieldOf(widget, "stepMissionType", StepMissionType.class), profile);
      pickSite(fieldOf(widget, "stepLaunchSite", StepLaunchSite.class), site);
      frame();
      if (!typed.isEmpty()) {
        parameters.applyValues(typed);
      }
      typeDate(START);
    }

    void typeDate(String date) {
      launchDate().setText(date);
      frame();
    }

    /** The request the launch window page hands its model. */
    @SuppressWarnings("PMD.AvoidAccessibilityAlteration")
    PlanningInputs listInputs() {
      try {
        Method inputs = StepParameters.class.getDeclaredMethod("currentWindowInputs");
        inputs.setAccessible(true);
        return (PlanningInputs) inputs.invoke(parameters);
      } catch (ReflectiveOperationException e) {
        throw new IllegalStateException("the parameters step assembles no window inputs", e);
      }
    }

    /** The values Create hands over. */
    Map<String, Object> values() {
      return widget.getAllValues();
    }

    MissionType type() {
      return context.missionContext().getSelectedMissionType();
    }

    /** The date both sides read: the field of the launch date, parsed as the creation parses it. */
    AbsoluteDate floor() {
      return TimeConverter.parseUtcDate(String.valueOf(values().get(FormField.LAUNCH_DATE.key())))
          .orElseThrow();
    }

    private TextField launchDate() {
      return parameters.getNode().descendantMatches(TextField.class).stream()
          .filter(field -> TimeConverter.parseUtcDate(field.getText()).isPresent())
          .findFirst()
          .orElseThrow(() -> new IllegalStateException("no launch date on the parameters page"));
    }

    private void frame() {
      widget.update(
          0.016f, new Camera(HeadlessInterface.SCREEN_WIDTH, HeadlessInterface.SCREEN_HEIGHT));
      screen.updateLogicalState(0.016f);
      screen.updateGeometricState();
    }

    private static void pickCard(StepMissionType step, MissionProfile profile) {
      if (step.selectedProfile() == profile) {
        return;
      }
      Map<?, ?> cards = fieldOf(step, "cards", Map.class);
      SimulatedPointer.click(((SelectableCard) cards.get(profile)).getNode());
      if (step.selectedProfile() != profile) {
        throw new IllegalStateException("the card " + profile + " was not taken");
      }
    }

    /** Opens the list of sites by its trigger and picks one, as the pointer does. */
    private static void pickSite(StepLaunchSite step, String site) {
      String shown = shownSite(step);
      if (shown.equals(site)) {
        return;
      }
      SimulatedPointer.click(listening(labelReading(step, shown)));
      SimulatedPointer.click(listening(labelReading(step, site)));
      if (!shownSite(step).equals(site)) {
        throw new IllegalStateException("the site " + site + " was not taken");
      }
    }

    private static String shownSite(StepLaunchSite step) {
      return step.getNode().descendantMatches(Label.class).stream()
          .map(Label::getText)
          .filter(SITES::contains)
          .findFirst()
          .orElseThrow(() -> new IllegalStateException("no site shown"));
    }

    private static Label labelReading(StepLaunchSite step, String text) {
      return step.getNode().descendantMatches(Label.class).stream()
          .filter(label -> text.equals(label.getText()))
          .findFirst()
          .orElseThrow(() -> new IllegalStateException("nothing reads " + text));
    }

    private static Spatial listening(Spatial element) {
      for (Spatial target = element; target != null; target = target.getParent()) {
        if (target.getControl(MouseEventControl.class) != null) {
          return target;
        }
      }
      throw new IllegalStateException("nothing listens above " + element);
    }

    @SuppressWarnings("PMD.AvoidAccessibilityAlteration")
    private static <T> T fieldOf(Object owner, String name, Class<T> type) {
      try {
        Field field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return type.cast(field.get(owner));
      } catch (ReflectiveOperationException e) {
        throw new IllegalStateException(owner.getClass().getSimpleName() + " holds no " + name, e);
      }
    }
  }
}
