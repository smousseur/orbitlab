package com.smousseur.orbitlab.tools.missiongrid;

import com.smousseur.orbitlab.simulation.mission.operation.LunarOrbitMission;
import com.smousseur.orbitlab.simulation.mission.stage.StageNames;
import com.smousseur.orbitlab.simulation.mission.statistics.AscentStatistics;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightBurn;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightJettison;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightPhase;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightStatistics;
import com.smousseur.orbitlab.simulation.mission.statistics.FlownOrbit;
import com.smousseur.orbitlab.simulation.mission.statistics.StageTank;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.stage.StageRole;
import com.smousseur.orbitlab.tools.missiongrid.GridCell.Launcher;
import com.smousseur.orbitlab.ui.mission.wizard.MissionProfile;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.ToDoubleFunction;

/**
 * The figures the grid reads on every flight, each with the range it is expected in and where that
 * range comes from. A metric without a range is shown and not judged.
 *
 * <p>The ranges live here and not beside the calculation: it measures, and only the grid judges.
 */
public enum Metric {
  LIFTOFF_MASS(
      "Masse au décollage",
      "t",
      0,
      cell -> around(cell.launcher() == Launcher.FH ? 1_420.0 : 860.0, 0.05, "Wikipédia, ±5 %"),
      flight -> flight.mass().liftoff() / 1_000.0),

  THRUST_TO_WEIGHT(
      "Poussée / poids au décollage",
      "",
      2,
      cell -> new Range(1.30, 1.83, "Wikipédia"),
      ascent(AscentStatistics::thrustToWeight)),

  SOUND_BARRIER(
      "Passage de Mach 1", "s", 0, cell -> null, ascent(AscentStatistics::soundBarrierSeconds)),

  PEAK_PRESSURE(
      "Pression dynamique max",
      "kPa",
      1,
      cell -> new Range(30.0, 37.0, "NASA, Saturn V"),
      ascent(ascent -> ascent.peakDynamicPressure() / 1_000.0)),

  PEAK_PRESSURE_ALTITUDE(
      "Altitude du max Q",
      "km",
      1,
      cell -> new Range(12.0, 14.0, "NASA, Saturn V"),
      ascent(ascent -> ascent.peakPressureAltitude() / 1_000.0)),

  PEAK_PRESSURE_TIME(
      "Instant du max Q",
      "s",
      0,
      cell -> cell.launcher() == Launcher.FH ? new Range(66.0, 69.0, Metric.SPACEX_FLIGHTS) : null,
      ascent(AscentStatistics::peakPressureSeconds)),

  PEAK_LOAD(
      "Accélération max",
      "g",
      1,
      cell ->
          cell.launcher() == Launcher.FH
              ? new Range(1.0, 6.0, Metric.FALCON_GUIDE)
              : new Range(1.0, 4.6, "Manuel Ariane 6, part statique"),
      flight -> flight.hardestBurn().map(FlightBurn::peakLoadFactor).orElse(Double.NaN)),

  UPPER_PEAK_LOAD(
      "Accélération max, étage supérieur",
      "g",
      1,
      cell -> null,
      flight ->
          flight.burns().stream()
              .filter(burn -> burn.role() == StageRole.UPPER)
              .mapToDouble(FlightBurn::peakLoadFactor)
              .max()
              .orElse(Double.NaN)),

  BOOSTER_CUTOFF(
      "Fin des boosters",
      "s",
      0,
      cell ->
          cell.launcher() == Launcher.FH
              ? new Range(149.0, 185.0, Metric.SPACEX_FLIGHTS)
              : around(132.0, 0.05, "Manuel Ariane 6, ±5 %"),
      flight -> firstCutoff(flight, StageRole.BOOSTER)),

  CORE_CUTOFF(
      "Fin du cœur",
      "s",
      0,
      cell ->
          cell.launcher() == Launcher.FH
              ? new Range(184.0, 253.0, Metric.SPACEX_FLIGHTS)
              : around(468.0, 0.05, "Wikipédia, ±5 %"),
      flight -> firstCutoff(flight, StageRole.CORE)),

  UPPER_BURN(
      "Allumage total de l'étage supérieur",
      "s",
      0,
      cell -> cell.launcher() == Launcher.FH ? new Range(362.0, 386.0, Metric.FALCON_GUIDE) : null,
      flight -> flight.burnSeconds(StageRole.UPPER)),

  ASCENT_LOSS(
      "Pertes totales de la montée, ramenées à 175 km",
      "m/s",
      0,
      cell -> cell.launcher() == Launcher.FH ? new Range(1_300.0, 1_800.0, "Georgia Tech") : null,
      ascent(AscentStatistics::totalLoss)),

  ASCENT_END(
      "Fin de la montée : extinction du premier allumage supérieur",
      "s",
      0,
      cell -> null,
      ascent(AscentStatistics::endSeconds)),

  ASCENT_END_ALTITUDE(
      "Altitude à la fin de la montée",
      "km",
      0,
      cell -> null,
      ascent(ascent -> ascent.endAltitude() / 1_000.0)),

  GTO_INJECTION(
      "Injection GTO",
      "m/s",
      0,
      cell -> cell.profile() == MissionProfile.GEO ? GeostationaryTransfer.injection() : null,
      flight -> phaseDeltaV(flight, "GTO injection")),

  GEO_CIRCULARIZATION(
      "Circularisation GEO, corrections comprises",
      "m/s",
      0,
      cell ->
          cell.profile() == MissionProfile.GEO
              ? GeostationaryTransfer.circularization(cell.site().latitudeDeg())
              : null,
      flight -> phaseDeltaV(flight, "Circularization", "Trim", "Plane trim")),

  LUNAR_INJECTION(
      "Injection lunaire",
      "m/s",
      0,
      cell -> isLunar(cell) ? new Range(3_050.0, 3_250.0, "Wikipédia, Apollo") : null,
      flight -> phaseDeltaV(flight, Metric.INJECTION_NAME)),

  LUNAR_TRANSFER(
      "Trajet vers la Lune",
      "jours",
      1,
      cell -> isLunar(cell) ? new Range(3.0, 5.0, "NASA, Apollo et LRO") : null,
      Metric::transferDays),

  LUNAR_INSERTION(
      "Mise en orbite lunaire",
      "m/s",
      0,
      cell ->
          cell.profile() == MissionProfile.LUNAR_ORBIT
              ? new Range(811.0, 884.0, "Calcul, arrivée de 800 à 1 000 m/s")
              : null,
      flight -> phaseDeltaV(flight, LunarOrbitMission.INSERTION_NAME)),

  DEORBIT(
      "Désorbitation",
      "m/s",
      0,
      cell -> cell.deorbit() ? new Range(143.0, 161.0, "Calcul, périgée visé de 60 à 0 km") : null,
      flight -> phaseDeltaV(flight, StageNames.DEORBIT_BURN)),

  LOWEST_HEIGHT(
      "Altitude volée, plus basse",
      "km",
      1,
      cell -> null,
      orbit(orbit -> orbit.lowestHeight() / 1_000.0)),

  HIGHEST_HEIGHT(
      "Altitude volée, plus haute",
      "km",
      1,
      cell -> null,
      orbit(orbit -> orbit.highestHeight() / 1_000.0)),

  PERILUNE(
      "Point le plus bas au-dessus de la Lune",
      "km",
      1,
      cell -> null,
      flight ->
          flight.hasClosestApproach() ? flight.closestApproach().altitude() / 1_000.0 : Double.NaN),

  BOOSTER_ALTITUDE(
      "Altitude au largage des boosters",
      "km",
      0,
      cell -> null,
      jettison(StageRole.BOOSTER, jettison -> jettison.altitude() / 1_000.0)),

  BOOSTER_SPEED(
      "Vitesse inertielle au largage des boosters",
      "m/s",
      0,
      cell -> null,
      jettison(StageRole.BOOSTER, FlightJettison::speed)),

  CORE_ALTITUDE(
      "Altitude au largage du cœur",
      "km",
      0,
      cell -> null,
      jettison(StageRole.CORE, jettison -> jettison.altitude() / 1_000.0)),

  CORE_SPEED(
      "Vitesse inertielle au largage du cœur",
      "m/s",
      0,
      cell -> null,
      jettison(StageRole.CORE, FlightJettison::speed)),

  CORE_LEFT(
      "Ergol restant dans le cœur",
      "%",
      1,
      cell -> null,
      tank(StageRole.CORE, tank -> 100.0 * tank.left() / tank.loaded())),

  UPPER_FILL(
      "Remplissage de l'étage supérieur",
      "%",
      1,
      cell -> null,
      tank(StageRole.UPPER, tank -> 100.0 * tank.fillRatio())),

  /**
   * Judged where the payload is the published capacity: a kilogram left there is about a kilogram
   * of payload more, so a launcher that keeps many is stronger than the real one. A tenth of the
   * payload is a convention. It is wider than the 5 % the masses are held to, because neither the
   * fairing nor what the upper stage keeps to leave its orbit is modelled, and both would take from
   * it.
   */
  UPPER_LEFT_MASS(
      "Ergol restant dans l'étage supérieur, en masse",
      "kg",
      0,
      cell ->
          cell.atCapacity()
              ? new Range(0.0, 0.1 * cell.payloadKg(), "Charge publiée, 10 % au plus")
              : null,
      tank(StageRole.UPPER, StageTank::left)),

  UPPER_LEFT(
      "Ergol restant dans l'étage supérieur",
      "%",
      1,
      cell -> null,
      tank(StageRole.UPPER, tank -> 100.0 * tank.left() / tank.loaded()));

  /** Where the figures of the Falcon Heavy flights come from. */
  private static final String SPACEX_FLIGHTS = "Dossiers de presse SpaceX";

  private static final String FALCON_GUIDE = "Guide Falcon 2025";

  /** Name of the burn that leaves for the Moon, which both lunar missions spell at their site. */
  private static final String INJECTION_NAME = "Translunar injection";

  private static final double SECONDS_PER_DAY = 86_400.0;

  /**
   * The values a metric is expected in, bounds included.
   *
   * @param low the lowest
   * @param high the highest
   * @param source where the two come from
   */
  public record Range(double low, double high, String source) {

    boolean contains(double value) {
      return value >= low && value <= high;
    }
  }

  private final String label;
  private final String unit;
  private final int decimals;
  private final Function<GridCell, Range> range;
  private final ToDoubleFunction<FlightStatistics> reading;

  Metric(
      String label,
      String unit,
      int decimals,
      Function<GridCell, Range> range,
      ToDoubleFunction<FlightStatistics> reading) {
    this.label = label;
    this.unit = unit;
    this.decimals = decimals;
    this.range = range;
    this.reading = reading;
  }

  /**
   * Reads the metric on a flight.
   *
   * @param flight the statistics of the flight
   * @return its value in the metric's unit, or {@code NaN} when the flight has none
   */
  double read(FlightStatistics flight) {
    return reading.applyAsDouble(flight);
  }

  /**
   * The range the metric is expected in for a mission. What was published of a real flight comes
   * before the range the other missions share.
   *
   * @param cell the mission
   * @return the range, or {@code null} when the metric is not judged on it
   */
  Range rangeFor(GridCell cell) {
    Range published = publishedRange(cell);
    return published == null ? range.apply(cell) : published;
  }

  /**
   * The range the metric has on a real flight alone.
   *
   * @param cell the mission
   * @return the range, or {@code null} when the mission redoes no real flight or when nothing was
   *     published of the metric
   */
  Range publishedRange(GridCell cell) {
    return cell.isRealFlight() ? cell.realFlight().rangeOf(this) : null;
  }

  String label() {
    return label;
  }

  String unit() {
    return unit;
  }

  int decimals() {
    return decimals;
  }

  static Range around(double value, double ratio, String source) {
    return new Range(value * (1.0 - ratio), value * (1.0 + ratio), source);
  }

  private static boolean isLunar(GridCell cell) {
    return cell.profile() == MissionProfile.LUNAR || cell.profile() == MissionProfile.LUNAR_ORBIT;
  }

  private static ToDoubleFunction<FlightStatistics> ascent(
      ToDoubleFunction<AscentStatistics> figure) {
    return flight -> flight.hasAscent() ? figure.applyAsDouble(flight.ascent()) : Double.NaN;
  }

  private static ToDoubleFunction<FlightStatistics> orbit(ToDoubleFunction<FlownOrbit> figure) {
    return flight ->
        flight.hasFinalOrbit() ? figure.applyAsDouble(flight.finalOrbit()) : Double.NaN;
  }

  private static ToDoubleFunction<FlightStatistics> jettison(
      StageRole role, ToDoubleFunction<FlightJettison> figure) {
    return flight ->
        flight.jettisons().stream()
            .filter(jettison -> jettison.role() == role)
            .mapToDouble(figure)
            .findFirst()
            .orElse(Double.NaN);
  }

  private static ToDoubleFunction<FlightStatistics> tank(
      StageRole role, ToDoubleFunction<StageTank> figure) {
    return flight -> flight.tank(role).map(figure::applyAsDouble).orElse(Double.NaN);
  }

  private static double firstCutoff(FlightStatistics flight, StageRole role) {
    return flight.burns().stream()
        .filter(burn -> burn.role() == role)
        .mapToDouble(FlightBurn::endSeconds)
        .findFirst()
        .orElse(Double.NaN);
  }

  /**
   * The velocity delivered over every phase of a name, and over those that correct it.
   *
   * @return the sum, or {@code NaN} when no phase of that name was flown
   */
  private static double phaseDeltaV(FlightStatistics flight, String name, String... corrections) {
    if (flight.phases().stream().noneMatch(phase -> phase.name().equals(name))) {
      return Double.NaN;
    }
    List<String> counted = new ArrayList<>(List.of(corrections));
    counted.add(name);
    return flight.phases().stream()
        .filter(phase -> counted.contains(phase.name()))
        .mapToDouble(FlightPhase::deltaV)
        .sum();
  }

  /**
   * From the end of the injection to the insertion into lunar orbit, or to the closest approach of
   * a flyby, which burns nothing on arrival.
   */
  private static double transferDays(FlightStatistics flight) {
    double departure = Double.NaN;
    double arrival = flight.hasClosestApproach() ? flight.closestApproach().seconds() : Double.NaN;
    for (FlightBurn burn : flight.burns()) {
      if (INJECTION_NAME.equals(burn.phase())) {
        departure = burn.endSeconds();
      } else if (LunarOrbitMission.INSERTION_NAME.equals(burn.phase())) {
        arrival = burn.startSeconds();
      }
    }
    return (arrival - departure) / SECONDS_PER_DAY;
  }
}
