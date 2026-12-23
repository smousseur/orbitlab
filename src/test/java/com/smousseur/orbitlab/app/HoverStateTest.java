package com.smousseur.orbitlab.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.engine.scene.hover.HoverSubject;
import com.smousseur.orbitlab.engine.scene.hover.HoverTarget;
import com.smousseur.orbitlab.engine.scene.hover.HoverTarget.Handle;
import com.smousseur.orbitlab.simulation.mission.FollowedObject;
import com.smousseur.orbitlab.simulation.mission.MissionId;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.stage.StageRole;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** The hover facts the listeners write, and the click on a lit orbit. */
class HoverStateTest {

  private static final HoverSubject VENUS = new HoverSubject.Body(SolarSystemBody.VENUS);
  private static final HoverSubject EARTH = new HoverSubject.Body(SolarSystemBody.EARTH);
  private static final HoverSubject MARS = new HoverSubject.Body(SolarSystemBody.MARS);

  private final HoverState state = new HoverState();
  private final List<HoverSubject> flights = new ArrayList<>();

  @Test
  void aPressOnALitOrbitFliesToItsPlanetOnce() {
    state.update(new HoverTarget(MARS, Handle.ORBIT), false);

    state.routeScenePress(flights::add);

    assertEquals(List.of(MARS), flights);
  }

  @Test
  void aPressUnderALitIconIsLeftToTheIcon() {
    state.update(new HoverTarget(MARS, Handle.ICON), false);

    state.routeScenePress(flights::add);

    assertTrue(flights.isEmpty());
  }

  @Test
  void aPressWhileFrozenOrWithNothingLitDoesNothing() {
    state.update(new HoverTarget(MARS, Handle.ORBIT), true);
    state.routeScenePress(flights::add);

    state.update(null, false);
    state.routeScenePress(flights::add);

    assertTrue(flights.isEmpty());
  }

  @Test
  void anIconExitOnlyClearsItsOwnSubject() {
    state.iconEntered(VENUS);
    state.iconExited(MARS);
    assertEquals(Optional.of(VENUS), state.iconUnderCursor());

    state.iconExited(VENUS);
    assertTrue(state.iconUnderCursor().isEmpty());
  }

  /** The rocket and its pieces carry one mission: leaving one must not put another out. */
  @Test
  void aPieceIsNotTheRocketItLeft() {
    MissionId mission = MissionId.newId();
    state.iconEntered(craft(new FollowedObject.Primary(mission)));

    state.iconExited(craft(new FollowedObject.Debris(mission, StageRole.CORE, 1)));

    assertEquals(Optional.of(craft(new FollowedObject.Primary(mission))), state.iconUnderCursor());
  }

  /** A recomputation rebuilds the icons: the exit may come under a subject built anew. */
  @Test
  void anExitIsRecognizedByWhatItNames() {
    MissionId mission = MissionId.newId();
    state.iconEntered(craft(new FollowedObject.Debris(mission, StageRole.CORE, 1)));

    state.iconExited(craft(new FollowedObject.Debris(mission, StageRole.CORE, 1)));

    assertTrue(state.iconUnderCursor().isEmpty());
  }

  private static HoverSubject craft(FollowedObject object) {
    return new HoverSubject.Craft(object);
  }

  @Test
  void exposesWhatTheStateWrote() {
    HoverTarget target = new HoverTarget(EARTH, Handle.ICON);

    state.update(target, true);

    assertEquals(Optional.of(target), state.target());
  }
}
