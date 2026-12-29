package com.smousseur.orbitlab.ui.mission.report;

import com.smousseur.orbitlab.simulation.mission.statistics.FlightBurn;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightCurves.Sample;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Burn;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Chart;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Curves;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Mark;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Series;
import java.util.List;
import java.util.function.ToDoubleFunction;
import org.hipparchus.util.FastMath;

/** Turns the samples of a phase into the charts the page draws, in units of their size. */
final class PhaseCurves {

  /** Under this acceleration (g), two decimals would draw stairs. */
  private static final double FAINT_ACCELERATION = 0.1;

  private PhaseCurves() {}

  /**
   * Puts charts on one time axis.
   *
   * @param title the title of the block
   * @param samples the samples the charts were made of
   * @param charts the charts, from top to bottom
   * @param marks what happens at a date
   * @param burns the burns to zoom on
   * @return the block
   */
  static Curves over(
      String title, List<Sample> samples, List<Chart> charts, List<Mark> marks, List<Burn> burns) {
    return new Curves(
        title,
        toMillisecond(samples.getFirst().seconds()),
        toMillisecond(samples.getLast().seconds()),
        samples.stream().mapToDouble(sample -> toMillisecond(sample.seconds())).toArray(),
        charts,
        marks,
        burns);
  }

  static Burn burn(String name, FlightBurn burn) {
    return new Burn(name, toMillisecond(burn.startSeconds()), toMillisecond(burn.endSeconds()));
  }

  static Chart thrust(List<Sample> samples) {
    double highest = highest(samples, Sample::thrust);
    if (highest >= ReportText.MEGANEWTON) {
      return chart(samples, "Thrust", "MN", 2, 1e-6, Sample::thrust);
    }
    return highest >= ReportText.KILONEWTON
        ? chart(samples, "Thrust", "kN", 0, 1e-3, Sample::thrust)
        : chart(samples, "Thrust", "N", 0, 1.0, Sample::thrust);
  }

  static Chart acceleration(List<Sample> samples) {
    int decimals = highest(samples, Sample::loadFactor) < FAINT_ACCELERATION ? 4 : 2;
    return chart(samples, "Acceleration", "g", decimals, 1.0, Sample::loadFactor);
  }

  /**
   * Draws the altitude.
   *
   * @param samples the samples
   * @param figure what it is counted from: the ground, or the radius of the equator like the
   *     altitude a mission is asked for
   * @return its chart
   */
  static Chart altitude(List<Sample> samples, ToDoubleFunction<Sample> figure) {
    int decimals = highest(samples, figure) < 1e6 ? 1 : 0;
    return chart(samples, "Altitude", "km", decimals, 1e-3, figure);
  }

  static Chart chart(
      List<Sample> samples,
      String title,
      String unit,
      int decimals,
      double scale,
      ToDoubleFunction<Sample> figure) {
    return new Chart(
        title, unit, decimals, List.of(new Series(null, values(samples, decimals, scale, figure))));
  }

  /** The values of a curve, two decimals finer than they are read: finer would only weigh. */
  static double[] values(
      List<Sample> samples, int decimals, double scale, ToDoubleFunction<Sample> figure) {
    double precision = FastMath.pow(10.0, decimals + 2);
    return samples.stream()
        .mapToDouble(
            sample -> FastMath.rint(figure.applyAsDouble(sample) * scale * precision) / precision)
        .toArray();
  }

  private static double highest(List<Sample> samples, ToDoubleFunction<Sample> figure) {
    return samples.stream().mapToDouble(figure).max().orElse(0.0);
  }

  /** Every date of the curves goes through here: the page compares them with one another. */
  private static double toMillisecond(double seconds) {
    return FastMath.rint(seconds * 1_000.0) / 1_000.0;
  }
}
