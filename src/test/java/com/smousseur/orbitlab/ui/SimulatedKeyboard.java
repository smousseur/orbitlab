package com.smousseur.orbitlab.ui;

import com.jme3.app.Application;
import com.jme3.app.LegacyApplication;
import com.jme3.input.InputManager;
import com.jme3.input.KeyInput;
import com.jme3.input.RawInputListener;
import com.jme3.input.dummy.DummyKeyInput;
import com.jme3.input.dummy.DummyMouseInput;
import com.jme3.input.event.KeyInputEvent;
import java.util.ArrayDeque;
import java.util.Map;
import java.util.Queue;

/**
 * A keyboard without a window, whose keys arrive the way the window of jME delivers them: the key
 * first, without what it writes, then what it writes, under the key number 0. A listener that only
 * consumes the second leaves the first to the shortcuts.
 *
 * <p>Like that window, it cannot name the key number 0: GLFW raises an error on it, and jME stops
 * the application on any error of GLFW.
 */
public final class SimulatedKeyboard extends DummyKeyInput {

  /** What two keyboards write where the American one has its minus sign and its 6. */
  public enum Layout {
    QWERTY('-', '6'),
    AZERTY(')', '-');

    private final Map<Integer, Character> written;

    Layout(char atMinus, char atSix) {
      written =
          Map.of(
              KeyInput.KEY_SPACE, ' ',
              KeyInput.KEY_R, 'r',
              KeyInput.KEY_EQUALS, '=',
              KeyInput.KEY_ADD, '+',
              KeyInput.KEY_SUBTRACT, '-',
              KeyInput.KEY_MINUS, atMinus,
              KeyInput.KEY_6, atSix);
    }
  }

  private final Layout layout;
  private final Queue<KeyInputEvent> events = new ArrayDeque<>();
  private final InputManager listeners;
  private RawInputListener listener;

  public SimulatedKeyboard(Layout layout) {
    this.layout = layout;
    DummyMouseInput mouse = new DummyMouseInput();
    mouse.initialize();
    initialize();
    listeners = new InputManager(mouse, this, null, null);
  }

  /** An application that has this keyboard and nothing else, for a state to be initialized with. */
  public Application application() {
    return new LegacyApplication() {
      @Override
      public InputManager getInputManager() {
        return listeners;
      }
    };
  }

  /** Presses and releases a key, and hands what comes of it to the listeners. */
  public void type(int key) {
    events.add(new KeyInputEvent(key, '\0', true, false));
    Character written = layout.written.get(key);
    if (written != null) {
      events.add(new KeyInputEvent(KeyInput.KEY_UNKNOWN, written, true, false));
      events.add(new KeyInputEvent(KeyInput.KEY_UNKNOWN, written, false, false));
    }
    events.add(new KeyInputEvent(key, '\0', false, false));
    listeners.update(0f);
  }

  /** Presses and releases a key while another one is held, Ctrl for instance: it writes nothing. */
  public void typeHolding(int held, int key) {
    events.add(new KeyInputEvent(held, '\0', true, false));
    events.add(new KeyInputEvent(key, '\0', true, false));
    events.add(new KeyInputEvent(key, '\0', false, false));
    events.add(new KeyInputEvent(held, '\0', false, false));
    listeners.update(0f);
  }

  @Override
  public void setInputListener(RawInputListener listener) {
    this.listener = listener;
  }

  @Override
  public void update() {
    while (!events.isEmpty()) {
      listener.onKeyEvent(events.remove());
    }
  }

  @Override
  public String getKeyName(int key) {
    if (key == KeyInput.KEY_UNKNOWN) {
      throw new IllegalStateException("GLFW error: Invalid key 0");
    }
    Character written = layout.written.get(key);
    return written == null || written == ' ' ? null : written.toString();
  }
}
