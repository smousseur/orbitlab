package com.smousseur.orbitlab.states;

import com.jme3.app.Application;
import com.jme3.app.state.BaseAppState;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.settings.SettingsFile;
import com.smousseur.orbitlab.app.settings.SettingsStore;
import java.util.Objects;

/**
 * Puts back the settings of the last launch and the places of its windows, and keeps those of this
 * one when it closes.
 *
 * <p>Nothing is written in between, except by a workspace being saved: what was changed since is
 * lost if the application is killed or its render thread fails, which is accepted.
 */
public final class SettingsAppState extends BaseAppState {

  private final ApplicationContext context;
  private final SettingsStore store;

  /**
   * @param context the application context
   * @param store where the settings are read and written
   */
  public SettingsAppState(ApplicationContext context, SettingsStore store) {
    this.context = Objects.requireNonNull(context, "context");
    this.store = Objects.requireNonNull(store, "store");
  }

  @Override
  protected void initialize(Application app) {
    SettingsFile last = store.read();
    last.display().applyTo(context.displaySettings());
    context.windowPlaces().putBack(last.windows());
  }

  @Override
  protected void cleanup(Application app) {
    store.write(SettingsFile.of(context.displaySettings(), context.windowPlaces()));
  }

  @Override
  protected void onEnable() {}

  @Override
  protected void onDisable() {}
}
