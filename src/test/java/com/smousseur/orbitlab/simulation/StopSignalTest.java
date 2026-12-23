package com.smousseur.orbitlab.simulation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.smousseur.orbitlab.simulation.flight.AtmosphereModel;
import com.smousseur.orbitlab.simulation.flight.DragContext;
import com.smousseur.orbitlab.simulation.flight.FlightContext;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.AerodynamicProperties;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.orekit.frames.FramesFactory;
import org.orekit.orbits.CartesianOrbit;
import org.orekit.propagation.SpacecraftState;
import org.orekit.propagation.numerical.NumericalPropagator;
import org.orekit.time.AbsoluteDate;
import org.orekit.time.TimeScalesFactory;
import org.orekit.utils.Constants;
import org.orekit.utils.PVCoordinates;

/** Where a computation gives up once it is asked to, and what being able to costs its results. */
class StopSignalTest {

  private static final double HOUR = 3_600;
  private static final double MONTH = 30 * 24 * HOUR;

  private static AbsoluteDate start;

  @BeforeAll
  static void setup() {
    OrekitService.get().initialize();
    start = new AbsoluteDate(2026, 3, 31, 0, 0, 0.0, TimeScalesFactory.getUTC());
  }

  @Test
  void aPropagationStopsWhereItIsWhenTheSignalIsRaised() {
    StopSignal signal = new StopSignal();
    List<AbsoluteDate> steps = new ArrayList<>();

    assertThrows(
        CancellationException.class,
        () ->
            signal.watchOver(
                () -> {
                  NumericalPropagator propagator = propagator();
                  propagator
                      .getMultiplexer()
                      .add(
                          interpolator -> {
                            steps.add(interpolator.getCurrentState().getDate());
                            if (steps.size() == 5) {
                              signal.raise();
                            }
                          });
                  return propagator.propagate(start.shiftedBy(MONTH));
                }));

    assertEquals(5, steps.size(), "the step after the raise is the last one");
  }

  @Test
  void aPropagationDoesNotStartOnceTheSignalIsRaised() {
    StopSignal signal = new StopSignal();
    List<AbsoluteDate> steps = new ArrayList<>();

    assertThrows(
        CancellationException.class,
        () ->
            signal.watchOver(
                () -> {
                  NumericalPropagator propagator = propagator();
                  propagator
                      .getMultiplexer()
                      .add(interpolator -> steps.add(interpolator.getCurrentState().getDate()));
                  signal.raise();
                  return propagator.propagate(start.shiftedBy(MONTH));
                }));

    assertEquals(List.of(), steps);
  }

  @Test
  void aWorkThatEndsAfterTheRaiseGivesNoResult() {
    StopSignal signal = new StopSignal();

    assertThrows(
        CancellationException.class,
        () ->
            signal.watchOver(
                () -> {
                  signal.raise();
                  return "a complete plan";
                }));
  }

  @Test
  void aWatchedPropagationEndsOnTheVeryStateOfAnUnwatchedOne() {
    SpacecraftState plain = propagator().propagate(start.shiftedBy(6 * HOUR));
    SpacecraftState watched =
        new StopSignal().watchOver(() -> propagator().propagate(start.shiftedBy(6 * HOUR)));

    assertEquals(plain.getPosition(), watched.getPosition());
    assertEquals(plain.getPVCoordinates().getVelocity(), watched.getPVCoordinates().getVelocity());
  }

  /** The parallel evaluations of the optimizer build theirs on other threads, by the thousand. */
  @Test
  void onlyThePropagatorsOfTheWatchedThreadAreWatched() {
    assertEquals(0, watchers(propagator()));
    new StopSignal()
        .watchOver(
            () -> {
              assertEquals(1, watchers(propagator()));
              assertEquals(0, CompletableFuture.supplyAsync(() -> watchers(propagator())).join());
              return null;
            });
  }

  @Test
  void theSignalLeavesTheThreadWithTheWork() {
    StopSignal signal = new StopSignal();
    assertThrows(
        IllegalStateException.class,
        () ->
            signal.watchOver(
                () -> {
                  throw new IllegalStateException("the upper stage runs dry");
                }));

    assertEquals(0, watchers(propagator()));
    signal.raise();
    assertTrue(propagator().propagate(start.shiftedBy(HOUR)).getDate().isAfter(start));
  }

  private static int watchers(NumericalPropagator propagator) {
    return propagator.getMultiplexer().getHandlers().size();
  }

  private static NumericalPropagator propagator() {
    double radius = Constants.WGS84_EARTH_EQUATORIAL_RADIUS + 400e3;
    double speed = Math.sqrt(Constants.EIGEN5C_EARTH_MU / radius);
    PVCoordinates pv =
        new PVCoordinates(
            new Vector3D(radius, 0, 0),
            new Vector3D(0, speed * Math.cos(0.5), speed * Math.sin(0.5)));
    FlightContext context =
        FlightContext.earth()
            .withDrag(
                new DragContext(new AerodynamicProperties(31.6, 0.4), AtmosphereModel.NRLMSISE));
    NumericalPropagator propagator =
        OrekitService.get().createOptimizationPropagator(context, OrekitService.COAST_MAX_STEP);
    propagator.setInitialState(
        new SpacecraftState(
                new CartesianOrbit(pv, FramesFactory.getGCRF(), start, Constants.EIGEN5C_EARTH_MU))
            .withMass(5_000));
    return propagator;
  }
}
