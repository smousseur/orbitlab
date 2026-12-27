package com.smousseur.orbitlab.simulation.mission.runtime;

import com.smousseur.orbitlab.simulation.flight.FlightContext;
import com.smousseur.orbitlab.simulation.mission.Mission;
import com.smousseur.orbitlab.simulation.mission.MissionStage;
import com.smousseur.orbitlab.simulation.mission.OptimizableMissionStage;
import java.util.List;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.orekit.propagation.SpacecraftState;
import org.orekit.time.AbsoluteDate;

/**
 * Flies a chain of {@link MissionStage}s end to end: for each stage, {@code enter()} → propagator
 * sized at the stage's own {@code maxStepSeconds} → {@code configure()} → propagation up to the
 * stage's configured cutoff, handing the resulting state to the next stage.
 *
 * <p><b>Why it is extracted.</b> This traversal was the body of {@link
 * com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemerisGenerator}. Splitting the
 * ascent into explicit phases requires the <b>optimize</b> pass to fly the same chain the
 * <b>ephemeris</b> pass replays: two implementations of "walk the stages" would let the two passes
 * drift apart in how often the integrator restarts, which is exactly the optimize-vs-ephemeris
 * divergence closed by bilan 11 §3.9. One implementation, used by both, cannot drift.
 *
 * <p><b>Stateless by contract.</b> The search of the ascent flies its candidates in parallel, so a
 * runner instance carries no per-run state: everything mutable lives in the caller's sampler and
 * listener, and each {@code run} threads its state through locals. A runner may be shared or
 * created per run indifferently — but a sampler or listener that accumulates must not be shared
 * across concurrent runs.
 */
public final class StageChainRunner {
  private static final Logger logger = LogManager.getLogger(StageChainRunner.class);

  /**
   * Duration propagated for a stage that configured no cutoff of its own.
   *
   * <p><b>This branch is reachable, contrary to what one might assume from the stage list.</b>
   * {@link com.smousseur.orbitlab.simulation.mission.stage.CoastingStage} only sets {@link
   * MissionStage#getConfiguredEndDate()} in its {@code maxTime != null} branch: a coast built with
   * {@code stopAtNode = true} ends on a {@code NodeDetector}, with no date configured. If the node
   * never comes, these 7200 s are what bound it — comfortably above any LEO or GTO node wait, and
   * far below anything that would hang the optimizer.
   *
   * <p>The value is deliberately left where it was by the mission-horizon work: it is a genuine
   * safety net on the stage path, not an arbitrary restitution horizon, and moving it would change
   * what an event-terminated coast does. It is logged when it fires instead, so its use stops being
   * invisible.
   */
  public static final double FALLBACK_DURATION_SECONDS = 7200.0;

  /**
   * Receives every fixed-step sample of the flown trajectory, tagged with its stage and with the
   * flight context it was actually flown in.
   *
   * <p><b>The context is a parameter and not something the receiver reads back off the stage</b> .
   * Once a stage may cross a sphere of influence halfway through, what it <em>declares</em> and
   * what it is <em>flying</em> stop being the same thing, and asking the stage would write the
   * wrong body into the arc L3 added for exactly this purpose.
   */
  @FunctionalInterface
  public interface StepSampler {
    void sample(MissionStage stage, FlightContext context, SpacecraftState state);
  }

  /** Observes the chain stage by stage, without taking part in flying it. */
  @FunctionalInterface
  public interface StageListener {

    /** Called before a stage is entered. */
    default void onStageStart(MissionStage stage) {}

    /** Called once a stage has been propagated, whether it succeeded or not. */
    void onStageEnd(StageRun run);
  }

  /**
   * Outcome of one stage of the chain.
   *
   * @param stage the stage that was flown
   * @param entryState the state the stage started from, after {@code enter()}
   * @param finalState the state it ended on, or the entry state if propagation threw
   * @param endDate the date propagation was asked to reach
   * @param endDateIsStageCutoff whether {@code endDate} is the stage's own configured cutoff, as
   *     opposed to an open-ended coast or the fallback duration — only then does stopping early
   *     mean something
   * @param propagationFailed whether the propagation threw
   * @param exitContext the flight context the stage <em>ended</em> in, which is the one it declared
   *     unless it crossed a sphere of influence on the way. Whole rather than gravitational since
   *     PHY-1 / L1 §3.5: what a mission report has to state is what was flown, drag included
   */
  public record StageRun(
      MissionStage stage,
      SpacecraftState entryState,
      SpacecraftState finalState,
      AbsoluteDate endDate,
      boolean endDateIsStageCutoff,
      boolean propagationFailed,
      FlightContext exitContext) {

    /**
     * Seconds by which the stage stopped short of its own scheduled cutoff — a positive value means
     * another STOP event fired first (in practice a depletion guard). Zero when the end date is not
     * the stage's own cutoff.
     */
    public double shortfallSeconds() {
      return endDateIsStageCutoff ? endDate.durationFrom(finalState.getDate()) : 0.0;
    }
  }

  private final StepSampler sampler;
  private final double lastStageCoastSeconds;
  private final StageListener listener;
  private final boolean abortOnFailure;

  private StageChainRunner(
      StepSampler sampler,
      double lastStageCoastSeconds,
      StageListener listener,
      boolean abortOnFailure) {
    this.sampler = sampler;
    this.lastStageCoastSeconds = lastStageCoastSeconds;
    this.listener = listener;
    this.abortOnFailure = abortOnFailure;
  }

  /**
   * A runner that only flies the chain: no sampling, no observation, and every stage — including
   * the last — bounded by its own configured cutoff.
   *
   * <p>This is the optimize-pass runner, so it is also the strict one: a stage that fails aborts
   * the chain and the run returns its <b>entry</b> state. That is the penalty contract the cost
   * functions rely on (a candidate that barely advanced is scored as failed), and it keeps the run
   * from reading the shared mission state — which the parallel flights of the search would race on.
   *
   * @return the runner
   */
  public static StageChainRunner plain() {
    return plain(null);
  }

  /**
   * The {@link #plain()} runner, reporting each stage it flies to {@code listener}.
   *
   * <p>Everything that makes {@link #plain()} the optimize-pass runner holds: no sampling, every
   * stage bounded by its own cutoff, and a failing stage aborts the chain and returns the entry
   * state — in which case the listener does not hear of the failing stage. The listener only
   * observes; it is what lets a cost function read more of a candidate flight than its final state.
   *
   * @param listener observes each stage flown, or {@code null}
   * @return the runner
   */
  public static StageChainRunner plain(StageListener listener) {
    return new StageChainRunner(null, 0.0, listener, true);
  }

  /**
   * A runner that samples the flown trajectory and reports each stage.
   *
   * <p>The sampling step is <b>not</b> a parameter: each stage advertises its own through {@link
   * MissionStage#sampleStepSeconds}, so a burn is recorded at 1 s where the dynamics are fast and a
   * coast at 60 s where they are not. A single step for the whole chain cannot serve both an
   * 8-minute ascent and a 3-day coast.
   *
   * @param sampler receives every sample, or {@code null} to fly the chain without sampling
   * @param lastStageCoastSeconds how long to propagate the last stage of the chain, which has no
   *     cutoff of its own; pass {@code 0} to bound it by its configured cutoff like any other
   * @param listener observes each stage, or {@code null}
   * @return the runner
   */
  public static StageChainRunner sampling(
      StepSampler sampler, double lastStageCoastSeconds, StageListener listener) {
    return new StageChainRunner(sampler, lastStageCoastSeconds, listener, false);
  }

  /**
   * Flies the chain from {@code entryState}, advancing {@link Mission#setCurrentState} at each
   * boundary as the stages' event handlers expect.
   *
   * <p>A stage whose propagation throws does not abort a {@link #sampling} chain: it is reported to
   * the listener as failed and the following stages fly from the mission's current state, matching
   * the ephemeris generator's long-standing behaviour of producing a partial (and flagged)
   * trajectory rather than none at all. A {@link #plain} chain stops there and returns {@code
   * entryState} instead — see that factory for why.
   *
   * @param chain the stages to fly, in order
   * @param entryState the state the first stage starts from
   * @param mission the parent mission
   * @return the state at the end of the last stage
   */
  public SpacecraftState run(
      List<MissionStage> chain, SpacecraftState entryState, Mission mission) {
    SpacecraftState currentState = entryState;

    for (int stageIdx = 0; stageIdx < chain.size(); stageIdx++) {
      MissionStage stage = chain.get(stageIdx);
      boolean isLastStage = (stageIdx == chain.size() - 1);

      if (listener != null) {
        listener.onStageStart(stage);
      }

      currentState = stage.enter(currentState, mission);

      // If optimizable with saved entry state, use it for reproducibility
      if (stage instanceof OptimizableMissionStage<?> opt && opt.getEntryState() != null) {
        currentState = opt.getEntryState();
      }

      mission.setCurrentState(currentState);
      SpacecraftState stageEntry = currentState;

      // The stage is flown by StageLegRunner, which owns everything from building the propagator to
      // returning the state it ended on — one leg per gravitational context it passed through, and
      // exactly one when it declares no sphere-of-influence transition.
      StageLegRunner legRunner =
          new StageLegRunner(sampler, abortOnFailure, endDateResolver(isLastStage, mission));
      StageLegRunner.StageFlight flight = legRunner.fly(stage, stageEntry, mission);

      SpacecraftState finalState = flight.lastLeg().exitState();
      boolean failed = false;
      if (flight.failure() != null) {
        // On the optimize-pass runner a failure is the penalty contract, not an anomaly: plain()
        // aborts, the cost function reads the barely-advanced state and grades the candidate as
        // failed. Reporting a contractual outcome at WARN meant one line per rejected
        // candidate, from every evaluation thread at once, queued on a single appender — the same
        // noise the jettison line was taken out of when the ascent became three explicit phases
        // (StageSeparationStage#logJettison). On a real flight the same failure is a genuine
        // anomaly and stays at WARN.
        if (abortOnFailure) {
          logger.debug(
              "Candidate rejected: stage '{}' did not propagate: {}",
              stage.getName(),
              flight.failure().getMessage());
          return entryState;
        }
        logger.warn(
            "Propagation failed for stage '{}': {}",
            stage.getName(),
            flight.failure().getMessage());
        finalState = mission.getCurrentState();
        failed = true;
      }

      if (listener != null) {
        listener.onStageEnd(
            new StageRun(
                stage,
                stageEntry,
                finalState,
                flight.endDate(),
                flight.endDateIsStageCutoff(),
                failed,
                flight.lastLeg().context()));
      }

      currentState = finalState;
      mission.setCurrentState(currentState);
    }
    return currentState;
  }

  /**
   * How far a stage is propagated. Handed to {@link StageLegRunner} as a callback because a stage
   * only publishes its cutoff from inside {@code configure()} — see {@link
   * StageLegRunner.EndDateResolver}.
   *
   * <p>Propagating to the exact end date configured by the stage avoids numerical issues where
   * adaptive-step integrators might miss {@code ConstantThrustManeuver} boundary events when
   * propagating far past the actual stage duration.
   *
   * <p>Only a stage whose own cutoff defines the end date can be judged "reached its end": an
   * open-ended final coast, and a stage falling back to the safety net, have no real cutoff to
   * compare against.
   *
   * @param isLastStage whether the stage is the last of the chain
   * @param mission the parent mission, which a stage's declarations are read against
   * @return the resolver for that stage
   */
  private StageLegRunner.EndDateResolver endDateResolver(boolean isLastStage, Mission mission) {
    return (stage, stageEntry) -> {
      if (isLastStage && lastStageCoastSeconds > 0.0) {
        return new StageLegRunner.EndDate(
            stageEntry.getDate().shiftedBy(lastStageCoastSeconds), false);
      }
      if (stage.getConfiguredEndDate() != null) {
        return new StageLegRunner.EndDate(stage.getConfiguredEndDate(), true);
      }
      // A stage that ends at a sphere-of-influence crossing must still say how far it goes if the
      // crossing never comes. Falling into the net
      // below would bound a translunar coast at 7200 s against a boundary some 265 000 s away — and
      // it would report itself complete, since the net carries isStageCutoff = false. Refused here
      // and not in StageLegRunner because this is the only place the net is told apart from the
      // trailing coast, which legitimately carries the same flag.
      if (stage.soiCrossingEndsStage(mission)) {
        throw new IllegalStateException(
            "stage '"
                + stage.getName()
                + "' ends at a sphere-of-influence crossing but configured no end date; it would be"
                + " bounded by the "
                + FALLBACK_DURATION_SECONDS
                + " s safety net and still report itself complete");
      }
      // Reachable: an event-terminated coast (CoastingStage with stopAtNode) configures no date.
      // Loud, because a stage bounded by the net rather than by its own cutoff is a fact worth
      // seeing in the log — the net has been silent since it was written.
      logger.warn(
          "Stage '{}' configured no end date; bounding it by the {} s safety net",
          stage.getName(),
          FALLBACK_DURATION_SECONDS);
      return new StageLegRunner.EndDate(
          stageEntry.getDate().shiftedBy(FALLBACK_DURATION_SECONDS), false);
    };
  }
}
