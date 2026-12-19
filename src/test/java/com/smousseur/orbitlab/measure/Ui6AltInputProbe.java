package com.smousseur.orbitlab.measure;

import com.jme3.app.SimpleApplication;
import com.jme3.font.BitmapText;
import com.jme3.input.KeyInput;
import com.jme3.input.KeyNames;
import com.jme3.input.RawInputListener;
import com.jme3.input.event.JoyAxisEvent;
import com.jme3.input.event.JoyButtonEvent;
import com.jme3.input.event.KeyInputEvent;
import com.jme3.input.event.MouseButtonEvent;
import com.jme3.input.event.MouseMotionEvent;
import com.jme3.input.event.TouchEvent;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.system.AppSettings;
import com.simsilica.lemur.Container;
import com.simsilica.lemur.GuiGlobals;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.component.QuadBackgroundComponent;
import com.simsilica.lemur.event.CursorEventControl;
import com.smousseur.orbitlab.ui.form.WindowDragHandler;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/**
 * Records what the window really receives from the ALT keys, alone, under a click, and across a
 * focus loss. Someone has to sit in front of it: it opens a window, asks for five gestures one
 * after the other, and writes every key, mouse button and focus event it is handed.
 *
 * <p>A probe, not a test: run with {@code -Dorbitlab.probe=true --tests '*Ui6AltInputProbe*'}. The
 * log goes to {@code build/ui6-baseline/input-log.txt}. The space bar moves to the next gesture and
 * marks the log; the window closes after the last one, when closed by hand, or after {@value
 * #LIMIT_MINUTES} minutes.
 *
 * <p>The events are read by a raw listener registered <b>before</b> Lemur's, so nothing has
 * consumed them yet. The square is moved by the application's own {@link WindowDragHandler}: it
 * shows what becomes of a drag whose button is released out of the window's sight.
 *
 * <p>It asserts nothing: which gesture ALT can safely carry is decided on the log.
 */
@EnabledIfSystemProperty(named = "orbitlab.probe", matches = "true")
class Ui6AltInputProbe {

  private static final int LIMIT_MINUTES = 10;
  private static final Path LOG = Path.of("build", "ui6-baseline", "input-log.txt");

  /** One gesture to make, as asked on screen. */
  private record Gesture(String title, String instruction) {}

  private static final List<Gesture> GESTURES =
      List.of(
          new Gesture(
              "left ALT alone", "Press and release the LEFT ALT key alone.\nThen press ESC once."),
          new Gesture("right ALT alone", "Press and release the RIGHT ALT key (AltGr) alone."),
          new Gesture(
              "ALT released before the button",
              "Hold LEFT ALT. Press the left mouse button and keep it down.\n"
                  + "Release ALT first, then the mouse button."),
          new Gesture(
              "drag interrupted by ALT+TAB",
              "Drag the square and keep the button down. Press ALT+TAB to leave this window.\n"
                  + "Release the button over the other window, then come back here\n"
                  + "and move the mouse without pressing anything."),
          new Gesture(
              "click after coming back, ALT still held",
              "Leave with ALT+TAB, then come back with ALT+TAB and KEEP ALT down.\n"
                  + "Click once in this window, then release ALT."));

  @Test
  void recordTheAltGestures() throws Exception {
    Files.createDirectories(LOG.getParent());
    Files.writeString(LOG, "", StandardCharsets.UTF_8);
    CompletableFuture<Void> closed = new CompletableFuture<>();
    InputApp app = new InputApp(closed);
    var settings = new AppSettings(true);
    settings.setResolution(1280, 720);
    settings.setTitle("Orbitlab - ALT input probe");
    settings.setSamples(4);
    app.setSettings(settings);
    app.setShowSettings(false);
    app.start();
    closed.get(LIMIT_MINUTES + 1L, TimeUnit.MINUTES);
    System.out.print(Files.readString(LOG, StandardCharsets.UTF_8));
  }

  /** The window: asks for the gestures, and writes what it receives while they are made. */
  private static final class InputApp extends SimpleApplication implements RawInputListener {

    private static final int SHOWN_EVENTS = 16;
    private static final float SQUARE_SIZE = 160f;

    private final CompletableFuture<Void> closed;
    private final long startNanos = System.nanoTime();
    private final Deque<String> lastEvents = new ArrayDeque<>();

    private int gesture;
    private boolean nextRequested;
    private boolean dragging;
    private Container square;
    private WindowDragHandler dragHandler;
    private BitmapText instructions;
    private BitmapText events;

    InputApp(CompletableFuture<Void> closed) {
      this.closed = closed;
    }

    @Override
    public void simpleInitApp() {
      // Before Lemur, whose own raw listener consumes the events it uses.
      inputManager.addRawInputListener(this);
      GuiGlobals.initialize(this);
      setDisplayFps(false);
      setDisplayStatView(false);
      flyCam.setEnabled(false);
      inputManager.setCursorVisible(true);
      if (inputManager.hasMapping(INPUT_MAPPING_EXIT)) {
        inputManager.deleteMapping(INPUT_MAPPING_EXIT);
      }
      viewPort.setBackgroundColor(new ColorRGBA(0.01f, 0.012f, 0.02f, 1f));

      square = new Container();
      square.setPreferredSize(new Vector3f(SQUARE_SIZE, SQUARE_SIZE, 0f));
      square.setBackground(new QuadBackgroundComponent(new ColorRGBA(0.05f, 0.3f, 0.5f, 1f)));
      square.addChild(new Label("drag me"));
      square.setLocalTranslation(1000f, 420f, 1f);
      dragHandler = new WindowDragHandler(square, SQUARE_SIZE);
      CursorEventControl.addListenersToSpatial(square, dragHandler);
      guiNode.attachChild(square);

      instructions = text(690f, new ColorRGBA(1f, 1f, 1f, 1f));
      events = text(500f, new ColorRGBA(0.45f, 0.75f, 0.85f, 1f));
      announce();
    }

    private BitmapText text(float top, ColorRGBA color) {
      BitmapText text = new BitmapText(guiFont);
      text.setColor(color);
      text.setLocalTranslation(30f, top, 0f);
      guiNode.attachChild(text);
      return text;
    }

    @Override
    public void simpleUpdate(float tpf) {
      if (dragHandler.isDragging() != dragging) {
        dragging = dragHandler.isDragging();
        log("drag   " + (dragging ? "begins" : "ends") + squareAt());
      }
      if (nextRequested) {
        nextRequested = false;
        gesture++;
        if (gesture == GESTURES.size()) {
          log("---- done");
          stop();
          return;
        }
        announce();
      }
      if (System.nanoTime() - startNanos > TimeUnit.MINUTES.toNanos(LIMIT_MINUTES)) {
        log("---- time limit reached");
        stop();
      }
    }

    private void announce() {
      Gesture current = GESTURES.get(gesture);
      log("---- gesture " + (gesture + 1) + ": " + current.title());
      instructions.setText(
          String.format(
              Locale.ROOT,
              "Gesture %d of %d: %s%n%n%s%n%nPress SPACE when done%s.",
              gesture + 1,
              GESTURES.size(),
              current.title(),
              current.instruction(),
              gesture + 1 == GESTURES.size() ? " (closes the window)" : ""));
    }

    private String squareAt() {
      Vector3f at = square.getLocalTranslation();
      return String.format(Locale.ROOT, "   square at %.0f, %.0f", at.x, at.y);
    }

    /** Written line by line: what was received survives a window that hangs or is killed. */
    private void log(String event) {
      String line =
          String.format(Locale.ROOT, "%9.3f  %s", (System.nanoTime() - startNanos) / 1e9, event);
      try {
        Files.writeString(
            LOG, line + System.lineSeparator(), StandardCharsets.UTF_8, StandardOpenOption.APPEND);
      } catch (IOException e) {
        throw new UncheckedIOException(e);
      }
      lastEvents.addLast(line);
      if (lastEvents.size() > SHOWN_EVENTS) {
        lastEvents.removeFirst();
      }
      if (events != null) {
        events.setText(String.join("\n", lastEvents));
      }
    }

    @Override
    public void loseFocus() {
      super.loseFocus();
      log("focus  lost" + (square == null ? "" : squareAt()));
    }

    @Override
    public void gainFocus() {
      super.gainFocus();
      log("focus  gained" + (square == null ? "" : squareAt()));
    }

    @Override
    public void onKeyEvent(KeyInputEvent event) {
      String phase = event.isPressed() ? "press" : "release";
      log(
          String.format(
              Locale.ROOT,
              "key    %-7s code %d (%s)",
              event.isRepeating() ? "repeat" : phase,
              event.getKeyCode(),
              KeyNames.getName(event.getKeyCode())));
      if (event.getKeyCode() == KeyInput.KEY_SPACE && event.isPressed() && !event.isRepeating()) {
        nextRequested = true;
      }
    }

    @Override
    public void onMouseButtonEvent(MouseButtonEvent event) {
      log(
          String.format(
              Locale.ROOT,
              "mouse  %-7s button %d at %d, %d%s",
              event.isPressed() ? "press" : "release",
              event.getButtonIndex(),
              event.getX(),
              event.getY(),
              squareAt()));
    }

    /** Replaces JME's own handler, which opens an error window and leaves the caller waiting. */
    @Override
    public void handleError(String message, Throwable error) {
      closed.completeExceptionally(new IllegalStateException(message, error));
      stop();
    }

    @Override
    public void destroy() {
      super.destroy();
      closed.complete(null);
    }

    @Override
    public void beginInput() {
      // Nothing to prepare.
    }

    @Override
    public void endInput() {
      // Nothing to close.
    }

    @Override
    public void onMouseMotionEvent(MouseMotionEvent event) {
      // Not recorded: the square's position, logged with the buttons, says where a drag went.
    }

    @Override
    public void onJoyAxisEvent(JoyAxisEvent event) {
      // No joystick here.
    }

    @Override
    public void onJoyButtonEvent(JoyButtonEvent event) {
      // No joystick here.
    }

    @Override
    public void onTouchEvent(TouchEvent event) {
      // No touch screen here.
    }
  }
}
