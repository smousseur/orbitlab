package com.smousseur.orbitlab.states.help;

import com.jme3.app.Application;
import com.jme3.app.state.BaseAppState;
import com.jme3.renderer.Camera;
import com.jme3.scene.Node;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.HelpState;
import com.smousseur.orbitlab.app.HelpTopic;
import com.smousseur.orbitlab.app.HudSurface;
import com.smousseur.orbitlab.app.HudSurfaces;
import com.smousseur.orbitlab.ui.AppStyles;
import com.smousseur.orbitlab.ui.UiLayers;
import com.smousseur.orbitlab.ui.form.HelpMark;
import com.smousseur.orbitlab.ui.form.WindowHeader;
import com.smousseur.orbitlab.ui.help.HelpPanel;
import com.smousseur.orbitlab.ui.help.HelpPlacement;
import com.smousseur.orbitlab.ui.help.HelpText;
import com.smousseur.orbitlab.ui.help.HelpTexts;
import com.smousseur.orbitlab.ui.mission.display.MissionDisplayPanelWidget;
import com.smousseur.orbitlab.ui.telemetry.TelemetryWidget;
import com.smousseur.orbitlab.ui.timeline.TimelineWidget;
import com.smousseur.orbitlab.ui.timeline.mission.MissionTimelineWidget;
import java.util.Objects;
import java.util.Optional;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Owns the help panel and the "?" of the band at the top of the screen: draws what {@link
 * HelpState} says, and places the panel.
 *
 * <p>The panel is placed each time it opens, until the user moves it; from then on it stays, and
 * comes back, where they left it. While it has not been moved it also gets out of the way of the
 * window it follows: when the user turns to a window it hides, it is placed again for that one.
 */
public final class HelpAppState extends BaseAppState {

  private static final Logger LOGGER = LogManager.getLogger(HelpAppState.class);

  private static final String GENERAL_LINK = "General help >";

  /**
   * Depth of the "?" of the band: in front of the band and of its chain, and far behind the click
   * catcher of the menus, so that a click there while a menu is open only closes the menu.
   */
  static final float BAND_MARK_DEPTH = UiLayers.HUD + 2f;

  /** What the panel says: a text, and the link at its foot, {@code null} when it has none. */
  private record Page(HelpText text, String link) {}

  private final ApplicationContext context;
  private final Node bandMark = new Node("helpMark");

  private HelpPanel panel;
  private AutoCloseable surfaceHandle;

  private boolean open;
  private Page shown;
  private boolean moved;
  private int screenWidth;
  private int screenHeight;

  /** What the panel was last placed for. */
  private HelpTopic placedFor = HelpTopic.GENERAL;

  /**
   * Set on the frame the subject changes, and answered on the next one: a modal that has just been
   * opened is only laid out in between, and has no area before that.
   */
  private boolean placeDue;

  /**
   * @param context the application context
   */
  public HelpAppState(ApplicationContext context) {
    this.context = Objects.requireNonNull(context, "context");
  }

  @Override
  protected void initialize(Application app) {
    HelpState help = context.helpState();
    panel = new HelpPanel(this::followLink, help::close);
    HelpMark.attach(bandMark, 0f, 0f, 0f, help::toggle);
    context.guiGraph().getBreadcrumbNode().attachChild(bandMark);
    followScreen(app.getCamera());
    surfaceHandle =
        context
            .hudSurfaces()
            .register(new HudSurface(HudSurface.HELP, UiLayers.HELP, help::isOpen, help::close));
  }

  @Override
  protected void cleanup(Application app) {
    HudSurfaces.closeQuietly(surfaceHandle, LOGGER);
    surfaceHandle = null;
    context.helpState().close();
    panel.close();
    bandMark.removeFromParent();
  }

  @Override
  protected void onEnable() {}

  @Override
  protected void onDisable() {}

  @Override
  public void update(float tpf) {
    HelpState help = context.helpState();
    help.update();
    followScreen(getApplication().getCamera());
    if (!help.isOpen()) {
      if (open) {
        moved = moved || panel.isMoved();
        panel.close();
        open = false;
      }
      return;
    }
    Page page = pageOf(help);
    if (!page.equals(shown)) {
      panel.show(page.text(), page.link());
      shown = page;
    }
    if (!open) {
      open = true;
      if (!moved) {
        place(help);
      }
      panel.attachTo(context.guiGraph().getModalNode());
    } else {
      moved = moved || panel.isMoved();
      stepAside(help);
    }
  }

  /** Places the panel again when it hides the window the user has just turned to. */
  private void stepAside(HelpState help) {
    if (help.subject() != placedFor) {
      placedFor = help.subject();
      placeDue = true;
      return;
    }
    if (placeDue) {
      placeDue = false;
      if (!moved && panel.area().intersects(help.subjectArea())) {
        place(help);
      }
    }
  }

  private void place(HelpState help) {
    placedFor = help.subject();
    placeDue = false;
    panel.place(
        HelpPlacement.choose(
            help.subjectArea(),
            headerHeightOf(placedFor),
            HelpPanel.WIDTH,
            panel.height(),
            screenWidth,
            screenHeight));
  }

  private void followLink() {
    HelpState help = context.helpState();
    if (help.isGeneralAsked()) {
      help.backToSubject();
    } else {
      help.askGeneral();
    }
  }

  /**
   * The text of the subject with a link to the general help, or the general help with a link back.
   * A subject without a text of its own is given the general help, and no link: there is nothing to
   * go back to.
   */
  private static Page pageOf(HelpState help) {
    HelpTopic subject = help.subject();
    Optional<HelpText> own =
        subject == HelpTopic.GENERAL ? Optional.empty() : HelpTexts.of(subject);
    if (own.isEmpty()) {
      return new Page(HelpTexts.general(), null);
    }
    return help.isGeneralAsked()
        ? new Page(HelpTexts.general(), "< " + own.get().name())
        : new Page(own.get(), GENERAL_LINK);
  }

  /** Keeps the "?" at the right end of the band, and the panel within the screen. */
  private void followScreen(Camera screen) {
    if (screen.getWidth() == screenWidth && screen.getHeight() == screenHeight) {
      return;
    }
    screenWidth = screen.getWidth();
    screenHeight = screen.getHeight();
    bandMark.setLocalTranslation(
        screenWidth - AppStyles.HUD_MARGIN_PX - HelpMark.SIZE,
        screenHeight - (AppStyles.BREADCRUMB_BAND_HEIGHT_PX - HelpMark.SIZE) / 2f,
        BAND_MARK_DEPTH);
    if (moved) {
      panel.keepOnScreen(screenWidth, screenHeight);
    } else if (open) {
      place(context.helpState());
    }
  }

  /** How much of the top of the window explained has to stay in sight. */
  private static float headerHeightOf(HelpTopic topic) {
    return switch (topic) {
      case GENERAL -> 0f;
      case MISSIONS_PANEL -> MissionDisplayPanelWidget.HEADER_BAND;
      case TELEMETRY -> TelemetryWidget.HEADER_BAND;
      case TIME_CAPSULE -> TimelineWidget.CAPSULE_HEIGHT;
      case MISSION_TIMELINE -> MissionTimelineWidget.HEADER_BAND;
      case MISSION_MANAGEMENT,
          WIZARD_MISSION,
          WIZARD_SITE,
          WIZARD_PARAMETERS,
          WIZARD_LAUNCHER,
          WORKSPACES ->
          WindowHeader.HEIGHT;
    };
  }
}
