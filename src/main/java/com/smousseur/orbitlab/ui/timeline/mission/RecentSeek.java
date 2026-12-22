package com.smousseur.orbitlab.ui.timeline.mission;

import com.smousseur.orbitlab.app.SimulationClock;
import com.smousseur.orbitlab.core.OrbitlabException;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.LongSupplier;
import org.orekit.time.AbsoluteDate;

/**
 * Where the clock was last sent, for as long as the user can be taken to be still there.
 *
 * <p>A clock that plays leaves a phase transition as soon as it is put on it. Counted from the date
 * of the clock, a second click on "previous phase" would come back to the same transition for ever,
 * and at a high speed the clock can have run past several of them between two clicks. So for {@link
 * #HOLD_NANOS} after a jump, whoever made it, "previous" and "next" are counted from where it went.
 *
 * <p>The delay is one of real time: it is the time a hand takes to click again, whatever the speed
 * of the clock.
 */
final class RecentSeek implements AutoCloseable {

  /** Three seconds: enough to see where a click has gone and to click again. */
  static final long HOLD_NANOS = 3_000_000_000L;

  private record Jump(AbsoluteDate date, long nanos) {}

  private final LongSupplier nanoTime;
  private final AutoCloseable subscription;
  private volatile Jump last;
  private final AtomicReference<AbsoluteDate> untaken = new AtomicReference<>();

  /**
   * @param clock the clock whose jumps are followed
   * @param nanoTime the real time, {@code System::nanoTime}
   */
  RecentSeek(SimulationClock clock, LongSupplier nanoTime) {
    this.nanoTime = Objects.requireNonNull(nanoTime, "nanoTime");
    this.subscription =
        clock.subscribe(
            event -> {
              if (event instanceof SimulationClock.SeekPerformed seek) {
                last = new Jump(seek.newTime(), nanoTime.getAsLong());
                untaken.set(seek.newTime());
              }
            });
  }

  /**
   * @param now the date of the clock
   * @return the date "previous phase" is counted from: the last jump if the clock has since played
   *     past it, else the date of the clock
   */
  AbsoluteDate earliest(AbsoluteDate now) {
    Jump jump = held();
    return jump != null && jump.date().isBefore(now) ? jump.date() : now;
  }

  /**
   * @param now the date of the clock
   * @return the date "next phase" is counted from: the last jump if the clock has since rewound
   *     past it, else the date of the clock
   */
  AbsoluteDate latest(AbsoluteDate now) {
    Jump jump = held();
    return jump != null && jump.date().isAfter(now) ? jump.date() : now;
  }

  /**
   * @return where the clock was last sent since the previous call, or empty if it was not
   */
  Optional<AbsoluteDate> takeJump() {
    return Optional.ofNullable(untaken.getAndSet(null));
  }

  private Jump held() {
    Jump jump = last;
    return jump != null && nanoTime.getAsLong() - jump.nanos() < HOLD_NANOS ? jump : null;
  }

  @Override
  public void close() {
    try {
      subscription.close();
    } catch (Exception e) {
      throw new OrbitlabException("Could not stop following the clock", e);
    }
  }
}
