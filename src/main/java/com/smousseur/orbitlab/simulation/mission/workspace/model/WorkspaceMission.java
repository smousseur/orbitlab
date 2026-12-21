package com.smousseur.orbitlab.simulation.mission.workspace.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.smousseur.orbitlab.simulation.mission.MissionType;

/**
 * One saved mission, sealed on <b>the same hierarchy as {@code MissionSpec}</b> — the same
 * branches, discriminated by the {@code type} the spec already reports.
 *
 * <p>The mirror is on the hierarchy, not on the components, which differ deliberately: wizard units
 * rather than spec units (kilometres, degrees, days), a three-field {@link WorkspaceVehicle} rather
 * than a resolved {@code LaunchConfiguration}, and five values that come from {@code MissionEntry}
 * and have no spec component at all. What it buys is elsewhere: {@code WorkspaceMapper} switches
 * exhaustively with no default branch, so a new mission type cannot silently become unpersistable —
 * which is what happened to the lunar branch, flagged by MIS-4 / L4 §10 pt 5 and filled by MIS-4 /
 * L5.
 *
 * <p><b>The guard fires on {@link MissionType}, not on a new {@code MissionSpec} branch</b>, and
 * this javadoc used to claim otherwise: {@code toWorkspaceMission} switches on the type. Adding a
 * spec variant compiles here untouched; adding a mission type does not.
 *
 * <p><b>Absence is meaningful</b> and stays so: {@link #horizonDays()}, the inclination and node of
 * an {@link EarthOrbit}, and the plane of a lunar mission, are {@code null} — hence omitted from
 * the JSON — when they were never commanded, never written at their derived value. Publishing a
 * derived inclination would move the azimuth by thousandths of a degree, hence the signed launch
 * assist, hence every propellant load: a trajectory drift no assertion on the inclination would
 * catch.
 */
@JsonTypeInfo(
    use = JsonTypeInfo.Id.NAME,
    include = JsonTypeInfo.As.EXISTING_PROPERTY,
    property = "type",
    visible = true)
@JsonSubTypes({
  @JsonSubTypes.Type(value = WorkspaceMission.EarthOrbit.class, name = "LEO"),
  @JsonSubTypes.Type(value = WorkspaceMission.Geo.class, name = "GEO"),
  @JsonSubTypes.Type(value = WorkspaceMission.Lunar.class, name = "LUNAR_FLYBY"),
  @JsonSubTypes.Type(value = WorkspaceMission.LunarOrbit.class, name = "LUNAR_ORBIT")
})
public sealed interface WorkspaceMission
    permits WorkspaceMission.EarthOrbit,
        WorkspaceMission.Geo,
        WorkspaceMission.Lunar,
        WorkspaceMission.LunarOrbit {

  /**
   * @return the mission type, which is also the JSON discriminator
   */
  MissionType type();

  /**
   * @return the mission name
   */
  String name();

  /**
   * @return the launch date in ISO UTC, or {@code null} for a mission that was never scheduled
   */
  String launchDate();

  /**
   * @return the launch site geometry and its display name
   */
  WorkspaceSite site();

  /**
   * @return the launcher and payload, by catalog id
   */
  WorkspaceVehicle vehicle();

  /**
   * @return the forced restitution horizon in days, or {@code null} when the mission is on "auto"
   */
  Double horizonDays();

  /**
   * @return the {@code AtmosphereModel} name the mission was flown against
   */
  String atmosphere();

  /**
   * @return the {@code OptimizationType} name; it drives the stage composition, hence the
   *     trajectory
   */
  String optimizationMode();

  /**
   * @return the trajectory colour as {@code #RRGGBB}
   */
  String color();

  /**
   * @return whether the mission was shown in the 3D scene
   */
  boolean visible();

  /**
   * @return what the optimization cost to find, or {@code null} for a mission that never flew
   */
  WorkspaceSolution solution();

  /**
   * An Earth-orbit mission, whatever its plane.
   *
   * <p><b>Reading trap</b>: the branch is named {@code EarthOrbit} and its discriminator reads
   * {@code "LEO"}, because {@code MissionSpec.EarthOrbit.type()} returns {@link MissionType#LEO}.
   * That is a naming legacy of the model, not an inconsistency of the format.
   *
   * @param type always {@link MissionType#LEO}
   * @param name the mission name
   * @param launchDate the launch date in ISO UTC, or {@code null}
   * @param site the launch site
   * @param vehicle the launcher and payload
   * @param horizonDays the forced horizon in days, or {@code null} for "auto"
   * @param atmosphere the atmosphere model name
   * @param optimizationMode the optimization mode name
   * @param color the trajectory colour as {@code #RRGGBB}
   * @param visible whether the mission was displayed
   * @param solution the optimization outcome, or {@code null}
   * @param perigeeKm the target perigee altitude in kilometres
   * @param apogeeKm the target apogee altitude in kilometres
   * @param inclinationDeg the commanded inclination in degrees, or {@code null} when the mission
   *     flies the plane its site gives for free
   * @param raanDeg the commanded ascending node in degrees, or {@code null} when the mission waits
   *     for no plane
   * @param deorbit {@link Boolean#TRUE} when the payload is deorbited at end of mission, {@code
   *     null} otherwise — never written {@code false}, so an unchecked mission is written exactly
   *     as it was before this field existed. The format version does not change for it: a build
   *     predating the field reads a file that carries it by ignoring the unknown property (Jackson
   *     3's default here, {@code FAIL_ON_UNKNOWN_PROPERTIES} off, measured on this codec) —
   *     restoring the mission without deorbit, since that build has no component to carry the
   *     toggle into, and dropping the property again if it saves the mission back, since its own
   *     record carries none. This build reads an older file that lacks the property as {@code
   *     null}.
   */
  @JsonInclude(JsonInclude.Include.NON_NULL)
  record EarthOrbit(
      MissionType type,
      String name,
      String launchDate,
      WorkspaceSite site,
      WorkspaceVehicle vehicle,
      Double horizonDays,
      String atmosphere,
      String optimizationMode,
      String color,
      boolean visible,
      WorkspaceSolution solution,
      double perigeeKm,
      double apogeeKm,
      Double inclinationDeg,
      Double raanDeg,
      Boolean deorbit)
      implements WorkspaceMission {}

  /**
   * A GEO mission: parking orbit, GTO, then circularization by the payload's kick motor.
   *
   * @param type always {@link MissionType#GEO}
   * @param name the mission name
   * @param launchDate the launch date in ISO UTC, or {@code null}
   * @param site the launch site
   * @param vehicle the launcher and payload
   * @param horizonDays the forced horizon in days, or {@code null} for "auto"
   * @param atmosphere the atmosphere model name
   * @param optimizationMode the optimization mode name
   * @param color the trajectory colour as {@code #RRGGBB}
   * @param visible whether the mission was displayed
   * @param solution the optimization outcome, or {@code null}
   * @param parkingKm the parking orbit altitude in kilometres
   */
  @JsonInclude(JsonInclude.Include.NON_NULL)
  record Geo(
      MissionType type,
      String name,
      String launchDate,
      WorkspaceSite site,
      WorkspaceVehicle vehicle,
      Double horizonDays,
      String atmosphere,
      String optimizationMode,
      String color,
      boolean visible,
      WorkspaceSolution solution,
      double parkingKm)
      implements WorkspaceMission {}

  /**
   * A lunar flyby: ascent, parking orbit, translunar injection, and a pass at the Moon.
   *
   * <p><b>The parking altitude is not persisted</b>, deliberately: it is {@code
   * LunarFlybyMission.DEFAULT_PARKING_ALTITUDE}, no wizard field carries it, and writing it down
   * would create a second truth about the same number the day the constant moves.
   *
   * @param type always {@link MissionType#LUNAR_FLYBY}
   * @param name the mission name
   * @param launchDate the launch date in ISO UTC, or {@code null}
   * @param site the launch site
   * @param vehicle the launcher and payload
   * @param horizonDays the forced horizon in days, or {@code null} for "auto"
   * @param atmosphere the atmosphere model name
   * @param optimizationMode the optimization mode name
   * @param color the trajectory colour as {@code #RRGGBB}
   * @param visible whether the mission was displayed
   * @param solution the optimization outcome, or {@code null}
   * @param periluneKm the perilune altitude aimed for, in kilometres
   * @param planeInclinationDeg the inclination in degrees of the plane the launch window chose, or
   *     {@code null} when the mission flies due east. Like {@link EarthOrbit#deorbit()}, it does
   *     not move the format version: a build predating the field reads the mission due east and
   *     says nothing, and saves it back without the plane.
   * @param planeBranch the {@code NodeBranch} name of that plane, present exactly when its
   *     inclination is
   */
  @JsonInclude(JsonInclude.Include.NON_NULL)
  record Lunar(
      MissionType type,
      String name,
      String launchDate,
      WorkspaceSite site,
      WorkspaceVehicle vehicle,
      Double horizonDays,
      String atmosphere,
      String optimizationMode,
      String color,
      boolean visible,
      WorkspaceSolution solution,
      double periluneKm,
      Double planeInclinationDeg,
      String planeBranch)
      implements WorkspaceMission {}

  /**
   * A saved lunar orbit insertion.
   *
   * <p>The mirror of {@link Lunar}, one component apart, and it omits the parking altitude for the
   * same reason: it is {@code LunarOrbitMission.DEFAULT_PARKING_ALTITUDE}, no wizard field carries
   * it, and writing it down would create a second truth about the number the day the constant
   * moves.
   *
   * @param type always {@link MissionType#LUNAR_ORBIT}
   * @param name the mission name
   * @param launchDate the launch date in ISO UTC, or {@code null}
   * @param site the launch site
   * @param vehicle the launcher and payload
   * @param horizonDays the forced horizon in days, or {@code null} for "auto"
   * @param atmosphere the atmosphere model name
   * @param optimizationMode the optimization mode name
   * @param color the trajectory colour as {@code #RRGGBB}
   * @param visible whether the mission was displayed
   * @param solution the optimization outcome, or {@code null}
   * @param orbitAltitudeKm the circular lunar orbit aimed for, in kilometres above the surface
   * @param planeInclinationDeg the inclination in degrees of the plane the launch window chose, or
   *     {@code null} when the mission flies due east — see {@link Lunar#planeInclinationDeg()}
   * @param planeBranch the {@code NodeBranch} name of that plane, present exactly when its
   *     inclination is
   */
  @JsonInclude(JsonInclude.Include.NON_NULL)
  record LunarOrbit(
      MissionType type,
      String name,
      String launchDate,
      WorkspaceSite site,
      WorkspaceVehicle vehicle,
      Double horizonDays,
      String atmosphere,
      String optimizationMode,
      String color,
      boolean visible,
      WorkspaceSolution solution,
      double orbitAltitudeKm,
      Double planeInclinationDeg,
      String planeBranch)
      implements WorkspaceMission {}
}
