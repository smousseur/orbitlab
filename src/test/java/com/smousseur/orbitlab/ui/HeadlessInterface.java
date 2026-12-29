package com.smousseur.orbitlab.ui;

import com.jme3.app.Application;
import com.jme3.app.SimpleApplication;
import com.jme3.input.InputManager;
import com.jme3.input.dummy.DummyKeyInput;
import com.jme3.input.dummy.DummyMouseInput;
import com.jme3.scene.threadwarden.SceneGraphThreadWarden;
import com.jme3.system.AppSettings;
import com.jme3.system.JmeContext;
import com.jme3.texture.Texture;
import com.simsilica.lemur.GuiGlobals;
import com.simsilica.lemur.event.KeyInterceptState;
import com.simsilica.lemur.event.PopupState;
import com.simsilica.lemur.focus.FocusManagerState;
import com.simsilica.lemur.input.InputMapper;
import java.lang.reflect.Field;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Lemur and the styles of the interface without a window, for the tests that build a widget and
 * read its state.
 *
 * <p>Without a window Lemur has no keyboard, and the first widget asked to take the focus fails.
 * The parts it needs are given back to it here, outside the loop of the application: a test hands
 * the focus over from its own thread, and nothing takes it back meanwhile.
 */
public final class HeadlessInterface extends SimpleApplication {

  /** Size of the screen the interface believes it is drawn on, in pixels. */
  public static final int SCREEN_WIDTH = 1280;

  public static final int SCREEN_HEIGHT = 720;

  private static final Logger logger = LogManager.getLogger(HeadlessInterface.class);

  private final CompletableFuture<Void> mounted = new CompletableFuture<>();

  private HeadlessInterface() {}

  /**
   * Mounts the interface, and returns once its first image is done. To be {@link #stop stopped}
   * afterwards.
   *
   * <p>jME claims the keys of its camera during that image, in a table two threads must not write
   * at once. A test that claimed its own keys meanwhile could lose one of the camera's: jME then
   * dies looking for it as it stops, and {@link #stop} waits for ever.
   */
  public static HeadlessInterface mount() throws Exception {
    HeadlessInterface app = new HeadlessInterface();
    var settings = new AppSettings(true);
    settings.setResolution(SCREEN_WIDTH, SCREEN_HEIGHT);
    app.setSettings(settings);
    app.start(JmeContext.Type.Headless);
    app.mounted.get(60, TimeUnit.SECONDS);
    return app;
  }

  /** The name of the image a texture was loaded from, without its directory nor its extension. */
  public static String drawing(Texture texture) {
    String path = texture.getKey().getName();
    return path.substring(path.lastIndexOf('/') + 1).replace(".png", "");
  }

  @Override
  public void simpleInitApp() {
    // jME forgets its main thread while its loop still runs, when another thread stops it: the loop
    // may then take itself for an intruder in its own scene and die, and stop() waits for ever.
    // Stopping turns the checks back on, with nothing left for them to watch.
    SceneGraphThreadWarden.disableChecks();
    GuiGlobals.initialize(this);
    give("focusState", new FocusManagerState());
    give("keyInterceptor", new KeyInterceptState(this));
    InputManager idle = new InputManager(new DummyMouseInput(), new DummyKeyInput(), null, null);
    give("inputMapper", new InputMapper(idle));
    PopupState popups = new PopupState();
    popups.initialize(stateManager, this);
    give("popupState", popups);
    AppStyles.init(assetManager);
  }

  @Override
  public void simpleUpdate(float tpf) {
    mounted.complete(null);
  }

  /**
   * Has the text fields listen to the keyboard of an application, ahead of what listens to it
   * later: the order they stand in once the interface is started.
   */
  public static void hear(Application keyboard) {
    give("keyInterceptor", new KeyInterceptState(keyboard));
  }

  @SuppressWarnings("PMD.AvoidAccessibilityAlteration")
  private static void give(String name, Object part) {
    try {
      Field field = GuiGlobals.class.getDeclaredField(name);
      field.setAccessible(true);
      field.set(GuiGlobals.getInstance(), part);
    } catch (ReflectiveOperationException e) {
      throw new IllegalStateException("Lemur holds no " + name + " any more", e);
    }
  }

  @Override
  public void handleError(String message, Throwable error) {
    if (!mounted.completeExceptionally(error)) {
      logger.error(message, error);
    }
  }
}
