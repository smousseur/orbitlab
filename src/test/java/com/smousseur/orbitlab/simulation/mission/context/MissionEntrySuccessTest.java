package com.smousseur.orbitlab.simulation.mission.context;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.Mission;
import com.smousseur.orbitlab.simulation.mission.MissionStatus;
import com.smousseur.orbitlab.simulation.mission.ephemeris.DebrisTrack;
import com.smousseur.orbitlab.simulation.mission.ephemeris.SyntheticFlight;
import com.smousseur.orbitlab.simulation.mission.operation.MissionSpec;
import com.smousseur.orbitlab.simulation.mission.runtime.AchievedOrbit;
import com.smousseur.orbitlab.simulation.mission.runtime.MissionComputeResult;
import com.smousseur.orbitlab.simulation.mission.runtime.MissionOptimizerResult;
import com.smousseur.orbitlab.simulation.mission.runtime.MissionPerformanceReport;
import com.smousseur.orbitlab.simulation.mission.vehicle.LaunchConfiguration;
import com.smousseur.orbitlab.simulation.mission.vehicle.Spacecraft;
import com.smousseur.orbitlab.simulation.mission.vehicle.VehicleStack;
import com.smousseur.orbitlab.simulation.mission.vehicle.catalog.Launchers;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.stage.StageRole;
import com.smousseur.orbitlab.simulation.mission.verdict.MissionVerdict;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.orekit.propagation.SpacecraftState;
import org.orekit.time.AbsoluteDate;

/**
 * What a reader of a mission entry can see while the result of a computation is being recorded. The
 * display runs on another thread, so it can look between any two of the writes.
 */
class MissionEntrySuccessTest {

  /** What the entry held each time the status of the flown mission was written. */
  private final List<String> seen = new ArrayList<>();

  @BeforeAll
  static void setup() {
    OrekitService.get().initialize();
  }

  @Test
  void aMissionIsReadyOnceEverythingComputedIsThere() {
    MissionEntry[] listed = new MissionEntry[1];
    Mission flown = recording(listed);
    MissionEntry entry = new MissionEntry(flown);
    listed[0] = entry;

    entry.computationSucceeded(resultOf(flown));

    assertEquals(List.of("READY with result trajectory debris orbit statistics"), seen);
    assertSame(flown, entry.mission());
    assertEquals(MissionStatus.READY, entry.mission().getStatus());
    assertEquals(60.0, entry.getFlightStatistics().orElseThrow().flightSeconds(), 1e-9);
  }

  /** The figures are for display: a mission does not fail because they cannot be read. */
  @Test
  void aFlightThatCannotBeReadIsReadyWithoutItsFigures() {
    MissionEntry entry = new MissionEntry(leoSpec());
    Mission withoutVehicle =
        new Mission("Flown", null, List.of(), null) {
          @Override
          public SpacecraftState getInitialState(AbsoluteDate initialDate) {
            return null;
          }
        };

    entry.computationSucceeded(resultOf(withoutVehicle));

    assertEquals(MissionStatus.READY, entry.mission().getStatus());
    assertTrue(entry.getEphemeris().isPresent());
    assertTrue(entry.getFlightStatistics().isEmpty());
    assertTrue(entry.verdict().isEmpty());
  }

  @Test
  void aComputedMissionIsJudgedOnItsSpecAndItsFigures() {
    MissionSpec spec = leoSpec();
    MissionEntry entry = new MissionEntry(spec);

    entry.computationSucceeded(resultOf(entry.mission()));

    assertEquals(
        MissionVerdict.of(spec, entry.getFlightStatistics().orElseThrow()),
        entry.verdict().orElseThrow());
  }

  @Test
  void anEditedMissionLosesItsVerdict() {
    MissionEntry entry = new MissionEntry(leoSpec());
    entry.computationSucceeded(resultOf(entry.mission()));

    entry.applySpec(leoSpec());

    assertTrue(entry.verdict().isEmpty());
  }

  @Test
  void aMissionBuiltWithoutASpecHasFiguresButNoVerdict() {
    Mission built =
        new Mission("Flown", new VehicleStack(List.of(Spacecraft.LEGACY)), List.of(), null) {
          @Override
          public SpacecraftState getInitialState(AbsoluteDate initialDate) {
            return null;
          }
        };
    MissionEntry entry = new MissionEntry(built);

    entry.computationSucceeded(resultOf(built));

    assertTrue(entry.getFlightStatistics().isPresent());
    assertTrue(entry.verdict().isEmpty());
  }

  /** A mission that writes down what its entry holds at each change of its status. */
  private Mission recording(MissionEntry[] listed) {
    return new Mission("Flown", new VehicleStack(List.of(Spacecraft.LEGACY)), List.of(), null) {
      @Override
      public SpacecraftState getInitialState(AbsoluteDate initialDate) {
        return null;
      }

      @Override
      public void setStatus(MissionStatus status) {
        super.setStatus(status);
        MissionEntry entry = listed[0];
        seen.add(
            status
                + " with"
                + (entry.getOptimizerResult().isPresent() ? " result" : "")
                + (entry.getEphemeris().isPresent() ? " trajectory" : "")
                + (entry.getDebris().isEmpty() ? "" : " debris")
                + (entry.getAchievedOrbit().isPresent() ? " orbit" : "")
                + (entry.getFlightStatistics().isPresent() ? " statistics" : ""));
      }
    };
  }

  private static MissionComputeResult resultOf(Mission mission) {
    return new MissionComputeResult(
        new MissionOptimizerResult(Map.of()),
        SyntheticFlight.overOneMinute(),
        new MissionPerformanceReport(List.of(), 0.0, 0.0, 0.0),
        mission,
        AchievedOrbit.UNAVAILABLE,
        List.of(new DebrisTrack(SyntheticFlight.overOneMinute(), StageRole.BOOSTER, 1)));
  }

  private static MissionSpec leoSpec() {
    return MissionSpec.EarthOrbit.dueEast(
        "Listed",
        LaunchConfiguration.fullyLoaded(Launchers.FALCON_HEAVY, Spacecraft.LEGACY),
        400_000.0,
        400_000.0,
        "Kourou",
        5.23,
        -52.77,
        0.0,
        null);
  }
}
