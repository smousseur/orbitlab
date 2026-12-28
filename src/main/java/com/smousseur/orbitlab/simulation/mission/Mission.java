package com.smousseur.orbitlab.simulation.mission;

import com.smousseur.orbitlab.simulation.flight.AtmosphereModel;
import com.smousseur.orbitlab.simulation.gravity.GravitationalContext;
import com.smousseur.orbitlab.simulation.mission.disposal.DeorbitTail;
import com.smousseur.orbitlab.simulation.mission.objective.MissionObjective;
import com.smousseur.orbitlab.simulation.mission.vehicle.Vehicle;
import java.util.List;
import java.util.Objects;
import org.orekit.bodies.GeodeticPoint;
import org.orekit.bodies.OneAxisEllipsoid;
import org.orekit.propagation.SpacecraftState;
import org.orekit.time.AbsoluteDate;

/**
 * Abstract base class representing a space mission composed of sequential stages.
 *
 * <p>A mission holds the configuration (name, vehicle, stages, objective) and provides the initial
 * spacecraft state. The actual trajectory computation is handled by {@link
 * com.smousseur.orbitlab.simulation.mission.runtime.MissionOptimizer} and {@link
 * com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemerisGenerator}.
 */
public abstract class Mission {
  private final String name;
  private final Vehicle vehicle;
  private final MissionObjective objective;
  private final List<MissionStage> stages;
  private SpacecraftState currentState;
  private AbsoluteDate initialDate;

  /**
   * Volatile because it is written on the computation thread and read on the render thread, which
   * takes everything written before a status as being there once it sees that status.
   */
  private volatile MissionStatus status = MissionStatus.DRAFT;

  /** How far past insertion this mission is sampled */
  private MissionHorizon horizon = new MissionHorizon.TrailingCoast(86_164.0);

  /**
   * Which atmosphere this mission is flown against. {@link AtmosphereModel#NONE} until PHY-2 lets a
   * user choose otherwise — and the default is written here <em>as well as</em> in the spec's
   * compact constructor, deliberately: a mission assembled without going through {@code
   * MissionComposer} (the optimizer test base class, the fixtures) would otherwise carry {@code
   * null}.
   */
  private AtmosphereModel atmosphere = AtmosphereModel.NONE;

  /**
   * What the payload does after the horizon, or {@code null} when nothing is planned past it.
   *
   * <p>Held beside {@link #stages}, never in it: the optimize pass walks the stages, and a tail it
   * never sees is one that cannot move the search of the ascent nor the zero-tolerance gates. Flown
   * once, after the mission has been computed.
   */
  private DeorbitTail disposalTail;

  /**
   * Creates a new mission with the specified name, vehicle, stages, and objective.
   *
   * @param name the human-readable name of the mission
   * @param vehicle the vehicle used for the mission
   * @param stages the ordered list of mission stages to execute
   * @param objective the mission objective used for evaluation
   */
  public Mission(
      String name, Vehicle vehicle, List<MissionStage> stages, MissionObjective objective) {
    this.name = name;
    this.vehicle = vehicle;
    this.objective = objective;
    this.stages = stages;
  }

  /**
   * Computes the initial spacecraft state for the given launch date. Subclasses define the launch
   * site, orbital parameters, and initial mass based on the vehicle configuration.
   *
   * @param initialDate the launch date and time
   * @return the initial spacecraft state at the launch site
   */
  public abstract SpacecraftState getInitialState(AbsoluteDate initialDate);

  /**
   * The gravitational context this mission's stages fly in unless they say otherwise.
   *
   * <p>Shaped exactly like {@link MissionStage#maxStepSeconds}: a default carried by the mission,
   * overridable per stage. In L1 nothing overrides it — that is the definition of the lot. L4 is
   * where a stage first declares another body.
   *
   * @return the central body context
   */
  public GravitationalContext gravitationalContext() {
    return GravitationalContext.earth();
  }

  /**
   * Computes the geodetic altitude of the spacecraft above the reference shape of {@code context}'s
   * central body
   *
   * @param state the spacecraft state to evaluate
   * @param context the gravitational context whose reference shape the altitude is measured against
   * @return the altitude in meters above that shape
   */
  public double computeAltitudeMeters(SpacecraftState state, GravitationalContext context) {
    OneAxisEllipsoid shape = context.shape();
    GeodeticPoint gp = shape.transform(state.getPosition(), state.getFrame(), state.getDate());
    return gp.getAltitude();
  }

  /**
   * The altitude of the current state above this mission's own central body — what the objective
   * judges, which is a mission-level question and not a per-stage one.
   *
   * @return the altitude in meters
   */
  public double computeAltitudeMeters() {
    return computeAltitudeMeters(currentState, gravitationalContext());
  }

  /**
   * Called by stage event handlers during ephemeris generation to update the current state. This
   * simplified version only sets the current state — no stage tracking or listener notification.
   *
   * @param stateAtEvent the spacecraft state at the moment of transition
   */
  public void transitionToNextStage(SpacecraftState stateAtEvent) {
    this.currentState = stateAtEvent;
  }

  public String getName() {
    return name;
  }

  public Vehicle getVehicle() {
    return vehicle;
  }

  public MissionObjective getObjective() {
    return objective;
  }

  public SpacecraftState getCurrentState() {
    return currentState;
  }

  public void setCurrentState(SpacecraftState state) {
    this.currentState = state;
  }

  public List<MissionStage> getStages() {
    return stages;
  }

  public AbsoluteDate getInitialDate() {
    return initialDate;
  }

  public void setInitialDate(AbsoluteDate initialDate) {
    this.initialDate = initialDate;
  }

  /**
   * Returns the restitution horizon: how far past insertion this mission is sampled and displayed.
   * Never {@code null}.
   *
   * @return the mission horizon
   */
  public MissionHorizon getHorizon() {
    return horizon;
  }

  /**
   * Sets the restitution horizon. Called by {@code MissionComposer} right after composition, from
   * the spec's horizon; nothing else writes it.
   *
   * @param horizon the horizon to apply
   */
  public void setHorizon(MissionHorizon horizon) {
    this.horizon = Objects.requireNonNull(horizon, "horizon");
  }

  /**
   * Returns the atmosphere this mission's stages are flown against. Never {@code null}; {@link
   * AtmosphereModel#NONE} means no {@code DragForce} is mounted at all.
   *
   * @return the atmosphere model
   */
  public AtmosphereModel getAtmosphere() {
    return atmosphere;
  }

  /**
   * Sets the atmosphere model. Called by {@code MissionComposer} right after composition, from the
   * spec's choice; nothing else writes it — the same single-writer rule as {@link
   * #setHorizon(MissionHorizon)}, and for the same reason: the choice is user intent and must
   * survive the recompositions a wizard edit or a stopped computation performs.
   *
   * @param atmosphere the atmosphere model to apply
   */
  public void setAtmosphere(AtmosphereModel atmosphere) {
    this.atmosphere = Objects.requireNonNull(atmosphere, "atmosphere");
  }

  /**
   * Whether a disposal tail is planned past this mission's horizon.
   *
   * @return {@code true} when {@link #getDisposalTail()} holds one
   */
  public boolean hasDisposalTail() {
    return disposalTail != null;
  }

  /**
   * Returns the disposal tail flown past the horizon, or {@code null} when there is none — see
   * {@link #hasDisposalTail()}.
   *
   * @return the disposal tail, or {@code null}
   */
  public DeorbitTail getDisposalTail() {
    return disposalTail;
  }

  /**
   * Sets the disposal tail. Called by a concrete mission from its payload's disposal reserve, at
   * construction; nothing else writes it.
   *
   * @param disposalTail the tail to fly past the horizon
   */
  protected final void setDisposalTail(DeorbitTail disposalTail) {
    this.disposalTail = Objects.requireNonNull(disposalTail, "disposalTail");
  }

  public MissionStatus getStatus() {
    return status;
  }

  public void setStatus(MissionStatus status) {
    this.status = status;
  }
}
