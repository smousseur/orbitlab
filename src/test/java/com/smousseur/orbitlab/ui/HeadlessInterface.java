package com.smousseur.orbitlab.ui;

import com.jme3.app.SimpleApplication;
import com.jme3.system.JmeContext;
import com.jme3.texture.Texture;
import com.simsilica.lemur.GuiGlobals;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * Lemur and the styles of the interface without a window, for the tests that build a widget and
 * read its state.
 *
 * <p>Without a window Lemur has neither focus manager nor input mapper: handing a widget a mouse
 * button or the keyboard focus fails.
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
    AppStyles.init(assetManager);
    mounted.complete(null);
  }

  @Override
  public void handleError(String message, Throwable error) {
    mounted.completeExceptionally(error);
  }
}
