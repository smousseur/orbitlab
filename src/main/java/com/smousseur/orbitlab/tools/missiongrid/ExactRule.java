package com.smousseur.orbitlab.tools.missiongrid;

import com.smousseur.orbitlab.simulation.mission.runtime.StagePerformance;
import com.smousseur.orbitlab.simulation.mission.statistics.ClosestApproach;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightJettison;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightPhase;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightStatistics;
import com.smousseur.orbitlab.simulation.mission.statistics.FlownOrbit;
import com.smousseur.orbitlab.simulation.mission.statistics.StageTank;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * What must hold on every mission, whatever its launcher, its site and its target. A breach is a
 * wrong figure or a mission that missed, never a matter of realism.
 */
public enum ExactRule {
  /** Every jettison takes a dry stage and what its tanks still held, and nothing else leaves. */
  MASS("Chaque largage retire l'étage et ce qui reste dans son réservoir", "1 kg") {
    @Override
    public Optional<String> breach(FlownCell flown) {
      FlightStatistics flight = flown.flight();
      double worst = flight.mass().unaccounted();
      for (FlightJettison jettison : flight.jettisons()) {
        worst = Math.abs(jettison.unaccounted()) > Math.abs(worst) ? jettison.unaccounted() : worst;
      }
      return breachWhen(Math.abs(worst) > MASS_TOLERANCE_KG, "%.1f kg inexpliqués", worst);
    }
  },

  /** No tank burns more than it was loaded with. */
  TANK("Aucun réservoir ne brûle plus que son chargement", "1 kg") {
    @Override
    public Optional<String> breach(FlownCell flown) {
      double worst = 0.0;
      for (StageTank tank : flown.flight().tanks()) {
        worst = Math.max(worst, -tank.left());
      }
      return breachWhen(worst > MASS_TOLERANCE_KG, "%.1f kg brûlés en trop", worst);
    }
  },

  /** The phases add up to the flight. */
  DURATION("La somme des étapes égale la durée du vol", "1 s") {
    @Override
    public Optional<String> breach(FlownCell flown) {
      FlightStatistics flight = flown.flight();
      double phases = flight.phases().stream().mapToDouble(FlightPhase::seconds).sum();
      double gap = flight.flightSeconds() - phases;
      return breachWhen(Math.abs(gap) > DURATION_TOLERANCE_S, "%.1f s d'écart", gap);
    }
  },

  /** The trajectory is complete, and passes at the altitude that was asked for. */
  TARGET("La trajectoire est complète et passe à l'altitude demandée", "7,5 km") {
    @Override
    public Optional<String> breach(FlownCell flown) {
      if (!flown.flight().complete()) {
        return Optional.of("trajectoire incomplète");
      }
      double target = flown.cell().targetAltitudeMeters();
      if (!flown.cell().endsInOrbit()) {
        return approachBreach(flown.flight().closestApproach(), target);
      }
      return orbitBreach(flown.flight().finalOrbit(), target);
    }

    private Optional<String> approachBreach(ClosestApproach approach, double target) {
      return approach == null
          ? Optional.of("la Lune n'est pas atteinte")
          : breachWhen(
              Math.abs(approach.altitude() - target) > ALTITUDE_TOLERANCE_M,
              "passe à %.1f km",
              approach.altitude() / 1_000.0);
    }

    private Optional<String> orbitBreach(FlownOrbit orbit, double target) {
      return orbit == null
          ? Optional.of("aucune révolution complète")
          : breachWhen(
              Math.abs(orbit.lowestHeight() - target) > ALTITUDE_TOLERANCE_M
                  || Math.abs(orbit.highestHeight() - target) > ALTITUDE_TOLERANCE_M,
              "vole de %.1f à %.1f km",
              orbit.lowestHeight() / 1_000.0,
              orbit.highestHeight() / 1_000.0);
    }
  },

  /** The report the application displays says what was flown. */
  REPORT("Le bilan affiché égale le vol", "1 m/s, 1 kg, 1 s") {
    @Override
    public Optional<String> breach(FlownCell flown) {
      List<StagePerformance> shown = flown.report().stages();
      List<String> gaps = new ArrayList<>();
      double deltaV = 0.0;
      double propellant = 0.0;
      double seconds = 0.0;
      int matched = 0;
      for (FlightPhase phase : flown.flight().phases()) {
        if (matched == shown.size() || !shown.get(matched).stageName().equals(phase.name())) {
          continue;
        }
        StagePerformance stage = shown.get(matched);
        deltaV = furthest(deltaV, stage.deltaV() - phase.deltaV());
        propellant = furthest(propellant, stage.propellantConsumed() - phase.propellant());
        seconds = furthest(seconds, stage.durationSeconds() - phase.seconds());
        matched++;
      }
      addGap(gaps, Math.abs(deltaV) > SPEED_TOLERANCE_MS, "%+.1f m/s", deltaV);
      addGap(gaps, Math.abs(propellant) > MASS_TOLERANCE_KG, "%+.1f kg", propellant);
      addGap(gaps, Math.abs(seconds) > DURATION_TOLERANCE_S, "%+.0f s", seconds);
      int missing = flown.flight().phases().size() - matched;
      addGap(gaps, missing > 0, "%d étape(s) absente(s)", missing);
      return gaps.isEmpty() ? Optional.empty() : Optional.of(String.join(", ", gaps));
    }

    private double furthest(double worst, double gap) {
      return Math.abs(gap) > Math.abs(worst) ? gap : worst;
    }

    private void addGap(List<String> gaps, boolean broken, String format, Object... figures) {
      breachWhen(broken, format, figures).ifPresent(gaps::add);
    }
  };

  private static final double MASS_TOLERANCE_KG = 1.0;
  private static final double DURATION_TOLERANCE_S = 1.0;
  private static final double SPEED_TOLERANCE_MS = 1.0;

  /** Three standard deviations of the altitude the Ariane 6 user's manual gives at 800 km. */
  private static final double ALTITUDE_TOLERANCE_M = 7_500.0;

  private final String statement;
  private final String tolerance;

  ExactRule(String statement, String tolerance) {
    this.statement = statement;
    this.tolerance = tolerance;
  }

  /**
   * How a mission breaks this rule.
   *
   * @param flown the mission
   * @return what is wrong, in a few words, or empty when the rule holds
   */
  public abstract Optional<String> breach(FlownCell flown);

  String statement() {
    return statement;
  }

  String tolerance() {
    return tolerance;
  }

  private static Optional<String> breachWhen(boolean broken, String format, Object... figures) {
    return broken ? Optional.of(String.format(Locale.ROOT, format, figures)) : Optional.empty();
  }
}
