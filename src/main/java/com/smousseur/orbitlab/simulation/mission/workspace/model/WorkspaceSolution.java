package com.smousseur.orbitlab.simulation.mission.workspace.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.Map;

/**
 * What the optimization cost to find, and the only reason a workspace replays in one propagation
 * instead of N.
 *
 * <p>The vectors are the sole component of an {@code OptimizationResult} that any stage reads back
 * — the two Orekit states it also carries are read by nobody on the replay path — which is what
 * makes the whole thing cheap to persist.
 *
 * @param vectors the solved variables per {@code OptimizableMissionStage.optimizationKey()}
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record WorkspaceSolution(Map<String, double[]> vectors) {}
