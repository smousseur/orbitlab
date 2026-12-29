package com.smousseur.orbitlab.simulation.mission.statistics;

import java.util.ArrayDeque;
import java.util.BitSet;
import java.util.Deque;
import java.util.List;
import org.hipparchus.util.FastMath;

/**
 * Picks the points that are enough to draw several curves of one date axis: joined by straight
 * lines, they pass within a tolerance of every point left out.
 */
final class Thinning {

  private Thinning() {}

  /**
   * @param dates the dates of the points, never decreasing
   * @param values the curves, each with one value per date; one that is {@code NaN} is not looked
   *     at
   * @param tolerances how far each curve may pass from a point left out
   * @return the indices of the points to keep: both ends, the first highest and lowest value of
   *     each curve, and whatever the tolerances ask for
   */
  static List<Integer> keep(double[] dates, double[][] values, double[] tolerances) {
    BitSet kept = new BitSet(dates.length);
    kept.set(0);
    kept.set(dates.length - 1);
    for (double[] curve : values) {
      keepExtremes(kept, curve);
    }
    Deque<int[]> stretches = new ArrayDeque<>();
    int from = 0;
    for (int to = kept.nextSetBit(1); to > 0; to = kept.nextSetBit(to + 1)) {
      stretches.push(new int[] {from, to});
      from = to;
    }
    while (!stretches.isEmpty()) {
      int[] stretch = stretches.pop();
      int farthest = farthest(dates, values, tolerances, stretch[0], stretch[1]);
      if (farthest > 0) {
        kept.set(farthest);
        stretches.push(new int[] {stretch[0], farthest});
        stretches.push(new int[] {farthest, stretch[1]});
      }
    }
    return kept.stream().boxed().toList();
  }

  private static void keepExtremes(BitSet kept, double[] curve) {
    int lowest = 0;
    int highest = 0;
    for (int i = 1; i < curve.length; i++) {
      lowest = curve[i] < curve[lowest] ? i : lowest;
      highest = curve[i] > curve[highest] ? i : highest;
    }
    kept.set(lowest);
    kept.set(highest);
  }

  /**
   * The point a straight line between two others passes the farthest from.
   *
   * @return its index, or 0 when every point is within the tolerances
   */
  private static int farthest(
      double[] dates, double[][] values, double[] tolerances, int from, int to) {
    int farthest = 0;
    double worst = 1.0;
    double length = dates[to] - dates[from];
    for (int i = from + 1; i < to; i++) {
      double share = length > 0.0 ? (dates[i] - dates[from]) / length : 0.0;
      for (int c = 0; c < values.length; c++) {
        double line = values[c][from] + share * (values[c][to] - values[c][from]);
        double gap = FastMath.abs(values[c][i] - line) / tolerances[c];
        if (gap > worst) {
          worst = gap;
          farthest = i;
        }
      }
    }
    return farthest;
  }
}
