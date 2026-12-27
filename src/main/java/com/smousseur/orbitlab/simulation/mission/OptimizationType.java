package com.smousseur.orbitlab.simulation.mission;

/**
 * How much effort a mission's trajectory computation invests. The mode drives two independent axes:
 * the stage composition (analytic vs. CMA-ES, resolved by {@code MissionComposer}) and the load of
 * the launcher (full vs. minimized, resolved by {@code MissionPlanOptimizer}). The ascent is
 * searched the same way in every mode.
 *
 * <p><b>The effort buys no orbit accuracy, and next to no propellant.</b> Measured 2026-12-27 from
 * Kourou, on a 10 t satellite to a circular 550 km, three computations at a time:
 *
 * <table border="1">
 *   <caption>The three modes on the same mission</caption>
 *   <tr><th></th><th>FAST</th><th>BALANCED</th><th>PRECISE</th></tr>
 *   <tr><td>Falcon Heavy, upper stage at lift-off</td><td>107.5 t</td><td>107.5 t</td><td>32.3 t</td></tr>
 *   <tr><td>Falcon Heavy, left at the end</td><td>40.0 t</td><td>39.7 t</td><td>22.4 t</td></tr>
 *   <tr><td>Falcon Heavy, computed in</td><td>25 s</td><td>162 s</td><td>262 s</td></tr>
 *   <tr><td>Ariane 64, upper stage at lift-off</td><td>31.0 t</td><td>31.0 t</td><td>9.3 t</td></tr>
 *   <tr><td>Ariane 64, left at the end</td><td>13.0 t</td><td>13.3 t</td><td>6.0 t</td></tr>
 *   <tr><td>Ariane 64, computed in</td><td>25 s</td><td>302 s</td><td>343 s</td></tr>
 * </table>
 *
 * <p>All six stay between 549.3 and 550.6 km, which is why none of these names should be read as a
 * precision gradient. On an elliptic target the ordering was even reversed when it was measured, on
 * a 600/800 km orbit: the single-burn {@code TransfertManeuverStage} grades apogee, perigee and
 * eccentricity in one aggregate cost and trades between them, and missed the apogee by 16 km.
 *
 * <p>Kept at the mission root (rather than nested in {@code MissionEntry}) so both the {@code
 * context} and {@code operation} packages can depend on it without a package cycle.
 */
public enum OptimizationType {
  /**
   * Closed-form analytic transfer, launcher full. Fastest, and the reference the other two are
   * compared against.
   */
  FAST,
  /** CMA-ES optimized transfer, launcher full. */
  BALANCED,
  /**
   * CMA-ES optimized transfer on the lightest upper stage that still flies the mission. The only
   * mode whose launcher does not leave full, and the slowest.
   */
  PRECISE
}
