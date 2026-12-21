package com.smousseur.orbitlab.ui.mission.wizard.step.planning;

import com.smousseur.orbitlab.core.OrbitlabException;
import com.smousseur.orbitlab.simulation.mission.window.LaunchWindow;
import com.smousseur.orbitlab.simulation.mission.window.problem.LaunchWindowPlanner;
import com.smousseur.orbitlab.simulation.mission.window.problem.LaunchWindowRequest;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Executor;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.orekit.time.AbsoluteDate;

/**
 * What the wizard says about the launch window of the mission being described, and the only place
 * that decides when to search again.
 *
 * <p><b>Extracted as a plain object</b> so the rules are exercised by unit tests without the JME
 * lifecycle — the precedent is {@code MissionDisplayPanelRules}.
 *
 * <p><b>Polled on the render thread, searched on another.</b> {@link #refresh} runs every frame and
 * is memoised on its inputs: {@link PlanningInputs} being a record over records, "did anything
 * change" is its {@code equals}. The search itself is handed to the executor given at construction,
 * because three lunar windows cost 77 ms at the 95th percentile and dragging an altitude slider
 * changes the request every frame. The latest request wins: at most one search runs and one waits,
 * a newer request replacing the waiting one, so the inputs typed in between are never searched.
 * Each answer is published with the query that produced it, and the render thread takes it only
 * while that query is still the one the form describes.
 *
 * <p><b>The previous answer stays while the next one is searched</b>, as long as the card on
 * display stays the same: an Earth answer comes back within a frame, and a "searching" line in the
 * meantime would flicker at every keystroke. A card switch calls {@link #forget()}, because an
 * answer found for another card is a false statement about this one.
 */
public final class PlanningModel {

  private static final Logger logger = LogManager.getLogger(PlanningModel.class);

  /**
   * How many opportunities the list offers. A display preference and the only count this class
   * writes down: how far that reaches in time is {@link
   * com.smousseur.orbitlab.simulation.mission.window.LaunchWindowProblem#recurrence()}'s business,
   * about three days on an Earth plane alignment and some 37 hours on a translunar injection.
   */
  public static final int OPPORTUNITIES_SHOWN = 3;

  /**
   * The reasons, one per {@link PlanningInputs.Gap} that is not {@link PlanningInputs.Gap#NONE},
   * plus the one a search can come back with.
   *
   * <p><b>ASCII, and short.</b> They are written on the single monospaced line below the launch
   * date, which clips rather than wraps, and the bundled {@code ibmPlexMono} stops at glyph 127 — a
   * dash or a degree sign draws nothing at all and reports nothing. So the model phrases its own
   * lines instead of forwarding a model exception's: {@code LaunchPlane}'s unreachable message is a
   * 155-character sentence carrying four degree signs, right for a log and unusable here.
   */
  private static final String NO_SITE = "launch site unreadable";

  private static final String NO_NODE = "target node unreadable";
  private static final String NO_TARGET = "target plane unreadable, or out of this site's reach";
  private static final String NO_WINDOW = "no opportunity found - check the target plane";

  /** The search the model runs, replaceable so a slow or a broken one can be staged in a test. */
  @FunctionalInterface
  public interface Search {

    /**
     * @param request the window inputs
     * @param floor the date the opportunities are at or after
     * @return the opportunities found, in chronological order, possibly none
     */
    List<LaunchWindow> next(LaunchWindowRequest request, AbsoluteDate floor);
  }

  private record Query(LaunchWindowRequest request, AbsoluteDate floor) {}

  private record Answer(Query query, PlanningState state) {}

  private final Executor executor;
  private final Search search;

  private PlanningInputs lastInputs;
  private AbsoluteDate lastFloor;

  /** The query the form describes, {@code null} while it has a gap instead. */
  private Query wanted;

  /** The last answer taken for the card on display, {@code null} before the first one. */
  private PlanningState answer;

  private PlanningState state = new PlanningState.Idle();

  private final Object lock = new Object();

  /** The query waiting for the search thread. Guarded by {@link #lock}. */
  private Query queued;

  /** Whether a search is running or about to. Guarded by {@link #lock}. */
  private boolean searching;

  private volatile Answer published;

  /**
   * @param executor where the searches run; {@code Runnable::run} keeps them on the caller's thread
   */
  public PlanningModel(Executor executor) {
    this(
        executor,
        (request, floor) ->
            LaunchWindowPlanner.nextOpportunities(request, floor, OPPORTUNITIES_SHOWN));
  }

  /**
   * @param executor where the searches run
   * @param search what they run
   */
  public PlanningModel(Executor executor, Search search) {
    this.executor = Objects.requireNonNull(executor, "executor");
    this.search = Objects.requireNonNull(search, "search");
  }

  /**
   * Asks for a search if, and only if, something changed, and takes the answer once it is there.
   *
   * <p><b>{@link PlanningInputs} is what separates the ways a window can be missing</b>, and they
   * are not the same news: no node at all is the common case and deserves no word about windows,
   * while a node that was asked for and could not be served — an unreadable pad, an unreadable
   * node, a plane out of reach — is a reason the user has to be told. Collapsing them into a null
   * request is what made the wizard blame the launch site for an inclination the pad cannot reach.
   *
   * @param inputs the window inputs, or the reason the form cannot describe them
   * @param floor the launch date, read as the earliest one; a date the field refuses is the
   *     caller's to report, and never reaches a search
   */
  public void refresh(PlanningInputs inputs, AbsoluteDate floor) {
    Objects.requireNonNull(inputs, "inputs");
    Objects.requireNonNull(floor, "floor");
    if (!inputs.equals(lastInputs) || !floor.equals(lastFloor)) {
      lastInputs = inputs;
      lastFloor = floor;
      ask(inputs, floor);
    }
    collect();
  }

  /**
   * Drops what was found for the card on display, for a card switch: until the new card's first
   * answer comes back, the line says a search runs.
   */
  public void forget() {
    lastInputs = null;
    lastFloor = null;
    wanted = null;
    answer = null;
    state = new PlanningState.Idle();
  }

  public PlanningState state() {
    return state;
  }

  private void ask(PlanningInputs inputs, AbsoluteDate floor) {
    PlanningState gap = gapState(inputs.gap());
    if (gap != null) {
      wanted = null;
      state = gap;
      return;
    }
    wanted = new Query(inputs.request(), floor);
    state = answer != null ? answer : new PlanningState.Searching();
    Answer last = published;
    if (last == null || !last.query().equals(wanted)) {
      submit(wanted);
    }
  }

  private static PlanningState gapState(PlanningInputs.Gap gap) {
    return switch (gap) {
      case NO_NODE -> new PlanningState.Idle();
      case UNREADABLE_NODE -> new PlanningState.Unavailable(NO_NODE);
      case NO_SITE -> new PlanningState.Unavailable(NO_SITE);
      case NO_TARGET -> new PlanningState.Unavailable(NO_TARGET);
      case NONE -> null;
    };
  }

  private void collect() {
    Answer last = published;
    if (wanted != null && last != null && wanted.equals(last.query()) && state != last.state()) {
      answer = last.state();
      state = answer;
    }
  }

  private void submit(Query query) {
    synchronized (lock) {
      queued = query;
      if (searching) {
        return;
      }
      searching = true;
    }
    executor.execute(this::drain);
  }

  /** Runs on the search thread, until no query is waiting. */
  private void drain() {
    while (true) {
      Query next;
      synchronized (lock) {
        next = queued;
        queued = null;
        if (next == null) {
          searching = false;
          return;
        }
      }
      published = new Answer(next, run(next));
    }
  }

  /**
   * Runs one search, and answers for the ways it can come back with nothing to show.
   *
   * <p><b>The {@link OrbitlabException} guard is not a live path from the wizard.</b> The only
   * refusal {@code nextOpportunities} raises is a plane the pad cannot reach, and the parameters
   * step turns that into {@link PlanningInputs.Gap#NO_TARGET} before a request is ever built. It is
   * kept because the precondition belongs to the planner and not to this class: a caller assembling
   * a request of its own — which is exactly what {@code PlanningModelTest} does — has no other way
   * of being told it was refused.
   *
   * <p><b>Any other exception is a failure, logged and said so</b>: escaping here, it would end the
   * search thread's task with {@link #searching} still set, and no search would ever run again.
   */
  private PlanningState run(Query query) {
    try {
      List<LaunchWindow> windows = search.next(query.request(), query.floor());
      return windows.isEmpty()
          ? new PlanningState.Unavailable(NO_WINDOW)
          : new PlanningState.Windows(windows);
    } catch (OrbitlabException unreachable) {
      return new PlanningState.Unavailable(NO_TARGET);
    } catch (RuntimeException failure) {
      logger.error("Launch window search failed for {}", query.request(), failure);
      return new PlanningState.Failed();
    }
  }
}
