package com.smousseur.orbitlab.states.help;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.app.state.BaseAppState;
import com.jme3.collision.CollisionResults;
import com.jme3.math.Ray;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.Button;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.Panel;
import com.simsilica.lemur.event.MouseEventControl;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.HudSurface;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.states.mission.AppMenuBarAppState;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.SimulatedPointer;
import com.smousseur.orbitlab.ui.UiLayers;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The About window, opened from the real menu bar on a screen of 1280 by 720. */
class AboutAppStateTest {

  /** Three numbers, and what a build that is not a release adds to them. */
  private static final String VERSION = "Version \\d+\\.\\d+\\.\\d+(-SNAPSHOT)?";

  private static HeadlessInterface app;

  private Node gui;
  private ApplicationContext context;
  private List<BaseAppState> states;

  @BeforeAll
  static void mountTheInterface() throws Exception {
    OrekitService.get().initialize();
    app = HeadlessInterface.mount();
  }

  @AfterAll
  static void unmountTheInterface() {
    app.stop(true);
  }

  @BeforeEach
  void openIt() {
    gui = new Node("gui");
    context = new ApplicationContext((bucket, model) -> {}, new Node("root"), gui);
    states = List.of(new AppMenuBarAppState(context), new AboutAppState(context));
    states.forEach(state -> state.initialize(app.getStateManager(), app));
    frame();
    assertFalse(isShown());

    press("?");
    press("About");
    assertTrue(isShown());
  }

  @AfterEach
  void unmountTheStates() {
    states.reversed().forEach(BaseAppState::cleanup);
    assertFalse(isShown(), "nothing stays behind the state that owns it");
  }

  /** A version the build did not write reads {@code @appVersion@}. */
  @Test
  void itSaysWhichVersionRunsAndWhoWroteIt() {
    List<String> texts =
        window().descendantMatches(Label.class).stream().map(Label::getText).toList();

    assertTrue(texts.stream().anyMatch(text -> text.matches(VERSION)), () -> "in " + texts);
    assertTrue(texts.contains("Author: Smousseur"), () -> "in " + texts);
  }

  @Test
  void itCreditsTheAuthorsOfTheEarthsPictures() {
    String texts =
        window().descendantMatches(Label.class).stream()
            .map(Label::getText)
            .collect(Collectors.joining("\n"));

    for (String credited :
        List.of(
            "NASA Earth Observatory",
            "Reto Stoeckli",
            "Joshua Stevens",
            "Miguel Roman",
            "Jesse Allen",
            "GEBCO")) {
      assertTrue(texts.contains(credited), () -> credited + " in " + texts);
    }
  }

  /**
   * A font draws nothing for a character it lacks, and says nothing: a name would lose a letter.
   */
  @Test
  void everyCharacterIsInItsFont() {
    for (Label label : window().descendantMatches(Label.class)) {
      for (char character : label.getText().toCharArray()) {
        assertNotNull(
            label.getFont().getCharSet().getCharacter(character),
            () -> character + " in " + label.getText());
      }
    }
  }

  @Test
  void itStandsInTheMiddleOfTheScreenAndStaysThere() {
    assertInTheMiddle();

    window().setLocalTranslation(0f, 300f, UiLayers.DIALOG);
    frame();

    assertInTheMiddle();
  }

  /**
   * Nothing cuts a text that is too long, and the version of a build may be longer than another.
   */
  @Test
  void everythingUnderItsHeaderKeepsClearOfItsEdges() {
    Vector3f size = window().getSize();
    List<Panel> content =
        window().getChildren().stream()
            .filter(child -> child instanceof Panel)
            .map(Panel.class::cast)
            .filter(panel -> panel.getSize().x < size.x)
            .toList();

    assertEquals(10, content.size(), "the icon, eight lines and the button");
    for (Panel panel : content) {
      Vector3f at = panel.getLocalTranslation();
      assertTrue(at.x >= 16f, () -> panel + " left");
      assertTrue(at.x + panel.getSize().x <= size.x - 16f, () -> panel + " right");
      assertTrue(at.y - panel.getSize().y >= 16f - size.y, () -> panel + " bottom");
    }
  }

  @Test
  void theButtonClosesIt() {
    press("OK");

    assertFalse(isShown());
  }

  /** The cross is 14 px wide, 16 px from the right edge, in the middle of a header of 36 px. */
  @Test
  void theCrossClosesIt() {
    Vector3f corner = window().getLocalTranslation();

    clickAt(corner.x + window().getSize().x - 16f - 7f, corner.y - 18f);

    assertFalse(isShown());
  }

  @Test
  void escapeClosesIt() {
    assertTrue(context.hudSurfaces().isOpen(HudSurface.ABOUT_DIALOG));

    context.hudSurfaces().dismissTopmost();
    frame();

    assertFalse(isShown());
  }

  @Test
  void aClickBesideItOrOnItLeavesItOpen() {
    clickAt(100f, 100f);
    clickAt(640f, 400f);

    assertTrue(isShown());
  }

  @Test
  void onceClosedItOpensAgain() {
    press("OK");

    press("?");
    press("About");

    assertTrue(isShown());
  }

  private void assertInTheMiddle() {
    Vector3f corner = window().getLocalTranslation();
    Vector3f size = window().getSize();
    assertEquals(640f, corner.x + size.x / 2f, 0.5f);
    assertEquals(360f, corner.y - size.y / 2f, 0.5f);
  }

  private void press(String text) {
    gui.descendantMatches(Button.class).stream()
        .filter(button -> text.equals(button.getText()))
        .findFirst()
        .orElseThrow(() -> new AssertionError("no button reads " + text))
        .click();
    frame();
  }

  /** Hands a click to the front-most element that listens there, as Lemur does. */
  private void clickAt(float x, float y) {
    CollisionResults hits = new CollisionResults();
    gui.collideWith(new Ray(new Vector3f(x, y, 1000f), Vector3f.UNIT_Z.negate()), hits);
    Spatial target = hits.getClosestCollision().getGeometry();
    while (target.getControl(MouseEventControl.class) == null) {
      target = target.getParent();
    }
    SimulatedPointer.click(target);
    frame();
  }

  /** Two of them: what is chosen is sent as an event, and read by the next one. */
  private void frame() {
    for (int i = 0; i < 2; i++) {
      states.forEach(state -> state.update(0.016f));
      gui.updateLogicalState(0.016f);
      gui.updateGeometricState();
    }
  }

  private boolean isShown() {
    return !context.guiGraph().getModalNode().getChildren().isEmpty();
  }

  private Panel window() {
    return (Panel)
        context.guiGraph().getModalNode().getChildren().stream()
            .filter(child -> child.getLocalTranslation().z == UiLayers.DIALOG)
            .findFirst()
            .orElseThrow(() -> new AssertionError("the window is not on screen"));
  }
}
