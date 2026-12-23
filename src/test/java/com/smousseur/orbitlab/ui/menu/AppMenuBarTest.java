package com.smousseur.orbitlab.ui.menu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.input.MouseInput;
import com.jme3.input.event.MouseButtonEvent;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.control.AbstractControl;
import com.simsilica.lemur.Button;
import com.simsilica.lemur.Container;
import com.simsilica.lemur.Panel;
import com.simsilica.lemur.event.CursorEventControl;
import com.simsilica.lemur.event.MouseEventControl;
import com.smousseur.orbitlab.states.mission.AppMenuBarAppState;
import com.smousseur.orbitlab.ui.AppStyles;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.UiLayers;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Where the menu bar stands in the band at the top of the screen, and where its menus open, with
 * the menus the application really shows.
 */
class AppMenuBarTest {

  private static final int SCREEN_WIDTH = HeadlessInterface.SCREEN_WIDTH;
  private static final int SCREEN_HEIGHT = HeadlessInterface.SCREEN_HEIGHT;

  /** Top of the band's lower edge, which no title and no closed menu may go below. */
  private static final float BAND_BOTTOM = SCREEN_HEIGHT - AppStyles.BREADCRUMB_BAND_HEIGHT_PX;

  /** The tallest open menu: WINDOWS, six entries and a rule. */
  private static final float TALLEST_MENU = 221f;

  /** SHOW with its four boxes, as the design measures it: four entries, no rule. */
  private static final float SHOW_HEIGHT = 144f;

  private static final float EPS = 0.5f;

  private static HeadlessInterface app;

  private Node parent;
  private AppMenuBar bar;

  @BeforeAll
  static void mountTheInterface() throws Exception {
    app = HeadlessInterface.mount();
  }

  @AfterAll
  static void unmountTheInterface() {
    app.stop(true);
  }

  @BeforeEach
  void buildTheBar() {
    parent = new Node("menus");
    bar = new AppMenuBar(parent, AppMenuBarAppState.MENUS);
    bar.layout(SCREEN_WIDTH, SCREEN_HEIGHT);
  }

  @AfterEach
  void closeTheBar() {
    bar.close();
  }

  @Test
  void theBreadcrumbStartsWhereTheBarEnds() {
    assertEquals(AppStyles.BREADCRUMB_START_X_PX, bar.rightEdge(), EPS);
  }

  @Test
  void everyTitleStandsInsideTheBand() {
    for (AppMenuSpec menu : AppMenuBarAppState.MENUS) {
      Button title = bar.title(menu.id());
      Vector3f at = title.getLocalTranslation();
      Vector3f size = title.getSize();
      assertTrue(at.y <= SCREEN_HEIGHT + EPS, menu.title() + " top");
      assertTrue(at.y - size.y >= BAND_BOTTOM - EPS, menu.title() + " bottom");
      assertEquals(UiLayers.MENU_TITLE, at.z, EPS, menu.title() + " layer");
    }
  }

  @Test
  void theTitlesReadLeftToRightWithoutOverlapping() {
    float right = AppStyles.HUD_MARGIN_PX;
    for (AppMenuSpec menu : AppMenuBarAppState.MENUS) {
      if (menu.atRightEnd()) {
        continue;
      }
      Button title = bar.title(menu.id());
      assertEquals(right, title.getLocalTranslation().x, EPS, menu.title() + " left");
      right = rightOf(title);
    }
    assertTrue(right < bar.rightEdge(), "the divider comes after the last title");
  }

  @Test
  void theQuestionMarkStandsAtTheRightEndOfTheScreenAndStaysThere() {
    String help = menu("?").id();
    assertEquals(SCREEN_WIDTH - AppStyles.HUD_MARGIN_PX, rightOf(bar.title(help)), EPS);

    bar.update(new Camera(1600, 900));

    assertEquals(1600f - AppStyles.HUD_MARGIN_PX, rightOf(bar.title(help)), EPS);
    assertEquals(1600f - AppStyles.HUD_MARGIN_PX, rightOf(bar.dropdown(help)), 1f);
    assertTrue(
        bar.title(help).getLocalTranslation().y > 900f - AppStyles.BREADCRUMB_BAND_HEIGHT_PX);
  }

  @Test
  void nothingButTheTitlesIsOnScreenWhileEveryMenuIsClosed() {
    for (Spatial child : parent.getChildren()) {
      assertTrue(
          child.getLocalTranslation().y - sizeOf(child).y >= BAND_BOTTOM - EPS,
          "a closed bar keeps out of the room under the band: " + child);
    }
  }

  @Test
  void eachMenuOpensUnderItsOwnTitleAndAloneOnScreen() {
    for (AppMenuSpec menu : AppMenuBarAppState.MENUS) {
      bar.setOpenMenu(menu.id());

      List<Spatial> dropdowns =
          parent.getChildren().stream()
              .filter(child -> child.getLocalTranslation().z == UiLayers.MENU_DROPDOWN)
              .toList();
      assertEquals(1, dropdowns.size(), menu.title() + ": one menu on screen");
      Container dropdown = bar.dropdown(menu.id());
      assertSame(dropdown, dropdowns.getFirst(), menu.title());
      Button title = bar.title(menu.id());
      if (menu.atRightEnd()) {
        // Within a pixel: the menu starts on a whole one, and its width is not a whole number.
        assertEquals(rightOf(title), rightOf(dropdown), 1f, menu.title() + " ends with its title");
      } else {
        assertEquals(
            title.getLocalTranslation().x,
            dropdown.getLocalTranslation().x,
            EPS,
            menu.title() + " opens under its title");
      }
      assertTrue(
          dropdown.getLocalTranslation().y <= BAND_BOTTOM, menu.title() + " opens under the band");
    }
    bar.setOpenMenu(null);
    assertFalse(
        parent.getChildren().stream()
            .anyMatch(child -> child.getLocalTranslation().z == UiLayers.MENU_DROPDOWN),
        "closing leaves no menu on screen");
  }

  @Test
  void noMenuIsTallerThanTheDesignAllows() {
    for (AppMenuSpec menu : AppMenuBarAppState.MENUS) {
      float height = bar.dropdown(menu.id()).getPreferredSize().y;
      assertTrue(height <= TALLEST_MENU + EPS, menu.title() + " is " + height + " px tall");
    }
  }

  @Test
  void showHoldsItsFourBoxes() {
    float show = bar.dropdown(menu("SHOW").id()).getPreferredSize().y;

    assertEquals(SHOW_HEIGHT, show, EPS);
  }

  @Test
  void theBarHoldsTheMenusOfTheDesign() {
    assertEquals(
        List.of("ORBITLAB", "WINDOWS", "SHOW", "?"),
        AppMenuBarAppState.MENUS.stream().map(AppMenuSpec::title).toList());
    assertEquals(
        List.of(
            List.of(
                "New mission...",
                "Open workspace...",
                "Save workspace",
                "Save workspace as...",
                "Quit"),
            List.of(
                "Missions",
                "Mission management",
                "Telemetry",
                "Timeline",
                "Mission timeline",
                "Reset positions"),
            List.of("Orbits", "Trajectories", "Debris", "Labels"),
            List.of("Help", "About")),
        AppMenuBarAppState.MENUS.stream()
            .map(menu -> menu.items().stream().map(AppMenuItem::label).toList())
            .toList());
  }

  @Test
  void showTicksBoxesWithoutIconsAndStaysOpen() {
    AppMenuSpec show = menu("SHOW");

    assertTrue(show.staysOpen());
    assertTrue(show.items().stream().allMatch(AppMenuItem::isToggle));
    assertTrue(show.items().stream().noneMatch(AppMenuItem::hasIcon));
    assertTrue(
        AppMenuBarAppState.MENUS.stream()
            .filter(menu -> menu != show)
            .noneMatch(AppMenuSpec::staysOpen),
        "every other menu closes after a choice");
  }

  @ParameterizedTest
  @CsvSource({"ORBITLAB, Quit", "WINDOWS, Reset positions"})
  void theLastEntryStandsApartBehindARule(String title, String last) {
    List<AppMenuItem> entries = menu(title).items();

    assertEquals(last, entries.getLast().label());
    assertTrue(entries.getLast().separatorBefore());
    assertTrue(
        entries.subList(0, entries.size() - 1).stream().noneMatch(AppMenuItem::separatorBefore));
  }

  @Test
  void aClickOutsideTheOpenMenuClosesIt() {
    int[] dismissals = {0};
    bar.setOnDismiss(() -> dismissals[0]++);
    bar.setOpenMenu(AppMenuBarAppState.MENUS.getLast().id());

    click(catcher());

    assertEquals(1, dismissals[0]);
  }

  @Test
  void aClickInTheMenuBesideItsEntriesLeavesItOpen() {
    int[] dismissals = {0};
    bar.setOnDismiss(() -> dismissals[0]++);
    String orbitlab = AppMenuBarAppState.MENUS.getFirst().id();
    bar.setOpenMenu(orbitlab);
    // Lemur builds a panel's geometry when it lays it out, as the first frame would.
    parent.updateLogicalState(0f);
    parent.updateGeometricState();
    List<Geometry> besideTheEntries = new ArrayList<>();
    bar.dropdown(orbitlab)
        .depthFirstTraversal(
            spatial -> {
              if (spatial instanceof Geometry geometry && !(hitBy(geometry) instanceof Button)) {
                besideTheEntries.add(geometry);
              }
            });
    assertFalse(besideTheEntries.isEmpty(), "the menu has a frame and a rule beside its entries");

    for (Geometry geometry : besideTheEntries) {
      click(hitBy(geometry));
    }

    assertEquals(0, dismissals[0]);
  }

  private static AppMenuSpec menu(String title) {
    return AppMenuBarAppState.MENUS.stream()
        .filter(menu -> title.equals(menu.title()))
        .findFirst()
        .orElseThrow();
  }

  private static float rightOf(Panel element) {
    return element.getLocalTranslation().x + element.getPreferredSize().x;
  }

  /** The outside-click catcher, laid behind the open menu. */
  private Spatial catcher() {
    return parent.getChildren().stream()
        .filter(child -> child.getLocalTranslation().z == UiLayers.MENU_CATCHER)
        .findFirst()
        .orElseThrow();
  }

  /**
   * What a click on this geometry reaches, by Lemur's own rule: its first ancestor that listens to
   * the mouse or the cursor, or else whatever is drawn behind it, here the catcher.
   */
  private Spatial hitBy(Geometry geometry) {
    for (Spatial spatial = geometry; spatial != null; spatial = spatial.getParent()) {
      if (listensTo(spatial.getControl(MouseEventControl.class))
          || listensTo(spatial.getControl(CursorEventControl.class))) {
        return spatial;
      }
    }
    return catcher();
  }

  private static boolean listensTo(AbstractControl control) {
    return control != null && control.isEnabled();
  }

  /** A press and a release at the same place, handed to the target's mouse control. */
  private static void click(Spatial target) {
    MouseEventControl control = target.getControl(MouseEventControl.class);
    for (boolean pressed : new boolean[] {true, false}) {
      control.mouseButtonEvent(
          new MouseButtonEvent(MouseInput.BUTTON_LEFT, pressed, 0, 0), target, target);
    }
  }

  private static Vector3f sizeOf(Spatial child) {
    return child instanceof Panel panel ? panel.getSize() : Vector3f.ZERO;
  }
}
