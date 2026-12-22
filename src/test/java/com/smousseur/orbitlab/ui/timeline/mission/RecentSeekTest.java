package com.smousseur.orbitlab.ui.timeline.mission;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.smousseur.orbitlab.app.SimulationClock;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import org.orekit.time.AbsoluteDate;

/** Which date the "previous phase" and "next phase" buttons are counted from. */
class RecentSeekTest {

  private final AbsoluteDate jump = AbsoluteDate.J2000_EPOCH;
  private final AbsoluteDate past = jump.shiftedBy(50.0);
  private final AbsoluteDate before = jump.shiftedBy(-50.0);
  private final SimulationClock clock = new SimulationClock(jump.shiftedBy(-1_000.0));
  private final AtomicLong nanos = new AtomicLong();
  private final RecentSeek recent = new RecentSeek(clock, nanos::get);

  @Test
  void aJumpHoldsAgainstAClockThatRunsAwayFromIt() {
    clock.seek(jump);

    assertEquals(jump, recent.earliest(past));
    assertEquals(jump, recent.latest(before));
  }

  @Test
  void aJumpNeverSendsAButtonTheWrongWay() {
    clock.seek(jump);

    assertEquals(before, recent.earliest(before));
    assertEquals(past, recent.latest(past));
  }

  @Test
  void aJumpIsForgottenAfterItsDelay() {
    clock.seek(jump);
    nanos.set(RecentSeek.HOLD_NANOS - 1);
    assertEquals(jump, recent.earliest(past));

    nanos.set(RecentSeek.HOLD_NANOS);
    assertEquals(past, recent.earliest(past));
    assertEquals(before, recent.latest(before));
  }

  @Test
  void withoutAJumpTheClockDecides() {
    assertEquals(past, recent.earliest(past));
    assertEquals(past, recent.latest(past));
  }

  @Test
  void onceClosedItFollowsNothing() {
    recent.close();
    clock.seek(jump);

    assertEquals(past, recent.earliest(past));
  }
}
