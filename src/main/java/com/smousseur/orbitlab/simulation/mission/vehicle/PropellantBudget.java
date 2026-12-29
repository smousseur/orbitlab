package com.smousseur.orbitlab.simulation.mission.vehicle;

import com.smousseur.orbitlab.simulation.mission.vehicle.model.LauncherModel;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.PayloadModel;
import java.util.Locale;
import org.hipparchus.util.FastMath;
import org.orekit.utils.Constants;

/**
 * What the propellant of a mission is worth, off flight: how much a payload takes aboard for the
 * burns it flies itself, and the ΔV figures a mission is refused on.
 *
 * <p><b>The launcher is not sized here, nor anywhere.</b> Every stage leaves the pad with full
 * tanks ({@link LauncherModel#fullLoads()}), as a real launcher does: what the mission does not
 * need stays in the upper stage. A payload is different — what it carries is weighed against what
 * it can deliver — so its load follows the ΔV it has to fly, by inverse Tsiolkovsky, with a margin
 * for the finite-burn and steering losses, and no more than its tank holds.
 *
 * <p><b>One method refuses instead of clamping</b>: {@link #lunarInsertionLoad} throws when the
 * orbiter's tank cannot hold its insertion. A clamped apogee circularization still yields an orbit;
 * a clamped lunar insertion does not capture at all.
 */
public final class PropellantBudget {
  private PropellantBudget() {}

  /** Safety margin applied to sized loads (finite-burn + steering losses + reserve). */
  public static final double SAFETY_MARGIN = 0.10;

  /**
   * Gravity + steering losses of the ascent (m/s), as {@link #ascentDeltaV} counts them. It sizes
   * nothing: the lunar window compares two azimuths with that figure, and the losses cancel out.
   */
  private static final double ASCENT_LOSSES_MS = 1_260.0;

  /** Eastward velocity gained from Earth rotation at the equator (m/s). */
  private static final double EQUATORIAL_ROTATION_MS = 465.0;

  /** Mean Earth-Moon distance (m): the semi-major axis of the lunar orbit, rounded. */
  private static final double LUNAR_DISTANCE_M = 384_400_000.0;

  // Off flight, so read from the constants rather than from a gravitational context: nothing here
  // ever sees a propagation, and the parking orbit and the transfer are geocentric.
  private static final double MU = Constants.WGS84_EARTH_MU;
  private static final double RE = Constants.WGS84_EARTH_EQUATORIAL_RADIUS;
  private static final double G0 = Constants.G0_STANDARD_GRAVITY;

  // The lunar pair, for the insertion burn alone.
  //
  // From Orekit's constants and not from GravitationalContext.moon(), for the reason this class
  // already reads Constants.WGS84_EARTH_MU rather than earth().mu(): sizing runs off flight and
  // never sees an arc. MOON_EQUATORIAL_RADIUS is bit-identical to what the lunar context carries,
  // and JPL_SSD_MOON_GM differs from the propagator's µ by 4e-7 relative — under a millimetre per
  // second on the insertion ΔV, measured. A static final on moon() would also resolve frames at
  // class-initialisation time, possibly before OrekitService.initialize().
  private static final double MU_MOON = Constants.JPL_SSD_MOON_GM;
  private static final double RM = Constants.MOON_EQUATORIAL_RADIUS;

  /**
   * The load a payload leaves with when no burn of the mission is entrusted to it: the ΔV budget
   * its model declares, which it still has once on orbit.
   *
   * @param payload the payload model
   * @param dryMass the dry mass entered at mission creation (kg)
   * @return the propellant load in kg; 0 for an inert payload
   */
  public static double declaredLoad(PayloadModel payload, double dryMass) {
    return payloadLoadFor(payload, dryMass, payload.deltaVBudget());
  }

  /**
   * The load a payload needs to circularize at the apogee of its transfer, for an orbit reached
   * through a parking orbit — geostationary, medium Earth, or anything else the direct chain cannot
   * reach. The launcher flies the ascent and the injection.
   *
   * <p><b>The plane change is an argument, and that is the point.</b> A GEO mission cancels the
   * whole launch inclination at apogee and passes the site latitude for it. A MEO does not: its
   * ascent is <em>steered</em> into the target plane, so what is left at apogee is the residual and
   * not the latitude. Charging a 55° MEO for a 5.23° plane change it has already flown would size
   * its kick motor for a burn it never makes.
   *
   * @param payload the payload model (provides the tank and the propulsion)
   * @param dryMass the dry mass entered at mission creation (kg)
   * @param parkingAltitude the parking orbit altitude (m)
   * @param targetAltitude the final circular orbit altitude (m)
   * @param planeChangeDeg the plane change performed at apogee (degrees)
   * @return the propellant load in kg; 0 for an inert payload
   */
  public static double apogeeBurnLoad(
      PayloadModel payload,
      double dryMass,
      double parkingAltitude,
      double targetAltitude,
      double planeChangeDeg) {
    return payloadLoadFor(
        payload,
        dryMass,
        apogeeCircularizationDeltaV(parkingAltitude, targetAltitude, planeChangeDeg));
  }

  /**
   * The load a payload needs to brake into a circular lunar orbit.
   *
   * <p><b>It refuses where its siblings clamp</b>, and the asymmetry is physical: a clamped apogee
   * circularization yields a low orbit — wrong, visible, but an orbit — whereas a clamped lunar
   * insertion does not capture at all and the spacecraft sails past the Moon. There is no degraded
   * mission to show, so there is nothing to clamp to. The refusal surfaces through the wizard's dry
   * composition, which shows its words to the user.
   *
   * @param payload the payload model (provides the insertion propulsion and its capacity)
   * @param dryMass the dry mass entered at mission creation (kg)
   * @param parkingAltitude the circular parking orbit the injection leaves from (m)
   * @param lunarOrbitAltitude the circular lunar orbit to insert into (m above the lunar surface)
   * @return the propellant load in kg
   * @throws IllegalArgumentException when the payload carries no propulsion, or when its tank
   *     cannot hold the insertion load
   */
  public static double lunarInsertionLoad(
      PayloadModel payload, double dryMass, double parkingAltitude, double lunarOrbitAltitude) {
    if (!payload.hasPropulsion()) {
      throw new IllegalArgumentException(
          "a lunar orbit insertion needs a propelled payload: " + payload.id());
    }
    double deltaV = lunarInsertionDeltaV(parkingAltitude, lunarOrbitAltitude);
    double load = uncappedLoad(payload, dryMass, deltaV);
    if (load > payload.propellantCapacity()) {
      throw new IllegalArgumentException(
          String.format(
              Locale.ROOT,
              "%s cannot hold the lunar insertion: %.0f kg needed for %.0f m/s at %.0f kg dry,"
                  + " capacity %.0f kg",
              payload.id(),
              load,
              deltaV,
              dryMass,
              payload.propellantCapacity()));
    }
    return load;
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
    return FastMath.min(uncappedLoad(payload, dryMass, deltaV), payload.propellantCapacity());
  }

  private static double uncappedLoad(PayloadModel payload, double dryMass, double deltaV) {
    double exhaustVelocity = payload.propulsion().isp() * G0;
    return dryMass * (FastMath.exp(deltaV / exhaustVelocity) - 1.0) * (1.0 + SAFETY_MARGIN);
  }

  /**
   * Ideal ascent ΔV to a circular orbit (m/s): orbital speed plus gravity/steering losses minus the
   * Earth-rotation assist.
   *
   * <p><b>The assist is signed and projected on the azimuth.</b> A polar launch from Kourou uses
   * none of the eastward entrainment, which is perpendicular to its flight, and a retrograde
   * sun-synchronous one <em>pays</em> for it: crediting it whole would be 529 m/s wrong there.
   *
   * <p>What is <em>not</em> in here is the steering loss of turning the plane during the climb: it
   * has no closed form, and {@code AscentPlaneControlTest} measures it.
   *
   * <p>Public because the free-azimuth lunar window prices an epoch with it: what a plane south or
   * north of due east costs the ascent is the difference of two of these.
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

  /**
   * Hyperbolic excess velocity at the Moon, in patched conics (m/s) — the speed the vehicle keeps
   * relative to the Moon once the Earth has finished pulling on it.
   *
   * <p><b>Derived from the Hohmann transfer to the Moon's mean distance</b>: the speed at its
   * apogee, subtracted from the Moon's circular speed about the Earth. At the apogee of a Hohmann
   * the velocity is purely tangential and parallel to the Moon's, which is what makes the scalar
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
   * <p>Closed form throughout — {@code √(v∞² + 2µ/r) − √(µ/r)} — and <b>not a constant</b>: the
   * lunar orbit altitude is a wizard field, and the ΔV <em>falls</em> with it. Freezing 100 km
   * would overestimate the floor of the band and underestimate a 500 km orbit by 6 %.
   *
   * <p><b>Only {@code v∞} carries any error.</b> Fed L0's measured excess velocities this formula
   * returns 819.8 / 828.1 / 835.9 m/s against 819.6 / 828.1 / 835.9 measured — the hyperbola step
   * is exact. What the patched conic of {@link #lunarArrivalExcessVelocity} leaves is 820.8 m/s at
   * 100 km against a measured 819.6 to 835.9: 1.8 % under the worst case, absorbed five times over
   * by {@link #SAFETY_MARGIN}.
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
   * dry bus alone, with the standard margin: by end of life its nominal load is spent, and one that
   * is not only adds to what the burn may draw on.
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
   * figure {@link #apogeeBurnLoad} fills its tank from, and the margin the real burn takes over it.
   * Exposed so a mission can be refused on it.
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
