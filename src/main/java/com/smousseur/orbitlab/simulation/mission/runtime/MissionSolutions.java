package com.smousseur.orbitlab.simulation.mission.runtime;

import com.smousseur.orbitlab.simulation.mission.Mission;
import com.smousseur.orbitlab.simulation.mission.MissionStage;
import com.smousseur.orbitlab.simulation.mission.OptimizableMissionStage;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * What an optimization found, in the only form a replay needs: one solved vector per stage key.
 *
 * <p>This is the domain twin of {@code WorkspaceSolution}, which carries the same vectors. The
 * duplication is deliberate and not redundancy: one is a file format that must not break, the other
 * is a type the optimization core owns. {@code WorkspaceSession} is the single place that puts them
 * face to face.
 *
 * @param vectors the solved variables per {@link OptimizableMissionStage#optimizationKey()}
 */
public record MissionSolutions(Map<String, double[]> vectors) {

  public MissionSolutions {
    Objects.requireNonNull(vectors, "vectors");
    vectors = new LinkedHashMap<>(vectors);
  }

  /**
   * @param stageKey the stage key to look up
   * @return the vector to fly that stage at, or {@code null} when this set does not carry it
   */
  public double[] vectorFor(String stageKey) {
    double[] vector = vectors.get(stageKey);
    return vector == null ? null : vector.clone();
  }

  /**
   * Whether these solutions describe <b>exactly</b> the composition of {@code mission}.
   *
   * <p>The replay is all or nothing. A missing key would leave one stage to be optimized beside
   * stages that were replayed, producing a trajectory nobody asked for and nothing would report; a
   * surplus key means the file describes stages this composition no longer has, which is the same
   * mismatch seen from the other side. So is a vector of another length, found by a search that did
   * not have the same variables. Either way the answer is to fall back on an ordinary optimization,
   * not to fly half a memory.
   *
   * @param mission the composed mission the replay would fly
   * @return {@code true} when every optimizable stage has its vector, of the length it takes, and
   *     no vector is left over
   */
  public boolean covers(Mission mission) {
    Objects.requireNonNull(mission, "mission");
    Set<String> stageKeys = new HashSet<>();
    for (MissionStage stage : mission.getStages()) {
      if (stage instanceof OptimizableMissionStage<?> optimizable) {
        String key = optimizable.optimizationKey();
        double[] vector = vectors.get(key);
        if (vector == null || vector.length != optimizable.variableCount()) {
          return false;
        }
        stageKeys.add(key);
      }
    }
    return stageKeys.equals(vectors.keySet());
  }

  /**
   * Reads the solved vectors off a completed optimization.
   *
   * @param result the optimizer result to project
   * @return the replayable projection of that result
   */
  public static MissionSolutions from(MissionOptimizerResult result) {
    Objects.requireNonNull(result, "result");
    Map<String, double[]> vectors = new LinkedHashMap<>();
    result.resultsByStageKey().forEach((key, value) -> vectors.put(key, value.bestVariables()));
    return new MissionSolutions(vectors);
  }
}
