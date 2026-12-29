package com.smousseur.orbitlab.simulation.mission.context;

import com.jme3.math.ColorRGBA;
import com.smousseur.orbitlab.simulation.mission.FollowedObject;
import com.smousseur.orbitlab.simulation.mission.Mission;
import com.smousseur.orbitlab.simulation.mission.MissionId;
import com.smousseur.orbitlab.simulation.mission.MissionStatus;
import com.smousseur.orbitlab.simulation.mission.ephemeris.DebrisTrack;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemeris;
import com.smousseur.orbitlab.simulation.mission.operation.MissionComposer;
import com.smousseur.orbitlab.simulation.mission.operation.MissionSpec;
import com.smousseur.orbitlab.simulation.mission.progress.MissionProgress;
import com.smousseur.orbitlab.simulation.mission.runtime.AchievedOrbit;
import com.smousseur.orbitlab.simulation.mission.runtime.MissionComputeResult;
import com.smousseur.orbitlab.simulation.mission.runtime.MissionOptimizerResult;
import com.smousseur.orbitlab.simulation.mission.runtime.MissionSolutions;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightStatistics;
import com.smousseur.orbitlab.simulation.mission.verdict.MissionVerdict;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.orekit.time.AbsoluteDate;

/**
 * Groups a {@link Mission} with its optimization result and ephemeris. This is a mutable holder
 * because the optimization result and ephemeris are set asynchronously after creation.
 *
 * <p>This is also where mission <em>identity</em> lives: the entry is the only object whose
 * lifetime matches "the mission as the user manages it". Both the {@link Mission} and the {@link
 * MissionSpec} are replaced or copied during a run — see {@link MissionId} for why an id on either
 * would be unstable. Everything that designates a mission (registries, events, UI callbacks) keys
 * on {@link #id()}; the mission name is a display label and may be duplicated.
 *
 * <p>Thread safety: volatile fields are written from the optimization thread and read from the JME
 * update thread.
 */
public final class MissionEntry {
  private static final Logger logger = LogManager.getLogger(MissionEntry.class);
  private static final Pattern WHITESPACE = Pattern.compile("\\s+");

  private final MissionId id = MissionId.newId();
  private volatile MissionSpec spec;
  private volatile Mission mission;

  private volatile MissionOptimizerResult optimizerResult;
  private volatile MissionEphemeris ephemeris;

  /**
   * The jettisoned objects of the last computation, propagated for display (PHY-5 / L1). Empty
   * until a computation produces some; recomputed on every run, never persisted. Held immutable
   * (the list is copied on the way in) so the render thread reads a stable snapshot.
   */
  private volatile List<DebrisTrack> debris = List.of();

  private volatile AchievedOrbit achievedOrbit;
  private volatile FlightStatistics flightStatistics;
  private volatile Instant computedAt;
  private volatile String lastError;
  private volatile MissionProgress progress;
  private volatile boolean visible = false;
  private volatile AbsoluteDate scheduledDate;
  private volatile ColorRGBA color;

  /**
   * How many times {@link #mission} has been replaced. Read by the UI as a "everything derived from
   * the mission is stale" marker: a wizard edit rebuilds the name, the launch site and the whole
   * stage chain at once, and none of those show up in the status, visibility or result fields a
   * panel would otherwise watch. Enumerating the changed fields instead would have to be extended
   * every time a panel renders one more of them.
   */
  private final AtomicInteger compositionRevision = new AtomicInteger();

  /**
   * How many failures were recorded, counted after their reason is written: whoever reads a new
   * count sees the reason and the status that came with it.
   */
  private final AtomicInteger failures = new AtomicInteger();

  /**
   * Solved vectors waiting to be flown instead of searched for, posted by a workspace load and read
   * by {@code MissionPlanOptimizer} on the next computation. {@code null} for every mission that
   * was not loaded from a file.
   */
  private volatile MissionSolutions pendingSolutions;

  /**
   * Those of {@link #pendingSolutions} that could not be flown. No computation reads them; they are
   * kept so that a save does not erase them from the workspace, the only place that holds them,
   * until a result or another composition replaces them.
   */
  private volatile MissionSolutions failedSolutions;

  /**
   * Creates a mission entry from a spec, composing the mission. This is the path that supports an
   * edit.
   *
   * @param spec the mission spec (targets, vehicle, site)
   */
  public MissionEntry(MissionSpec spec) {
    this.spec = Objects.requireNonNull(spec, "spec");
    this.mission = MissionComposer.compose(spec);
  }

  /**
   * Creates a mission entry wrapping a pre-built mission (legacy path). The entry carries no spec,
   * so its stages cannot be recomposed.
   *
   * @param mission the mission to wrap
   */
  public MissionEntry(Mission mission) {
    this.spec = null;
    this.mission = Objects.requireNonNull(mission, "mission");
  }

  /**
   * Returns this mission's stable identity. Unique across installations and unchanged for the whole
   * life of the entry, edits included.
   *
   * @return the mission id
   */
  public MissionId id() {
    return id;
  }

  /**
   * Returns the spec this entry currently flies — the one it was built from, or the last one {@link
   * #applySpec(MissionSpec)} accepted. Its presence is also what makes the entry editable at all.
   *
   * @return an optional containing the spec, or empty for legacy pre-built-mission entries
   */
  public Optional<MissionSpec> spec() {
    return Optional.ofNullable(spec);
  }

  /**
   * Returns the wrapped mission.
   *
   * @return the mission
   */
  public Mission mission() {
    return mission;
  }

  /**
   * How many times the wrapped mission has been replaced, by a wizard edit or a stopped
   * computation. A UI that caches anything read off {@link #mission()} or {@link #spec()} can
   * compare this against the value it drew with to know its copy is stale, without watching each
   * displayed field individually.
   *
   * @return the composition revision, starting at 0
   */
  public int compositionRevision() {
    return compositionRevision.get();
  }

  /**
   * Sets the optimization result after the optimizer completes.
   *
   * @param result the optimization result
   */
  public void setOptimizerResult(MissionOptimizerResult result) {
    this.optimizerResult = result;
    if (result != null) {
      this.failedSolutions = null;
    }
  }

  /**
   * Returns the optimization result, if available.
   *
   * @return an optional containing the optimizer result, or empty if not yet optimized
   */
  public Optional<MissionOptimizerResult> getOptimizerResult() {
    return Optional.ofNullable(optimizerResult);
  }

  /**
   * Returns the pre-computed mission ephemeris, if available.
   *
   * @return an optional containing the ephemeris, or empty if not yet computed
   */
  public Optional<MissionEphemeris> getEphemeris() {
    return Optional.ofNullable(ephemeris);
  }

  /**
   * Sets the pre-computed mission ephemeris.
   *
   * @param ephemeris the ephemeris to store
   */
  public void setEphemeris(MissionEphemeris ephemeris) {
    this.ephemeris = ephemeris;
  }

  /**
   * Returns the jettisoned objects of the last computation, propagated for display. Never {@code
   * null} — empty when the mission shed nothing drawable, or before it was computed.
   *
   * @return the debris tracks, possibly empty
   */
  public List<DebrisTrack> getDebris() {
    return debris;
  }

  /**
   * Stores the debris tracks a computation produced. Copied so a later mutation of the caller's
   * list cannot reach the render thread.
   *
   * @param debris the debris tracks, or an empty list to clear them
   */
  public void setDebris(List<DebrisTrack> debris) {
    this.debris = List.copyOf(debris);
  }

  /**
   * Resolves the display ephemeris of one object of this mission — the single resolver the camera
   * and (from L2) the telemetry share so that following an object never reads a different
   * trajectory than the one drawn (SEL-1 / L1). The primary yields {@link #getEphemeris()}; a
   * debris is matched in {@link #getDebris()} by its role and exemplar.
   *
   * @param object which object of this mission to resolve; its mission id is assumed to be this
   *     entry's, the caller having looked the entry up by it
   * @return the object's ephemeris, or empty when it has none yet — the primary while a computation
   *     is running, or a debris that this mission does not carry
   */
  public Optional<MissionEphemeris> ephemerisOf(FollowedObject object) {
    Objects.requireNonNull(object, "object");
    return switch (object) {
      case FollowedObject.Primary ignored -> getEphemeris();
      case FollowedObject.Debris d ->
          getDebris().stream()
              .filter(t -> t.role() == d.role() && t.exemplarIndex() == d.exemplar())
              .findFirst()
              .map(DebrisTrack::ephemeris);
    };
  }

  /**
   * Returns the orbit the last computation achieved, in both conventions.
   *
   * @return an optional containing the achieved orbit, or empty when nothing was computed
   */
  public Optional<AchievedOrbit> getAchievedOrbit() {
    return Optional.ofNullable(achievedOrbit);
  }

  /**
   * Stores the orbit reported by the computation.
   *
   * @param achievedOrbit the achieved orbit
   */
  public void setAchievedOrbit(AchievedOrbit achievedOrbit) {
    this.achievedOrbit = achievedOrbit;
  }

  /**
   * Returns the figures of the last flight computed.
   *
   * @return an optional containing the statistics, or empty when nothing was computed or when the
   *     flight could not be read
   */
  public Optional<FlightStatistics> getFlightStatistics() {
    return Optional.ofNullable(flightStatistics);
  }

  /**
   * Stores the figures of the flight.
   *
   * @param flightStatistics the statistics, or {@code null} when there are none
   */
  public void setFlightStatistics(FlightStatistics flightStatistics) {
    this.flightStatistics = flightStatistics;
  }

  /**
   * Returns when the last computation ended.
   *
   * @return an optional containing the date, or empty when nothing was computed
   */
  public Optional<Instant> computedAt() {
    return Optional.ofNullable(computedAt);
  }

  /**
   * Judges the last flight computed against the spec it was computed from. Nothing is stored: the
   * verdict goes with the statistics it is read from.
   *
   * @return an optional containing the verdict, or empty when there are no statistics to judge, or
   *     no spec that says what was asked for
   */
  public Optional<MissionVerdict> verdict() {
    FlightStatistics flown = flightStatistics;
    return flown == null ? Optional.empty() : spec().map(asked -> MissionVerdict.of(asked, flown));
  }

  /**
   * Returns the failure that put this mission in {@code FAILED}, already formatted for display.
   *
   * @return an optional containing the message, or empty when the last attempt did not fail
   */
  public Optional<String> getLastError() {
    return Optional.ofNullable(lastError);
  }

  /**
   * Records a failure message. Callers format it through {@link #describeFailure(Throwable)}.
   *
   * @param lastError the message to record
   */
  public void setLastError(String lastError) {
    this.lastError = lastError;
    if (lastError != null) {
      failures.incrementAndGet();
    }
  }

  /**
   * Counts the failures recorded on this mission. A failure that repeats the previous one is often
   * described by the very same string — the name of an exception without a message, or a message
   * with nothing to clean — so only the count tells it is new.
   *
   * @return the number of failures recorded since the entry was created
   */
  public int failureCount() {
    return failures.get();
  }

  /**
   * Returns the advancement of what is currently running for this mission: its computation, or the
   * search for its launch window while it is being created or updated. The status says which.
   *
   * <p>Absent whenever nothing is attached — and legitimately absent for an instant <em>during</em>
   * a run, since it is cleared after the terminal status is published. A reader seeing {@code
   * COMPUTING}, {@code CREATING} or {@code UPDATING} with no progress must fall back rather than
   * wait.
   *
   * @return an optional containing the live progress, or empty
   */
  public Optional<MissionProgress> getProgress() {
    return Optional.ofNullable(progress);
  }

  /**
   * Attaches or detaches the advancement of a computation or of a launch window search.
   *
   * @param progress the progress to attach, or {@code null} to detach
   */
  public void setProgress(MissionProgress progress) {
    this.progress = progress;
  }

  /**
   * Formats a failure for display, identically wherever it is caught.
   *
   * <p>Deliberately the raw message rather than a table of friendly messages: a mapping keyed on
   * exception classes would be an association resolved at runtime, and a case that drifted out of
   * sync would state something false about a mission. The raw text is never wrong.
   *
   * <p>The class of the exception is left to the log, which keeps it with the stack: on screen it
   * says nothing the message does not. It stands in for the message only when there is none, which
   * Orekit does often enough to matter. The breaks and runs of spaces of the message are those of
   * whoever wrote it, not those of the screen, so each run becomes one space.
   *
   * @param e the failure
   * @return the message on one line, or the simple name of the exception when it carries none
   */
  public static String describeFailure(Throwable e) {
    String message = e.getMessage();
    if (message == null || message.isBlank()) {
      return e.getClass().getSimpleName();
    }
    return WHITESPACE.matcher(message.strip()).replaceAll(" ");
  }

  /**
   * Returns whether this mission should be visible in the 3D scene.
   *
   * @return {@code true} if the mission is visible
   */
  public boolean isVisible() {
    return visible;
  }

  /**
   * Sets whether this mission should be visible in the 3D scene.
   *
   * @param visible {@code true} to show the mission
   */
  public void setVisible(boolean visible) {
    this.visible = visible;
  }

  /**
   * Sets the planned launch date for this mission.
   *
   * @param date the planned launch date
   */
  public void setScheduledDate(AbsoluteDate date) {
    this.scheduledDate = date;
  }

  /**
   * Returns the planned launch date, if set.
   *
   * @return an optional containing the scheduled date, or empty if not yet defined
   */
  public Optional<AbsoluteDate> getScheduledDate() {
    return Optional.ofNullable(scheduledDate);
  }

  /**
   * Returns the color used to render this mission's trajectory and spacecraft.
   *
   * @return the color, or {@code null} if not yet assigned
   */
  public ColorRGBA getColor() {
    return color;
  }

  /**
   * Sets the color used to render this mission's trajectory and spacecraft.
   *
   * @param color the color to assign
   */
  public void setColor(ColorRGBA color) {
    this.color = color;
  }

  /**
   * Returns the solutions a workspace load left for the next computation to fly.
   *
   * @return an optional containing the pending solutions, or empty for an ordinary mission
   */
  public Optional<MissionSolutions> getPendingSolutions() {
    return Optional.ofNullable(pendingSolutions);
  }

  /**
   * Returns the solutions this mission came with from its workspace, whether they are still to be
   * flown or could not be: what a save writes again while no result has replaced them.
   *
   * @return an optional containing the solutions, or empty when it came with none, or when a result
   *     or another composition has replaced them
   */
  public Optional<MissionSolutions> getSolutionsOfItsFile() {
    MissionSolutions pending = pendingSolutions;
    return Optional.ofNullable(pending != null ? pending : failedSolutions);
  }

  /**
   * Posts solutions to be replayed instead of searched for on the next computation.
   *
   * <p>An edit drops them, together with everything else the previous composition produced. A
   * computation that fails no longer has them flown either, see {@link
   * #computationFailed(Throwable)}.
   *
   * @param pendingSolutions the solutions to replay, or {@code null} to drop them
   */
  public void setPendingSolutions(MissionSolutions pendingSolutions) {
    this.pendingSolutions = pendingSolutions;
  }

  /**
   * Makes this entry ready to be computed: everything the last computation left is erased, the
   * reason of a failure included.
   *
   * <p>Solutions posted by a workspace load stay: they are what is about to be flown.
   */
  public void prepareComputation() {
    forgetResult();
  }

  /**
   * Records what the computation of this mission produced, then says it is {@code READY}. The
   * status is written last, so that a mission said ready has its trajectory whenever the render
   * thread looks; no one else says a mission is ready.
   *
   * <p>The statistics are read here, on the thread of the computation: they take up to a quarter of
   * a second, which the render thread cannot give. They describe the trajectory recorded beside
   * them, not the {@code MissionPerformanceReport} of the result, which knows neither the coasts
   * nor the disposal.
   *
   * @param result what the computation produced
   */
  public void computationSucceeded(MissionComputeResult result) {
    FlightStatistics statistics = statisticsOf(result);
    setOptimizerResult(result.optimizerResult());
    setEphemeris(result.ephemeris());
    setDebris(result.debris());
    setAchievedOrbit(result.achievedOrbit());
    setFlightStatistics(statistics);
    this.computedAt = Instant.now();
    mission.setStatus(MissionStatus.READY);
  }

  /**
   * Reads the statistics of a computed flight. They are for display only: a flight that cannot be
   * read is logged and shown without its figures, it is not a computation that failed.
   *
   * @return the statistics, or {@code null} when they could not be read
   */
  private FlightStatistics statisticsOf(MissionComputeResult result) {
    try {
      return FlightStatistics.of(result.mission(), result.ephemeris());
    } catch (RuntimeException e) {
      logger.error(
          "The flight of mission '{}' [{}] could not be read, its figures are not shown",
          result.mission().getName(),
          id.shortForm(),
          e);
      return null;
    }
  }

  /**
   * Records that the computation of this mission failed. The solutions it was flying, if any, are
   * no longer pending: every later computation would fly them again and fail the same way. They are
   * only kept to be saved, see {@link #getSolutionsOfItsFile()}.
   *
   * @param cause the failure
   */
  public void computationFailed(Throwable cause) {
    MissionSolutions flown = pendingSolutions;
    if (flown != null) {
      // Kept before they are dropped: a save on the render thread finds them at any time.
      this.failedSolutions = flown;
      this.pendingSolutions = null;
    }
    // Status first, error last: a render thread that sees the error is then guaranteed to see
    // FAILED too. Reversed, it could read the new error beside a stale COMPUTING.
    mission.setStatus(MissionStatus.FAILED);
    this.lastError = describeFailure(cause);
    failures.incrementAndGet();
  }

  /**
   * Records that the user stopped the computation of this mission, which goes back to {@code DRAFT}
   * with no reason to show: a stop is not a failure. The mission is composed again, since the
   * computation may have left its stages half solved.
   *
   * <p>The solutions it was flying, if any, are kept: nothing says they are wrong, and the next
   * computation flies them again. So are those that had failed before, which are still to be saved.
   */
  public void computationStopped() {
    if (spec == null) {
      forgetResult();
      mission.setStatus(MissionStatus.DRAFT);
      return;
    }
    Mission recomposed = recompose(spec, "Stop");
    if (recomposed == null) {
      return;
    }
    MissionSolutions flown = pendingSolutions;
    MissionSolutions failed = failedSolutions;
    publish(recomposed);
    this.pendingSolutions = flown;
    this.failedSolutions = failed;
  }

  /**
   * Replaces the spec this entry was built from and recomposes the mission. This is the wizard's
   * edit path: the user reopens a mission, changes its targets, vehicle or launch site, and the
   * entry keeps its identity — {@link #id()}, color, visibility and telemetry focus all survive —
   * while everything derived from the previous spec is dropped: the recomposed mission starts in
   * {@code DRAFT}, so status-gated consumers stop rendering it until it is computed.
   *
   * <p>The mission type is not editable (the wizard locks the type step in edit mode), so a spec of
   * another type is a programming error rather than something a user can do.
   *
   * <p>This runs on the JME update thread, so a composition failure must not escape. The previous
   * spec, mission, result and ephemeris are all kept and the retained mission is marked {@code
   * FAILED}, the same signal the orchestrator uses when a computation blows up.
   *
   * @param spec the edited spec, of the same {@link MissionSpec#type() type} as the current one
   * @return {@code true} when the mission was recomposed, {@code false} when composition failed
   * @throws IllegalStateException if this entry carries no spec (legacy entry)
   * @throws IllegalArgumentException if the given spec changes the mission type
   */
  public boolean applySpec(MissionSpec spec) {
    Objects.requireNonNull(spec, "spec");
    MissionSpec current = this.spec;
    if (current == null) {
      throw new IllegalStateException(
          "Mission [" + id.shortForm() + "] carries no spec and cannot be edited");
    }
    if (spec.type() != current.type()) {
      throw new IllegalArgumentException(
          "Mission type is not editable: " + current.type() + " -> " + spec.type());
    }
    Mission recomposed = recompose(spec, "Edit");
    if (recomposed == null) {
      return false;
    }
    this.spec = spec;
    publish(recomposed);
    return true;
  }

  /**
   * Composes {@code spec}, absorbing a failure rather than letting it escape to the render loop.
   *
   * @param change what was being applied, for the failure log ("Edit", "Stop")
   * @return the recomposed mission, or {@code null} when composition failed
   */
  private Mission recompose(MissionSpec spec, String change) {
    try {
      return MissionComposer.compose(spec);
    } catch (RuntimeException e) {
      logger.error(
          "{} failed for mission '{}' [{}], keeping the previous composition: {}",
          change,
          mission.getName(),
          id.shortForm(),
          e.getMessage(),
          e);
      this.lastError = describeFailure(e);
      failures.incrementAndGet();
      mission.setStatus(MissionStatus.FAILED);
      return null;
    }
  }

  /**
   * Adopts a freshly composed mission and invalidates everything the previous one produced. The
   * recomposed mission starts in {@code DRAFT}, so status-gated consumers stop rendering it until a
   * fresh {@code OPTIMIZE} recomputes it — and the detail view must not keep reporting an orbit
   * that is no longer flown, nor an error from a composition that no longer exists.
   */
  private void publish(Mission recomposed) {
    this.mission = recomposed;
    compositionRevision.incrementAndGet();
    forgetResult();
    // Kept, the vectors of a composition that no longer exists would be replayed — and
    // MissionSolutions.covers() would not always catch it, since two compositions can share their
    // stage keys.
    this.pendingSolutions = null;
    this.failedSolutions = null;
  }

  private void forgetResult() {
    this.optimizerResult = null;
    this.ephemeris = null;
    this.debris = List.of();
    this.achievedOrbit = null;
    this.flightStatistics = null;
    this.computedAt = null;
    this.lastError = null;
  }
}
