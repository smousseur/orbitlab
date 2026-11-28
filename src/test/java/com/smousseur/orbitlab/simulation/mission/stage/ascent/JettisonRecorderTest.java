package com.smousseur.orbitlab.simulation.mission.stage.ascent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.flight.FlightContext;
import com.smousseur.orbitlab.simulation.mission.MissionStage;
import com.smousseur.orbitlab.simulation.mission.runtime.StageChainRunner;
import com.smousseur.orbitlab.simulation.mission.stage.CoastingStage;
import com.smousseur.orbitlab.simulation.mission.stage.StageSeparationStage;
import com.smousseur.orbitlab.simulation.mission.vehicle.LaunchVehicle;
import com.smousseur.orbitlab.simulation.mission.vehicle.PropulsionSystem;
import com.smousseur.orbitlab.simulation.mission.vehicle.Spacecraft;
import com.smousseur.orbitlab.simulation.mission.vehicle.StagingPlan;
import com.smousseur.orbitlab.simulation.mission.vehicle.Vehicle;
import com.smousseur.orbitlab.simulation.mission.vehicle.VehicleStack;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.stage.StageRole;
import java.util.List;
import org.hipparchus.geometry.euclidean.threed.Vector3D;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.orekit.orbits.CartesianOrbit;
import org.orekit.propagation.SpacecraftState;
import org.orekit.time.AbsoluteDate;
import org.orekit.utils.Constants;
import org.orekit.utils.PVCoordinates;

/**
 * The jettison recorder of a gravity-turn candidate sees the separations the ephemeris pass draws
 * debris for, and only those: the state the stack was in before letting go, and the role of what it
 * let go of.
 */
class JettisonRecorderTest {

  /** Core of 20 t dry + 400 t, upper stage of 4 t + 50 t, payload of 1 t: 475 t at lift-off. */
  private static final double CORE_ACTIVE_MASS = 300_000.0;

  @BeforeAll
  static void init() {
    Assumptions.assumeTrue(
        OrekitService.class.getClassLoader().getResource("orekit-data.zip") != null,
        "orekit-data.zip not on classpath — skipping");
    OrekitService.get().initialize();
  }

  @Test
  void separationAfterAPhase_recordsTheDroppedRoleAndTheStateBeforeTheDrop() {
    VehicleStack stack = stack(true);
    AscentChainPropagation.JettisonRecorder recorder =
        new AscentChainPropagation.JettisonRecorder(stack);
    SpacecraftState burnout = stateWithMass(CORE_ACTIVE_MASS, 100.0);

    recorder.onStageEnd(run(phase(), stateWithMass(475_000.0, 0.0), burnout));
    SpacecraftState afterDrop =
        burnout.withMass(stack.resolveActiveStage(CORE_ACTIVE_MASS).massAfterJettison());
    recorder.onStageEnd(run(separation(), afterDrop, afterDrop.shiftedBy(5.0)));

    List<AscentJettison> jettisons = recorder.jettisons();
    assertEquals(1, jettisons.size());
    assertEquals(StageRole.CORE, jettisons.getFirst().role());
    assertSame(burnout, jettisons.getFirst().preJettisonState());
  }

  @Test
  void separationThatShedsNoMass_recordsNothing() {
    AscentChainPropagation.JettisonRecorder recorder =
        new AscentChainPropagation.JettisonRecorder(stack(true));
    SpacecraftState burnout = stateWithMass(CORE_ACTIVE_MASS, 100.0);

    recorder.onStageEnd(run(phase(), stateWithMass(475_000.0, 0.0), burnout));
    recorder.onStageEnd(run(separation(), burnout, burnout.shiftedBy(5.0)));

    assertTrue(recorder.jettisons().isEmpty());
  }

  @Test
  void separationOfAStageTheStackCannotName_recordsNothing() {
    VehicleStack roleless = stack(false);
    AscentChainPropagation.JettisonRecorder recorder =
        new AscentChainPropagation.JettisonRecorder(roleless);
    SpacecraftState burnout = stateWithMass(CORE_ACTIVE_MASS, 100.0);

    recorder.onStageEnd(run(phase(), stateWithMass(475_000.0, 0.0), burnout));
    SpacecraftState afterDrop =
        burnout.withMass(roleless.resolveActiveStage(CORE_ACTIVE_MASS).massAfterJettison());
    recorder.onStageEnd(run(separation(), afterDrop, afterDrop.shiftedBy(5.0)));

    assertTrue(recorder.jettisons().isEmpty());
  }

  private static VehicleStack stack(boolean withRoles) {
    List<Vehicle> vehicles =
        List.of(
            new LaunchVehicle(20_000, 400_000, 400_000, new PropulsionSystem(300, 2_000_000)),
            new LaunchVehicle(4_000, 50_000, 50_000, new PropulsionSystem(450, 100_000)),
            new Spacecraft(1_000, 0, new PropulsionSystem(300, 3_000)));
    return withRoles
        ? new VehicleStack(
            vehicles,
            new StagingPlan(List.of(StageRole.CORE, StageRole.UPPER, StageRole.KICK), null))
        : new VehicleStack(vehicles);
  }

  private static MissionStage phase() {
    return new CoastingStage("Gravity turn (S1)", 100.0);
  }

  private static MissionStage separation() {
    return new StageSeparationStage(AscentSequence.SEPARATION_NAME, 5.0);
  }

  private static StageChainRunner.StageRun run(
      MissionStage stage, SpacecraftState entry, SpacecraftState end) {
    return new StageChainRunner.StageRun(
        stage, entry, end, end.getDate(), false, false, FlightContext.earth());
  }

  private static SpacecraftState stateWithMass(double mass, double secondsAfterEpoch) {
    double r = Constants.WGS84_EARTH_EQUATORIAL_RADIUS + 200_000.0;
    return new SpacecraftState(
            new CartesianOrbit(
                new PVCoordinates(new Vector3D(r, 0, 0), new Vector3D(0, 7_000.0, 0)),
                OrekitService.get().gcrf(),
                AbsoluteDate.J2000_EPOCH.shiftedBy(secondsAfterEpoch),
                Constants.WGS84_EARTH_MU))
        .withMass(mass);
  }
}
