package com.smousseur.orbitlab.simulation.mission.operation;

import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.simulation.mission.MissionStage;
import com.smousseur.orbitlab.simulation.mission.disposal.DeorbitTail;
import com.smousseur.orbitlab.simulation.mission.objective.MissionObjective;
import com.smousseur.orbitlab.simulation.mission.objective.OrbitInsertionObjective;
import com.smousseur.orbitlab.simulation.mission.stage.AnalyticHohmannTransferStage;
import com.smousseur.orbitlab.simulation.mission.stage.AnalyticPlaneTrimAtNodeStage;
import com.smousseur.orbitlab.simulation.mission.stage.AnalyticTrimBurnStage;
import com.smousseur.orbitlab.simulation.mission.stage.CoastingStage;
import com.smousseur.orbitlab.simulation.mission.stage.StageNames;
import com.smousseur.orbitlab.simulation.mission.stage.StageSeparationStage;
import com.smousseur.orbitlab.simulation.mission.stage.TransfertManeuverStage;
import com.smousseur.orbitlab.simulation.mission.stage.TransfertTwoManeuverStage;
import com.smousseur.orbitlab.simulation.mission.stage.ascent.AscentSequence;
import com.smousseur.orbitlab.simulation.mission.stage.ascent.UpperStageInsertion;
import com.smousseur.orbitlab.simulation.mission.stage.ascent.VerticalAscentStage;
import com.smousseur.orbitlab.simulation.mission.vehicle.LaunchConfiguration;
import com.smousseur.orbitlab.simulation.mission.vehicle.Spacecraft;
import com.smousseur.orbitlab.simulation.mission.vehicle.Vehicle;
import com.smousseur.orbitlab.simulation.mission.vehicle.VehicleStack;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Launchers;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.AscentProfile;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.stage.StageRole;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.hipparchus.util.FastMath;

/**
 * Concrete Earth-orbit insertion mission: vertical ascent → gravity turn (S1) → S1 separation →
 * gravity turn (S2) → transfer → trim → coasting. The target plane is whatever {@link LaunchPlane}
 * asks for — the site's free due-east plane, or a polar, sun-synchronous or otherwise inclined one.
 *
 * <p><b>Not to be confused with {@link EarthMission}</b>, its superclass, despite the names sitting
 * one word apart. {@code EarthMission} is the launch-pad geometry: it turns a geodetic site into
 * the initial state, and knows nothing of orbits. {@code EarthOrbitMission} is one concrete flight
 * profile built on top of it, alongside {@link GEOMission}.
 *
 * <p>This class was {@code LEOMission} before MIS-7. The rename is a rename: the three factories
 * and their stage chains are unchanged, they now carry the target plane instead of recomputing
 * {@code toRadians(latitude)} at each call site. {@link LaunchPlane#dueEast} reproduces the
 * historical behaviour exactly.
 */
public class EarthOrbitMission extends EarthMission {
  private final double latitude;
  private final double longitude;
  private final double altitude;
  private final LaunchPlane launchPlane;

  /**
   * Creates an Earth-orbit mission flying the analytic Hohmann profile into the site's free plane.
   *
   * @param name the mission name
   * @param configuration the launcher model, propellant loads and payload
   * @param perigeeAltitude the target perigee altitude in meters
   * @param apogeeAltitude the target apogee altitude in meters
   * @param latitude the launch site latitude in degrees
   * @param longitude the launch site longitude in degrees
   * @param altitude the launch site altitude in meters
   */
  public EarthOrbitMission(
      String name,
      LaunchConfiguration configuration,
      double perigeeAltitude,
      double apogeeAltitude,
      double latitude,
      double longitude,
      double altitude) {
    this(
        name,
        configuration,
        perigeeAltitude,
        apogeeAltitude,
        LaunchPlane.dueEast(latitude),
        latitude,
        longitude,
        altitude);
  }

  /**
   * Creates an Earth-orbit mission flying the analytic Hohmann profile into a given plane.
   *
   * @param name the mission name
   * @param configuration the launcher model, propellant loads and payload
   * @param perigeeAltitude the target perigee altitude in meters
   * @param apogeeAltitude the target apogee altitude in meters
   * @param launchPlane the target orbital plane
   * @param latitude the launch site latitude in degrees
   * @param longitude the launch site longitude in degrees
   * @param altitude the launch site altitude in meters
   */
  public EarthOrbitMission(
      String name,
      LaunchConfiguration configuration,
      double perigeeAltitude,
      double apogeeAltitude,
      LaunchPlane launchPlane,
      double latitude,
      double longitude,
      double altitude) {
    this(
        name,
        configuration.toVehicleStack(),
        buildStages(
            configuration.toVehicleStack(),
            configuration.ascentProfile(),
            perigeeAltitude,
            apogeeAltitude,
            launchPlane,
            latitude,
            configuration.payload()),
        configuration.payload(),
        perigeeAltitude,
        apogeeAltitude,
        launchPlane,
        latitude,
        longitude,
        altitude);
  }

  public EarthOrbitMission(String name, LaunchConfiguration configuration, double targetAltitude) {
    this(
        name,
        configuration,
        targetAltitude,
        targetAltitude,
        DEFAULT_LATITUDE,
        DEFAULT_LONGITUDE,
        DEFAULT_ALTITUDE);
  }

  /**
   * The single constructor every variant ends in, and therefore the one place a disposal tail is
   * decided: a payload carrying a disposal reserve is deorbited past the horizon. The stage chain
   * is built before and without it — a reserve is dead mass through ascent and changes no stage.
   */
  private EarthOrbitMission(
      String name,
      Vehicle vehicle,
      List<MissionStage> stages,
      Spacecraft payload,
      double perigeeAltitude,
      double apogeeAltitude,
      LaunchPlane launchPlane,
      double latitude,
      double longitude,
      double altitude) {
    super(
        name,
        vehicle,
        stages,
        buildObjective(perigeeAltitude, apogeeAltitude, launchPlane, latitude));
    this.latitude = latitude;
    this.longitude = longitude;
    this.altitude = altitude;
    this.launchPlane = Objects.requireNonNull(launchPlane, "launchPlane");
    if (payload.hasDisposalReserve()) {
      setDisposalTail(new DeorbitTail());
    }
  }

  public static EarthOrbitMission circularWithOptimizedTransfer(
      String name, LaunchConfiguration configuration, double targetAltitude) {
    return circularWithOptimizedTransfer(
        name, configuration, targetAltitude, DEFAULT_LATITUDE, DEFAULT_LONGITUDE, DEFAULT_ALTITUDE);
  }

  public static EarthOrbitMission circularWithOptimizedTransfer(
      String name,
      LaunchConfiguration configuration,
      double targetAltitude,
      double latitude,
      double longitude,
      double altitude) {
    return circularWithOptimizedTransfer(
        name,
        configuration,
        targetAltitude,
        LaunchPlane.dueEast(latitude),
        latitude,
        longitude,
        altitude);
  }

  public static EarthOrbitMission circularWithOptimizedTransfer(
      String name,
      LaunchConfiguration configuration,
      double targetAltitude,
      LaunchPlane launchPlane,
      double latitude,
      double longitude,
      double altitude) {
    AscentProfile profile = configuration.ascentProfile();
    VehicleStack stack = configuration.toVehicleStack();
    List<MissionStage> stages =
        ascentThen(
            stack,
            profile,
            UpperStageInsertion.direct(targetAltitude, targetAltitude, launchPlane, latitude),
            launchPlane,
            latitude,
            configuration.payload(),
            new TransfertTwoManeuverStage(
                "Transfert", targetAltitude, launchPlane.targetInclination()),
            new AnalyticTrimBurnStage(
                "Trim", targetAltitude, targetAltitude, launchPlane.targetInclination()));
    return new EarthOrbitMission(
        name,
        stack,
        stages,
        configuration.payload(),
        targetAltitude,
        targetAltitude,
        launchPlane,
        latitude,
        longitude,
        altitude);
  }

  public static EarthOrbitMission ellipticWithOptimizedTransfer(
      String name,
      LaunchConfiguration configuration,
      double perigeeAltitude,
      double apogeeAltitude) {
    return ellipticWithOptimizedTransfer(
        name,
        configuration,
        perigeeAltitude,
        apogeeAltitude,
        DEFAULT_LATITUDE,
        DEFAULT_LONGITUDE,
        DEFAULT_ALTITUDE);
  }

  public static EarthOrbitMission ellipticWithOptimizedTransfer(
      String name,
      LaunchConfiguration configuration,
      double perigeeAltitude,
      double apogeeAltitude,
      double latitude,
      double longitude,
      double altitude) {
    return ellipticWithOptimizedTransfer(
        name,
        configuration,
        perigeeAltitude,
        apogeeAltitude,
        LaunchPlane.dueEast(latitude),
        latitude,
        longitude,
        altitude);
  }

  public static EarthOrbitMission ellipticWithOptimizedTransfer(
      String name,
      LaunchConfiguration configuration,
      double perigeeAltitude,
      double apogeeAltitude,
      LaunchPlane launchPlane,
      double latitude,
      double longitude,
      double altitude) {
    AscentProfile profile = configuration.ascentProfile();
    VehicleStack stack = configuration.toVehicleStack();
    List<MissionStage> stages =
        ascentThen(
            stack,
            profile,
            UpperStageInsertion.direct(perigeeAltitude, apogeeAltitude, launchPlane, latitude),
            launchPlane,
            latitude,
            configuration.payload(),
            new TransfertManeuverStage(
                "Transfert", perigeeAltitude, apogeeAltitude, launchPlane.targetInclination()),
            // The trim burn at the next apogee raises the perigee to the target perigee, shaping
            // the ellipse (target perigee, achieved apogee) — its altitude arguments are perigee
            // and
            // apogee, which differ here, so the trim stays on its single-burn path.
            new AnalyticTrimBurnStage(
                "Trim", perigeeAltitude, apogeeAltitude, launchPlane.targetInclination()));
    return new EarthOrbitMission(
        name,
        stack,
        stages,
        configuration.payload(),
        perigeeAltitude,
        apogeeAltitude,
        launchPlane,
        latitude,
        longitude,
        altitude);
  }

  public EarthOrbitMission(String name, double targetAltitude) {
    this(name, targetAltitude, targetAltitude);
  }

  public EarthOrbitMission(String name, double perigeeAltitude, double apogeeAltitude) {
    this(
        name,
        defaultConfiguration(),
        perigeeAltitude,
        apogeeAltitude,
        DEFAULT_LATITUDE,
        DEFAULT_LONGITUDE,
        DEFAULT_ALTITUDE);
  }

  @Override
  public double getLatitude() {
    return latitude;
  }

  @Override
  public double getLongitude() {
    return longitude;
  }

  @Override
  public double getAltitude() {
    return altitude;
  }

  /**
   * @return the target orbital plane this mission flies into
   */
  public LaunchPlane getLaunchPlane() {
    return launchPlane;
  }

  /** Default configuration of the historical ctors: Falcon Heavy fully loaded. */
  private static LaunchConfiguration defaultConfiguration() {
    return LaunchConfiguration.fullyLoaded(Launchers.FALCON_HEAVY, Spacecraft.LEGACY);
  }

  private static List<MissionStage> buildStages(
      Vehicle vehicle,
      AscentProfile profile,
      double perigeeAltitude,
      double apogeeAltitude,
      LaunchPlane launchPlane,
      double latitude,
      Spacecraft payload) {
    return ascentThen(
        vehicle,
        profile,
        UpperStageInsertion.direct(perigeeAltitude, apogeeAltitude, launchPlane, latitude),
        launchPlane,
        latitude,
        payload,
        new AnalyticHohmannTransferStage(
            "Transfert", perigeeAltitude, apogeeAltitude, launchPlane.targetInclination()),
        new AnalyticTrimBurnStage(
            "Trim", perigeeAltitude, apogeeAltitude, launchPlane.targetInclination()));
  }

  /**
   * Whether the ascent drops the upper stage — after the transfer and, when one is commanded, the
   * plane trim — and lets the payload fly its own final trim, rather than carrying the upper stage
   * to the end of the mission.
   *
   * @param payload the payload as flown
   * @return {@code true} when the payload carries both an engine and a nominal propellant load of
   *     its own
   */
  static boolean dropsUpperStage(Spacecraft payload) {
    return payload.hasUsablePropellant();
  }

  /**
   * The ascent — vertical climb then the three explicit gravity-turn phases ({@code Gravity turn
   * (S1) → S1 separation → Gravity turn (S2)}) — then the transfer, the trim, and the closing
   * coast. Shared by the three variants so none of them can drift on how the launcher stages, nor
   * on when the plane residual is cleaned up.
   *
   * <p><b>Payload delivery.</b> When the payload carries usable propellant, the upper stage is
   * dropped after the transfer — and after the plane trim, which stays on it — and the payload
   * flies the final trim on its own engine: the mission actually delivers its satellite. An inert
   * payload keeps the upper stage to the end, so the chain is byte-identical to before and the
   * zero-tolerance gates are untouched.
   *
   * @param vehicle the stack that will fly it, read for its staging plan
   * @param profile the launcher's flight profile
   * @param insertion what the search of the ascent is graded on
   * @param launchPlane the target orbital plane
   * @param latitude the launch site latitude in degrees
   * @param payload the payload atop the stack, asked whether it can fly its own trim
   * @param transfer the transfer/circularization phase, flown by the upper stage
   * @param trim the final trim, flown by the payload when it can, else by the upper stage
   * @return the full stage list
   */
  private static List<MissionStage> ascentThen(
      Vehicle vehicle,
      AscentProfile profile,
      UpperStageInsertion insertion,
      LaunchPlane launchPlane,
      double latitude,
      Spacecraft payload,
      MissionStage transfer,
      MissionStage trim) {
    List<MissionStage> stages = new ArrayList<>();
    stages.add(new VerticalAscentStage("Vertical Ascent", profile.verticalAscentDuration()));
    stages.addAll(AscentSequence.gravityTurn(vehicle, profile, insertion, launchPlane, latitude));
    stages.add(transfer);

    // Steering the plane during the climb does not land it to the tenth of a degree: the initial
    // entrainment is not in the target plane and a finite thrust does not bring it there at once
    // . The residual is cleaned up at a node, where a plane change is efficient and
    // drift-free — the same short out-of-plane burn GEO already uses for the ~0.25° its apogee
    // circularization leaves behind. Only when a plane is commanded: on a due-east launch there is
    // no residual to clean.
    MissionStage planeTrim =
        launchPlane.commands(FastMath.toRadians(latitude))
            ? new AnalyticPlaneTrimAtNodeStage("Plane trim", launchPlane.targetInclination())
            : null;

    if (dropsUpperStage(payload)) {
      // The upper stage delivered the payload to orbit (the transfer above) and cleans the plane;
      // it is then dropped, and the payload flies its own final trim on its own engine. The plane
      // trim stays on the upper stage: a LEO plane residual outruns the
      // payload's small trim budget. The separation's role guard refuses to fire if a lower
      // stage still holds propellant, exactly as GEO's does.
      if (planeTrim != null) {
        stages.add(planeTrim);
      }
      stages.add(
          new StageSeparationStage(
              StageNames.UPPER_SEPARATION, profile.interstageCoastDuration(), StageRole.UPPER));
      stages.add(trim);
    } else {
      stages.add(trim);
      if (planeTrim != null) {
        stages.add(planeTrim);
      }
    }

    stages.add(new CoastingStage(StageNames.TERMINAL_COAST, null));
    return List.copyOf(stages);
  }

  private static MissionObjective buildObjective(
      double perigeeAltitude,
      double apogeeAltitude,
      LaunchPlane launchPlane,
      double latitudeDegrees) {
    return new OrbitInsertionObjective(
        SolarSystemBody.EARTH,
        perigeeAltitude,
        apogeeAltitude,
        launchPlane.requireReachableFrom(latitudeDegrees).targetInclination());
  }
}
