package com.smousseur.orbitlab.ui.mission.wizard.step.planning;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.operation.LaunchPlane;
import com.smousseur.orbitlab.simulation.mission.operation.NodeBranch;
import com.smousseur.orbitlab.simulation.mission.window.LaunchWindow;
import com.smousseur.orbitlab.simulation.mission.window.LaunchWindowCandidate;
import com.smousseur.orbitlab.simulation.mission.window.problem.EarthLaunchWindowRequest;
import com.smousseur.orbitlab.simulation.mission.window.problem.LaunchWindowRequest;
import com.smousseur.orbitlab.simulation.mission.window.problem.LunarLaunchWindowProblem;
import com.smousseur.orbitlab.simulation.mission.window.problem.LunarLaunchWindowRequest;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.Executor;
import org.hipparchus.util.FastMath;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.orekit.time.AbsoluteDate;
import org.orekit.time.TimeScalesFactory;
import org.orekit.utils.Constants;

/** What the wizard says about the launch window, exercised without the JME lifecycle. */
class PlanningModelTest {

  @BeforeAll
  static void init() {
    OrekitService.get().initialize();
  }

  private static AbsoluteDate epoch() {
    return new AbsoluteDate(2026, 3, 21, 12, 0, 0.0, TimeScalesFactory.getUTC());
  }

  private static PlanningInputs kourou(double raanDeg) {
    return PlanningInputs.of(
        new EarthLaunchWindowRequest(
            5.23,
            -52.77,
            0.0,
            new LaunchPlane(FastMath.toRadians(51.6), NodeBranch.ASCENDING),
            raanDeg,
            Constants.WGS84_EARTH_EQUATORIAL_RADIUS + 400_000.0));
  }

  private static PlanningInputs missing(PlanningInputs.Gap gap) {
    return PlanningInputs.missing(gap);
  }

  /** Canaveral, 400 km parking, 100 km perilune — the reference geometry of the lunar window. */
  private static PlanningInputs lunar(double periluneAltitude) {
    return PlanningInputs.of(
        new LunarLaunchWindowRequest(28.562, -80.577, 3.0, 400_000.0, periluneAltitude));
  }

  /** A model that searches on the caller's thread, as the wizard's tests do. */
  private static PlanningModel synchronous() {
    return new PlanningModel(Runnable::run);
  }

  /** One window per request, an hour after the floor, recording what it was asked for. */
  private static final class Recorder implements PlanningModel.Search {

    final List<LaunchWindowRequest> asked = new ArrayList<>();

    @Override
    public List<LaunchWindow> next(LaunchWindowRequest request, AbsoluteDate floor) {
      asked.add(request);
      AbsoluteDate best = floor.shiftedBy(3_600.0);
      return List.of(
          new LaunchWindow(
              best.shiftedBy(-120.0), LaunchWindowCandidate.of(best, 0.0), best.shiftedBy(120.0)));
    }
  }

  /** An executor whose tasks wait until the test runs them, standing for the search thread. */
  private static final class HeldExecutor implements Executor {

    final Deque<Runnable> held = new ArrayDeque<>();

    @Override
    public void execute(Runnable task) {
      held.add(task);
    }

    void runAll() {
      while (!held.isEmpty()) {
        held.poll().run();
      }
    }
  }

  @Test
  @DisplayName("No node asked for means idle, and idle is not an error")
  void withoutANodeTheModelIsIdle() {
    PlanningModel model = synchronous();
    model.refresh(missing(PlanningInputs.Gap.NO_NODE), epoch());
    assertInstanceOf(PlanningState.Idle.class, model.state());
  }

  @Test
  @DisplayName("An unreadable node is its own reason, rather than a claim of idleness")
  void anUnreadableNodeIsItsOwnReason() {
    PlanningModel model = synchronous();
    model.refresh(missing(PlanningInputs.Gap.UNREADABLE_NODE), epoch());

    PlanningState.Unavailable state =
        assertInstanceOf(PlanningState.Unavailable.class, model.state());
    assertTrue(state.reason().contains("target node"), state.reason());
  }

  @Test
  @DisplayName("A pad that cannot be read names the pad")
  void anUnreadableSiteIsUnavailable() {
    PlanningModel model = synchronous();
    model.refresh(missing(PlanningInputs.Gap.NO_SITE), epoch());

    PlanningState.Unavailable state =
        assertInstanceOf(PlanningState.Unavailable.class, model.state());
    assertTrue(state.reason().contains("launch site"), state.reason());
  }

  @Test
  @DisplayName("A target orbit the form cannot describe names the plane, not the launch site")
  void anUndescribableTargetIsNotBlamedOnTheSite() {
    PlanningModel model = synchronous();
    model.refresh(missing(PlanningInputs.Gap.NO_TARGET), epoch());
    PlanningState.Unavailable target =
        assertInstanceOf(PlanningState.Unavailable.class, model.state());

    model.refresh(missing(PlanningInputs.Gap.NO_SITE), epoch());
    PlanningState.Unavailable site =
        assertInstanceOf(PlanningState.Unavailable.class, model.state());

    // The regression this whole distinction exists for: an inclination the pad cannot reach used to
    // arrive here as a null request and be reported as an unreadable launch site.
    assertTrue(target.reason().contains("target plane"), target.reason());
    assertNotEquals(site.reason(), target.reason());
  }

  @Test
  @DisplayName("The reasons are ASCII, which is all the bundled font draws")
  void everyReasonIsAscii() {
    PlanningModel model = synchronous();
    for (PlanningInputs.Gap gap : PlanningInputs.Gap.values()) {
      if (gap == PlanningInputs.Gap.NONE || gap == PlanningInputs.Gap.NO_NODE) {
        continue;
      }
      model.refresh(missing(gap), epoch());
      String reason = assertInstanceOf(PlanningState.Unavailable.class, model.state()).reason();
      assertTrue(reason.chars().allMatch(c -> c >= 0x20 && c < 0x7F), gap + ": " + reason);
    }
  }

  @Test
  @DisplayName("A request and a floor produce the opportunities, in order, after the floor")
  void aRequestProducesWindows() {
    PlanningModel model = synchronous();
    model.refresh(kourou(120.0), epoch());

    PlanningState.Windows windows = assertInstanceOf(PlanningState.Windows.class, model.state());
    assertEquals(PlanningModel.OPPORTUNITIES_SHOWN, windows.windows().size());
    assertTrue(windows.windows().getFirst().date().durationFrom(epoch()) >= 0.0);
  }

  @Test
  @DisplayName("Refreshing on unchanged inputs does not search again")
  void theModelMemoisesOnItsInputs() {
    Recorder search = new Recorder();
    PlanningModel model = new PlanningModel(Runnable::run, search);
    model.refresh(kourou(120.0), epoch());
    PlanningState first = model.state();
    model.refresh(kourou(120.0), epoch());

    assertSame(first, model.state());
    assertEquals(1, search.asked.size());
  }

  @Test
  @DisplayName("A changed node is a changed request, and the model searches again")
  void theModelRecomputesWhenTheRequestChanges() {
    PlanningModel model = synchronous();
    model.refresh(kourou(120.0), epoch());
    PlanningState first = model.state();
    model.refresh(kourou(150.0), epoch());

    assertNotSame(first, model.state());
    assertInstanceOf(PlanningState.Windows.class, model.state());
  }

  @Test
  @DisplayName("A plane the pad cannot reach is a stated reason, not a crash")
  void anUnreachablePlaneIsReported() {
    PlanningModel model = synchronous();
    // Assembled here rather than by the step, which filters this case into Gap.NO_TARGET before a
    // request exists: this is the planner's own precondition, and the guard that answers it.
    PlanningInputs impossible =
        PlanningInputs.of(
            new EarthLaunchWindowRequest(
                51.0,
                0.0,
                0.0,
                new LaunchPlane(FastMath.toRadians(5.0), NodeBranch.ASCENDING),
                120.0,
                Constants.WGS84_EARTH_EQUATORIAL_RADIUS + 400_000.0));
    model.refresh(impossible, epoch());

    PlanningState.Unavailable state =
        assertInstanceOf(PlanningState.Unavailable.class, model.state());
    assertTrue(state.reason().contains("target plane"), state.reason());
  }

  @Test
  @DisplayName("A lunar request is searched through the same model, and memoised the same way")
  void aLunarRequestIsPlannedToo() {
    PlanningModel model = synchronous();
    model.refresh(lunar(100_000.0), epoch());

    PlanningState.Windows windows = assertInstanceOf(PlanningState.Windows.class, model.state());
    assertFalse(windows.windows().isEmpty(), "the lunar geometry must offer a slot");

    PlanningState held = model.state();
    model.refresh(lunar(100_000.0), epoch());
    assertSame(held, model.state(), "an unchanged lunar request must not search again");
    model.refresh(lunar(200_000.0), epoch());
    assertNotSame(held, model.state(), "a different perilune is a different request");
  }

  /**
   * What keeps a lunar search at a screening's cost. Confirming a candidate flies the aim, 4.5 s
   * apiece; the screening problem carries no vehicle and hands the candidate straight back.
   */
  @Test
  @DisplayName("The screening problem never confirms")
  void theScreeningProblemNeverConfirms() {
    LunarLaunchWindowProblem problem =
        LunarLaunchWindowProblem.screening(28.562, -80.577, 3.0, 400_000.0, 100_000.0);
    LaunchWindowCandidate candidate = LaunchWindowCandidate.of(epoch(), 3_100.0);

    assertSame(candidate, problem.confirm(candidate));
  }

  @Test
  @DisplayName("While a search runs, the latest request waits and the ones before it are dropped")
  void theLatestRequestWins() {
    HeldExecutor thread = new HeldExecutor();
    List<LaunchWindowRequest> asked = new ArrayList<>();
    PlanningModel[] model = new PlanningModel[1];
    Recorder windows = new Recorder();
    model[0] =
        new PlanningModel(
            thread,
            (request, floor) -> {
              asked.add(request);
              if (asked.size() == 1) {
                // Two keystrokes land while the first search runs.
                model[0].refresh(kourou(121.0), epoch());
                model[0].refresh(kourou(122.0), epoch());
              }
              return windows.next(request, floor);
            });

    model[0].refresh(kourou(120.0), epoch());
    thread.runAll();

    assertEquals(
        List.of(kourou(120.0).request(), kourou(122.0).request()),
        asked,
        "the search in between was never run");
    model[0].refresh(kourou(122.0), epoch());
    assertInstanceOf(PlanningState.Windows.class, model[0].state());
  }

  @Test
  @DisplayName("An answer to a request the form no longer describes is dropped")
  void aStaleAnswerIsDropped() {
    HeldExecutor thread = new HeldExecutor();
    PlanningModel model = new PlanningModel(thread, new Recorder());
    model.refresh(kourou(120.0), epoch());
    thread.runAll();

    model.refresh(kourou(150.0), epoch());

    assertInstanceOf(PlanningState.Searching.class, model.state(), "the 120 answer is not 150's");
  }

  @Test
  @DisplayName("The previous answer stays on screen while the next one is searched")
  void thePreviousAnswerStaysWhileTheNextIsSearched() {
    HeldExecutor thread = new HeldExecutor();
    PlanningModel model = new PlanningModel(thread, new Recorder());
    model.refresh(kourou(120.0), epoch());
    thread.runAll();
    model.refresh(kourou(120.0), epoch());
    PlanningState first = assertInstanceOf(PlanningState.Windows.class, model.state());

    model.refresh(kourou(150.0), epoch());
    assertSame(first, model.state(), "no flicker while 150 is searched");

    thread.runAll();
    model.refresh(kourou(150.0), epoch());
    assertNotSame(first, model.state(), "150's own answer, once found");
  }

  @Test
  @DisplayName("After a card switch, the line says a search runs until the new card's answer")
  void aCardSwitchSearchesAfresh() {
    HeldExecutor thread = new HeldExecutor();
    PlanningModel model = new PlanningModel(thread, new Recorder());
    model.refresh(kourou(120.0), epoch());
    thread.runAll();
    model.refresh(kourou(120.0), epoch());

    model.forget();
    model.refresh(lunar(100_000.0), epoch());

    assertInstanceOf(PlanningState.Searching.class, model.state());
  }

  @Test
  @DisplayName("A search that breaks says so, and the next one still runs")
  void aBrokenSearchIsAFailure() {
    PlanningModel model =
        new PlanningModel(
            Runnable::run,
            (request, floor) -> {
              if (request.equals(kourou(120.0).request())) {
                throw new IllegalStateException("staged");
              }
              return new Recorder().next(request, floor);
            });

    model.refresh(kourou(120.0), epoch());
    assertInstanceOf(PlanningState.Failed.class, model.state());

    model.refresh(kourou(150.0), epoch());
    assertInstanceOf(PlanningState.Windows.class, model.state());
  }

  @Test
  @DisplayName("A search that finds nothing sends the user to the target plane")
  void anEmptySearchIsUnavailable() {
    PlanningModel model = new PlanningModel(Runnable::run, (request, floor) -> List.of());

    model.refresh(kourou(120.0), epoch());

    PlanningState.Unavailable state =
        assertInstanceOf(PlanningState.Unavailable.class, model.state());
    assertTrue(state.reason().startsWith("no opportunity found"), state.reason());
  }
}
