package com.smousseur.orbitlab.simulation.mission.stage.ascent;

import com.smousseur.orbitlab.simulation.mission.vehicle.model.stage.StageRole;
import java.util.Objects;
import org.orekit.propagation.SpacecraftState;

/**
 * One stage dropped by a gravity-turn candidate, as the candidate flight saw it: which role the
 * dropped stage held, and the state the stack was in just before it let go.
 *
 * <p>The pre-jettison state is the dropped stage's own initial state: a separation changes the
 * stack's mass, not its position or velocity, so the orbit read from this state is the orbit the
 * stage is left on. That is what the gravity-turn cost grades when it asks whether a stage that is
 * not meant to reach orbit falls back.
 *
 * @param role the role of the stage dropped, as the stack resolves it at the pre-jettison mass
 * @param preJettisonState the state at the end of the phase that precedes the separation
 */
public record AscentJettison(StageRole role, SpacecraftState preJettisonState) {

  /** Rejects a missing role or state: a jettison the stack cannot name is not recorded at all. */
  public AscentJettison {
    Objects.requireNonNull(role, "role");
    Objects.requireNonNull(preJettisonState, "preJettisonState");
  }
}
