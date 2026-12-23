package com.smousseur.orbitlab.states.mission;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.scene.Node;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.HudWindow;
import com.smousseur.orbitlab.app.ScreenRect;
import com.smousseur.orbitlab.engine.events.EventBus;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.FollowedObject;
import com.smousseur.orbitlab.simulation.mission.Mission;
import com.smousseur.orbitlab.simulation.mission.MissionStatus;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.simulation.mission.ephemeris.SyntheticFlight;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.orekit.propagation.SpacecraftState;
import org.orekit.time.AbsoluteDate;

/** How the state serves a "Watch" request across frames. */
class MissionWatchAppStateTest {

  @BeforeAll
  static void loadOrekit() {
    OrekitService.get().initialize();
  }

  @Test
  void aRequestSendsTheCameraOnTheFrameAfterTheOneThatServesIt() {
    ApplicationContext context =
        new ApplicationContext((bucket, model) -> {}, new Node("root"), new Node("gui"));
    for (String name :
        List.of(HudWindow.TELEMETRY, HudWindow.MISSION_TIMELINE, HudWindow.MISSION_MANAGEMENT)) {
      context
          .hudWindows()
          .register(
              new HudWindow(
                  name,
                  () -> true,
                  () -> new ScreenRect(0f, 0f, 1f, 1f),
                  () -> {},
                  z -> {},
                  () -> {}));
    }
    Mission mission = new StubMission();
    mission.setStatus(MissionStatus.READY);
    MissionEntry entry = new MissionEntry(mission);
    entry.setEphemeris(SyntheticFlight.overOneMinute());
    context.missionContext().addMission(entry);
    List<FollowedObject> flights = new ArrayList<>();
    MissionWatchAppState state =
        new MissionWatchAppState(
            context, new MissionWatch(context, id -> true, () -> false, flights::add));

    context.eventBus().publishUiNavigation(new EventBus.UiNavigationEvent.WatchMission(entry.id()));
    state.update(0.016f);

    assertTrue(entry.isVisible());
    assertTrue(flights.isEmpty());

    state.update(0.016f);

    assertEquals(List.of(new FollowedObject.Primary(entry.id())), flights);
  }

  private static final class StubMission extends Mission {
    StubMission() {
      super("Relay", null, null, null);
    }

    @Override
    public SpacecraftState getInitialState(AbsoluteDate initialDate) {
      throw new UnsupportedOperationException("Stub mission has no propagation");
    }
  }
}
