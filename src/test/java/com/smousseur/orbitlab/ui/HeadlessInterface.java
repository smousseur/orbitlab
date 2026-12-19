package com.smousseur.orbitlab.ui;

import com.jme3.app.SimpleApplication;
import com.jme3.input.InputManager;
import com.jme3.input.dummy.DummyKeyInput;
import com.jme3.input.dummy.DummyMouseInput;
import com.jme3.system.JmeContext;
import com.jme3.texture.Texture;
import com.simsilica.lemur.GuiGlobals;
import com.simsilica.lemur.event.KeyInterceptState;
import com.simsilica.lemur.focus.FocusManagerState;
import com.simsilica.lemur.input.InputMapper;
import java.lang.reflect.Field;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * Lemur and the styles of the interface without a window, for the tests that build a widget and
 * read its state.
 *
 * <p>Without a window Lemur has no keyboard, and the first widget asked to take the focus fails.
 * The parts it needs are given back to it here, outside the loop of the application: a test hands
 * the focus over from its own thread, and nothing takes it back meanwhile.
 */
public final class HeadlessInterface extends SimpleApplication {

  private final CompletableFuture<Void> mounted = new CompletableFuture<>();

  private HeadlessInterface() {}

  /** Mounts the interface, and returns once it is ready. To be {@link #stop stopped} afterwards. */
  public static HeadlessInterface mount() throws Exception {
    HeadlessInterface app = new HeadlessInterface();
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
    GuiGlobals.initialize(this);
    give("focusState", new FocusManagerState());
    give("keyInterceptor", new KeyInterceptState(this));
    InputManager idle = new InputManager(new DummyMouseInput(), new DummyKeyInput(), null, null);
    give("inputMapper", new InputMapper(idle));
    AppStyles.init(assetManager);
    mounted.complete(null);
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
    mounted.completeExceptionally(error);
  }
}
