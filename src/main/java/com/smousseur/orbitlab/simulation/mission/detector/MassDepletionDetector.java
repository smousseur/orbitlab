package com.smousseur.orbitlab.simulation.mission.detector;

import org.hipparchus.util.FastMath;
import org.orekit.propagation.SpacecraftState;
import org.orekit.propagation.events.AbstractDetector;
import org.orekit.propagation.events.EventDetectionSettings;
import org.orekit.propagation.events.handlers.ContinueOnEvent;
import org.orekit.propagation.events.handlers.EventHandler;

/**
 * Stops propagation when spacecraft mass drops to the minimum allowable mass (i.e. all available
 * propellant for the current stage has been consumed).
 */
public class MassDepletionDetector extends AbstractDetector<MassDepletionDetector> {

  private final double minAllowableMass;

  /**
   * Creates a mass depletion detector that triggers when spacecraft mass drops to the floor value.
   *
   * @param minAllowableMass floor mass in kg (dry stage + upper stages + payload)
   */
  public MassDepletionDetector(double minAllowableMass) {
    super(1.0, 1e-6, DEFAULT_MAX_ITER, new ContinueOnEvent());
    this.minAllowableMass = minAllowableMass;
  }

  private MassDepletionDetector(
      EventDetectionSettings settings, EventHandler handler, double minAllowableMass) {
    super(settings, handler);
    this.minAllowableMass = minAllowableMass;
  }

  @Override
  protected MassDepletionDetector create(
      EventDetectionSettings detectionSettings, EventHandler newHandler) {
    return new MassDepletionDetector(detectionSettings, newHandler, minAllowableMass);
  }

  /**
   * Switching function: positive when mass is above floor, negative when below. The sign changes at
   * the exact moment the propellant runs out.
   *
   * <p><b>Never zero.</b> A spacecraft on the floor itself counts as above it. The integrator
   * starts a propagation by reading the sign of each function, and while it reads zero it moves on
   * by half a microsecond and reads again, with no end: a spacecraft whose tank is already empty
   * coasts at a constant mass, so the zero never goes away and the propagation never starts.
   * Counted as above the floor, the coast is flown, and an engine lit on it is stopped at its
   * ignition.
   *
   * <p>The value given there is the smallest difference between two masses, and not the smallest
   * number: the root solver multiplies the values of both ends of an interval to check that their
   * signs differ, and with {@link Double#MIN_VALUE} that product rounds to zero. Measured on burns
   * that end on the floor, 4 % of them then failed.
   */
  @Override
  public double g(SpacecraftState state) {
    double margin = state.getMass() - minAllowableMass;
    return margin == 0.0 ? FastMath.ulp(minAllowableMass) : margin;
  }
}
