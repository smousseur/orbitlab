package com.smousseur.orbitlab.simulation.mission.ephemeris;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.StopSignal;
import com.smousseur.orbitlab.simulation.flight.AtmosphereModel;
import com.smousseur.orbitlab.simulation.mission.Mission;
import com.smousseur.orbitlab.simulation.mission.disposal.DisposalFixtures;
import com.smousseur.orbitlab.simulation.mission.stage.CoastingStage;
import com.smousseur.orbitlab.simulation.mission.stage.StageNames;
import com.smousseur.orbitlab.simulation.mission.vehicle.LaunchVehicle;
import com.smousseur.orbitlab.simulation.mission.vehicle.PropulsionSystem;
import com.smousseur.orbitlab.simulation.mission.vehicle.Spacecraft;
import com.smousseur.orbitlab.simulation.mission.vehicle.VehicleStack;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.orekit.propagation.SpacecraftState;
import org.orekit.time.AbsoluteDate;

/**
 * A stopped trajectory is given up, never handed over as a truncated one: the computation marks its
 * mission ready as soon as the last trajectory is flown.
 */
class StoppedTrajectoryTest {

  private static final double MASS_KG = 5_000.0;

  @BeforeAll
  static void setup() {
    Assumptions.assumeTrue(
        OrekitService.class.getClassLoader().getResource("orekit-data.zip") != null,
        "orekit-data.zip not on classpath — skipping");
    OrekitService.get().initialize();
  }

  @Test
  void aStoppedFlightGivesNoEphemeris() {
    SpacecraftState entry = DisposalFixtures.orbitState(400_000.0, 400_000.0, 0.0, MASS_KG);
    Mission mission = coastingMission();
    mission.setCurrentState(entry);

    assertGivenUp(() -> new MissionEphemerisGenerator().generate(mission, entry, 600.0));
  }

  @Test
  void aStoppedFallGivesNoEphemeris() {
    SpacecraftState start = DisposalFixtures.orbitState(400_000.0, 400_000.0, 0.0, MASS_KG);

    assertGivenUp(
        () -> ReentryFall.fly(start, null, AtmosphereModel.NONE, 600.0, StageNames.REENTRY));
  }

  private static void assertGivenUp(Supplier<MissionEphemeris> flight) {
    StopSignal signal = new StopSignal();
    AtomicBoolean handedOver = new AtomicBoolean();

    assertThrows(
        CancellationException.class,
        () ->
            signal.watchOver(
                () -> {
                  signal.raise();
                  MissionEphemeris ephemeris = flight.get();
                  handedOver.set(true);
                  return ephemeris;
                }));

    assertFalse(handedOver.get(), "the stopped flight handed its truncated trajectory over");
  }

  private static Mission coastingMission() {
    VehicleStack stack =
        new VehicleStack(
            List.of(
                new LaunchVehicle(4_000, 107_500, 12_000, new PropulsionSystem(348, 981_000)),
                new Spacecraft(2_000, 2_000, 0, new PropulsionSystem(320, 400))));
    return new Mission("stopped", stack, List.of(new CoastingStage("Coast", 600.0)), null) {
      @Override
      public SpacecraftState getInitialState(AbsoluteDate initialDate) {
        return null;
      }
    };
  }
}
