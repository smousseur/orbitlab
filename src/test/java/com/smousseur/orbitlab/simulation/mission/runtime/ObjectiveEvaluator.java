package com.smousseur.orbitlab.simulation.mission.runtime;

import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemeris;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemerisPoint;
import com.smousseur.orbitlab.simulation.mission.objective.FlybyObjective;
import com.smousseur.orbitlab.simulation.mission.objective.MissionObjective;
import com.smousseur.orbitlab.simulation.mission.objective.OrbitInsertionObjective;
import com.smousseur.orbitlab.simulation.mission.stage.StageNames;
import java.util.List;

/**
 * Scores a flown ephemeris against the objective it was flown for, whatever kind of objective that
 * is. The flight tests share it.
 *
 * <p><b>The switch below is the only place in the repository where {@code MissionObjective} being
 * sealed does any work.</b> The two other sites that read an objective's type do it with an {@code
 * instanceof} and a fallback branch, so adding a member to the hierarchy breaks no compilation unit
 * — the compiler has nowhere to complain. Being exhaustive and having no {@code default}, this
 * switch is where a third objective kind will be pointed out.
 */
public final class ObjectiveEvaluator {

  /** Default ± band on an insertion, as a fraction of each target altitude. */
  public static final double DEFAULT_TOLERANCE_RATIO = 0.07;

  private ObjectiveEvaluator() {}

  /**
   * Whether the flown trajectory satisfies its objective.
   *
   * @param ephemeris the computed mission ephemeris
   * @param objective the objective to score against
   * @param insertionToleranceRatio the ± band used by the <em>insertion</em> branch only, as a
   *     fraction of each target altitude. A flyby carries its own absolute band ({@link
   *     FlybyObjective#toleranceMeters()}) and ignores this value — the parameter is named for the
   *     branch it serves so that a reader does not have to work out why.
   * @return {@code true} when the flight met the objective
   * @throws IllegalArgumentException when a flyby objective names the body the flight starts at
   */
  public static boolean met(
      MissionEphemeris ephemeris, MissionObjective objective, double insertionToleranceRatio) {
    return switch (objective) {
      case OrbitInsertionObjective insertion ->
          insertionMet(ephemeris, insertion, insertionToleranceRatio);
      case FlybyObjective flyby -> flybyMet(ephemeris, flyby);
    };
  }

  /**
   * Whether the terminal coast orbit meets the insertion objective within tolerance, measured from
   * the ephemeris the same way the mission optimization tests do: the min and max altitude of the
   * final {@code "Coasting"} stage must land within {@code toleranceRatio} of the target perigee
   * and apogee respectively.
   *
   * <p><b>Only the arc the coast ends in is measured</b>. A terminal coast may cross a sphere of
   * influence and therefore span two arcs, whose altitudes are measured against different bodies:
   * mixing a geocentric ~380 000 km with a selenocentric ~1 000 km would not make the predicate
   * approximate, it would make it meaningless. On a single-arc coast — every mission in production
   * today — the last point's arc body is the only one there is, so this restriction changes nothing
   * by construction rather than by measurement. It is a guard and not a javadoc warning on purpose:
   * a silent net is discovered months later.
   *
   * @param ephemeris the computed mission ephemeris
   * @param objective the orbit insertion objective (perigee/apogee targets)
   * @param toleranceRatio the ± band, as a fraction of each target altitude
   * @return {@code true} when both perigee and apogee land within tolerance
   */
  private static boolean insertionMet(
      MissionEphemeris ephemeris, OrbitInsertionObjective objective, double toleranceRatio) {
    SolarSystemBody finalArcBody = finalCoastArcBody(ephemeris);
    double minAltitude = Double.POSITIVE_INFINITY;
    double maxAltitude = Double.NEGATIVE_INFINITY;
    for (MissionEphemerisPoint point : ephemeris.allPoints()) {
      if (StageNames.TERMINAL_COAST.equals(point.stageName())
          && point.arc().body() == finalArcBody) {
        minAltitude = Math.min(minAltitude, point.altitudeMeters());
        maxAltitude = Math.max(maxAltitude, point.altitudeMeters());
      }
    }
    if (!Double.isFinite(minAltitude) || !Double.isFinite(maxAltitude)) {
      return false; // no terminal coast samples — the mission did not reach its final orbit
    }
    boolean apogeeOk =
        Math.abs(maxAltitude - objective.apogeeAltitude())
            <= toleranceRatio * objective.apogeeAltitude();
    boolean perigeeOk =
        Math.abs(minAltitude - objective.perigeeAltitude())
            <= toleranceRatio * objective.perigeeAltitude();
    return apogeeOk && perigeeOk;
  }

  /**
   * The arc body of the <em>last</em> terminal-coast sample, or {@code null} when the coast
   * produced none. Reading the last one rather than the first is what makes the predicate judge the
   * orbit the mission ended in: a translunar coast starts geocentric and ends selenocentric, and it
   * is the arrival orbit an insertion objective is about.
   */
  private static SolarSystemBody finalCoastArcBody(MissionEphemeris ephemeris) {
    SolarSystemBody body = null;
    for (MissionEphemerisPoint point : ephemeris.allPoints()) {
      if (StageNames.TERMINAL_COAST.equals(point.stageName())) {
        body = point.arc().body();
      }
    }
    return body;
  }

  /**
   * The minimum altitude over every sample recorded on the target body's arc, compared to the aimed
   * closest approach within the objective's own band. The maximum is never read (see {@link
   * FlybyObjective}).
   *
   * <p><b>A minimum reached at the very last sample of the arc is refused</b>: see the guard below
   * for why a truncated flight cannot be told from a completed one by the minimum alone.
   *
   * <p><b>Points are selected by body alone</b> — not by stage name, and not by the arc's rank in
   * the flown sequence. A round trip flies {@code [EARTH, MOON, EARTH]} and the arc to measure is
   * the middle one, so selecting by rank would have to pick a rank, and the answer would depend on
   * the mission horizon. Selecting by stage name, as the insertion branch does, would fit a
   * measurement that falls during the terminal coast: on a round trip closest approach happens
   * mid-flight.
   */
  private static boolean flybyMet(MissionEphemeris ephemeris, FlybyObjective flyby) {
    // MissionEphemeris refuses to exist with fewer than two points, so there is a first one.
    List<MissionEphemerisPoint> points = ephemeris.allPoints();
    if (points.get(0).arc().body() == flyby.body()) {
      // A flyby is scored on an arc the flight did not start in. Without this, a flyby objective on
      // the launch body would read the pad as its closest approach and report a miss by the whole
      // target altitude, with nothing saying why. It is thrown rather than returned false because
      // it
      // is the objective that is malformed, not the flight that missed it.
      throw new IllegalArgumentException(
          "flyby objective targets "
              + flyby.body()
              + ", which is the body the flight starts at — a flyby is scored on an arc the"
              + " trajectory arrives in");
    }

    double closestApproach = Double.POSITIVE_INFINITY;
    double lastOnTheArc = Double.NaN;
    for (MissionEphemerisPoint point : points) {
      if (point.arc().body() == flyby.body()) {
        closestApproach = Math.min(closestApproach, point.altitudeMeters());
        lastOnTheArc = point.altitudeMeters();
      }
    }
    if (!Double.isFinite(closestApproach)) {
      return false; // the flight never reached the body
    }
    if (closestApproach <= 0.0) {
      return false; // an impact is not a met objective, whatever band was declared
    }
    if (lastOnTheArc <= closestApproach) {
      // The approach was still descending where the recording stops: closest approach was never
      // passed, so this number is not "how close it came" but "where the flight ran out of
      // horizon". Selecting the minimum over the arc cannot tell the two apart on its own, and a
      // truncated flyby yields a perfectly plausible minimum — which is how a horizon too short,
      // or an accidental capture, would otherwise pass silently.
      //
      // It is false and not a throw, by the rule this class already follows: a truncated flight is
      // a fact of flight, like a body never reached or an impact; the throw stays for an objective
      // that is malformed. Written as "at or below" rather than "is the last index" so that a
      // plateau at the minimum refuses too.
      return false;
    }
    return Math.abs(closestApproach - flyby.closestApproachAltitude()) <= flyby.toleranceMeters();
  }
}
