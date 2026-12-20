package com.smousseur.orbitlab.measure;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.app.Application;
import com.jme3.app.state.BaseAppState;
import com.jme3.system.AppSettings;
import com.jme3.system.JmeContext;
import com.smousseur.orbitlab.OrbitLabApplication;
import com.smousseur.orbitlab.app.OrekitTime;
import com.smousseur.orbitlab.app.SimulationClock;
import com.smousseur.orbitlab.app.dataset.DatasetChecker;
import com.smousseur.orbitlab.states.time.SimulationClockAppState;
import com.smousseur.orbitlab.ui.timeline.components.LiveIndicator;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.orekit.time.AbsoluteDate;

/**
 * Starts the whole application off-screen, leaves its clock alone, and reads how far it is from
 * real time once the loading is over: the LIVE button has to be lit.
 *
 * <p>Run alone, with {@code -Dorbitlab.probe=true --tests '*StartClockProbe*'}: the application
 * refuses to start twice in one JVM. It needs the dataset, and fails without starting anything when
 * it is missing, rather than downloading it.
 */
@EnabledIfSystemProperty(named = "orbitlab.probe", matches = "true")
class StartClockProbe {

  /** Application time given to the first frames, which take seconds, to be over. */
  private static final float SETTLED_AFTER_SECONDS = 8f;

  @Test
  void theClockIsLiveOnceTheApplicationHasStarted() throws Exception {
    assertTrue(DatasetChecker.forThisBuild().check().ready(), "the dataset is not installed");
    CompletableFuture<Reading> settled = new CompletableFuture<>();
    OrbitLabApplication application = new WatchedApplication(settled);
    var settings = new AppSettings(true);
    settings.setResolution(1280, 720);
    application.setSettings(settings);
    application.setShowSettings(false);
    application.start(JmeContext.Type.OffscreenSurface);
    Reading reading = settled.get(180, TimeUnit.SECONDS);
    application.stop(true);

    String found = String.format(Locale.ROOT, "clock - real time = %+.3f s", reading.ahead());
    System.out.println(found);
    assertTrue(reading.live(), found);
  }

  /**
   * @param ahead how far the clock is ahead of real time, in seconds
   * @param live whether the LIVE button is lit for it
   */
  private record Reading(double ahead, boolean live) {}

  private static final class WatchedApplication extends OrbitLabApplication {

    private final CompletableFuture<Reading> settled;

    WatchedApplication(CompletableFuture<Reading> settled) {
      this.settled = settled;
    }

    @Override
    public void simpleInitApp() {
      super.simpleInitApp();
      stateManager.attach(new Watch(settled));
    }

    /** Replaces JME's own handler, which opens an error window and leaves the caller waiting. */
    @Override
    public void handleError(String message, Throwable error) {
      settled.completeExceptionally(new IllegalStateException(message, error));
    }
  }

  private static final class Watch extends BaseAppState {

    private final CompletableFuture<Reading> settled;
    private float elapsed;

    Watch(CompletableFuture<Reading> settled) {
      this.settled = settled;
    }

    @Override
    public void update(float tpf) {
      elapsed += tpf;
      if (elapsed < SETTLED_AFTER_SECONDS || settled.isDone()) {
        return;
      }
      SimulationClock clock = getState(SimulationClockAppState.class).clock();
      AbsoluteDate realTime = OrekitTime.utcNow();
      settled.complete(
          new Reading(
              clock.now().durationFrom(realTime),
              LiveIndicator.isLive(clock.isPlaying(), clock.speed(), clock.now(), realTime)));
    }

    @Override
    protected void initialize(Application app) {
      // Nothing to prepare.
    }

    @Override
    protected void cleanup(Application app) {
      // Nothing to release.
    }

    @Override
    protected void onEnable() {
      // Always on.
    }

    @Override
    protected void onDisable() {
      // Always on.
    }
  }
}
