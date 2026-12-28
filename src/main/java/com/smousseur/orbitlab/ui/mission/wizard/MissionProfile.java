package com.smousseur.orbitlab.ui.mission.wizard;

import com.smousseur.orbitlab.simulation.mission.MissionType;
import com.smousseur.orbitlab.simulation.mission.operation.GEOMission;
import com.smousseur.orbitlab.simulation.mission.operation.LaunchPlane;
import com.smousseur.orbitlab.simulation.mission.operation.MissionComposer;
import com.smousseur.orbitlab.simulation.mission.operation.MissionSpec;
import com.smousseur.orbitlab.simulation.mission.vehicle.PropellantBudget;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.PayloadModel;
import java.util.Arrays;
import java.util.List;
import org.hipparchus.util.FastMath;

/**
 * A card on the wizard's first step: one target orbit family, with the parameter bounds and the
 * inclination behaviour that go with it.
 *
 * <p><b>A profile is not a {@link MissionType}.</b> Four of the six profiles map onto the very same
 * type, and onto the very same {@code MissionSpec.EarthOrbit}: a polar orbit is that record with
 * {@code i = 90°}, a sun-synchronous one is it with an inclination derived from the altitude, and a
 * MEO is it with an apogee past the ceiling {@code MissionComposer} routes on. Giving each of them
 * a {@code MissionType} would force the spec to carry its type alongside {@code targetInclination}
 * — a redundant component, of which {@code EarthOrbit(POLAR, i = 28°)} would be a representable and
 * meaningless value. That is the inconsistency spec {@code 01} §3.2 refuses for {@code
 * targetEccentricity}, and the reason profiles live in the UI.
 *
 * <p><b>Deliberately free of Lemur.</b> It carries an icon <em>path</em> and plain numbers, never a
 * widget, so the mapping between a spec and its card is unit-testable where a wizard step is not.
 */
public enum MissionProfile {

  /**
   * The historical target: any low orbit, plane left to whatever a due-east launch reaches for
   * free. Its inclination default is therefore not a constant but the site's latitude, and stays on
   * {@link InclinationMode#AUTO} until the user overrides it.
   */
  LEO(
      MissionType.LEO,
      MissionDomain.EARTH,
      "LEO",
      "Low Earth Orbit",
      "160 - 2 000 km",
      "interface/wizard/icon-mission-leo.png",
      new AltitudeRange(200, 2_000, 550),
      false,
      InclinationMode.AUTO,
      Double.NaN,
      Availability.AVAILABLE),

  /** A low orbit crossing both poles, which is a {@link #LEO} whose inclination is asked for. */
  POLAR(
      MissionType.LEO,
      MissionDomain.EARTH,
      "POLAR",
      "Polar Orbit",
      "i = 90 deg",
      "interface/wizard/icon-mission-polar.png",
      new AltitudeRange(200, 2_000, 550),
      false,
      InclinationMode.EXPLICIT,
      90.0,
      Availability.AVAILABLE),

  /**
   * A circular orbit whose nodal precession keeps pace with the Sun. The one profile whose
   * inclination is <b>not</b> a choice: it follows from the altitude, and the field shows it rather
   * than accepting it.
   */
  SSO(
      MissionType.LEO,
      MissionDomain.EARTH,
      "SSO",
      "Sun-Synchronous",
      "600 - 800 km",
      "interface/wizard/icon-mission-sso.png",
      new AltitudeRange(600, 800, 700),
      true,
      InclinationMode.DERIVED,
      Double.NaN,
      Availability.AVAILABLE),

  /**
   * A medium Earth orbit — the Galileo/GPS band. Past {@code MissionComposer}'s direct-chain
   * ceiling, so it is flown through a parking orbit and refused outright with a payload that cannot
   * fly the apogee burn itself.
   */
  MEO(
      MissionType.LEO,
      MissionDomain.EARTH,
      "MEO",
      "Medium Earth Orbit",
      "20 200 km",
      "interface/wizard/icon-mission-meo.png",
      new AltitudeRange(2_000, 35_000, 20_200),
      true,
      InclinationMode.EXPLICIT,
      55.0,
      Availability.CONSTRAINED),

  /**
   * The geostationary belt, and the only profile backed by {@link MissionType#GEO}. Its altitudes
   * are those of the parking orbit, the target being given.
   */
  GEO(
      MissionType.GEO,
      MissionDomain.EARTH,
      "GEO",
      "Geostationary Orbit",
      "35 786 km",
      "interface/wizard/icon-mission-geo.png",
      new AltitudeRange(200, 2_000, 400),
      false,
      InclinationMode.NONE,
      Double.NaN,
      Availability.AVAILABLE),

  /**
   * A flyby of the Moon: ascent, parking orbit, translunar injection, and a pass at the perilune
   * asked for. The one card aimed at another body — and the one whose launch date is not free,
   * hence {@link Availability#WINDOWED}.
   *
   * <p>Named {@code LUNAR} and not {@code LUNAR_FLYBY} because {@code
   * StepParameters.defaultMissionName} composes {@code %s-%03d} on the constant: the proposed name
   * is {@code LUNAR-001}.
   */
  LUNAR(
      MissionType.LUNAR_FLYBY,
      MissionDomain.LUNAR,
      "LUNAR",
      "Lunar Flyby",
      "perilune 100 km",
      "interface/wizard/icon-mission-lunar.png",
      // The perilune band, in kilometres. The floor of 50 km holds the ±10 km merit band of
      // LunarFlybyMission.PERILUNE_TOLERANCE clear of the surface; the ceiling of 500 km is still a
      // flyby. Neither bound is measured — what the geometry refuses depends on the epoch as much
      // as on the value asked for.
      new AltitudeRange(50, 500, 100),
      false,
      InclinationMode.NONE,
      Double.NaN,
      Availability.WINDOWED),

  /**
   * A circular orbit around the Moon: the flyby's chain, with the launcher's top stage dropped
   * after the injection and the insertion burnt by the payload itself (MIS-5 / L7).
   *
   * <p><b>The band is inherited, not chosen.</b> {@code Payloads.LUNAR_ORBITER} was sized against
   * it in L3: its 800 kg of capacity cover "the 664 kg the insertion costs at the floor of the
   * altitude band", and its 5 500 N keep the burn at 5.08 % of a revolution at 50 km. Moving the
   * floor down would invalidate a catalogue entry rather than widen a slider.
   *
   * <p>{@link Availability#WINDOWED} for its neighbour's reason — the geometry of the encounter,
   * not the catalogue. The inclination is <em>undergone</em>, so there is no plane to ask for, and
   * {@code isCircular()} is true of the orbit while being read by nobody: both are inert on a
   * profile whose panel is its own.
   */
  LUNAR_ORBIT(
      MissionType.LUNAR_ORBIT,
      MissionDomain.LUNAR,
      "LUNAR ORBIT",
      "Circular Lunar Orbit",
      "50 - 500 km",
      "interface/wizard/icon-mission-lunar-orbit.png",
      new AltitudeRange(50, 500, 100),
      true,
      InclinationMode.NONE,
      Double.NaN,
      Availability.WINDOWED);

  /** What the card's badge says about flying this profile. */
  public enum Availability {
    /** Any launcher and payload of the catalog can be offered. */
    AVAILABLE,

    /**
     * The catalog constrains it. Only the MEO: past the ascent's reach, it needs a payload whose
     * kick motor flies the apogee burn, and {@code MissionComposer} refuses the rest by name.
     */
    CONSTRAINED,

    /**
     * The launch date is not free: the mission has to leave inside a window, and the wizard's
     * planning step is where it is picked.
     *
     * <p><b>Not {@link #CONSTRAINED}</b>, whose motive is the catalog and whose wording is the
     * MEO's. Nothing in the catalog constrains a lunar mission — both launchers fly the injection
     * with margin — and no site is refused either, the cost of launching outside the window being
     * priced rather than declared. What binds is the geometry of the encounter.
     */
    WINDOWED
  }

  /** How the parameters panel treats the inclination of a profile. */
  public enum InclinationMode {
    /**
     * Editable, and derived from the launch site until it is edited. While it holds, the wizard
     * publishes <b>no</b> inclination key at all, which is what keeps a due-east mission
     * bit-identical to its pre-P2 self.
     */
    AUTO,

    /** Editable, starting from the profile's own default, and always published. */
    EXPLICIT,

    /** Read-only: computed from the altitude by {@link LaunchPlane#sunSynchronous(double)}. */
    DERIVED,

    /**
     * No inclination field — the profile's own panel owns its parameters. GEO, whose belt is
     * equatorial by definition, and LUNAR, which flies {@code i = φ} with no branch to choose.
     */
    NONE
  }

  /**
   * The altitude band a profile offers, in kilometers.
   *
   * @param minKm the lowest altitude the sliders accept
   * @param maxKm the highest altitude the sliders accept
   * @param defaultKm the altitude a fresh mission starts on
   */
  public record AltitudeRange(double minKm, double maxKm, double defaultKm) {}

  /**
   * How close an inclination must sit to 90° to read as a polar target rather than an ordinary one.
   * Sized well above the ~3° ascent residual is <em>not</em> the question here — this reads a
   * <em>requested</em> inclination back off a spec, not an achieved one, so it only has to absorb
   * the rounding of a form field.
   */
  private static final double POLAR_TOLERANCE_DEG = 0.05;

  /**
   * How close an inclination must sit to the one the {@link #SSO} card publishes for its altitude.
   * Only the rounding of a conversion to radians and back: that card shows its inclination without
   * letting it be typed, so any other value would be replaced by the card's own.
   */
  private static final double SSO_TOLERANCE_DEG = 1e-9;

  private final MissionType missionType;
  private final MissionDomain domain;
  private final String title;
  private final String subtitle;
  private final String value;
  private final String iconPath;
  private final AltitudeRange altitudes;
  private final boolean circular;
  private final InclinationMode inclinationMode;
  private final double defaultInclinationDeg;
  private final Availability availability;

  MissionProfile(
      MissionType missionType,
      MissionDomain domain,
      String title,
      String subtitle,
      String value,
      String iconPath,
      AltitudeRange altitudes,
      boolean circular,
      InclinationMode inclinationMode,
      double defaultInclinationDeg,
      Availability availability) {
    this.availability = availability;
    this.missionType = missionType;
    this.domain = domain;
    this.title = title;
    this.subtitle = subtitle;
    this.value = value;
    this.iconPath = iconPath;
    this.altitudes = altitudes;
    this.circular = circular;
    this.inclinationMode = inclinationMode;
    this.defaultInclinationDeg = defaultInclinationDeg;
  }

  /**
   * @return the mission type this profile is flown as
   */
  public MissionType missionType() {
    return missionType;
  }

  /**
   * Where this profile flies, which is the tab of the first step that holds its card.
   *
   * <p>A constructor argument and not a derivation from {@link #missionType()}: a card that omitted
   * it would not compile, which is how {@code L7} is prevented from adding a seventh card without
   * saying which tab it belongs to.
   *
   * @return the domain whose tab shows this card
   */
  public MissionDomain domain() {
    return domain;
  }

  /**
   * @return the card title
   */
  public String title() {
    return title;
  }

  /**
   * @return the card subtitle
   */
  public String subtitle() {
    return subtitle;
  }

  /**
   * @return the card's value line
   */
  public String value() {
    return value;
  }

  /**
   * @return the classpath location of the card icon
   */
  public String iconPath() {
    return iconPath;
  }

  /**
   * @return the altitude band the parameters panel offers
   */
  public AltitudeRange altitudes() {
    return altitudes;
  }

  /**
   * Whether the target is circular by construction, in which case the panel shows a single altitude
   * slider instead of a perigee/apogee pair.
   *
   * @return {@code true} when perigee and apogee are one and the same value
   */
  public boolean isCircular() {
    return circular;
  }

  /**
   * @return how this profile's inclination is obtained
   */
  public InclinationMode inclinationMode() {
    return inclinationMode;
  }

  /**
   * @return what the card's badge reports about flying this profile
   */
  public Availability availability() {
    return availability;
  }

  /**
   * Whether a payload made for this profile's {@link #missionType()} is also strong enough for the
   * orbit the card opens on.
   *
   * <p>The type cannot answer: a {@link #MEO} is flown as {@link MissionType#LEO}, and only the
   * altitude tells that its payload has an apogee burn to fly. The launch site is left out, so that
   * the payloads of a card are the same from everywhere.
   *
   * @param payload a payload the mission type accepts, at the default mass of its model
   * @return {@code true} when the payload carries whatever burn the orbit leaves it
   */
  public boolean isFlownBy(PayloadModel payload) {
    double altitude = altitudes.defaultKm() * 1_000.0;
    return switch (missionType) {
      case LEO ->
          !MissionComposer.needsParkingOrbit(altitude)
              || MissionComposer.carriesApogeeBurn(
                  payload, MissionComposer.parkingAltitudeFor(altitude), altitude);
      case GEO -> MissionComposer.carriesApogeeBurn(payload, altitude, GEOMission.GEO_ALTITUDE);
      case LUNAR_FLYBY, LUNAR_ORBIT -> true;
    };
  }

  /**
   * Whether the wizard's launcher step offers the deorbit toggle for this profile.
   *
   * <p>Derived from the same predicates {@code MissionComposer} and {@code PropellantBudget}
   * themselves route on, rather than listed by name: a target the composer would send through the
   * parking chain, or one past the reentry regime's boundary, is refused by the composer outright,
   * so the toggle is never offered on it in the first place. A payload-dependent refusal — a
   * payload with no nominal load of its own, such as {@code GEO_SAT} flown in LEO, which never
   * drops the upper stage — is still caught by the composer at the launcher step, once the payload
   * is known.
   *
   * <p>The type check runs first, and not the altitude band: it is not only {@link #GEO}'s band
   * (200-2 000 km, its <em>parking</em> altitude rather than its target orbit) that would pass both
   * predicates on its numbers alone — {@link #LUNAR}'s and {@link #LUNAR_ORBIT}'s (50-500 km) would
   * too. The real reason is {@code MissionComposer}'s own first refusal: only an Earth-orbit
   * (LEO-type) spec composes into a chain that can carry a disposal tail at all — a GEO or lunar
   * chain carries none, whatever its altitude.
   *
   * @return {@code true} when this profile's whole altitude band flies direct and reenters
   */
  public boolean offersDeorbit() {
    if (missionType != MissionType.LEO) {
      return false;
    }
    double bandCeilingMeters = altitudes.maxKm() * 1_000.0;
    return !MissionComposer.needsParkingOrbit(bandCeilingMeters)
        && PropellantBudget.isReentryRegime(bandCeilingMeters);
  }

  /**
   * The inclination a fresh mission on this profile starts at, in degrees.
   *
   * @param launchLatitudeDeg the latitude of the currently selected launch site
   * @param altitudeMeters the currently targeted circular altitude, for {@link
   *     InclinationMode#DERIVED}
   * @return the starting inclination in degrees
   */
  public double initialInclinationDeg(double launchLatitudeDeg, double altitudeMeters) {
    return switch (inclinationMode) {
      // The site's free plane: what a due-east launch reaches, and what every mission flew
      // before MIS-7.
      case AUTO, NONE -> FastMath.abs(launchLatitudeDeg);
      case EXPLICIT -> defaultInclinationDeg;
      case DERIVED ->
          FastMath.toDegrees(LaunchPlane.sunSynchronous(altitudeMeters).targetInclination());
    };
  }

  /**
   * @return the profiles backed by {@code MissionSpec.EarthOrbit}, in card order
   */
  public static List<MissionProfile> earthOrbitProfiles() {
    // On what the name says, and not on an exclusion by name: a sixth constant slipping through a
    // "!= GEO" filter would be handed an EarthOrbitDynamicParameters — a perigee/apogee panel for a
    // lunar flyby.
    return Arrays.stream(values())
        .filter(profile -> profile.missionType() == MissionType.LEO)
        .toList();
  }

  /**
   * Recovers the profile a mission was created on, so reopening the wizard lights the right card
   *
   * <p><b>Derived rather than stored.</b> A spec component carrying the profile could contradict
   * the inclination beside it; this cannot.
   *
   * <p>The worst this can do is answer {@link #LEO} where {@link #SSO} was meant, on a mission
   * whose altitude has been edited away from the band. The inclination is then shown as a free
   * value — which is what it has become — so nothing is lost but the card's label.
   *
   * @param spec the spec to classify
   * @return the profile whose card the wizard should show as selected
   */
  public static MissionProfile of(MissionSpec spec) {
    // A switch over the sealed hierarchy, and not an instanceof with a fallback: that fallback
    // answered GEO for a lunar spec, and the verdict only held because WizardPrefill threw before
    // reaching it. It is the compiler that must point here at the fourth spec type.
    return switch (spec) {
      case MissionSpec.Geo ignored -> GEO;
      case MissionSpec.Lunar ignored -> LUNAR;
      case MissionSpec.LunarOrbit ignored -> LUNAR_ORBIT;
      case MissionSpec.EarthOrbit earthOrbit -> ofEarthOrbit(earthOrbit);
    };
  }

  /**
   * The card a wizard opened without prefilled values starts on, given the type the context last
   * selected.
   *
   * <p>Replaces a {@code == GEO ? GEO : LEO} ternary that answered {@link #LEO} for a lunar type —
   * harmless while the cards were one grid, and no longer so now that the answer also decides which
   * tab opens. Four profiles share {@link MissionType#LEO}, and the one this returns for it is the
   * historical default rather than a preset.
   *
   * @param type the mission type the context currently selects
   * @return the profile whose card the wizard should open on
   */
  public static MissionProfile defaultFor(MissionType type) {
    return switch (type) {
      case LEO -> LEO;
      case GEO -> GEO;
      case LUNAR_FLYBY -> LUNAR;
      case LUNAR_ORBIT -> LUNAR_ORBIT;
    };
  }

  /**
   * Which of the four Earth-orbit cards a target belongs to.
   *
   * <p>The ordering matters: the apogee ceiling is checked first because it is the one condition
   * {@code MissionComposer} itself routes on, and a MEO at 55° would otherwise be read as an
   * ordinary low orbit.
   */
  private static MissionProfile ofEarthOrbit(MissionSpec.EarthOrbit earthOrbit) {
    if (MissionComposer.needsParkingOrbit(earthOrbit.apogeeAltitude())) {
      return MEO;
    }
    double inclinationDeg = FastMath.toDegrees(earthOrbit.targetInclination());
    if (isSunSynchronous(earthOrbit, inclinationDeg)) {
      return SSO;
    }
    if (FastMath.abs(inclinationDeg - 90.0) < POLAR_TOLERANCE_DEG) {
      return POLAR;
    }
    return LEO;
  }

  /**
   * Whether a target is one the {@link #SSO} card would give back unchanged: a circular orbit, at
   * an altitude its slider reaches, on the inclination it publishes there. Elliptic targets are
   * excluded outright: the derived inclination is a function of a circular altitude, so comparing
   * it against an ellipse would be comparing against a number the panel could not have produced.
   */
  private static boolean isSunSynchronous(MissionSpec.EarthOrbit spec, double inclinationDeg) {
    double altitude = spec.apogeeAltitude();
    if (FastMath.abs(altitude - spec.perigeeAltitude()) > 1.0
        || altitude < SSO.altitudes.minKm() * 1_000.0
        || altitude > SSO.altitudes.maxKm() * 1_000.0) {
      return false;
    }
    double published =
        Double.parseDouble(
            FormNumbers.proposedDegrees(SSO.initialInclinationDeg(spec.latitude(), altitude)));
    return FastMath.abs(inclinationDeg - published) < SSO_TOLERANCE_DEG;
  }
}
