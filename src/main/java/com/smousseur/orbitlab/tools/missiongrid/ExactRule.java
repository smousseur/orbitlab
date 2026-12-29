package com.smousseur.orbitlab.tools.missiongrid;

import com.smousseur.orbitlab.simulation.mission.statistics.FlightJettison;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightPhase;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightStatistics;
import com.smousseur.orbitlab.simulation.mission.statistics.StageTank;
import com.smousseur.orbitlab.simulation.mission.verdict.Criterion;
import com.smousseur.orbitlab.ui.mission.detail.StageLine;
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

  /**
   * The application holds the objective for reached. A mission it cannot judge breaks the rule too:
   * the grid gives every one the time it needs.
   */
  TARGET("La mission atteint son objectif", "7,5 km, 0,12°") {
    @Override
    public Optional<String> breach(FlownCell flown) {
      List<String> faults =
          flown.verdict().criteria().stream()
              .map(this::fault)
              .flatMap(Optional::stream)
              .distinct()
              .toList();
      return faults.isEmpty() ? Optional.empty() : Optional.of(String.join(", ", faults));
    }

    private Optional<String> fault(Criterion criterion) {
      return switch (criterion.result()) {
        case MET, SHOWN -> Optional.empty();
        case UNMEASURED -> Optional.of("vol trop court pour juger l'orbite");
        case MISSED -> Optional.of(criterion.hasFlown() ? gap(criterion) : absence(criterion));
      };
    }

    private String absence(Criterion criterion) {
      return switch (criterion.kind()) {
        case TRAJECTORY -> "trajectoire incomplète";
        case PERILUNE -> "la Lune n'est pas atteinte";
        case LOWEST_ALTITUDE, HIGHEST_ALTITUDE, INCLINATION, RAAN, REENTRY ->
            "aucune orbite atteinte";
      };
    }

    private String gap(Criterion criterion) {
      double flown = criterion.flown();
      return switch (criterion.kind()) {
        case LOWEST_ALTITUDE -> kilometers("descend à", flown);
        case HIGHEST_ALTITUDE -> kilometers("monte à", flown);
        case PERILUNE -> kilometers("passe à", flown);
        case TRAJECTORY, REENTRY -> kilometers("finit à", flown);
        case INCLINATION, RAAN ->
            String.format(
                Locale.ROOT, "vole à %.3f° pour %.3f° demandés", flown, criterion.asked());
      };
    }

    private String kilometers(String motion, double meters) {
      return String.format(Locale.ROOT, "%s %.1f km", motion, meters / 1_000.0);
    }
  },

  /**
   * The lines and the totals the application displays account for the whole flight: every second,
   * every burn, and every kilogram of propellant, burnt, dropped or still aboard.
   */
  REPORT("Le bilan affiché égale le vol", "1 m/s, 1 kg, 1 s") {
    @Override
    public Optional<String> breach(FlownCell flown) {
      FlightStatistics flight = flown.flight();
      List<StageLine> shown = StageLine.of(flight);
      double deltaV = shown.stream().mapToDouble(StageLine::deltaV).sum() - flight.deltaV();
      double burnt = shown.stream().mapToDouble(StageLine::propellant).sum();
      double propellant = burnt - flight.mass().burnt();
      double seconds =
          shown.stream().mapToDouble(StageLine::seconds).sum() - flight.flightSeconds();
      double astray =
          flight.propellantLoaded()
              - flight.mass().burnt()
              - flight.propellantDropped()
              - flight.propellantAboard();
      List<String> gaps = new ArrayList<>();
      addGap(gaps, Math.abs(deltaV) > SPEED_TOLERANCE_MS, "%+.1f m/s", deltaV);
      addGap(gaps, Math.abs(propellant) > MASS_TOLERANCE_KG, "%+.1f kg", propellant);
      addGap(gaps, Math.abs(seconds) > DURATION_TOLERANCE_S, "%+.0f s", seconds);
      addGap(gaps, Math.abs(astray) > MASS_TOLERANCE_KG, "%+.1f kg d'ergol sans emploi", astray);
      return gaps.isEmpty() ? Optional.empty() : Optional.of(String.join(", ", gaps));
    }

    private void addGap(List<String> gaps, boolean broken, String format, Object... figures) {
      breachWhen(broken, format, figures).ifPresent(gaps::add);
    }
  };

  private static final double MASS_TOLERANCE_KG = 1.0;
  private static final double DURATION_TOLERANCE_S = 1.0;
  private static final double SPEED_TOLERANCE_MS = 1.0;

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
