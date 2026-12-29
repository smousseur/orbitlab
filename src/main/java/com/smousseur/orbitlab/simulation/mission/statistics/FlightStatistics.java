package com.smousseur.orbitlab.simulation.mission.statistics;

import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.flight.AtmosphereModel;
import com.smousseur.orbitlab.simulation.gravity.GravitationalContext;
import com.smousseur.orbitlab.simulation.mission.Mission;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemeris;
import com.smousseur.orbitlab.simulation.mission.vehicle.Vehicle;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.stage.StageRole;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.orekit.models.earth.atmosphere.Atmosphere;

/**
 * The figures of one flight, read off the trajectory that was flown.
 *
 * <p>Everything here is measured on the ephemeris the mission is drawn and replayed from, so it
 * covers what was flown: the coasts, the disposal at the end of the mission, and the trajectory as
 * it was cut when a stage ran dry. That is what sets it apart from {@code
 * MissionPerformanceReport}, which is filled while the mission is being optimized, before the
 * coasts and the disposal exist.
 *
 * <p>It measures and does not judge: no expected range, no verdict.
 *
 * <p>{@code ascent}, {@code finalOrbit} and {@code closestApproach} are {@code null} when the
 * flight has none; the {@code has…} methods tell. A flight without a final orbit either was cut
 * before its first full revolution, or reached no orbit: {@link #cutsOrbitAround} tells which.
 *
 * @param flightSeconds how long the flight lasts, from lift-off to its last sample (s)
 * @param complete whether the trajectory was flown to its planned end
 * @param mass where the mass went
 * @param phases the phases, in flight order
 * @param burns the burns, in flight order
 * @param jettisons the jettisons, in flight order
 * @param tanks the propellant of each stack entry, in stack order
 * @param ascent the ascent, or {@code null} when no upper stage burn ends one
 * @param finalOrbit the orbit the flight was left on, or {@code null} when no full revolution of it
 *     was flown
 * @param cutOrbitBody the body the flight was left in orbit around, when it ends before a full
 *     revolution, or {@code null} otherwise
 * @param closestApproach the lowest point above another body, or {@code null} when the flight
 *     stayed around the one it left
 */
public record FlightStatistics(
    double flightSeconds,
    boolean complete,
    MassBalance mass,
    List<FlightPhase> phases,
    List<FlightBurn> burns,
    List<FlightJettison> jettisons,
    List<StageTank> tanks,
    AscentStatistics ascent,
    FlownOrbit finalOrbit,
    SolarSystemBody cutOrbitBody,
    ClosestApproach closestApproach) {

  public FlightStatistics {
    Objects.requireNonNull(mass, "mass");
    phases = List.copyOf(phases);
    burns = List.copyOf(burns);
    jettisons = List.copyOf(jettisons);
    tanks = List.copyOf(tanks);
  }

  /**
   * Reads the statistics of a computed mission, against the atmosphere it was flown in.
   *
   * @param mission the mission that was flown
   * @param ephemeris the raw ephemeris it flew
   * @return its statistics
   */
  public static FlightStatistics of(Mission mission, MissionEphemeris ephemeris) {
    return of(ephemeris, mission.getVehicle(), atmosphereOf(mission));
  }

  /** The atmosphere a mission is flown in, or {@code null} when it is flown without one. */
  static Atmosphere atmosphereOf(Mission mission) {
    AtmosphereModel model = mission.getAtmosphere();
    return model == AtmosphereModel.NONE
        ? null
        : OrekitService.get().atmosphere(model, GravitationalContext.earth());
  }

  /**
   * Reads the statistics of a trajectory.
   *
   * @param ephemeris the raw ephemeris that was flown
   * @param vehicle the vehicle that flew it, as loaded at lift-off
   * @param atmosphere the Earth's atmosphere, or {@code null} for a flight without one
   * @return its statistics
   */
  static FlightStatistics of(MissionEphemeris ephemeris, Vehicle vehicle, Atmosphere atmosphere) {
    return new FlightReader(ephemeris, vehicle, atmosphere).read();
  }

  /**
   * Whether the flight went through an ascent ended by an upper stage.
   *
   * @return {@code false} when {@link #ascent()} is {@code null}
   */
  public boolean hasAscent() {
    return ascent != null;
  }

  /**
   * Whether the flight completed a revolution of the orbit it was left on.
   *
   * @return {@code false} when {@link #finalOrbit()} is {@code null}
   */
  public boolean hasFinalOrbit() {
    return finalOrbit != null;
  }

  /**
   * Whether the flight was left in orbit around a body, and ends before a full revolution of it.
   * Its orbit then cannot be measured, which does not say it is wrong.
   *
   * @param body the body
   * @return {@code false} when a full revolution was flown, or when the flight reached no orbit
   *     around that body
   */
  public boolean cutsOrbitAround(SolarSystemBody body) {
    return cutOrbitBody == body;
  }

  /**
   * The altitude the flight ends at (m).
   *
   * @return the altitude of its last sample, above the body it is flown around
   */
  public double endAltitude() {
    return phases.getLast().endAltitude();
  }

  /**
   * Whether the flight reached another body.
   *
   * @return {@code false} when {@link #closestApproach()} is {@code null}
   */
  public boolean hasClosestApproach() {
    return closestApproach != null;
  }

  /**
   * The burn with the highest load factor of the flight.
   *
   * @return that burn, or empty for a flight that burnt nothing
   */
  public Optional<FlightBurn> hardestBurn() {
    return burns.stream().max(Comparator.comparingDouble(FlightBurn::peakLoadFactor));
  }

  /**
   * How long the stage playing a role fires over the whole flight (s).
   *
   * @param role the role
   * @return the summed durations of its burns, 0 when it never fires
   */
  public double burnSeconds(StageRole role) {
    return burns.stream()
        .filter(burn -> burn.role() == role)
        .mapToDouble(FlightBurn::seconds)
        .sum();
  }

  /**
   * The propellant of the stage playing a role.
   *
   * @param role the role
   * @return its tank, or empty when no stage plays it
   */
  public Optional<StageTank> tank(StageRole role) {
    return tanks.stream().filter(tank -> tank.role() == role).findFirst();
  }

  /**
   * The velocity all the burns deliver (m/s).
   *
   * @return the sum over the flight, the disposal included
   */
  public double deltaV() {
    return burns.stream().mapToDouble(FlightBurn::deltaV).sum();
  }

  /**
   * The propellant in the tanks at lift-off (kg). It ends in three places: burnt, {@link
   * #propellantDropped() dropped}, or still {@link #propellantAboard() aboard}.
   *
   * @return the load of the whole stack, the disposal reserve of the payload included
   */
  public double propellantLoaded() {
    return tanks.stream().mapToDouble(StageTank::loaded).sum();
  }

  /**
   * The propellant lost with the stages dropped before they ran dry (kg).
   *
   * @return what their tanks held at jettison, summed
   */
  public double propellantDropped() {
    return jettisons.stream().mapToDouble(FlightJettison::propellantLeft).sum();
  }

  /**
   * The propellant still on board at the end of the flight (kg).
   *
   * @return what is left in the tanks that were not jettisoned
   */
  public double propellantAboard() {
    Set<Integer> dropped =
        jettisons.stream().map(FlightJettison::stageIndex).collect(Collectors.toSet());
    return tanks.stream()
        .filter(tank -> !dropped.contains(tank.stageIndex()))
        .mapToDouble(StageTank::left)
        .sum();
  }
}
