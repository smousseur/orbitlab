package com.smousseur.orbitlab.simulation.mission.statistics;

import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.simulation.Physics;
import com.smousseur.orbitlab.simulation.flight.StandardAtmosphere;
import com.smousseur.orbitlab.simulation.gravity.GravitationalContext;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemeris;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemerisPoint;
import com.smousseur.orbitlab.simulation.mission.stage.StageNames;
import com.smousseur.orbitlab.simulation.mission.vehicle.ActiveStageInfo;
import com.smousseur.orbitlab.simulation.mission.vehicle.StagePropellant;
import com.smousseur.orbitlab.simulation.mission.vehicle.Vehicle;
import com.smousseur.orbitlab.simulation.mission.vehicle.VehicleStack;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.BurnProfile;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.stage.StageRole;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.hipparchus.util.FastMath;
import org.hipparchus.util.MathUtils;
import org.orekit.models.earth.atmosphere.Atmosphere;
import org.orekit.time.AbsoluteDate;
import org.orekit.utils.Constants;

/**
 * Reads {@link FlightStatistics} off the samples of one trajectory.
 *
 * <p>It works on the pairs of consecutive samples, like {@link BurnTimeline}, whose burns it
 * reuses: a pair either belongs to one of them, drops mass at a single date, or passes time without
 * firing.
 */
final class FlightReader {

  /** The index of a pair no burn fires over. */
  private static final int NO_BURN = -1;

  private static final int NO_SAMPLE = -1;

  /**
   * Above this altitude the dynamic pressure is not worth evaluating: at orbital speed the air of
   * 150 km exerts less than a tenth of a pascal, against tens of thousands at the peak.
   */
  private static final double AIR_CEILING_METERS = 150_000.0;

  /**
   * The booster separation lasts one millisecond, around which the model cuts the engines for two
   * or three. Engines off for no longer than this are not drawn as cut.
   */
  private static final double SHORTEST_CUTOFF_SECONDS = 0.01;

  /** Below this ground speed the direction of flight is noise, and the vehicle climbs straight. */
  private static final double STANDSTILL_SPEED = 1.0;

  private static final Vector3D EARTH_SPIN =
      new Vector3D(0.0, 0.0, Constants.WGS84_EARTH_ANGULAR_VELOCITY);

  /**
   * The pairs of samples one burn fires over.
   *
   * @param firstPair the index of its first pair, which is that of the pair's first sample
   * @param lastPair the index of its last pair
   * @param stage the active stage, one for the whole burn
   */
  private record Span(int firstPair, int lastPair, ActiveStageInfo stage) {}

  /**
   * The samples of a coast, from the end of one burn to the start of the next.
   *
   * @param first the index of its first sample
   * @param last the index of its last sample
   */
  private record Coast(int first, int last) {}

  private final MissionEphemeris ephemeris;
  private final Vehicle vehicle;
  private final Atmosphere atmosphere;
  private final List<MissionEphemerisPoint> points;
  private final double[] seconds;
  private final List<BurnTimeline.Burn> burns;
  private final int[] burnOfPair;
  private final List<Span> spans;

  /**
   * Prepares the reading of a trajectory.
   *
   * @param ephemeris the raw ephemeris that was flown
   * @param vehicle the vehicle that flew it, as loaded at lift-off
   * @param atmosphere the Earth's atmosphere, or {@code null} for a flight without one
   */
  FlightReader(MissionEphemeris ephemeris, Vehicle vehicle, Atmosphere atmosphere) {
    this.ephemeris = Objects.requireNonNull(ephemeris, "ephemeris");
    this.vehicle = Objects.requireNonNull(vehicle, "vehicle");
    this.atmosphere = atmosphere;
    this.points = ephemeris.allPoints();
    this.seconds = new double[points.size()];
    for (int i = 0; i < seconds.length; i++) {
      seconds[i] = points.get(i).time().durationFrom(ephemeris.startDate());
    }
    this.burns = BurnTimeline.of(ephemeris, vehicle).burns();
    this.burnOfPair = new int[points.size() - 1];
    this.spans = new ArrayList<>(burns.size());
    assignPairsToBurns();
  }

  FlightStatistics read() {
    List<FlightJettison> jettisons = jettisons();
    Coast finalCoast = finalCoast();
    FlownOrbit finalOrbit = firstRevolution(finalCoast);
    return new FlightStatistics(
        seconds[seconds.length - 1],
        ephemeris.isComplete(),
        massBalance(jettisons),
        phases(),
        flightBurns(),
        jettisons,
        tanks(),
        ascent(),
        finalOrbit,
        finalOrbit == null ? orbitedBody(finalCoast) : null,
        closestApproach());
  }

  /**
   * Reads the curves of the whole flight.
   *
   * @return the curves, with every sample
   */
  FlightCurves readCurves() {
    CurveRuns runs = new CurveRuns();
    for (int k = 0; k < burnOfPair.length; k++) {
      if (pairSeconds(k) <= 0.0 || !points.get(k).arc().equals(points.get(k + 1).arc())) {
        continue;
      }
      if (fires(k)) {
        addFiringPair(runs, k);
      } else {
        addCoast(runs, k, seconds[k], seconds[k + 1]);
      }
    }
    return new FlightCurves(runs.done());
  }

  /** The samples read so far, cut into runs wherever the burn or the body changes. */
  private static final class CurveRuns {

    private final List<FlightCurves.Run> done = new ArrayList<>();
    private final List<FlightCurves.Sample> current = new ArrayList<>();
    private int burn;
    private SolarSystemBody body;

    void add(int burn, SolarSystemBody body, FlightCurves.Sample sample) {
      if (burn != this.burn || body != this.body) {
        close();
        this.burn = burn;
        this.body = body;
      }
      if (current.isEmpty() || !current.getLast().equals(sample)) {
        current.add(sample);
      }
    }

    List<FlightCurves.Run> done() {
      close();
      return done;
    }

    private void close() {
      if (!current.isEmpty()) {
        done.add(new FlightCurves.Run(body, current));
        current.clear();
      }
    }
  }

  /**
   * Adds a pair the engine fires over: its thrust from end to end, and nothing over the part of it
   * the engine is off. Its end carries the load factor {@link #flightBurnOf} reads the peak from.
   */
  private void addFiringPair(CurveRuns runs, int k) {
    BurnTimeline.Burn burn = burns.get(burnOfPair[k]);
    Span span = spans.get(burnOfPair[k]);
    SolarSystemBody body = points.get(k).arc().body();
    double from = FastMath.max(seconds[k], secondsAt(burn.start()));
    double to = FastMath.min(seconds[k + 1], secondsAt(burn.end()));
    double thrust = pairThrust(k, burn, span);
    addCoast(runs, k, seconds[k], from);
    if (k == span.firstPair()) {
      runs.add(burnOfPair[k], body, sampleAt(k, from, thrust, loadFactor(thrust, k)));
    }
    double atEnd = loadFactor(endThrust(k, thrust, span), k + 1);
    runs.add(burnOfPair[k], body, sampleAt(k, to, thrust, atEnd));
    addCoast(runs, k, to, seconds[k + 1]);
  }

  /** Adds a part of a pair nothing fires over, unless it is of a cutoff too short to be drawn. */
  private void addCoast(CurveRuns runs, int k, double from, double to) {
    if (to > from && cutoffSecondsAt(0.5 * (from + to)) > SHORTEST_CUTOFF_SECONDS) {
      SolarSystemBody body = points.get(k).arc().body();
      runs.add(NO_BURN, body, sampleAt(k, from, 0.0, 0.0));
      runs.add(NO_BURN, body, sampleAt(k, to, 0.0, 0.0));
    }
  }

  /**
   * How long the engines are off around a date none of them runs at.
   *
   * @return the time between the two burns around it, without end before the first burn of the
   *     flight and after the last
   */
  private double cutoffSecondsAt(double date) {
    for (int i = 1; i < burns.size(); i++) {
      double cutoff = secondsAt(burns.get(i - 1).end());
      double ignition = secondsAt(burns.get(i).start());
      if (cutoff <= date && date <= ignition) {
        return ignition - cutoff;
      }
    }
    return Double.POSITIVE_INFINITY;
  }

  /** What is flown at a date inside a pair, on a straight line between its two samples. */
  private FlightCurves.Sample sampleAt(int k, double at, double thrust, double loadFactor) {
    MissionEphemerisPoint a = points.get(k);
    MissionEphemerisPoint b = points.get(k + 1);
    double share = (at - seconds[k]) / (seconds[k + 1] - seconds[k]);
    return new FlightCurves.Sample(
        at,
        between(a.altitudeMeters(), b.altitudeMeters(), share),
        between(height(a), height(b), share),
        between(a.velocity().getNorm(), b.velocity().getNorm(), share),
        between(groundSpeed(a), groundSpeed(b), share),
        thrust,
        loadFactor,
        between(dynamicPressure(a), dynamicPressure(b), share));
  }

  /** The two ends are given back as they are: a curve goes through the samples to the bit. */
  private static double between(double a, double b, double share) {
    if (share <= 0.0) {
      return a;
    }
    return share >= 1.0 ? b : a + share * (b - a);
  }

  /** A burn never ends at or before the start of its last pair, so the dates alone assign pairs. */
  private void assignPairsToBurns() {
    int burn = 0;
    int first = NO_BURN;
    int last = NO_BURN;
    for (int k = 0; k < burnOfPair.length; k++) {
      burnOfPair[k] = NO_BURN;
      if (!points.get(k).propulsive() || pairSeconds(k) <= 0.0 || massLoss(k) <= 0.0) {
        continue;
      }
      int previous = burn;
      while (burns.get(burn).end().compareTo(points.get(k).time()) <= 0) {
        burn++;
      }
      if (burn != previous) {
        spans.add(spanOf(first, last));
        first = NO_BURN;
      }
      burnOfPair[k] = burn;
      first = first == NO_BURN ? k : first;
      last = k;
    }
    if (first != NO_BURN) {
      spans.add(spanOf(first, last));
    }
  }

  private Span spanOf(int firstPair, int lastPair) {
    return new Span(firstPair, lastPair, vehicle.resolveActiveStage(points.get(firstPair).mass()));
  }

  private MassBalance massBalance(List<FlightJettison> jettisons) {
    double burnt = 0.0;
    for (int k = 0; k < burnOfPair.length; k++) {
      burnt += fires(k) ? massLoss(k) : 0.0;
    }
    double dropped = jettisons.stream().mapToDouble(FlightJettison::mass).sum();
    return new MassBalance(points.getFirst().mass(), burnt, dropped, points.getLast().mass());
  }

  private List<FlightPhase> phases() {
    List<FlightPhase> phases = new ArrayList<>();
    int first = 0;
    for (int i = 1; i <= points.size(); i++) {
      boolean ends =
          i == points.size() || !points.get(i).stageName().equals(points.get(first).stageName());
      if (ends) {
        phases.add(phaseOf(first, i - 1));
        first = i;
      }
    }
    return phases;
  }

  private FlightPhase phaseOf(int first, int last) {
    double deltaV = 0.0;
    double propellant = 0.0;
    for (int k = first; k <= last && k < burnOfPair.length; k++) {
      if (fires(k)) {
        deltaV += pairDeltaV(k);
        propellant += massLoss(k);
      }
    }
    MissionEphemerisPoint end = points.get(last);
    return new FlightPhase(
        end.stageName(),
        seconds[first],
        seconds[last] - seconds[first],
        deltaV,
        propellant,
        end.altitudeMeters(),
        end.velocity().getNorm());
  }

  private List<FlightBurn> flightBurns() {
    List<FlightBurn> flown = new ArrayList<>(burns.size());
    for (int i = 0; i < burns.size(); i++) {
      flown.add(flightBurnOf(burns.get(i), spans.get(i)));
    }
    return flown;
  }

  private FlightBurn flightBurnOf(BurnTimeline.Burn burn, Span span) {
    double propellant = 0.0;
    double thrust = 0.0;
    double peak = 0.0;
    double peakSeconds = Double.NaN;
    for (int k = span.firstPair(); k <= span.lastPair(); k++) {
      if (!fires(k)) {
        continue;
      }
      propellant += massLoss(k);
      double pairThrust = pairThrust(k, burn, span);
      thrust = FastMath.max(thrust, pairThrust);
      double atPairEnd = loadFactor(endThrust(k, pairThrust, span), k + 1);
      if (atPairEnd > peak) {
        peak = atPairEnd;
        peakSeconds = FastMath.min(seconds[k + 1], secondsAt(burn.end()));
      }
    }
    return new FlightBurn(
        points.get(span.firstPair()).stageName(),
        secondsAt(burn.start()),
        burn.end().durationFrom(burn.start()),
        burn.stageIndex(),
        burn.role(),
        burn.deltaV(),
        propellant,
        thrust,
        peak,
        peakSeconds);
  }

  /** The load factor a thrust gives the vehicle at a sample, in g. */
  private double loadFactor(double thrust, int sample) {
    return thrust / points.get(sample).mass() / Constants.G0_STANDARD_GRAVITY;
  }

  /**
   * The thrust at the end of a pair, where its load factor peaks: the thrust measured is the mean
   * over the pair, and is carried to its end by what the launcher asks of the engine there and at
   * its start.
   *
   * <p>Capped at what is asked at that end. In the pair a limit starts holding in, the thrust is
   * steady and then falls: its mean is above that of its two ends, and a flight held at 6 g would
   * read 6.01.
   */
  private double endThrust(int k, double pairThrust, Span span) {
    double before = span.stage().thrustFraction(seconds[k], points.get(k).mass());
    double after = span.stage().thrustFraction(seconds[k + 1], points.get(k + 1).mass());
    double asked = after * span.stage().propulsion().thrust() - airTake(k, span);
    return FastMath.min(pairThrust * after / (0.5 * (before + after)), asked);
  }

  /**
   * The thrust over a pair, from the mass it lost while the engine was actually running: an engine
   * that ignites or cuts off inside a pair runs for only part of it. Capped at the highest thrust
   * the engine is meant to reach, which a pair a hair long would otherwise exceed by rounding, and
   * less what the air takes on the nozzles.
   */
  private double pairThrust(int k, BurnTimeline.Burn burn, Span span) {
    double from = FastMath.max(seconds[k], secondsAt(burn.start()));
    double to = FastMath.min(seconds[k + 1], secondsAt(burn.end()));
    double measured = massLoss(k) / (to - from) * pairExhaustVelocity(k, span);
    BurnProfile profile = span.stage().propulsion().profile();
    double highest =
        span.stage().propulsion().thrust()
            * FastMath.max(profile.thrustLevel(seconds[k]), profile.thrustLevel(seconds[k + 1]));
    double inVacuum = to > from ? FastMath.min(measured, highest) : highest;
    return inVacuum - airTake(k, span);
  }

  private double airTake(int k, Span span) {
    if (atmosphere == null) {
      return 0.0;
    }
    double altitude = 0.5 * (points.get(k).altitudeMeters() + points.get(k + 1).altitudeMeters());
    return span.stage().propulsion().nozzleExitArea() * StandardAtmosphere.pressure(altitude);
  }

  private double pairExhaustVelocity(int k, Span span) {
    return span.stage().exhaustVelocity(0.5 * (seconds[k] + seconds[k + 1]));
  }

  private List<FlightJettison> jettisons() {
    List<FlightJettison> jettisons = new ArrayList<>();
    for (int k = 0; k < burnOfPair.length; k++) {
      if (pairSeconds(k) > 0.0 || massLoss(k) <= 0.0) {
        continue;
      }
      MissionEphemerisPoint before = points.get(k);
      ActiveStageInfo stage = vehicle.resolveActiveStage(before.mass());
      jettisons.add(
          new FlightJettison(
              seconds[k],
              stage.stageIndex(),
              stage.role(),
              massLoss(k),
              stage.dryMass(),
              FastMath.max(0.0, stage.remainingFuel(before.mass())),
              before.altitudeMeters(),
              before.velocity().getNorm()));
    }
    return jettisons;
  }

  /**
   * The tanks of the stack. The disposal reserve of a payload is neither in its load nor in its
   * capacity, but its engine burns it: here it counts as loaded, in a tank of its own size.
   */
  private List<StageTank> tanks() {
    List<Vehicle> entries =
        vehicle instanceof VehicleStack stack ? stack.vehicles() : List.of(vehicle);
    double[] burnt = new double[entries.size()];
    for (Span span : spans) {
      for (int k = span.firstPair(); k <= span.lastPair(); k++) {
        if (fires(k)) {
          chargeTanks(burnt, k, span.stage().stageIndex());
        }
      }
    }
    List<StageTank> tanks = new ArrayList<>(burnt.length);
    for (int i = 0; i < burnt.length; i++) {
      Vehicle entry = entries.get(i);
      double loaded = entry.getMass() - entry.dryMass();
      double reserve = loaded - entry.propellantLoad();
      tanks.add(
          new StageTank(
              i,
              vehicle.stagingPlan().roleAt(i),
              entry.propellantCapacity() + reserve,
              loaded,
              burnt[i]));
    }
    return tanks;
  }

  private void chargeTanks(double[] burnt, int k, int activeStage) {
    List<StagePropellant> before = vehicle.resolveStagePropellant(points.get(k).mass());
    List<StagePropellant> after = vehicle.resolveStagePropellant(points.get(k + 1).mass());
    double drawn = 0.0;
    for (int i = 0; i < burnt.length; i++) {
      double fromTank = before.get(i).residual() - after.get(i).residual();
      burnt[i] += fromTank;
      drawn += fromTank;
    }
    burnt[activeStage] += massLoss(k) - drawn;
  }

  /**
   * The sample the ascent ends at, which is the cutoff of the first burn of an upper stage.
   *
   * @return its index, or {@link #NO_SAMPLE} when no upper stage fires
   */
  private int ascentEnd() {
    for (int i = 0; i < burns.size(); i++) {
      if (burns.get(i).role() == StageRole.UPPER) {
        return spans.get(i).lastPair() + 1;
      }
    }
    return NO_SAMPLE;
  }

  private AscentStatistics ascent() {
    int endSample = ascentEnd();
    if (endSample == NO_SAMPLE) {
      return null;
    }

    double deltaV = 0.0;
    double gravityLoss = 0.0;
    double soundBarrier = Double.NaN;
    double peakPressure = Double.NaN;
    int peakSample = 0;
    for (int k = 0; k < endSample; k++) {
      if (pairSeconds(k) <= 0.0) {
        continue;
      }
      MissionEphemerisPoint point = points.get(k);
      deltaV += fires(k) ? pairDeltaV(k) : 0.0;
      gravityLoss += pairGravityLoss(k);
      if (Double.isNaN(soundBarrier)
          && groundSpeed(point) >= StandardAtmosphere.speedOfSound(point.altitudeMeters())) {
        soundBarrier = seconds[k];
      }
      if (atmosphere != null && point.altitudeMeters() < AIR_CEILING_METERS) {
        double pressure = dynamicPressure(point);
        if (Double.isNaN(peakPressure) || pressure > peakPressure) {
          peakPressure = pressure;
          peakSample = k;
        }
      }
    }

    boolean metAir = !Double.isNaN(peakPressure);
    MissionEphemerisPoint end = points.get(endSample);
    double heightSpeed = heightSpeed(end);
    double liftoffThrust =
        pairThrust(spans.getFirst().firstPair(), burns.getFirst(), spans.getFirst());
    return new AscentStatistics(
        liftoffThrust / points.getFirst().mass() / Constants.G0_STANDARD_GRAVITY,
        soundBarrier,
        peakPressure,
        metAir ? seconds[peakSample] : Double.NaN,
        metAir ? points.get(peakSample).altitudeMeters() : Double.NaN,
        seconds[endSample],
        end.altitudeMeters(),
        end.velocity().getNorm(),
        groundSpeed(end),
        groundSpeed(end) + heightSpeed,
        deltaV,
        gravityLoss - heightSpeed);
  }

  /**
   * Zero above {@link #AIR_CEILING_METERS} and around another body, {@code NaN} without an
   * atmosphere.
   */
  private double dynamicPressure(MissionEphemerisPoint point) {
    if (atmosphere == null) {
      return Double.NaN;
    }
    boolean inTheAir =
        point.arc().body() == SolarSystemBody.EARTH && point.altitudeMeters() < AIR_CEILING_METERS;
    return inTheAir
        ? Physics.dynamicPressure(
            point.time(), point.position(), point.velocity(), point.arc().frame(), atmosphere)
        : 0.0;
  }

  /**
   * The speed a vehicle would gain by falling, unpowered, to {@link
   * AscentStatistics#REFERENCE_ALTITUDE}: negative below it, {@code NaN} when it cannot climb
   * there.
   */
  private static double heightSpeed(MissionEphemerisPoint point) {
    GravitationalContext context = BurnTimeline.contextOf(point.arc().body());
    double reference = context.equatorialRadius() + AscentStatistics.REFERENCE_ALTITUDE;
    double energyGap = context.mu() * (1.0 / reference - 1.0 / point.position().getNorm());
    double speed = point.velocity().getNorm();
    return FastMath.sqrt(speed * speed + 2.0 * energyGap) - speed;
  }

  /** What gravity takes over a pair: its pull along the direction of flight over the ground. */
  private double pairGravityLoss(int k) {
    MissionEphemerisPoint a = points.get(k);
    MissionEphemerisPoint b = points.get(k + 1);
    double dt = pairSeconds(k);
    double speed = 0.5 * (groundSpeed(a) + groundSpeed(b));
    double climb = (b.altitudeMeters() - a.altitudeMeters()) / dt;
    double sine =
        speed < STANDSTILL_SPEED ? 1.0 : FastMath.max(-1.0, FastMath.min(1.0, climb / speed));
    double gravity = BurnTimeline.contextOf(a.arc().body()).mu() / a.position().getNormSq();
    return gravity * sine * dt;
  }

  /**
   * The coast the mission was flown for: the one its disposal ends, or the last one of a mission
   * without a disposal. No earlier coast stands in for it when it is short: that would measure the
   * parking orbit in place of the one asked for.
   */
  private Coast finalCoast() {
    int next = 0;
    while (next < spans.size() && !isDisposal(spans.get(next))) {
      next++;
    }
    return new Coast(
        next == 0 ? 0 : spans.get(next - 1).lastPair() + 1,
        next == spans.size() ? points.size() - 1 : spans.get(next).firstPair());
  }

  private boolean isDisposal(Span span) {
    return StageNames.DEORBIT_BURN.equals(points.get(span.firstPair()).stageName());
  }

  /**
   * The body a coast orbits, or {@code null} when it orbits none: it starts on a trajectory that is
   * open or meets the ground, or it goes from one body to another.
   */
  private SolarSystemBody orbitedBody(Coast coast) {
    MissionEphemerisPoint start = points.get(coast.first());
    SolarSystemBody body = start.arc().body();
    boolean closed = Double.isFinite(orbitalPeriod(start, BurnTimeline.contextOf(body)));
    boolean stays =
        points.subList(coast.first(), coast.last() + 1).stream()
            .allMatch(point -> point.arc().body() == body);
    return closed && stays ? body : null;
  }

  /**
   * The first revolution of a coast, or {@code null} when the coast is shorter, changes body over
   * it, or starts on a trajectory that meets the ground.
   */
  private FlownOrbit firstRevolution(Coast coast) {
    int first = coast.first();
    int last = coast.last();
    MissionEphemerisPoint start = points.get(first);
    GravitationalContext context = BurnTimeline.contextOf(start.arc().body());
    double period = orbitalPeriod(start, context);
    if (seconds[last] - seconds[first] < period) {
      return null;
    }
    double lowestRadius = Double.POSITIVE_INFINITY;
    double highestRadius = Double.NEGATIVE_INFINITY;
    double lowestAltitude = Double.POSITIVE_INFINITY;
    double highestAltitude = Double.NEGATIVE_INFINITY;
    double inclination = 0.0;
    Vector3D node = Vector3D.ZERO;
    double end = seconds[first] + period;
    for (int i = first; i <= last && seconds[i] <= end; i++) {
      MissionEphemerisPoint point = points.get(i);
      if (point.arc().body() != start.arc().body()) {
        return null;
      }
      double share = i == last ? 0.0 : (FastMath.min(seconds[i + 1], end) - seconds[i]) / period;
      Vector3D momentum = Vector3D.crossProduct(point.position(), point.velocity());
      inclination += share * Vector3D.angle(Vector3D.PLUS_K, momentum);
      node = node.add(share, Vector3D.crossProduct(Vector3D.PLUS_K, momentum.normalize()));
      double radius = point.position().getNorm();
      lowestRadius = FastMath.min(lowestRadius, radius);
      highestRadius = FastMath.max(highestRadius, radius);
      lowestAltitude = FastMath.min(lowestAltitude, point.altitudeMeters());
      highestAltitude = FastMath.max(highestAltitude, point.altitudeMeters());
    }
    double equator = context.equatorialRadius();
    return new FlownOrbit(
        start.arc().body(),
        seconds[first],
        period,
        lowestRadius - equator,
        highestRadius - equator,
        lowestAltitude,
        highestAltitude,
        FastMath.toDegrees(inclination),
        FastMath.toDegrees(MathUtils.normalizeAngle(node.getAlpha(), FastMath.PI)));
  }

  /**
   * The Keplerian period at a sample, infinite when the vehicle is on no orbit: an open trajectory,
   * or one whose lowest point lies below the surface.
   */
  static double orbitalPeriod(MissionEphemerisPoint point, GravitationalContext context) {
    double mu = context.mu();
    double inverseAxis = 2.0 / point.position().getNorm() - point.velocity().getNormSq() / mu;
    if (inverseAxis <= 0.0) {
      return Double.POSITIVE_INFINITY;
    }
    double semiLatusRectum =
        Vector3D.crossProduct(point.position(), point.velocity()).getNormSq() / mu;
    double eccentricity = FastMath.sqrt(FastMath.max(0.0, 1.0 - semiLatusRectum * inverseAxis));
    double lowestRadius = semiLatusRectum / (1.0 + eccentricity);
    return lowestRadius < context.equatorialRadius()
        ? Double.POSITIVE_INFINITY
        : 2.0 * FastMath.PI / FastMath.sqrt(mu * inverseAxis * inverseAxis * inverseAxis);
  }

  private ClosestApproach closestApproach() {
    SolarSystemBody home = points.getFirst().arc().body();
    ClosestApproach closest = null;
    for (int i = 0; i < points.size(); i++) {
      MissionEphemerisPoint point = points.get(i);
      if (point.arc().body() == home) {
        continue;
      }
      closest = lower(closest, point.arc().body(), seconds[i], point.altitudeMeters());
      boolean turnsBack =
          i < burnOfPair.length
              && point.arc().equals(points.get(i + 1).arc())
              && radialMotion(point) < 0.0
              && radialMotion(points.get(i + 1)) >= 0.0;
      if (turnsBack) {
        closest = lower(closest, point.arc().body(), i);
      }
    }
    return closest;
  }

  /**
   * The lower of an approach and the one reached inside a pair, between a sample still coming down
   * and one already going up. A coast is sampled every minute, over which a vehicle skimming the
   * Moon at 2.4 km/s climbs by the better part of a kilometre.
   */
  private ClosestApproach lower(ClosestApproach closest, SolarSystemBody body, int k) {
    MissionEphemerisPoint a = points.get(k);
    double falling = radialMotion(a);
    double fraction = falling / (falling - radialMotion(points.get(k + 1)));
    double offset = fraction * pairSeconds(k);
    MissionEphemerisPoint bottom = ephemeris.interpolate(a.time().shiftedBy(offset));
    double altitude = a.altitudeMeters() + bottom.position().getNorm() - a.position().getNorm();
    return lower(closest, body, seconds[k] + offset, altitude);
  }

  private static ClosestApproach lower(
      ClosestApproach closest, SolarSystemBody body, double seconds, double altitude) {
    return closest == null || altitude < closest.altitude()
        ? new ClosestApproach(body, seconds, altitude)
        : closest;
  }

  /** Positive when a sample moves away from the body of its arc, negative when it comes closer. */
  private static double radialMotion(MissionEphemerisPoint point) {
    return Vector3D.dotProduct(point.position(), point.velocity());
  }

  private static double height(MissionEphemerisPoint point) {
    return point.position().getNorm()
        - BurnTimeline.contextOf(point.arc().body()).equatorialRadius();
  }

  private static double groundSpeed(MissionEphemerisPoint point) {
    return point.velocity().subtract(Vector3D.crossProduct(EARTH_SPIN, point.position())).getNorm();
  }

  private boolean fires(int k) {
    return burnOfPair[k] != NO_BURN;
  }

  private double pairSeconds(int k) {
    return points.get(k + 1).time().durationFrom(points.get(k).time());
  }

  private double massLoss(int k) {
    return points.get(k).mass() - points.get(k + 1).mass();
  }

  private double pairDeltaV(int k) {
    return pairExhaustVelocity(k, spans.get(burnOfPair[k]))
        * FastMath.log(points.get(k).mass() / points.get(k + 1).mass());
  }

  private double secondsAt(AbsoluteDate date) {
    return date.durationFrom(ephemeris.startDate());
  }
}
