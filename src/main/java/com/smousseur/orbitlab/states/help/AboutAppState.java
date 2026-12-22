package com.smousseur.orbitlab.states.help;

import com.jme3.app.Application;
import com.jme3.app.state.BaseAppState;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.HudSurface;
import com.smousseur.orbitlab.app.HudSurfaces;
import com.smousseur.orbitlab.core.PropertiesService;
import com.smousseur.orbitlab.engine.events.EventBus;
import com.smousseur.orbitlab.ui.UiLayers;
import com.smousseur.orbitlab.ui.about.AboutDialog;
import java.util.Objects;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Owns the About window: opens it when the menu bar asks for it with {@link
 * EventBus.UiNavigationEvent.OpenAbout}, and closes it on its cross, its button or ESC.
 */
public final class AboutAppState extends BaseAppState {

  private static final Logger LOGGER = LogManager.getLogger(AboutAppState.class);

  private static final String VERSION_KEY = "app.version";

  private final ApplicationContext context;

  /** The window on screen, or {@code null}. */
  private AboutDialog dialog;

  private AutoCloseable surfaceHandle;

  /**
   * @param context the application context
   */
  public AboutAppState(ApplicationContext context) {
    this.context = Objects.requireNonNull(context, "context");
  }

  @Override
  protected void initialize(Application app) {
    surfaceHandle =
        context
            .hudSurfaces()
            .register(
                new HudSurface(
                    HudSurface.ABOUT_DIALOG,
                    UiLayers.DIALOG,
                    () -> dialog != null,
                    this::closeDialog));
  }

  @Override
  public void update(float tpf) {
    if (context.eventBus().pollOpenAbout() != null && dialog == null) {
      dialog = new AboutDialog(PropertiesService.get().getProperty(VERSION_KEY), this::closeDialog);
      dialog.attachTo(context.guiGraph().getModalNode());
    }
    if (dialog != null) {
      dialog.update(getApplication().getCamera());
    }
  }

  private void closeDialog() {
    if (dialog != null) {
      dialog.close();
      dialog = null;
    }
  }

  @Override
  protected void cleanup(Application app) {
    closeDialog();
    HudSurfaces.closeQuietly(surfaceHandle, LOGGER);
    surfaceHandle = null;
  }

  @Override
  protected void onEnable() {}

  @Override
  protected void onDisable() {}
}
