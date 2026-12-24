package com.smousseur.orbitlab.simulation.mission.vehicle;

import com.smousseur.orbitlab.simulation.Physics;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.LauncherModel;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.PayloadModel;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.stage.StageModel;
import java.util.List;
import java.util.Locale;
import org.hipparchus.util.FastMath;
import org.orekit.utils.Constants;

/**
 * Analytic propellant sizing — "just enough" loads per mission. Inverse Tsiolkovsky computed
 * top-down from the payload: every stage below the launcher's top stage flies fully loaded (v1),
 * only the top stage and the payload's own are sized from the ΔV budget. A safety margin absorbs
 * finite-burn and steering losses; loads are clamped to capacity (an infeasibility diagnostic is a
 * later increment).
 *
 * <p><b>"The gravity turn consumes them entirely anyway" is no longer true</b>, and that used to be
 * the stated reason the lower stages fly full. PHY-2 / L3 made the core cutoff commandable, so the
 * optimizer cuts it early and jettisons the rest: measured on the Falcon Heavy LEO-400 profile, the
 * core drops 24 448 kg unburnt, three times the over-provisioning PHY-2 / L4 just took off the top
 * stage. The simplification stands for now; its justification does not (DT-22).
 *
 * <p><b>One method refuses instead of clamping</b>, and it is the exception rather than the new
 * rule: {@link #loadsForLunarOrbit} throws when the orbiter's tank cannot hold its insertion. A
 * clamped apogee circularization still yields an orbit; a clamped lunar insertion does not capture
 * at all.
 */
public final class PropellantBudget {
  private PropellantBudget() {}

  /** Safety margin applied to sized loads (finite-burn + steering losses + reserve). */
  public static final double SAFETY_MARGIN = 0.10;

  /**
   * ΔV reserved on the top stage for the orbital insertion, <b>above</b> what the ascent chain
   * sizes it for.
   *
   * <p><b>Why a reserve exists at all.</b> The chain above computes an <em>ideal</em> ΔV to the
   * target and hands the top stage whatever the lower stages leave of it. On a launcher whose lower
   * stages over-deliver, that remainder goes to nothing: PHY-8 / L0 measured the Falcon Heavy
   * LEO-400 budget cell with its first stage doing <b>100 %</b> of the ascent and its upper stage
   * never igniting — 1 963 kg aboard, 448 m/s of capability, against the 436 the transfer and trim
   * actually spent. Twelve metres per second of margin, and only because the trajectory happened to
   * land right. The day L3 throttled the core it did not, and the mission had nothing left to
   * correct with.
   *
   * <p><b>Additive, not a floor.</b> A {@code max(raw, floor)} was measured first and rejected: it
   * clamps every under-floor profile to the same number, and the polar and due-east sizings of the
   * same mission came out identical — destroying the azimuth-projected rotation assist MIS-7 built,
   * whose own javadoc puts a 529 m/s error at tonnes of upper-stage load. Adding the reserve keeps
   * every profile's own sizing and its differences.
   *
   * <p><b>1 300 m/s is the worst case, measured.</b> It is what the transfer needed on the
   * throttled Falcon Heavy at the smallest upper-stage load that closes the mission. A profile that
   * hands over well spends 430 and trims with 6, so this over-provisions it — the price of one
   * number that every budgeted mission pays, taken deliberately over a per-mission estimate that
   * would need the hand-over state the sizing does not have.
   *
   * <p><b>Demoted to a seed by PHY-2 / L4</b>. An {@code EarthOrbit} mission computed through
   * {@code MeasuredLoadPlanner} no longer <em>flies</em> this reserve: it flies the load {@link
   * #loadsForMeasuredTopStage} derives from the ΔV the top stage actually delivered. The reserve
   * remains what the first pass takes off with, and it has to remain something: a reserve-free seed
   * collapses {@code dvTop} to zero on a launcher that over-delivers, which would leave the top
   * stage with no propellant to fly the very insertion the measurement flight has to observe. It is
   * also still the flown value everywhere the measured path does not reach — GEO, lunar, and every
   * caller that sizes off-flight.
   */
  private static final double TOP_STAGE_INSERTION_RESERVE_DV = 1_300.0;

  /**
   * Gravity + steering losses of the ascent (m/s). Calibrated on two MissionPerformanceReport
   * points of the FH LEO 400 km budget run (1 600 → 37.9 % S2 residual, 1 400 → 26.2 %; the
   * residual converges slowly because consumption shrinks with the load, slope ≈ 0.31 kg/kg). 1 260
   * is the fixed point for a ~12 % residual on the reference mission, and stays above the measured
   * real losses (≈ 1 100 m/s). Do not tighten further without the MassDepletionDetector guard: the
   * headroom over actual consumption is down to ~1 s of upper-stage burn.
   */
  public static final double ASCENT_LOSSES_MS = 1_260.0;

  /** Eastward velocity gained from Earth rotation at the equator (m/s). */
  private static final double EQUATORIAL_ROTATION_MS = 465.0;

  /** Mirrors GEOMission.GEO_ALTITUDE without depending on the operation package. */
  private static final double GEO_ALTITUDE_M = 35_786_000.0;

  /** Mean Earth-Moon distance (m): the semi-major axis of the lunar orbit, rounded. */
  private static final double LUNAR_DISTANCE_M = 384_400_000.0;

  // Off-flight sizing, left Earth-fixed by PHY-4 / L1: propellant budgeting runs before any
  // propagation and never sees an arc, so the L1 seam
  // does not run through it. That comment used to say the class would become contextual once a
  // mission was sized around another body; MIS-5 / L3 met that case and it did not — the two below
  // are still right for the ascent and the injection, and the Moon arrived as two more constants.
  private static final double MU = Constants.WGS84_EARTH_MU;
  private static final double RE = Constants.WGS84_EARTH_EQUATORIAL_RADIUS;
  private static final double G0 = Constants.G0_STANDARD_GRAVITY;

  // The lunar pair, for the insertion burn alone. The two above stay: the ascent and the translunar
  // injection are geocentric and are four fifths of the mission's ΔV, so this class does not become
  // contextual — it gains two constants beside the terrestrial ones.
  //
  // From Orekit's constants and not from GravitationalContext.moon(), for the reason this class
  // already reads Constants.WGS84_EARTH_MU rather than earth().mu(): sizing runs off-flight and
  // never sees an arc. MOON_EQUATORIAL_RADIUS is bit-identical to what the lunar context carries,
  // and JPL_SSD_MOON_GM differs from the propagator's µ by 4e-7 relative — under a millimetre per
  // second on the insertion ΔV, measured. A static final on moon() would also resolve frames at
  // class-initialisation time, possibly before OrekitService.initialize().
  private static final double MU_MOON = Constants.JPL_SSD_MOON_GM;
  private static final double RM = Constants.MOON_EQUATORIAL_RADIUS;

  /** Fixed-point iterations of the top-stage sizing (monotone contraction, converges fast). */
  private static final int SIZING_ITERATIONS = 12;

  /**
   * Launcher loads plus the payload's own propellant load.
   *
   * <p>Named for what it holds and not for the mission that first needed it: it was {@code
   * GeoLoads} while only a GEO delegated a burn to its payload, and it already served every MEO
   * before PHY-8 / L6 gave it a low orbit as well.
   */
  public record SizedLoads(double[] launcherLoads, double payloadLoad) {}

  /**
   * Launcher loads plus the mass the translunar injection ignites at, for a lunar mission.
   *
   * <p><b>The second component is not an extra.</b> It is the very figure {@code
   * LunarLaunchWindowProblem}'s confirming solve asks for, and the top-down sizing already knows
   * it: one definition, two consumers.
   *
   * @param launcherLoads the propellant load per stage, same order as the launcher stages
   * @param massAtInjection the vehicle mass when the injection burn ignites (kg)
   */
  public record LunarLoads(double[] launcherLoads, double massAtInjection) {}

  /**
   * Launcher loads, the mass the translunar injection ignites at, and the payload's insertion load,
   * for a mission ending in lunar orbit.
   *
   * <p><b>Three components and not two.</b> The découpage asked for {@code (launcherLoads,
   * insertionLoad)}, on {@link SizedLoads}'s model — but a GEO mission has no window to confirm,
   * where {@code LunarLaunchWindowPlanner} needs the mass at injection to build its problem. This
   * record is therefore {@link LunarLoads} plus the insertion load, not {@link SizedLoads} plus a
   * mass.
   *
   * @param launcherLoads the propellant load per stage, same order as the launcher stages
   * @param massAtInjection the vehicle mass when the translunar injection ignites (kg)
   * @param insertionLoad the payload's propellant load for the lunar-orbit insertion (kg)
   */
  public record LunarOrbitLoads(
      double[] launcherLoads, double massAtInjection, double insertionLoad) {}

  /**
   * Per-stage loads for an Earth-orbit mission launched due east — the site's free plane.
   *
   * @param launcher the launcher model
   * @param payload the payload as flown (its mass anchors the top-down sizing)
   * @param targetAltitude the target orbit altitude (m); use the apogee for elliptic targets
   * @param launchLatitudeDeg the launch site latitude (degrees)
   * @return the propellant load per stage, same order as the launcher stages
   */
  public static double[] loadsForLeo(
      LauncherModel launcher, Spacecraft payload, double targetAltitude, double launchLatitudeDeg) {
    return loadsForLeo(
        launcher, payload, targetAltitude, launchLatitudeDeg, Physics.getLaunchAzimuth());
  }

  /**
   * Per-stage loads for an Earth-orbit mission launched at a given azimuth.
   *
   * @param launcher the launcher model
   * @param payload the payload as flown (its mass anchors the top-down sizing)
   * @param targetAltitude the target orbit altitude (m); use the apogee for elliptic targets
   * @param launchLatitudeDeg the launch site latitude (degrees)
   * @param launchAzimuth the launch azimuth (radians, clockwise from north)
   * @return the propellant load per stage, same order as the launcher stages
   */
  public static double[] loadsForLeo(
      LauncherModel launcher,
      Spacecraft payload,
      double targetAltitude,
      double launchLatitudeDeg,
      double launchAzimuth) {
    double dvTotal = ascentDeltaV(targetAltitude, launchLatitudeDeg, launchAzimuth);
    return sizeTopStage(launcher, payload.getMass(), dvTotal);
  }

  /**
   * Launcher loads <b>and the payload's own load</b> for a direct Earth-orbit ascent — the mirror
   * of {@link #loadsForHighOrbit}, with the payload's declared ΔV budget where that one uses the
   * apogee burn it computes.
   *
   * <p><b>Why an overload and not a change of signature.</b> The {@link #loadsForLeo(LauncherModel,
   * Spacecraft, double, double, double) Spacecraft-taking} form answers a different, legitimate
   * question — <em>size the launcher for this payload as it stands</em> — and is what eighteen
   * fixtures ask. This one answers <em>size both</em>, which needs the catalog model: a {@code
   * Spacecraft} carries a tank but not the budget that decides how much goes in it.
   *
   * <p><b>The payload spends this load since PHY-5 / L4</b>: a direct chain whose payload carries a
   * usable load drops its upper stage after the transfer and lets the payload fly its own final
   * trim on its own engine. The load also rides to orbit as mass, and it is the one place PHY-8 /
   * L6 moves a trajectory by that mass alone — measured at +1.36 % of upper stage load on a Falcon
   * Heavy carrying 10 t, +1.02 % on an Ariane 64 carrying 20 t.
   *
   * @param launcher the launcher model
   * @param payload the payload model (provides the tank and the ΔV budget)
   * @param payloadDryMass the dry mass entered at mission creation (kg)
   * @param targetAltitude the target orbit altitude (m); use the apogee for elliptic targets
   * @param launchLatitudeDeg the launch site latitude (degrees)
   * @param launchAzimuth the launch azimuth (radians, clockwise from north)
   * @return the launcher loads and the payload load
   */
  public static SizedLoads loadsForLeo(
      LauncherModel launcher,
      PayloadModel payload,
      double payloadDryMass,
      double targetAltitude,
      double launchLatitudeDeg,
      double launchAzimuth) {
    return loadsForLeo(
        launcher, payload, payloadDryMass, targetAltitude, launchLatitudeDeg, launchAzimuth, 0.0);
  }

  /**
   * The six-argument form above, sizing the top stage for an end-of-life disposal reserve as well.
   *
   * <p>The reserve is dead mass through ascent — only the end-of-life burn spends it, not the
   * flight this method sizes for — but it still rides on the launcher exactly as the payload's own
   * load does, so it is added where that load is added rather than tracked separately. It is sized
   * by {@link #disposalReserveFor}; the six-argument form passes 0, for a mission that asks for no
   * disposal.
   *
   * @param launcher the launcher model
   * @param payload the payload model (provides the tank and the ΔV budget)
   * @param payloadDryMass the dry mass entered at mission creation (kg)
   * @param targetAltitude the target orbit altitude (m); use the apogee for elliptic targets
   * @param launchLatitudeDeg the launch site latitude (degrees)
   * @param launchAzimuth the launch azimuth (radians, clockwise from north)
   * @param disposalReserve the end-of-life disposal reserve (kg); 0 for no disposal
   * @return the launcher loads and the payload load
   */
  public static SizedLoads loadsForLeo(
      LauncherModel launcher,
      PayloadModel payload,
      double payloadDryMass,
      double targetAltitude,
      double launchLatitudeDeg,
      double launchAzimuth,
      double disposalReserve) {
    double payloadLoad = payloadLoadFor(payload, payloadDryMass, payload.deltaVBudget());
    double dvTotal = ascentDeltaV(targetAltitude, launchLatitudeDeg, launchAzimuth);
    return new SizedLoads(
        sizeTopStage(launcher, payloadDryMass + payloadLoad + disposalReserve, dvTotal),
        payloadLoad);
  }

  /**
   * Inverse Tsiolkovsky on the payload's own tank: what a burn of {@code deltaV} costs it, with the
   * standard margin, capped by what the tank holds.
   *
   * <p>The cap is not a detail — it is what tells {@code MissionComposer} that a payload cannot fly
   * the burn it is being asked for, so the two sizings and the composition agree on one arithmetic.
   *
   * @param payload the payload model
   * @param dryMass the dry mass the burn moves (kg)
   * @param deltaV the ΔV the load must deliver (m/s)
   * @return the propellant load in kg; 0 for an inert payload or a zero ΔV
   */
  private static double payloadLoadFor(PayloadModel payload, double dryMass, double deltaV) {
    if (!payload.hasPropulsion() || !(deltaV > 0)) {
      return 0.0;
    }
    double exhaustVelocity = payload.propulsion().isp() * G0;
    double raw = dryMass * (FastMath.exp(deltaV / exhaustVelocity) - 1.0) * (1.0 + SAFETY_MARGIN);
    return FastMath.min(raw, payload.propellantCapacity());
  }

  /**
   * Launcher loads and payload load for a GEO mission (parking → GTO → GEO). The split GEO profile
   * assigns the ascent residual and the GTO injection to the launcher's top stage, and the apogee
   * circularization + plane change to the payload's kick motor.
   *
   * @param launcher the launcher model
   * @param payload the payload model (provides the tank and the propulsion)
   * @param payloadDryMass the dry mass entered at mission creation (kg)
   * @param parkingAltitude the parking orbit altitude (m)
   * @param launchLatitudeDeg the launch site latitude (degrees); also the plane change to cancel
   * @return the launcher loads and the payload load
   */
  public static SizedLoads loadsForGeo(
      LauncherModel launcher,
      PayloadModel payload,
      double payloadDryMass,
      double parkingAltitude,
      double launchLatitudeDeg) {
    return loadsForHighOrbit(
        launcher,
        payload,
        payloadDryMass,
        parkingAltitude,
        GEO_ALTITUDE_M,
        launchLatitudeDeg,
        launchLatitudeDeg,
        Physics.getLaunchAzimuth());
  }

  /**
   * Per-stage loads for a lunar mission: ascent to the parking orbit, then one translunar
   * injection. <b>Simpler than {@link #loadsForGeo}</b> — the payload is inert, so there is no kick
   * motor to delegate a burn to and nothing to split the budget with.
   *
   * <p><b>The injection ΔV is taken in closed form</b> rather than written as a constant, because
   * the parking altitude is a component of the spec and a constant would freeze one value of it in
   * a class whose whole idiom is the closed form. It reads some 40 m/s under the 3 124 m/s L4
   * measured at 400 km — 1.3 %, the 170° transfer angle and the aim offset not being in the
   * formula. The 10 % margin is worth 312 m/s at this scale, so the gap is absorbed three times
   * over, and the window's own 50 m/s acceptance margin absorbs it once more.
   *
   * <p><b>A heuristic seed, not a verdict.</b> {@code MissionPlanOptimizer} sweeps λ from these
   * loads on {@code PRECISE}; on {@code FAST} — what every mission created in the wizard flies —
   * they are what the vehicle takes off with.
   *
   * @param launcher the launcher model
   * @param payload the payload as flown (its mass anchors the top-down sizing)
   * @param parkingAltitude the circular parking altitude the injection leaves from (m)
   * @param launchLatitudeDeg the launch site latitude (degrees)
   * @param launchAzimuth the launch azimuth (radians, clockwise from north)
   * @return the launcher loads and the mass at injection
   */
  public static LunarLoads loadsForLunar(
      LauncherModel launcher,
      Spacecraft payload,
      double parkingAltitude,
      double launchLatitudeDeg,
      double launchAzimuth) {
    double payloadMass = payload.getMass();
    double dvInjection = translunarInjectionDeltaV(parkingAltitude);
    double dvTotal = ascentDeltaV(parkingAltitude, launchLatitudeDeg, launchAzimuth) + dvInjection;
    double[] loads = sizeTopStage(launcher, payloadMass, dvTotal);

    StageModel top = launcher.stages().getLast();
    double afterInjection = payloadMass + top.dryMass();
    double injectionPropellant =
        afterInjection
            * (FastMath.exp(dvInjection / (top.propulsion().isp() * G0)) - 1.0)
            * (1.0 + SAFETY_MARGIN);
    // The stage cannot ignite heavier than it lifted off loaded. The two sizings share a margin, so
    // this only bites on a payload the launcher barely lifts — where the load is clamped to
    // capacity and the ascent has already eaten into what the injection was meant to keep.
    double loaded = afterInjection + loads[loads.length - 1];
    return new LunarLoads(loads, FastMath.min(afterInjection + injectionPropellant, loaded));
  }

  /**
   * Per-stage loads, mass at injection and payload insertion load for a mission ending in a
   * circular lunar orbit.
   *
   * <p><b>The insertion is sized first, and the launcher on the result</b> — {@link #loadsForGeo}'s
   * order, and it is load-bearing: sizing the launcher on the bare dry mass would leave out the
   * ~658 kg the orbiter carries for its own burn, a quarter of its mass, <b>without raising
   * anything</b>. The loads would stay plausible and the vehicle would lift off short.
   *
   * <p>Once the insertion load is known the rest is exactly a lunar flight, so this delegates to
   * {@link #loadsForLunar} with the payload as it will actually fly. One definition of the ascent
   * and the injection, two profiles.
   *
   * <p><b>It refuses where its siblings clamp</b>, and the asymmetry is physical rather than a
   * change of mind: a clamped apogee circularization yields a low orbit — wrong, visible, but an
   * orbit — whereas a clamped lunar insertion does not capture at all and the spacecraft sails past
   * the Moon. There is no degraded mission to show, so there is nothing to clamp to. The refusal
   * surfaces through the wizard's dry composition, which turns it into a worded refusal; this
   * method is on no existing mission's path, and is never called from the optimizer, where an
   * exception would read as "load infeasible".
   *
   * @param launcher the launcher model
   * @param payload the payload model (provides the insertion propulsion and its capacity)
   * @param payloadDryMass the dry mass entered at mission creation (kg)
   * @param parkingAltitude the circular parking orbit the injection leaves from (m)
   * @param lunarOrbitAltitude the circular lunar orbit to insert into (m above the lunar surface)
   * @param launchLatitudeDeg the launch site latitude (degrees)
   * @param launchAzimuth the launch azimuth (radians, clockwise from north)
   * @return the launcher loads, the mass at injection and the insertion load
   * @throws IllegalArgumentException when the payload carries no propulsion, or when its tank
   *     cannot hold the insertion load
   */
  public static LunarOrbitLoads loadsForLunarOrbit(
      LauncherModel launcher,
      PayloadModel payload,
      double payloadDryMass,
      double parkingAltitude,
      double lunarOrbitAltitude,
      double launchLatitudeDeg,
      double launchAzimuth) {
    if (!payload.hasPropulsion()) {
      throw new IllegalArgumentException(
          "a lunar orbit insertion needs a propelled payload: " + payload.id());
    }
    double dvInsertion = lunarInsertionDeltaV(parkingAltitude, lunarOrbitAltitude);
    double exhaustVelocity = payload.propulsion().isp() * G0;
    double insertionLoad =
        payloadDryMass
            * (FastMath.exp(dvInsertion / exhaustVelocity) - 1.0)
            * (1.0 + SAFETY_MARGIN);
    if (insertionLoad > payload.propellantCapacity()) {
      throw new IllegalArgumentException(
          String.format(
              Locale.ROOT,
              "%s cannot hold the lunar insertion: %.0f kg needed for %.0f m/s at %.0f kg dry,"
                  + " capacity %.0f kg",
              payload.id(),
              insertionLoad,
              dvInsertion,
              payloadDryMass,
              payload.propellantCapacity()));
    }

    LunarLoads lunar =
        loadsForLunar(
            launcher,
            payload.toSpacecraft(payloadDryMass, insertionLoad),
            parkingAltitude,
            launchLatitudeDeg,
            launchAzimuth);
    return new LunarOrbitLoads(lunar.launcherLoads(), lunar.massAtInjection(), insertionLoad);
  }

  /**
   * Launcher loads and payload load for any high circular orbit reached through a parking orbit —
   * geostationary, medium Earth, or anything else the direct chain cannot reach.
   *
   * <p><b>The plane change is an argument, and that is the point.</b> A GEO mission cancels the
   * whole launch inclination at apogee, which is why {@link #loadsForGeo} passes the site latitude
   * for it. A MEO does not: since MIS-7 the ascent is <em>steered</em> into the target plane, so
   * what is left at apogee is the residual and not the latitude. Charging a 55° MEO for a 5.23°
   * plane change it has already flown would size its kick motor for a burn it never makes.
   *
   * @param launcher the launcher model
   * @param payload the payload model (provides the tank and the propulsion)
   * @param payloadDryMass the dry mass entered at mission creation (kg)
   * @param parkingAltitude the parking orbit altitude (m)
   * @param targetAltitude the final circular orbit altitude (m)
   * @param launchLatitudeDeg the launch site latitude (degrees)
   * @param planeChangeDeg the plane change performed at apogee (degrees)
   * @param launchAzimuth the launch azimuth (radians, clockwise from north)
   * @return the launcher loads and the payload load
   */
  public static SizedLoads loadsForHighOrbit(
      LauncherModel launcher,
      PayloadModel payload,
      double payloadDryMass,
      double parkingAltitude,
      double targetAltitude,
      double launchLatitudeDeg,
      double planeChangeDeg,
      double launchAzimuth) {
    double dvApogee = apogeeCircularizationDeltaV(parkingAltitude, targetAltitude, planeChangeDeg);

    double payloadLoad = payloadLoadFor(payload, payloadDryMass, dvApogee);

    double dvTotal =
        ascentDeltaV(parkingAltitude, launchLatitudeDeg, launchAzimuth)
            + transferInjectionDeltaV(parkingAltitude, targetAltitude);
    double[] launcherLoads = sizeTopStage(launcher, payloadDryMass + payloadLoad, dvTotal);
    return new SizedLoads(launcherLoads, payloadLoad);
  }

  /**
   * Sizes the top stage for the ΔV left over by the fully-loaded lower stages. Fixed-point
   * iteration: the lower stages' ΔV depends on the mass above them, which depends on the sized top
   * load. Solid top stages fly full (no sizing degree of freedom).
   *
   * <p><b>The ΔV chain is evaluated on the serial-equivalent stages</b>, not on the stack entries .
   * The loop below is a chain of Tsiolkovsky terms, each stage dropping its dry mass before the
   * next ignites; a parallel block is one burn, so handing it over as two entries would make this
   * believe in a staging that never happens. Measured on the split Falcon Heavy: 2 111 m/s of ΔV
   * credited to nothing, and an upper stage sized at zero.
   *
   * <p>The loads returned are still one per stack entry. No proportioning is needed to get there —
   * every lower stage flies full, so a block's load <em>is</em> the sum of its entries' capacities.
   */
  private static double[] sizeTopStage(LauncherModel launcher, double payloadMass, double dvTotal) {
    List<StageModel> stages = launcher.stages();
    double[] loads = new double[stages.size()];
    for (int i = 0; i < stages.size(); i++) {
      loads[i] = stages.get(i).propellantCapacity();
    }

    StageModel top = stages.getLast();
    if (!top.capabilities().variableLoad()) {
      return loads;
    }

    List<StageModel> burns = StagingPlan.foldParallelBlock(stages, launcher.ascentProfile());
    int n = burns.size();
    double exhaustVelocityTop = top.propulsion().isp() * G0;
    double topLoad = top.propellantCapacity();
    for (int iter = 0; iter < SIZING_ITERATIONS; iter++) {
      double dvLower = 0.0;
      for (int i = 0; i < n - 1; i++) {
        StageModel stage = burns.get(i);
        double massAbove = payloadMass + top.dryMass() + topLoad;
        for (int j = i + 1; j < n - 1; j++) {
          massAbove += burns.get(j).dryMass() + burns.get(j).propellantCapacity();
        }
        double burnout = massAbove + stage.dryMass();
        dvLower +=
            stage.propulsion().isp()
                * G0
                * FastMath.log((burnout + stage.propellantCapacity()) / burnout);
      }
      double dvTop = FastMath.max(0.0, dvTotal - dvLower);
      double finalMass = top.dryMass() + payloadMass;
      double raw =
          finalMass * (FastMath.exp(dvTop / exhaustVelocityTop) - 1.0) * (1.0 + SAFETY_MARGIN);
      double reserve =
          finalMass * (FastMath.exp(TOP_STAGE_INSERTION_RESERVE_DV / exhaustVelocityTop) - 1.0);
      topLoad = FastMath.min(raw + reserve, top.propellantCapacity());
    }
    loads[loads.length - 1] = topLoad;
    return loads;
  }

  /**
   * Per-stage loads sizing the top stage for a <b>measured</b> top-stage ΔV, instead of the ideal
   * chain's remainder plus {@link #TOP_STAGE_INSERTION_RESERVE_DV}.
   *
   * <p><b>The measured ΔV subsumes the chain</b>, which is why this is a sibling of {@link
   * #sizeTopStage} and not a parameter of it. That one derives what the top stage <em>ought</em> to
   * be left with — {@code dvTotal − dvLower}, a fixed point because the lower stages' ΔV depends on
   * the mass above them — and then adds a worst-case reserve because the hand-over state is unknown
   * off-flight. Handed what the top stage <em>actually delivered</em> over a flown mission, both
   * terms are gone: that number already contains its ascent share, its insertion, and whatever the
   * ascent over-delivered. There is nothing left to iterate on and no reserve to guess.
   *
   * <p><b>Still off-flight, still analytic.</b> The caller flies and measures; this converts a ΔV
   * into kilograms. The lower stages keep flying full, so only the last load moves.
   *
   * <p>A non-positive ΔV carries no sizing information — a top stage that never burnt — and yields
   * capacity, the same answer as a stage with no sizing degree of freedom. Callers that mean to
   * resize check the measurement first.
   *
   * @param launcher the launcher model
   * @param payloadMass the payload mass as flown, its own propellant included (kg)
   * @param topStageDeltaV the ΔV the top stage delivered over the measurement flight (m/s)
   * @return the propellant load per stage, same order as the launcher stages
   */
  public static double[] loadsForMeasuredTopStage(
      LauncherModel launcher, double payloadMass, double topStageDeltaV) {
    List<StageModel> stages = launcher.stages();
    double[] loads = new double[stages.size()];
    for (int i = 0; i < stages.size(); i++) {
      loads[i] = stages.get(i).propellantCapacity();
    }

    StageModel top = stages.getLast();
    if (!top.capabilities().variableLoad() || !(topStageDeltaV > 0)) {
      return loads;
    }
    double exhaustVelocity = top.propulsion().isp() * G0;
    double finalMass = top.dryMass() + payloadMass;
    double raw =
        finalMass * (FastMath.exp(topStageDeltaV / exhaustVelocity) - 1.0) * (1.0 + SAFETY_MARGIN);
    loads[loads.length - 1] = FastMath.min(raw, top.propellantCapacity());
    return loads;
  }

  /**
   * Ideal ascent ΔV to a circular orbit launched due east (m/s).
   *
   * @param targetAltitude the target orbit altitude (m)
   * @param launchLatitudeDeg the launch site latitude (degrees)
   * @return the ascent ΔV in m/s
   */
  static double ascentDeltaV(double targetAltitude, double launchLatitudeDeg) {
    return ascentDeltaV(targetAltitude, launchLatitudeDeg, Physics.getLaunchAzimuth());
  }

  /**
   * Ideal ascent ΔV to a circular orbit (m/s): orbital speed plus gravity/steering losses minus the
   * Earth-rotation assist.
   *
   * <p><b>The assist is signed and projected on the azimuth</b>. It used to be {@code 465 · cos φ},
   * the full eastward entrainment, credited whatever the heading — correct due east and wrong
   * everywhere else. A polar launch from Kourou uses none of it (the entrainment is perpendicular
   * to the flight), and a retrograde sun-synchronous one <em>pays</em> for it. Getting this wrong
   * is not a margin detail: on an inverse-Tsiolkovsky budget, the 529 m/s error of an SSO from
   * Kourou is tonnes on the upper-stage load.
   *
   * <p>What is <em>not</em> in here is the steering loss of turning the plane during the climb . It
   * has no closed form; {@link #SAFETY_MARGIN} absorbs it, and {@code AscentPlaneControlTest}
   * measures it. No value is hard-coded until it is measured.
   *
   * <p>Public because the free-azimuth lunar window prices an epoch with it: what a plane south or
   * north of due east costs the ascent is the difference of two of these, and it has to be the
   * figure the loads are then sized on.
   *
   * @param targetAltitude the target orbit altitude (m)
   * @param launchLatitudeDeg the launch site latitude (degrees)
   * @param launchAzimuth the launch azimuth (radians, clockwise from north)
   * @return the ascent ΔV in m/s
   */
  public static double ascentDeltaV(
      double targetAltitude, double launchLatitudeDeg, double launchAzimuth) {
    double r = RE + targetAltitude;
    double assist =
        EQUATORIAL_ROTATION_MS
            * FastMath.cos(FastMath.toRadians(launchLatitudeDeg))
            * FastMath.sin(launchAzimuth);
    return FastMath.sqrt(MU / r) + ASCENT_LOSSES_MS - assist;
  }

  /** Hohmann perigee-injection ΔV from a circular parking orbit to a GEO-apogee transfer (m/s). */
  static double gtoInjectionDeltaV(double parkingAltitude) {
    return transferInjectionDeltaV(parkingAltitude, GEO_ALTITUDE_M);
  }

  /**
   * Hohmann perigee-injection ΔV from a circular parking orbit to a transfer reaching a given
   * apogee (m/s).
   *
   * @param parkingAltitude the parking orbit altitude (m)
   * @param targetAltitude the transfer apogee altitude (m)
   * @return the injection ΔV in m/s
   */
  static double transferInjectionDeltaV(double parkingAltitude, double targetAltitude) {
    double rLeo = RE + parkingAltitude;
    double rTarget = RE + targetAltitude;
    return FastMath.sqrt(MU / rLeo) * (FastMath.sqrt(2.0 * rTarget / (rLeo + rTarget)) - 1.0);
  }

  /**
   * Hohmann perigee-injection ΔV from a circular parking orbit to a transfer reaching the Moon's
   * mean distance (m/s).
   *
   * @param parkingAltitude the parking orbit altitude (m)
   * @return the translunar injection ΔV in m/s
   */
  static double translunarInjectionDeltaV(double parkingAltitude) {
    // transferInjectionDeltaV works in altitudes, so the lunar distance is handed over as one.
    return transferInjectionDeltaV(parkingAltitude, LUNAR_DISTANCE_M - RE);
  }

  /**
   * Hyperbolic excess velocity at the Moon, in patched conics (m/s) — the speed the vehicle keeps
   * relative to the Moon once the Earth has finished pulling on it.
   *
   * <p><b>Derived from the very Hohmann {@link #translunarInjectionDeltaV} already computes</b>, so
   * the two ends of the transfer are one model rather than two: the speed at the transfer apogee,
   * subtracted from the Moon's circular speed about the Earth. At the apogee of a Hohmann the
   * velocity is purely tangential and parallel to the Moon's, which is what makes the scalar
   * difference legitimate here and nowhere else.
   *
   * <p><b>Measured against the four flown arrivals of L0</b>: this returns 828.7 m/s from a 400 km
   * parking orbit, against 825.8 to 872.5 measured across a lunation. It sits 2.5 % under the
   * measured mean — the geometry L0 flies is a 170° transfer with an aim offset, not a 180°
   * Hohmann.
   *
   * @param parkingAltitude the circular parking orbit the injection leaves from (m)
   * @return the arrival excess velocity in m/s
   */
  static double lunarArrivalExcessVelocity(double parkingAltitude) {
    double rParking = RE + parkingAltitude;
    double semiMajor = 0.5 * (rParking + LUNAR_DISTANCE_M);
    double vApogee = FastMath.sqrt(MU * (2.0 / LUNAR_DISTANCE_M - 1.0 / semiMajor));
    double vMoon = FastMath.sqrt(MU / LUNAR_DISTANCE_M);
    return FastMath.abs(vMoon - vApogee);
  }

  /**
   * Lunar-orbit insertion ΔV: the retrograde burn that turns the arrival hyperbola into a circular
   * orbit at its perilune (m/s).
   *
   * <p>Closed form throughout — {@code √(v∞² + 2µ/r) − √(µ/r)} — and <b>not a constant</b>, for the
   * reason {@link #translunarInjectionDeltaV} gives for itself, only stronger here: the lunar orbit
   * altitude is a wizard field, and the ΔV <em>falls</em> with it. Freezing 100 km would
   * overestimate the floor of the band and underestimate a 500 km orbit by 6 %.
   *
   * <p><b>Only {@code v∞} carries any error.</b> Fed L0's measured excess velocities this formula
   * returns 819.8 / 828.1 / 835.9 m/s against 819.6 / 828.1 / 835.9 measured — the hyperbola step
   * is exact. What the patched conic of {@link #lunarArrivalExcessVelocity} leaves is 820.8 m/s at
   * 100 km against a measured 819.6 to 835.9: 1.8 % under the worst case, the same order as the 1.3
   * % the translunar injection already assumes, and absorbed five times over by {@link
   * #SAFETY_MARGIN}.
   *
   * <p><b>What is not in here is the finite-burn loss.</b> L0's measurement is impulsive, and MIS-4
   * / L6 found that loss worth 1.7 to 5 times a sinc estimate — on a burn lasting 5 % of a
   * revolution it is not nil. No second margin is invented for it: L4 measures it, and this class
   * hard-codes no value it has not measured.
   *
   * @param parkingAltitude the circular parking orbit the injection leaves from (m)
   * @param lunarOrbitAltitude the circular lunar orbit to insert into (m above the lunar surface)
   * @return the insertion ΔV in m/s
   */
  static double lunarInsertionDeltaV(double parkingAltitude, double lunarOrbitAltitude) {
    double excess = lunarArrivalExcessVelocity(parkingAltitude);
    double r = RM + lunarOrbitAltitude;
    double vHyperbolic = FastMath.sqrt(excess * excess + 2.0 * MU_MOON / r);
    double vCircular = FastMath.sqrt(MU_MOON / r);
    return vHyperbolic - vCircular;
  }

  /**
   * The ΔV a loaded payload can actually deliver (m/s), by Tsiolkovsky on its own tank.
   *
   * <p>Public because {@code MissionComposer} decides on it: whether a payload can take the apogee
   * burn over is a question about <em>how much</em> ΔV it carries, not about whether it carries a
   * tank at all. That distinction did not matter while GEO_SAT was the only propelled payload; it
   * started mattering the day PHY-8 / L6 gave the observation satellite a station-keeping thruster,
   * which would otherwise have been accepted for a 1 700 m/s circularization.
   *
   * @param payload the payload as flown, propellant included
   * @return the ΔV it can deliver in m/s; 0 when it is inert or its tank is empty
   */
  public static double payloadDeltaV(Spacecraft payload) {
    if (payload.propulsion() == null || !(payload.propellantLoad() > 0)) {
      return 0.0;
    }
    double wet = payload.dryMass() + payload.propellantLoad();
    return payload.propulsion().isp() * G0 * FastMath.log(wet / payload.dryMass());
  }

  /**
   * Highest orbit altitude (m) disposed of by reentry; above it, disposal is a graveyard re-orbit.
   *
   * <p>Numerically the ceiling of the IADC protected LEO region (2 000 km altitude), and taken from
   * that standard rather than from {@code MissionComposer.DIRECT_CHAIN_APOGEE_CEILING_M}, which it
   * happens to match today: the disposal regime is a physics/standards question, not an
   * ascent-reach one, and must not follow a change of the ascent ceiling.
   */
  private static final double DISPOSAL_REGIME_BOUNDARY_M = 2_000_000.0;

  /**
   * Graveyard re-orbit raise above the disposed orbit (m). The IADC minimum is {@code 235 km + 1000
   * · Cr · (A/m)}; 300 km is the commonly flown round figure, and the reserve is insensitive to it
   * — 6.0 kg at 235 km against 7.6 kg at 300 km on the GEO_SAT kick motor, both trivially carried.
   */
  private static final double DISPOSAL_GRAVEYARD_RAISE_M = 300_000.0;

  /** How a payload's orbit is disposed of at end of life. */
  private enum DisposalRegime {
    REENTRY,
    GRAVEYARD
  }

  /**
   * The end-of-life disposal reserve (kg) for a payload delivered to a circular orbit, sized to the
   * realistic disposal of its regime: a single retrograde burn to the reentry perigee below {@link
   * #DISPOSAL_REGIME_BOUNDARY_M}, a two-burn graveyard re-orbit above it.
   *
   * <p>The reentry perigee is only part of the answer in the reentry regime; a graveyard re-orbit
   * ignores it and raises by {@link #DISPOSAL_GRAVEYARD_RAISE_M}. The reserve pushes the payload's
   * dry bus alone — by end of life its nominal load (LEO trim, GEO apogee kick) is spent — with the
   * standard margin.
   *
   * @param payload the payload model (provides the disposal engine's Isp)
   * @param payloadDryMass the payload dry mass the burn moves (kg)
   * @param orbitAltitude the circular orbit altitude the disposal leaves from (m)
   * @param reentryPerigeeAltitude the target reentry perigee altitude (m), used in the reentry
   *     regime only
   * @return the disposal reserve in kg
   */
  public static double disposalReserveFor(
      PayloadModel payload,
      double payloadDryMass,
      double orbitAltitude,
      double reentryPerigeeAltitude) {
    if (!payload.hasPropulsion()) {
      return 0.0;
    }
    double deltaV =
        switch (regimeFor(orbitAltitude)) {
          case REENTRY -> reentryDisposalDeltaV(orbitAltitude, reentryPerigeeAltitude);
          case GRAVEYARD -> graveyardRaiseDeltaV(orbitAltitude, DISPOSAL_GRAVEYARD_RAISE_M);
        };
    double exhaustVelocity = payload.propulsion().isp() * G0;
    return payloadDryMass * (FastMath.exp(deltaV / exhaustVelocity) - 1.0) * (1.0 + SAFETY_MARGIN);
  }

  /**
   * Whether an orbit at this altitude is disposed of by reentry rather than a graveyard re-orbit:
   * true for the reentry regime at or below {@link #DISPOSAL_REGIME_BOUNDARY_M}, false for the
   * graveyard regime above it.
   *
   * @param orbitAltitude the orbit altitude (m) — an apogee when the caller means the whole orbit
   *     to sit within the regime returned, as {@code MissionComposer} does
   * @return {@code true} in the reentry regime, {@code false} in the graveyard regime
   */
  public static boolean isReentryRegime(double orbitAltitude) {
    return orbitAltitude <= DISPOSAL_REGIME_BOUNDARY_M;
  }

  private static DisposalRegime regimeFor(double orbitAltitude) {
    return isReentryRegime(orbitAltitude) ? DisposalRegime.REENTRY : DisposalRegime.GRAVEYARD;
  }

  /** Single retrograde burn from a circular orbit down to a reentry perigee (m/s). */
  private static double reentryDisposalDeltaV(
      double circularAltitude, double reentryPerigeeAltitude) {
    double rC = RE + circularAltitude;
    double rP = RE + reentryPerigeeAltitude;
    double semiMajor = 0.5 * (rC + rP);
    return FastMath.sqrt(MU / rC) - FastMath.sqrt(MU * (2.0 / rC - 1.0 / semiMajor));
  }

  /** Two-burn Hohmann re-orbit raising a circular orbit by {@code raise} metres (m/s). */
  private static double graveyardRaiseDeltaV(double circularAltitude, double raise) {
    double r1 = RE + circularAltitude;
    double r2 = RE + circularAltitude + raise;
    double semiMajor = 0.5 * (r1 + r2);
    double dv1 = FastMath.sqrt(MU * (2.0 / r1 - 1.0 / semiMajor)) - FastMath.sqrt(MU / r1);
    double dv2 = FastMath.sqrt(MU / r2) - FastMath.sqrt(MU * (2.0 / r2 - 1.0 / semiMajor));
    return dv1 + dv2;
  }

  /**
   * What an apogee burn takes beyond its impulsive ideal: the arc a 400 N motor burns on, and the
   * trims that follow.
   *
   * <p>Flown with satellites at the limit of their tank, from 2 050 km up to the geostationary belt
   * and from launch latitudes of 5° to 46°. With 3 % more than the ideal, one of them ends 60 km
   * short of its orbit; with 4 %, every one arrives, with 7 kg left or more.
   */
  private static final double APOGEE_BURN_MARGIN = 0.04;

  /**
   * The ΔV a payload must carry to fly the apogee burn of a parking-chain mission (m/s): the ideal
   * figure {@link #loadsForHighOrbit} sizes its tank from, and the margin the real burn takes over
   * it. Exposed so a mission can be refused on it.
   *
   * @param parkingAltitude the parking orbit altitude (m)
   * @param targetAltitude the final circular orbit altitude (m)
   * @param planeChangeDeg the plane rotation performed by the same burn (degrees)
   * @return the ΔV to carry in m/s
   */
  public static double requiredApogeeDeltaV(
      double parkingAltitude, double targetAltitude, double planeChangeDeg) {
    return apogeeCircularizationDeltaV(parkingAltitude, targetAltitude, planeChangeDeg)
        * (1.0 + APOGEE_BURN_MARGIN);
  }

  /**
   * The heaviest dry mass (kg) the propellant aboard a payload can give this ΔV to.
   *
   * @param payload the payload as flown, propellant included
   * @param deltaV the ΔV to deliver (m/s)
   * @return the dry mass in kg; 0 when the payload is inert or its tank is empty
   */
  public static double heaviestDryMassFor(Spacecraft payload, double deltaV) {
    if (!payload.hasUsablePropellant()) {
      return 0.0;
    }
    double exhaustVelocity = payload.propulsion().isp() * G0;
    return payload.propellantLoad() / (FastMath.exp(deltaV / exhaustVelocity) - 1.0);
  }

  /**
   * Combined circularization + plane-change ΔV at the GTO apogee (m/s). The plane change equals the
   * launch latitude (inclination of a due-east parking orbit).
   */
  static double apogeeCircularizationDeltaV(double parkingAltitude, double launchLatitudeDeg) {
    return apogeeCircularizationDeltaV(parkingAltitude, GEO_ALTITUDE_M, launchLatitudeDeg);
  }

  /**
   * Combined circularization + plane-change ΔV at the apogee of a transfer orbit (m/s).
   *
   * @param parkingAltitude the parking orbit altitude (m)
   * @param targetAltitude the final circular orbit altitude (m)
   * @param planeChangeDeg the plane rotation performed by the same burn (degrees)
   * @return the apogee burn ΔV in m/s
   */
  static double apogeeCircularizationDeltaV(
      double parkingAltitude, double targetAltitude, double planeChangeDeg) {
    double rLeo = RE + parkingAltitude;
    double rTarget = RE + targetAltitude;
    double semiMajor = 0.5 * (rLeo + rTarget);
    double vApogee = FastMath.sqrt(MU * (2.0 / rTarget - 1.0 / semiMajor));
    double vCircular = FastMath.sqrt(MU / rTarget);
    double planeChange = FastMath.toRadians(planeChangeDeg);
    return FastMath.sqrt(
        vApogee * vApogee
            + vCircular * vCircular
            - 2.0 * vApogee * vCircular * FastMath.cos(planeChange));
  }
}
