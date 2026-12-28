package com.smousseur.orbitlab.tools.missiongrid;

import com.smousseur.orbitlab.tools.missiongrid.Metric.Range;
import java.util.List;

/**
 * A flight that was really made, with the figures published of its climb. The grid redoes it with
 * the same load and to the same orbit, and judges it on those figures instead of the ranges all the
 * missions of its launcher share.
 *
 * <p>The load and the orbit are published rounded, so an exact match would mean nothing: an instant
 * may be 5 % off, an altitude 10 %.
 */
public enum RealFlight {
  /**
   * The first Ariane 64, launched on 12 February 2026. The launch kit gives the separation of the
   * main stage at 463 s, and the user's manual puts it 6 s after the cut-off.
   */
  VA267(
      "Dossier de lancement VA267",
      List.of(
          instant(Metric.BOOSTER_CUTOFF, 145.0),
          altitude(Metric.BOOSTER_ALTITUDE, 87.0),
          instant(Metric.CORE_CUTOFF, 457.0),
          altitude(Metric.CORE_ALTITUDE, 265.0))),

  /**
   * The Falcon Heavy of Europa Clipper, launched on 14 October 2024 with none of its cores to be
   * recovered. Neither an altitude nor a speed was published of its climb.
   */
  EUROPA_CLIPPER(
      "Chronologie NASA d'Europa Clipper",
      List.of(instant(Metric.BOOSTER_CUTOFF, 183.0), instant(Metric.CORE_CUTOFF, 242.0)));

  private static final double INSTANT_MARGIN = 0.05;
  private static final double ALTITUDE_MARGIN = 0.10;

  /**
   * One published figure.
   *
   * @param metric what it is a figure of
   * @param value the figure, in the unit of the metric
   * @param margin how far from it a flight may be, as a fraction of it
   */
  record Published(Metric metric, double value, double margin) {}

  private final String source;
  private final List<Published> figures;

  RealFlight(String source, List<Published> figures) {
    this.source = source;
    this.figures = figures;
  }

  private static Published instant(Metric metric, double seconds) {
    return new Published(metric, seconds, INSTANT_MARGIN);
  }

  private static Published altitude(Metric metric, double kilometers) {
    return new Published(metric, kilometers, ALTITUDE_MARGIN);
  }

  List<Published> figures() {
    return figures;
  }

  /**
   * The range the published figure of a metric gives.
   *
   * @param metric the metric
   * @return the range, or {@code null} when nothing was published of that metric
   */
  Range rangeOf(Metric metric) {
    for (Published figure : figures) {
      if (figure.metric() == metric) {
        return Metric.around(figure.value(), figure.margin(), source);
      }
    }
    return null;
  }
}
