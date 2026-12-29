package com.smousseur.orbitlab.simulation.mission.statistics;

import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.flight.FlightContext;
import com.smousseur.orbitlab.simulation.gravity.GravitationalContext;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemeris;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemerisPoint;
import java.util.ArrayList;
import java.util.List;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.hipparchus.util.FastMath;
import org.orekit.orbits.CartesianOrbit;
import org.orekit.propagation.SpacecraftState;
import org.orekit.propagation.numerical.NumericalPropagator;
import org.orekit.utils.PVCoordinates;

/**
 * The orbit a vehicle is on at a date, had it fired nothing from there: what a burn leaves it on.
 *
 * <p>It is measured like the {@link FlownOrbit} the mission is judged on, over a full revolution
 * and from the radius of the equator, but on a revolution that was not flown: most of the orbits of
 * a flight end at the next burn, before they close. Its osculating elements would not do: over one
 * revolution the field of the Earth moves them by as much as 18 km, which the reader of the page
 * would hold against the verdict.
 *
 * <p>The revolution is flown on the production propagator without its drag, which would bring an
 * orbit that dips into the air down before its end.
 *
 * @param body the body it goes around
 * @param lowestHeight its lowest height above the radius of the equator (m), negative when the
 *     trajectory meets the ground
 * @param highestHeight its highest one (m), infinite on a trajectory that never comes back
 * @param inclinationDeg its inclination to the equator of the frame it is flown in (degrees)
 */
public record FreeOrbit(
    SolarSystemBody body, double lowestHeight, double highestHeight, double inclinationDeg) {

  private static final int SAMPLES = 360;

  /** How far from a sample a date may fall and still be its date (s). */
  private static final double SAME_DATE = 1e-6;

  private FreeOrbit(FlownOrbit flown) {
    this(flown.body(), flown.lowestHeight(), flown.highestHeight(), flown.inclinationDeg());
  }

  /**
   * Measures the orbit left at a date.
   *
   * @param ephemeris the raw ephemeris that was flown
   * @param seconds the date, which is that of a cutoff (s since lift-off)
   * @return the orbit, from the first sample at or after that date
   */
  public static FreeOrbit after(MissionEphemeris ephemeris, double seconds) {
    MissionEphemerisPoint start = firstAt(ephemeris, seconds);
    GravitationalContext context = BurnTimeline.contextOf(start.arc().body());
    double period = FlightReader.orbitalPeriod(start, context);
    return Double.isFinite(period)
        ? overARevolution(start, context, period)
        : osculating(start, context);
  }

  /**
   * Measures the orbit each burn of a flight leaves it on.
   *
   * <p>The final orbit is flown for a whole revolution: it is the one already measured, for the
   * page to give the same figures wherever it speaks of it.
   *
   * @param ephemeris the raw ephemeris that was flown
   * @param flight its statistics
   * @return one orbit per burn, in flight order
   */
  public static List<FreeOrbit> afterEachBurn(MissionEphemeris ephemeris, FlightStatistics flight) {
    List<FlightBurn> burns = flight.burns();
    List<FreeOrbit> orbits =
        new ArrayList<>(burns.stream().map(burn -> after(ephemeris, burn.endSeconds())).toList());
    FlownOrbit judged = flight.finalOrbit();
    if (judged != null) {
      int last = burns.size() - 1;
      while (last >= 0 && burns.get(last).startSeconds() >= judged.startSeconds()) {
        last--;
      }
      if (last >= 0) {
        orbits.set(last, new FreeOrbit(judged));
      }
    }
    return orbits;
  }

  private static MissionEphemerisPoint firstAt(MissionEphemeris ephemeris, double seconds) {
    List<MissionEphemerisPoint> points = ephemeris.allPoints();
    return points.stream()
        .filter(point -> point.time().durationFrom(ephemeris.startDate()) >= seconds - SAME_DATE)
        .findFirst()
        .orElse(points.getLast());
  }

  private static FreeOrbit overARevolution(
      MissionEphemerisPoint start, GravitationalContext context, double period) {
    NumericalPropagator propagator =
        OrekitService.get()
            .createOptimizationPropagator(new FlightContext(context), OrekitService.COAST_MAX_STEP);
    CartesianOrbit orbit =
        new CartesianOrbit(
            new PVCoordinates(start.position(), start.velocity()),
            start.arc().frame(),
            start.time(),
            context.mu());
    propagator.setInitialState(new SpacecraftState(orbit).withMass(start.mass()));
    Measure measure = new Measure();
    propagator.getMultiplexer().add(period / SAMPLES, measure::add);
    propagator.propagate(start.time().shiftedBy(period));
    double equator = context.equatorialRadius();
    return new FreeOrbit(
        context.body(),
        measure.lowestRadius - equator,
        measure.highestRadius - equator,
        FastMath.toDegrees(measure.inclinations / measure.samples));
  }

  /** What an orbit that does not close, or closes under the ground, still has. */
  private static FreeOrbit osculating(MissionEphemerisPoint start, GravitationalContext context) {
    Vector3D momentum = Vector3D.crossProduct(start.position(), start.velocity());
    double semiLatusRectum = momentum.getNormSq() / context.mu();
    double inverseAxis =
        2.0 / start.position().getNorm() - start.velocity().getNormSq() / context.mu();
    double eccentricity = FastMath.sqrt(FastMath.max(0.0, 1.0 - semiLatusRectum * inverseAxis));
    double equator = context.equatorialRadius();
    return new FreeOrbit(
        context.body(),
        semiLatusRectum / (1.0 + eccentricity) - equator,
        inverseAxis > 0.0
            ? semiLatusRectum / (1.0 - eccentricity) - equator
            : Double.POSITIVE_INFINITY,
        FastMath.toDegrees(Vector3D.angle(Vector3D.PLUS_K, momentum)));
  }

  /**
   * Whether the vehicle never comes back.
   *
   * @return {@code true} for a trajectory that is not closed
   */
  public boolean isOpen() {
    return Double.isInfinite(highestHeight);
  }

  /**
   * Whether the vehicle falls back before a revolution.
   *
   * @return {@code true} for a closed trajectory that meets the ground
   */
  public boolean isSuborbital() {
    return !isOpen() && lowestHeight < 0.0;
  }

  /** What is kept of the samples of a revolution. */
  private static final class Measure {

    private double lowestRadius = Double.POSITIVE_INFINITY;
    private double highestRadius = Double.NEGATIVE_INFINITY;
    private double inclinations;
    private int samples;

    private void add(SpacecraftState state) {
      double radius = state.getPosition().getNorm();
      lowestRadius = FastMath.min(lowestRadius, radius);
      highestRadius = FastMath.max(highestRadius, radius);
      inclinations +=
          Vector3D.angle(
              Vector3D.PLUS_K,
              Vector3D.crossProduct(state.getPosition(), state.getPVCoordinates().getVelocity()));
      samples++;
    }
  }
}
