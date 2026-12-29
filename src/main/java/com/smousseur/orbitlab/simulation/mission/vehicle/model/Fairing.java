package com.smousseur.orbitlab.simulation.mission.vehicle.model;

import com.smousseur.orbitlab.simulation.mission.vehicle.model.stage.StageRole;
import java.util.Objects;

/**
 * The fairing that covers the payload through the air, as the mass it adds to the climb.
 *
 * <p><b>It leaves with a stage and not on its own.</b> A real fairing is dropped at a date of its
 * own, while a stage burns; here the mass of a vehicle falls at its separations only, so each
 * launcher names the separation closest to that date. The fairing then weighs on the vehicle until
 * that stage is dropped. The rendering does not read this: it keeps the fairing on the upper stage.
 *
 * @param mass the mass of the whole fairing, both halves together (kg)
 * @param droppedWith the role of the stage it leaves with
 */
public record Fairing(double mass, StageRole droppedWith) {

  public Fairing {
    Objects.requireNonNull(droppedWith, "droppedWith");
    if (!(mass > 0)) {
      throw new IllegalArgumentException("the mass of a fairing must be positive: " + mass);
    }
  }
}
