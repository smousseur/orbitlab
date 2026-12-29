package com.smousseur.orbitlab.simulation.mission.detector;

import com.smousseur.orbitlab.simulation.Physics;
import java.util.Objects;
import org.hipparchus.util.FastMath;
import org.orekit.models.earth.atmosphere.Atmosphere;
import org.orekit.propagation.SpacecraftState;
import org.orekit.propagation.numerical.NumericalPropagator;
import org.orekit.propagation.sampling.OrekitFixedStepHandler;
import org.orekit.utils.Constants;

/**
 * Records the highest dynamic pressure met during a flight, and the highest side load. One instance
 * can be armed on several propagators in turn: the peaks are then those of the whole flight, which
 * is what an ascent split into phases needs.
 *
 * <p>It is a step handler rather than an event detector because it only reads the flight: a handler
 * is served from the integrator's interpolation, so arming it cannot move the trajectory.
 */
public final class PeakDynamicPressureTracker implements OrekitFixedStepHandler {

  /**
   * Sampling step (s). The pressure of an ascent rises and falls over a minute around its peak, so
   * a sample falls within a second of it.
   */
  private static final double SAMPLE_STEP_SECONDS = 2.0;

  /**
   * Above this altitude the pressure is not worth evaluating: even at orbital speed the air of 100
   * km exerts under twenty pascals, against tens of thousands at the peak of an ascent.
   */
  private static final double CEILING_METERS = 100_000.0;

  private final Atmosphere atmosphere;
  private double peak;
  private double peakSideLoad;

  /**
   * Creates a tracker that has met no pressure yet.
   *
   * @param atmosphere the atmosphere the flight goes through
   */
  public PeakDynamicPressureTracker(Atmosphere atmosphere) {
    this.atmosphere = Objects.requireNonNull(atmosphere, "atmosphere");
  }

  /**
   * Has this tracker follow a propagation, keeping the peak of those it followed before.
   *
   * @param propagator the propagator about to fly
   */
  public void arm(NumericalPropagator propagator) {
    propagator.getMultiplexer().add(SAMPLE_STEP_SECONDS, this);
  }

  @Override
  public void handleStep(SpacecraftState state) {
    double altitude = state.getPosition().getNorm() - Constants.WGS84_EARTH_EQUATORIAL_RADIUS;
    if (altitude < CEILING_METERS) {
      double pressure = Physics.dynamicPressure(state, atmosphere);
      peak = FastMath.max(peak, pressure);
      peakSideLoad = FastMath.max(peakSideLoad, pressure * Physics.windAngle(state, atmosphere));
    }
  }

  /**
   * The highest dynamic pressure met so far.
   *
   * @return the peak (Pa), zero before anything is flown
   */
  public double peak() {
    return peak;
  }

  /**
   * The highest side load met so far: the pressure times the {@link Physics#windAngle angle}
   * between the thrust and the wind. A launcher bends under it, where the pressure alone pushes on
   * its nose. It is not met together with the peak of pressure.
   *
   * @return the side load (Pa·rad), zero before anything is flown
   */
  public double peakSideLoad() {
    return peakSideLoad;
  }
}
