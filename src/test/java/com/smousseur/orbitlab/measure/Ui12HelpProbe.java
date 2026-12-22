package com.smousseur.orbitlab.measure;

import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.event.MouseEventControl;
import com.smousseur.orbitlab.app.HudWindow;
import com.smousseur.orbitlab.engine.events.EventBus;
import com.smousseur.orbitlab.engine.events.WorkspaceBrowserMode;
import com.smousseur.orbitlab.states.help.HelpAppState;
import com.smousseur.orbitlab.states.mission.WorkspaceAppState;
import com.smousseur.orbitlab.states.scene.BreadcrumbWidgetAppState;
import com.smousseur.orbitlab.ui.UiLayers;
import java.nio.file.Path;
import java.util.Locale;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/**
 * The real help on the real windows, at 1280 by 720: its texts to read, the room each one takes,
 * and what the panel hides of the window it explains.
 *
 * <p>A probe, not a test: run with {@code -Dorbitlab.probe=true --tests '*Ui12HelpProbe*'}.
 */
@EnabledIfSystemProperty(named = "orbitlab.probe", matches = "true")
class Ui12HelpProbe {

  @Test
  void drawTheHelp() throws Exception {
    ProbeAlbum album = ProbeAlbum.open("ui12", "panel");
    new Help(album.directory()).play();
    System.out.print(album.compare());
  }

  private static final class Help extends InterfaceProbeApp {

    private static final String LOT = "L1";

    private final ProbeVerdicts verdicts = new ProbeVerdicts();

    Help(Path out) {
      super(out);
    }

    @Override
    void script() {
      stateManager.attach(new BreadcrumbWidgetAppState(context));
      stateManager.attach(new WorkspaceAppState(context));
      stateManager.attach(new HelpAppState(context));
      closeNotices();
      then(
          this::pressTheBand,
          () -> {
            String name = "01-general";
            capture(name);
            size(name);
          });
      then(this::pressTheBand);
      openMissionPanel();

      free("02-mission-timeline", HudWindow.MISSION_TIMELINE, this::missionTimeline, 0);
      then(this::pressTheBand);
      then(
          () -> click(help(), "General help >"),
          () -> {
            String name = "03-general-from-the-timeline";
            capture(name);
            size(name);
            verdicts.ask(name, "link back", reads(help(), "< Mission timeline"), true, LOT);
          });
      then(this::pressTheBand);
      free("04-missions", HudWindow.MISSION_PANEL, this::displayPanel, 0);
      free("05-telemetry", HudWindow.TELEMETRY, this::telemetry, 0);
      free("06-time-capsule", HudWindow.TIMELINE, this::capsule, 0);

      then(() -> publish(new EventBus.UiNavigationEvent.OpenMissionManagement()));
      free("07-management", HudWindow.MISSION_MANAGEMENT, this::management, 136);
      then(() -> context.hudWindows().close(HudWindow.MISSION_MANAGEMENT));

      then(
          () ->
              publish(
                  new EventBus.UiNavigationEvent.OpenWorkspaceBrowser(WorkspaceBrowserMode.OPEN)));
      then(() -> click(modal(), "?"), () -> placed("08-workspaces", this::modal, 86));
      then(() -> click(modal(), "?"));
      then(() -> context.hudSurfaces().dismissTopmost());

      then(() -> publish(new EventBus.UiNavigationEvent.OpenMissionWizard()));
      then(() -> click(modal(), "?"), () -> placed("09-wizard", this::modal, 216));
      then(
          () -> pressTheCross(modal()),
          () -> {
            String name = "10-confirmation-over-the-help";
            capture(name);
            verdicts.ask(
                name,
                "the confirmation is in front",
                dialog().getWorldTranslation().z > help().getWorldTranslation().z,
                true,
                LOT);
          });
    }

    @Override
    String report() {
      return verdicts.report();
    }

    /** Focuses a window as a click on it does, reads the help over it, and closes the help. */
    private void free(String name, String window, Supplier<Spatial> surface, int hiddenWidth) {
      then(() -> context.hudWindows().bringToFront(window));
      then(this::pressTheBand, () -> placed(name, surface, hiddenWidth));
      then(this::pressTheBand);
    }

    private void placed(String name, Supplier<Spatial> surface, int hiddenWidth) {
      capture(name);
      size(name);
      Rect window = Rect.drawn(surface.get());
      Rect hidden = Rect.drawn(help()).intersection(window);
      verdicts.note(name, "window " + window);
      verdicts.ask(
          name,
          "width hidden",
          String.format(Locale.ROOT, "%.0f px", hidden.isEmpty() ? 0f : width(hidden)),
          hiddenWidth + " px",
          LOT);
    }

    private static float width(Rect rect) {
      return rect.right() - rect.left();
    }

    private void size(String name) {
      Rect help = Rect.drawn(help());
      verdicts.note(name, "help " + help);
      verdicts.ask(name, "stays on screen", help.bottom() >= 0f, true, LOT);
    }

    private void pressTheBand() {
      click(context.guiGraph().getBreadcrumbNode(), "?");
    }

    private static void pressTheCross(Spatial window) {
      Spatial target =
          all(window, Geometry.class).stream()
              .filter(geometry -> "icon-close".equals(textureOf(geometry)))
              .findFirst()
              .orElseThrow(() -> new IllegalStateException("a window without its cross"));
      while (target.getControl(MouseEventControl.class) == null) {
        target = target.getParent();
      }
      click(target);
    }

    private Node help() {
      return (Node) childAt(context.guiGraph().getModalNode(), UiLayers.HELP);
    }

    private static boolean reads(Spatial surface, String text) {
      return all(surface, Label.class).stream().anyMatch(label -> text.equals(label.getText()));
    }
  }
}
