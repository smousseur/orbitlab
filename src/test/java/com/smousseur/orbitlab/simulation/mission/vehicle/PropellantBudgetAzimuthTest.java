package com.smousseur.orbitlab.simulation.mission.vehicle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.smousseur.orbitlab.simulation.mission.operation.LaunchPlane;
import java.util.Locale;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.hipparchus.util.FastMath;
import org.junit.jupiter.api.Test;

/**
 * <b>MIS-7 / P1, test T7</b> — the Earth-rotation assist is signed and projected on the launch
 * azimuth.
 *
 * <p><b>The largest error on the list.</b> {@code ascentDeltaV} used to credit the ascent with the
 * full eastward entrainment, {@code 465 · cos φ}, whatever the heading. That is right due east and
 * wrong everywhere else: a polar launch flies perpendicular to the entrainment and gets none of it,
 * and a retrograde sun-synchronous one flies against it and <em>pays</em>: 529 m/s of error on an
 * SSO from Kourou.
 */
class PropellantBudgetAzimuthTest {
  private static final Logger logger = LogManager.getLogger(PropellantBudgetAzimuthTest.class);

  private static final double KOUROU_DEG = 5.23;
  private static final double KOUROU_RAD = FastMath.toRadians(KOUROU_DEG);
  private static final double LEO_ALT = 700_000.0;

  /** {@code 465 · cos(5.23°)}, the full eastward assist the old formula always credited. */
  private static final double FULL_ASSIST = 465.0 * FastMath.cos(KOUROU_RAD);

  private static double assistFor(LaunchPlane plane) {
    // The assist is what the azimuth removes from the ΔV, so read it as a difference against a
    // heading that gets none — this keeps the fixture independent of the losses and of the target.
    double withAzimuth =
        PropellantBudget.ascentDeltaV(LEO_ALT, KOUROU_DEG, plane.launchAzimuth(KOUROU_RAD));
    double withNone = PropellantBudget.ascentDeltaV(LEO_ALT, KOUROU_DEG, 0.0);
    return withNone - withAzimuth;
  }

  // ── The three cases of the §7 table ──────────────────────────────────────

  @Test
  void dueEast_keepsTheFullAssist() {
    double assist = assistFor(LaunchPlane.dueEast(KOUROU_DEG));

    logger.info("T7 due east (90°): assist {} m/s", fmt(assist));
    assertEquals(FULL_ASSIST, assist, 0.5, "a due-east launch collects the whole entrainment");
    assertEquals(463.0, assist, 1.0);
  }

  @Test
  void polar_collectsNoAssistAtAll() {
    double assist = assistFor(LaunchPlane.ofDegrees(90.0));

    logger.info("T7 polar (azimuth 0°): assist {} m/s", fmt(assist));
    assertEquals(0.0, assist, 1.0e-9, "flying due north uses none of the eastward entrainment");
  }

  @Test
  void sunSynchronous_paysForTheEntrainmentInsteadOfCollectingIt() {
    double assist = assistFor(LaunchPlane.ofDegrees(98.19));

    logger.info("T7 SSO 700 km (azimuth −8.22°): assist {} m/s", fmt(assist));
    assertTrue(assist < 0.0, () -> "a retrograde launch pays the entrainment, got " + fmt(assist));
    assertEquals(-66.0, assist, 2.0, "spec §7: −66 m/s from Kourou");
    assertEquals(
        529.0,
        FULL_ASSIST - assist,
        3.0,
        "the error the old unsigned formula made on this mission");
  }

  private static String fmt(double value) {
    return String.format(Locale.ROOT, "%.1f", value);
  }
}
