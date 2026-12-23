package com.smousseur.orbitlab.states.time;

import com.jme3.app.Application;
import com.jme3.app.state.BaseAppState;
import com.jme3.input.InputManager;
import com.jme3.input.KeyInput;
import com.jme3.input.RawInputListener;
import com.jme3.input.controls.ActionListener;
import com.jme3.input.controls.KeyTrigger;
import com.jme3.input.event.KeyInputEvent;
import com.simsilica.lemur.event.DefaultRawInputListener;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.HudSurfaces;
import com.smousseur.orbitlab.app.SimulationClock;
import com.smousseur.orbitlab.ui.Shortcuts;
import java.util.Objects;
import org.orekit.time.AbsoluteDate;

/**
 * JME AppState that: - drives the SimulationClock with the JME frame time (tpf) - binds basic
 * keyboard controls (space, +/- , arrows)
 *
 * <p>Keeps SimulationClock free of any JME dependencies.
 */
public final class SimulationClockAppState extends BaseAppState implements ActionListener {

  private static final String ACTION_TOGGLE_PLAY = "clock.togglePlay";
  private static final String ACTION_SPEED_UP = "clock.speedUp";
  private static final String ACTION_SPEED_RESET = "clock.speedReset";
  private static final String ACTION_SEEK_FORWARD = "clock.seekForward";
  private static final String ACTION_SEEK_BACKWARD = "clock.seekBackward";

  private final SimulationClock clock;
  private final HudSurfaces surfaces;

  /**
   * Slows the clock down on the keys that write a minus sign. jME numbers the keys by their place
   * on an American keyboard, and the one next to the 0 writes a closing parenthesis on a French
   * one: a mapping, which only knows numbers, cannot follow the sign from one keyboard to the
   * other.
   */
  private final RawInputListener minusKeys =
      new DefaultRawInputListener() {
        @Override
        public void onKeyEvent(KeyInputEvent event) {
          if (event.isPressed()
              && writesMinus(event.getKeyCode())
              && !Shortcuts.areMuted(surfaces)) {
            clock.setSpeed(clock.speed() / speedFactor);
          }
        }
      };

  private InputManager inputManager;

  // Simple tuning knobs
  private double speedFactor = 2.0; // multiply/divide speed by this factor
  private double seekStepSeconds = 60.0; // seek +/- N seconds

  /**
   * Creates a new simulation clock state.
   *
   * @param context the application context providing the simulation clock instance, and the
   *     surfaces that mute the keys while they are open
   */
  public SimulationClockAppState(ApplicationContext context) {
    this.clock = Objects.requireNonNull(context.clock(), "clock");
    this.surfaces = Objects.requireNonNull(context.hudSurfaces(), "surfaces");
  }

  /**
   * Returns the underlying simulation clock managed by this state.
   *
   * @return the simulation clock instance
   */
  public SimulationClock clock() {
    return clock;
  }

  /**
   * Sets the multiplier used when increasing or decreasing simulation speed via keyboard input. The
   * speed is multiplied by this factor on speed-up and divided by it on speed-down.
   *
   * @param speedFactor the speed multiplier, must be finite and greater than 1.0
   * @throws IllegalArgumentException if the factor is not finite or is less than or equal to 1.0
   */
  public void setSpeedFactor(double speedFactor) {
    if (!Double.isFinite(speedFactor) || speedFactor <= 1.0) {
      throw new IllegalArgumentException("speedFactor must be finite and > 1.0");
    }
    this.speedFactor = speedFactor;
  }

  /**
   * Sets the time jump interval in seconds used when seeking forward or backward via the arrow
   * keys.
   *
   * @param seekStepSeconds the seek step in seconds, must be finite and positive
   * @throws IllegalArgumentException if the value is not finite or is less than or equal to zero
   */
  public void setSeekStepSeconds(double seekStepSeconds) {
    if (!Double.isFinite(seekStepSeconds) || seekStepSeconds <= 0.0) {
      throw new IllegalArgumentException("seekStepSeconds must be finite and > 0");
    }
    this.seekStepSeconds = seekStepSeconds;
  }

  @Override
  protected void initialize(Application app) {
    inputManager = app.getInputManager();
    registerInputs();
  }

  @Override
  public void update(float tpf) {
    // Drives the clock from the JME time step
    clock.update(tpf);
  }

  @Override
  protected void cleanup(Application app) {
    unregisterInputs();
    inputManager = null;
  }

  @Override
  protected void onEnable() {
    // Nothing special for now
  }

  @Override
  protected void onDisable() {
    // Nothing special for now
  }

  private void registerInputs() {
    // Space: play/pause
    inputManager.addMapping(ACTION_TOGGLE_PLAY, new KeyTrigger(KeyInput.KEY_SPACE));

    // Speed: +/-, on the main keyboard and on the numpad
    inputManager.addMapping(ACTION_SPEED_UP, new KeyTrigger(KeyInput.KEY_EQUALS));
    inputManager.addMapping(ACTION_SPEED_UP, new KeyTrigger(KeyInput.KEY_ADD));
    inputManager.addRawInputListener(minusKeys);

    // Reset speed
    inputManager.addMapping(ACTION_SPEED_RESET, new KeyTrigger(KeyInput.KEY_BACK));

    // Seek
    inputManager.addMapping(ACTION_SEEK_FORWARD, new KeyTrigger(KeyInput.KEY_RIGHT));
    inputManager.addMapping(ACTION_SEEK_BACKWARD, new KeyTrigger(KeyInput.KEY_LEFT));

    inputManager.addListener(
        this,
        ACTION_TOGGLE_PLAY,
        ACTION_SPEED_UP,
        ACTION_SPEED_RESET,
        ACTION_SEEK_FORWARD,
        ACTION_SEEK_BACKWARD);
  }

  private void unregisterInputs() {
    if (inputManager == null) {
      return;
    }
    inputManager.removeListener(this);
    inputManager.removeRawInputListener(minusKeys);

    // Safe even if already removed
    inputManager.deleteMapping(ACTION_TOGGLE_PLAY);
    inputManager.deleteMapping(ACTION_SPEED_UP);
    inputManager.deleteMapping(ACTION_SPEED_RESET);
    inputManager.deleteMapping(ACTION_SEEK_FORWARD);
    inputManager.deleteMapping(ACTION_SEEK_BACKWARD);
  }

  @Override
  public void onAction(String name, boolean isPressed, float tpf) {
    if (!isPressed || Shortcuts.areMuted(surfaces)) {
      return; // act on key down only
    }

    switch (name) {
      case ACTION_TOGGLE_PLAY -> clock.setPlaying(!clock.isPlaying());

      case ACTION_SPEED_UP -> {
        double current = clock.speed();
        double next = (current == 0.0) ? 1.0 : current * speedFactor;
        clock.setSpeed(next);
      }

      case ACTION_SPEED_RESET -> clock.setSpeed(1.0);

      case ACTION_SEEK_FORWARD -> seekBy(+seekStepSeconds);

      case ACTION_SEEK_BACKWARD -> seekBy(-seekStepSeconds);

      default -> {
        // ignore
      }
    }
  }

  private boolean writesMinus(int key) {
    // What a key writes arrives as an event of its own, under this number. Asked to name it, GLFW
    // raises an error, and jME stops the application on any error of GLFW.
    if (key == KeyInput.KEY_UNKNOWN) {
      return false;
    }
    return key == KeyInput.KEY_SUBTRACT || "-".equals(inputManager.getKeyName(key));
  }

  private void seekBy(double deltaSeconds) {
    AbsoluteDate now = clock.now();
    clock.seek(now.shiftedBy(deltaSeconds));
  }
}
