package com.smousseur.orbitlab.simulation;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import org.hipparchus.CalculusFieldElement;
import org.hipparchus.util.FastMath;
import org.orekit.frames.FieldTransform;
import org.orekit.frames.ShiftingTransformProvider;
import org.orekit.frames.StaticTransform;
import org.orekit.frames.Transform;
import org.orekit.frames.TransformProvider;
import org.orekit.time.AbsoluteDate;
import org.orekit.time.FieldAbsoluteDate;
import org.orekit.utils.AngularDerivativesFilter;
import org.orekit.utils.CartesianDerivativesFilter;

/**
 * Interpolates a slow and costly transform between nodes held at fixed dates: whole numbers of
 * steps from J2000.
 *
 * <p><b>Why not {@link ShiftingTransformProvider}</b>, which interpolates the same way. It lays its
 * nodes from the first date it is asked for. What it answers then depends on what the process asked
 * before: the ground moves by less than a micrometre, which is nothing for a flight, but enough for
 * the search of an ascent to settle on another one when two are worth the same. Measured on a
 * Falcon Heavy to a low orbit: 6 m/s of losses and 100 kg of propellant between two computations of
 * one mission. Here the answer is a function of the date alone.
 *
 * <p>Thread-safe: the candidates of a search are flown side by side, and share it.
 */
final class FixedGridTransformProvider implements TransformProvider {

  private final TransformProvider raw;
  private final double step;
  private final int points;
  private final int maxHeld;

  /** The raw transform at each step: consecutive nodes share all of theirs but one. */
  private final Map<Long, Transform> samples = new ConcurrentHashMap<>();

  /** The transform at each step with its derivatives, which the raw one does not give. */
  private final Map<Long, Transform> nodes = new ConcurrentHashMap<>();

  /**
   * Lays a grid over a transform.
   *
   * @param raw the transform to interpolate; its rotation rate is not read, but derived
   * @param step the time between two nodes (s)
   * @param points the number of raw transforms a node is interpolated from
   * @param maxHeld the number of nodes past which they are all forgotten; what a node says does not
   *     depend on when it was computed, so forgetting one only costs its computation
   */
  FixedGridTransformProvider(TransformProvider raw, double step, int points, int maxHeld) {
    this.raw = Objects.requireNonNull(raw, "raw");
    this.step = step;
    this.points = points;
    this.maxHeld = maxHeld;
  }

  @Override
  public Transform getTransform(AbsoluteDate date) {
    Transform node = nearestNode(date);
    return node.shiftedBy(date.durationFrom(node.getDate()));
  }

  @Override
  public StaticTransform getStaticTransform(AbsoluteDate date) {
    Transform node = nearestNode(date);
    return node.staticShiftedBy(date.durationFrom(node.getDate()));
  }

  @Override
  public <T extends CalculusFieldElement<T>> FieldTransform<T> getTransform(
      FieldAbsoluteDate<T> date) {
    Transform node = nearestNode(date.toAbsoluteDate());
    return new FieldTransform<>(date.getField(), node).shiftedBy(date.durationFrom(node.getDate()));
  }

  private Transform nearestNode(AbsoluteDate date) {
    long index = FastMath.round(date.durationFrom(AbsoluteDate.J2000_EPOCH) / step);
    Transform held = nodes.get(index);
    if (held != null) {
      return held;
    }
    if (nodes.size() >= maxHeld) {
      nodes.clear();
      samples.clear();
    }
    return nodes.computeIfAbsent(index, this::interpolate);
  }

  private Transform interpolate(long index) {
    List<Transform> around = new ArrayList<>(points);
    long first = index - points / 2;
    for (long i = first; i < first + points; i++) {
      around.add(samples.computeIfAbsent(i, k -> raw.getTransform(dateOf(k))));
    }
    return Transform.interpolate(
        dateOf(index), CartesianDerivativesFilter.USE_PVA, AngularDerivativesFilter.USE_R, around);
  }

  private AbsoluteDate dateOf(long index) {
    return AbsoluteDate.J2000_EPOCH.shiftedBy(index * step);
  }
}
