package com.smousseur.orbitlab.states.mission;

import com.jme3.app.Application;
import com.jme3.app.state.BaseAppState;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.engine.events.EventBus;
import java.util.Objects;

/**
 * Serves {@link EventBus.UiNavigationEvent.WatchMission}, published by the "Watch" button of the
 * mission management window.
 *
 * <p>Attached after {@link MissionOrchestratorAppState}, and each frame it lets the pending watch
 * send the camera before it serves the new requests: a mission made visible by a request gets its
 * renderer from the orchestrator on the next frame, and the camera leaves only after that, from
 * this state, later in the same frame.
 */
public final class MissionWatchAppState extends BaseAppState {

  private final ApplicationContext context;
  private final MissionWatch watch;

  /**
   * @param context the application context
   */
  public MissionWatchAppState(ApplicationContext context) {
    this(context, new MissionWatch(context));
  }

  MissionWatchAppState(ApplicationContext context, MissionWatch watch) {
    this.context = Objects.requireNonNull(context, "context");
    this.watch = Objects.requireNonNull(watch, "watch");
  }

  @Override
  protected void initialize(Application app) {}

  @Override
  public void update(float tpf) {
    watch.update();
    EventBus.UiNavigationEvent.WatchMission request = context.eventBus().pollWatchMission();
    while (request != null) {
      watch.start(request.missionId());
      request = context.eventBus().pollWatchMission();
    }
  }

  @Override
  protected void cleanup(Application app) {}

  @Override
  protected void onEnable() {}

  @Override
  protected void onDisable() {}
}
