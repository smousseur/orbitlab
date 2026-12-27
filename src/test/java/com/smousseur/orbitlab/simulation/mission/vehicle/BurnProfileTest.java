package com.smousseur.orbitlab.simulation.mission.vehicle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.smousseur.orbitlab.simulation.mission.vehicle.model.BurnProfile;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.ThrustCurve;
import org.junit.jupiter.api.Test;

/** How an engine, or several burning as one, departs from its mean thrust and flow. */
class BurnProfileTest {

  /** From twice the mean down to nothing in 100 s. */
  private static final ThrustCurve LINE = new ThrustCurve(new double[][] {{0, 200}, {100, 0}});

  /** Solids giving four fifths of the thrust and nine tenths of the flow, beside a steady core. */
  private static final BurnProfile BLOCK = new BurnProfile(LINE, 0.8, 0.9);

  @Test
  void aSteadyEngineStaysExactlyAtItsFigures() {
    assertTrue(BurnProfile.STEADY.isSteady());
    assertEquals(1.0, BurnProfile.STEADY.thrustLevel(37.0), 0.0);
    assertEquals(1.0, BurnProfile.STEADY.flowLevel(37.0), 0.0);
    assertEquals(0.0, BurnProfile.STEADY.burntByTheCurve(37.0), 0.0);
  }

  @Test
  void aSolidAloneFollowsItsCurve() {
    BurnProfile solid = BurnProfile.of(LINE);

    assertFalse(solid.isSteady());
    assertEquals(1.5, solid.thrustLevel(25.0), 1e-12);
    assertEquals(1.5, solid.flowLevel(25.0), 1e-12);
  }

  @Test
  void onlyThePartOfTheSolidsVaries() {
    assertEquals(0.2 + 0.8 * 1.5, BLOCK.thrustLevel(25.0), 1e-12);
    assertEquals(0.1 + 0.9 * 1.5, BLOCK.flowLevel(25.0), 1e-12);
    assertEquals(0.2, BLOCK.thrustLevel(150.0), 1e-12);
  }

  /** 10 kg/s in the mean: 1 000 kg over the burn of the solids, 900 of them theirs. */
  @Test
  void theWholeLoadOfTheBlockBurnsWithItsSolids() {
    assertEquals(100.0, BLOCK.burnDuration(0.0, 1_000.0, 10.0), 1e-9);
  }

  /** In the first 50 s the solids burn 3/4 of their 900 kg, and the core half of its 100. */
  @Test
  void aBurnStartedLateLastsWhatIsLeft() {
    assertEquals(50.0, BLOCK.burnDuration(50.0, 225.0 + 50.0, 10.0), 1e-9);
    assertEquals(50.0, BLOCK.burnDuration(0.0, 675.0 + 50.0, 10.0), 1e-9);
  }

  @Test
  void whatTheSolidsLeaveBurnsAtTheFlowOfTheOthers() {
    assertEquals(103.0, BLOCK.burnDuration(0.0, 1_003.0, 10.0), 1e-9);
  }

  /** 725 kg into the burn, 50 s have gone by and the solids have given 675 of them. */
  @Test
  void theSolidsAreChargedForWhatTheyBurnt() {
    assertEquals(675.0, BLOCK.burntByTheCurve(72.5) * 10.0, 1e-9);
    assertEquals(900.0, BLOCK.burntByTheCurve(100.0) * 10.0, 1e-9);
    assertEquals(900.0, BLOCK.burntByTheCurve(100.3) * 10.0, 1e-9);
  }
}
