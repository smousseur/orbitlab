package com.smousseur.orbitlab.simulation.mission.workspace.model;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * The vehicle by catalog id, and nothing more.
 *
 * <p>The propellant loads are deliberately absent: they are <b>derived</b>, and {@code
 * PropellantBudget} resizes them from these three values on the way back in. Freezing them would
 * replay an old sizing after the budget improved.
 *
 * @param launcherId the launcher catalog id
 * @param payloadId the payload catalog id, or {@code null} for a payload assembled by hand
 * @param payloadDryMassKg the payload dry mass in kilograms, as typed in the wizard
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record WorkspaceVehicle(String launcherId, String payloadId, double payloadDryMassKg) {}
