package com.smousseur.orbitlab.simulation.mission.operation;

import com.smousseur.orbitlab.core.OrbitlabException;
import com.smousseur.orbitlab.simulation.flight.AtmosphereModel;
import com.smousseur.orbitlab.simulation.mission.Mission;
import com.smousseur.orbitlab.simulation.mission.MissionHorizon;
import com.smousseur.orbitlab.simulation.mission.MissionType;
import com.smousseur.orbitlab.simulation.mission.OptimizationType;
import com.smousseur.orbitlab.simulation.mission.disposal.DeorbitTail;
import com.smousseur.orbitlab.simulation.mission.vehicle.LaunchConfiguration;
import com.smousseur.orbitlab.simulation.mission.vehicle.PropellantBudget;
import com.smousseur.orbitlab.simulation.mission.vehicle.Spacecraft;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Launchers;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Payloads;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.LauncherModel;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.PayloadModel;
import java.util.Map;
import java.util.Optional;

/**
 * Builds missions from the wizard's raw form values. Extracted from the wizard AppState so the
 * construction logic stays testable and out of the JME state. The map keys mirror the {@code
 * ui.mission.wizard.FormField} keys without depending on the UI layer.
 */
public final class MissionFactory {

  /**
   * The atmosphere every mission created here flies against unless a saved value overrides it — the
   * "on by default" of PHY-2 / L5. It lives at this single production origin rather than in the
   * {@code MissionSpec} constructors so a spec assembled by hand (tests, fixtures) still defaults
   * to {@link AtmosphereModel#NONE}: the flip touches what a user creates, not what a test asserts.
   * Workspace restore reads it back to the value the file saved through {@link
   * MissionSpec#withAtmosphere(AtmosphereModel)}.
   */
  private static final AtmosphereModel DEFAULT_ATMOSPHERE = AtmosphereModel.NRLMSISE;

  /**
   * Key of the inclination, in degrees, of the plane a lunar launch window chose. Written by the
   * window when due east has no date, never by a form; absent means due east.
   */
  public static final String LUNAR_PLANE_INCLINATION = "LUNAR_PLANE_INCLINATION";

  /** Key of the {@link NodeBranch} name of that plane, present exactly when its inclination is. */
  public static final String LUNAR_PLANE_BRANCH = "LUNAR_PLANE_BRANCH";

  private MissionFactory() {}

  /**
   * Builds a mission from the wizard values in the default {@link OptimizationType#FAST} mode
   * (analytic profile). Equivalent to {@code MissionComposer.compose(specFromWizardValues(values,
   * type), OptimizationType.FAST)}.
   *
   * @param values the raw wizard values
   * @param type the selected mission type
   * @return the mission to schedule
   * @throws IllegalArgumentException if a catalog id is unknown or a required value is missing
   */
  public static Mission fromWizardValues(Map<String, Object> values, MissionType type) {
    return fromWizardValues(values, type, OptimizationType.FAST);
  }

  /**
   * Builds a mission from the wizard values in the given optimization mode. The spec (targets,
   * vehicle, site) is resolved once from the wizard values, then {@link MissionComposer} picks the
   * stage composition matching the mode.
   *
   * @param values the raw wizard values
   * @param type the selected mission type
   * @param mode the optimization mode driving the stage composition
   * @return the mission to schedule
   * @throws IllegalArgumentException if a catalog id is unknown or a required value is missing
   */
  public static Mission fromWizardValues(
      Map<String, Object> values, MissionType type, OptimizationType mode) {
    return MissionComposer.compose(specFromWizardValues(values, type), mode);
  }

  /**
   * Resolves the immutable {@link MissionSpec} from the wizard values: launcher and payload
   * resolved from the catalogs, the payload instantiated with the mass entered by the user and the
   * propellant its own burns need. <b>The launcher always leaves full.</b> Carries no stage
   * decomposition — that is {@link MissionComposer}'s job.
   *
   * @param values the raw wizard values
   * @param type the selected mission type
   * @return the resolved mission spec
   * @throws IllegalArgumentException if a catalog id is unknown or a required value is missing
   */
  public static MissionSpec specFromWizardValues(Map<String, Object> values, MissionType type) {
    String name = String.valueOf(values.get("MISSION_NAME"));
    // Descriptive only, and optional: the wizard always supplies it, but any caller assembling
    // values by hand may omit it, in which case the spec stays unnamed rather than carrying "null".
    String siteName = stringValueOrNull(values, "LAUNCH_SITE_NAME");
    double latitude = doubleValue(values, "LAUNCH_SITE_LAT");
    double longitude = doubleValue(values, "LAUNCH_SITE_LONG");
    double altitude = doubleValue(values, "LAUNCH_SITE_ALT");

    // Absent means "auto": the wizard omits the key while the user leaves the derived default in
    // place, so an unedited (or reopened) mission gets MissionHorizon.defaultFor(type) rather than
    // a frozen number.
    MissionHorizon horizon = horizonOrNull(values);

    LauncherModel launcher = Launchers.byId(String.valueOf(values.get("LAUNCHER_TYPE")));
    PayloadModel payloadModel = Payloads.byId(String.valueOf(values.get("PAYLOAD_TYPE")));
    double payloadMass = doubleValue(values, "PAYLOAD_MASS");
    if (payloadMass <= 0) {
      payloadMass = payloadModel.defaultDryMass();
    }

    MissionSpec spec =
        switch (type) {
          case LEO -> {
            double perigeeKm = doubleValue(values, "LEO_PERIGEE_ALT");
            double apogeeKm = doubleValue(values, "LEO_APOGEE_ALT");
            double perigeeAlt = Math.min(perigeeKm, apogeeKm) * 1000.0;
            double apogeeAlt = Math.max(perigeeKm, apogeeKm) * 1000.0;
            LaunchPlane plane = launchPlane(values, latitude);
            // Perigee sizing over-estimates the ideal impulsive apogee burn by 2-7% (74.0 vs 72.6
            // m/s at 300x800 km, 45.0 vs 42.0 at 200x1900); apogee sizing would over-size it 3-11x
            // (208 vs 72.6, 451 vs 42.0).
            double disposalReserve =
                deorbitRequested(values)
                    ? PropellantBudget.disposalReserveFor(
                        payloadModel,
                        payloadMass,
                        perigeeAlt,
                        DeorbitTail.REENTRY_PERIGEE_ALTITUDE_M)
                    : 0.0;
            // The payload's load has to agree with the chain MissionComposer will pick: a target
            // beyond the ascent's reach is flown through a parking orbit, and the payload
            // circularizes at apogee.
            double payloadLoad =
                MissionComposer.needsParkingOrbit(apogeeAlt)
                    ? highOrbitLoad(payloadModel, payloadMass, perigeeAlt, apogeeAlt)
                    : PropellantBudget.declaredLoad(payloadModel, payloadMass);
            // The reserve stays on the payload even when that chain is a parking one, which
            // MissionComposer refuses: dropping it here would lose the wizard's intent silently.
            Spacecraft payload =
                payloadModel.toSpacecraft(payloadMass, payloadLoad, disposalReserve);
            yield new MissionSpec.EarthOrbit(
                name,
                fullLauncher(launcher, payload, payloadModel),
                perigeeAlt,
                apogeeAlt,
                plane.targetInclination(),
                plane.nodeBranch(),
                targetRaanOrNull(values),
                siteName,
                latitude,
                longitude,
                altitude,
                horizon);
          }
          case GEO -> {
            double parkingAlt = doubleValue(values, "GTO_PARKING_ALT") * 1000.0;
            double apogeeLoad =
                PropellantBudget.apogeeBurnLoad(
                    payloadModel, payloadMass, parkingAlt, GEOMission.GEO_ALTITUDE, latitude);
            Spacecraft payload = payloadModel.toSpacecraft(payloadMass, apogeeLoad);
            Optional<String> refusal =
                MissionComposer.apogeeBurnRefusal(
                    payloadModel.id(), payload, parkingAlt, GEOMission.GEO_ALTITUDE, latitude);
            if (refusal.isPresent()) {
              throw new IllegalArgumentException(refusal.get());
            }
            yield new MissionSpec.Geo(
                name,
                fullLauncher(launcher, payload, payloadModel),
                parkingAlt,
                GEOMission.GEO_ALTITUDE,
                0.0,
                siteName,
                latitude,
                longitude,
                altitude,
                horizon);
          }
          // MIS-4 / L5 §6.2. The parking altitude is not a wizard field: it comes from the
          // mission's
          // own constant, the single source the window, the chain and the budget have to agree on.
          case LUNAR_FLYBY -> {
            double periluneAlt = doubleValue(values, "LUNAR_PERILUNE_ALT") * 1000.0;
            double parkingAlt = LunarFlybyMission.DEFAULT_PARKING_ALTITUDE;
            // Inert by construction: LUNAR_FLYBY does not require payload propulsion, and the
            // translunar injection is the launcher's last burn — nothing is handed over afterwards.
            Spacecraft payload = payloadModel.toSpacecraft(payloadMass, 0.0);
            yield new MissionSpec.Lunar(
                name,
                fullLauncher(launcher, payload, payloadModel),
                parkingAlt,
                periluneAlt,
                siteName,
                latitude,
                longitude,
                altitude,
                horizon,
                null,
                lunarPlaneOrNull(values, latitude));
          }
          // MIS-5 / L7 §4. The parking altitude is the mission's own constant, as the flyby's is.
          case LUNAR_ORBIT -> {
            double orbitAlt = doubleValue(values, "LUNAR_ORBIT_ALT") * 1000.0;
            double parkingAlt = LunarOrbitMission.DEFAULT_PARKING_ALTITUDE;
            // No propulsion check here: the budget performs its own, and words the refusal with the
            // kilos, the delta-V and the tank capacity, which is what the wizard shows the user.
            double insertionLoad =
                PropellantBudget.lunarInsertionLoad(
                    payloadModel, payloadMass, parkingAlt, orbitAlt);
            Spacecraft payload = payloadModel.toSpacecraft(payloadMass, insertionLoad);
            yield new MissionSpec.LunarOrbit(
                name,
                fullLauncher(launcher, payload, payloadModel),
                parkingAlt,
                orbitAlt,
                siteName,
                latitude,
                longitude,
                altitude,
                horizon,
                null,
                lunarPlaneOrNull(values, latitude));
          }
        };
    // The atmosphere is not a wizard field, so the default is applied here — the single production
    // origin — rather than in each yield above or in the MissionSpec constructors.
    return spec.withAtmosphere(DEFAULT_ATMOSPHERE);
  }

  /**
   * The propellant of a payload that circularizes at the apogee of its transfer.
   *
   * <p>The plane change charged there is <b>zero</b>, unlike a GEO mission's: the ascent is steered
   * into the target plane, so what reaches apogee is already in it, give or take the residual the
   * plane trim cleans up. Charging the launch latitude would size the kick motor for a burn the
   * mission does not make.
   */
  private static double highOrbitLoad(
      PayloadModel payloadModel, double payloadMass, double perigeeAlt, double apogeeAlt) {
    return PropellantBudget.apogeeBurnLoad(
        payloadModel, payloadMass, MissionComposer.parkingAltitudeFor(perigeeAlt), apogeeAlt, 0.0);
  }

  private static LaunchConfiguration fullLauncher(
      LauncherModel launcher, Spacecraft payload, PayloadModel payloadModel) {
    return new LaunchConfiguration(launcher, launcher.fullLoads(), payload, payloadModel.id());
  }

  /**
   * Resolves the plane the ascent is asked to reach.
   *
   * <p><b>An absent key is not a missing value, it is the due-east answer.</b> The wizard omits
   * {@code TARGET_INCLINATION} while the inclination is still the one the site gives for free, and
   * this method then derives the plane from the latitude in double — not from the rounded degrees a
   * form field would have carried. Those two differ by thousandths of a degree, which is far too
   * little to change the plane, and quite enough to move the azimuth. Every caller assembling
   * values by hand, and every test written before P2, lands in this branch and keeps its trajectory
   * bit-for-bit.
   *
   * <p><b>An unusable value is refused, never clamped</b>: a mission that quietly flies a plane
   * other than the one asked for is the defect MIS-7 exists to remove.
   *
   * @param values the raw wizard values
   * @param latitude the launch site latitude in degrees
   * @return the target plane
   * @throws OrbitlabException if the inclination is unreadable, or unreachable from the site
   */
  private static LaunchPlane launchPlane(Map<String, Object> values, double latitude) {
    Object raw = values.get("TARGET_INCLINATION");
    if (raw == null || raw.toString().isBlank()) {
      return LaunchPlane.dueEast(latitude);
    }
    double inclinationDeg;
    try {
      inclinationDeg = Double.parseDouble(raw.toString().trim());
    } catch (NumberFormatException e) {
      throw new OrbitlabException("Target inclination is not a number: " + raw, e);
    }
    return LaunchPlane.ofDegrees(inclinationDeg).requireReachableFrom(latitude);
  }

  /**
   * Reads the plane a lunar launch window chose, when it chose one.
   *
   * <p><b>Derived values, not wizard fields</b>, like {@code MISSION_PROFILE}: no form offers them.
   * The lunar window writes them when due east has no date and it picks the plane containing the
   * Moon instead; the prefill and the workspace file carry them back. Their absence is the due-east
   * answer, exactly as an absent {@code TARGET_INCLINATION} is.
   *
   * <p><b>A half plane is refused</b>, as an unreadable inclination is: an inclination without its
   * branch is two different azimuths, and picking one would fly a plane nobody chose.
   *
   * @param values the raw wizard values
   * @param latitude the launch site latitude in degrees
   * @return the chosen plane, or {@code null} for due east
   * @throws OrbitlabException if the inclination or the branch is unreadable or missing, or the
   *     plane unreachable from the site
   */
  private static LaunchPlane lunarPlaneOrNull(Map<String, Object> values, double latitude) {
    Object rawInclination = values.get(LUNAR_PLANE_INCLINATION);
    if (rawInclination == null || rawInclination.toString().isBlank()) {
      return null;
    }
    double inclinationDeg;
    try {
      inclinationDeg = Double.parseDouble(rawInclination.toString().trim());
    } catch (NumberFormatException e) {
      throw new OrbitlabException("Lunar plane inclination is not a number: " + rawInclination, e);
    }
    Object rawBranch = values.get(LUNAR_PLANE_BRANCH);
    NodeBranch branch;
    try {
      branch = NodeBranch.valueOf(String.valueOf(rawBranch).trim());
    } catch (IllegalArgumentException e) {
      throw new OrbitlabException("Lunar plane branch is not a node branch: " + rawBranch, e);
    }
    return LaunchPlane.ofDegrees(inclinationDeg, branch).requireReachableFrom(latitude);
  }

  /**
   * Reads the optional target node.
   *
   * <p>Absent means the mission waits for no plane, which is the common case and not a defect: an
   * inclination is reached at every instant of the day, so only a mission meeting something that
   * already exists has a window to sit through (MIS-2).
   *
   * <p>A malformed entry is refused rather than degraded to "no target". The horizon may fall back
   * on its derived default because a duration is a preference; a node that could not be read is an
   * intention that would be silently dropped, and the mission would launch at the typed date as if
   * nothing had been asked for.
   *
   * @param values the raw wizard values
   * @return the target RAAN in degrees, or {@code null} when none was asked for
   * @throws OrbitlabException if the key is present but not a number
   */
  private static Double targetRaanOrNull(Map<String, Object> values) {
    Object raw = values.get("TARGET_RAAN");
    if (raw == null || raw.toString().isBlank()) {
      return null;
    }
    try {
      return Double.parseDouble(raw.toString().trim());
    } catch (NumberFormatException e) {
      throw new OrbitlabException("Target RAAN is not a number: " + raw, e);
    }
  }

  /**
   * Reads the optional mission-duration override. Returns {@code null} — which the spec records
   * normalise into {@link MissionHorizon#defaultFor(MissionType)} — when the key is absent, blank
   * or unusable, so a malformed value degrades to the derived default instead of failing the whole
   * mission creation.
   *
   * @param values the raw wizard values
   * @return the overridden horizon, or {@code null} to take the derived default
   */
  private static MissionHorizon horizonOrNull(Map<String, Object> values) {
    Object raw = values.get("MISSION_HORIZON_DAYS");
    if (raw == null || raw.toString().isBlank()) {
      return null;
    }
    try {
      double days = Double.parseDouble(raw.toString().trim());
      return days > 0.0
          ? new MissionHorizon.FixedDuration(days * MissionHorizon.SECONDS_PER_DAY)
          : null;
    } catch (IllegalArgumentException e) {
      // Covers both the parse failure and a FixedDuration rejecting a non-finite value.
      return null;
    }
  }

  /**
   * Reads the optional deorbit toggle: a tolerant reading, like {@link #horizonOrNull}'s, not a
   * refusal like {@link #targetRaanOrNull}'s. {@code Boolean.parseBoolean} reads a {@link Boolean}
   * — what every producer, the wizard and the workspace mapper alike, hands over — or its text
   * form, trimmed so a value a caller assembled by hand is not rejected on whitespace alone, and
   * treats anything but a true value as no deorbit: a missing key, {@code Boolean.FALSE} and
   * unrecognised text all read the same.
   *
   * @param values the raw wizard values
   * @return {@code true} when the mission asks to deorbit its payload at end of mission
   */
  private static boolean deorbitRequested(Map<String, Object> values) {
    return Boolean.parseBoolean(String.valueOf(values.get("DEORBIT")).trim());
  }

  private static String stringValueOrNull(Map<String, Object> values, String key) {
    Object raw = values.get(key);
    return raw == null ? null : raw.toString();
  }

  private static double doubleValue(Map<String, Object> values, String key) {
    Object raw = values.get(key);
    if (raw == null) {
      throw new IllegalArgumentException("Missing wizard value: " + key);
    }
    return Double.parseDouble(raw.toString());
  }
}
