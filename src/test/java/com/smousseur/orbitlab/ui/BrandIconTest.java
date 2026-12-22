package com.smousseur.orbitlab.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.jme3.bounding.BoundingBox;
import com.jme3.material.MatParam;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.texture.Texture;
import com.smousseur.orbitlab.states.mission.AppMenuBarAppState;
import com.smousseur.orbitlab.ui.about.AboutDialog;
import com.smousseur.orbitlab.ui.boot.DatasetBootScreen;
import com.smousseur.orbitlab.ui.menu.AppMenuBar;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** The icon of the application, everywhere the interface draws it. */
class BrandIconTest {

  /** Odd, so that the middle of the screen is between two pixels. */
  private static final int SCREEN_WIDTH = 1281;

  private static final int SCREEN_HEIGHT = 721;
  private static final float EPS = 0.01f;

  private enum Place {
    MENU_BAR(16) {
      @Override
      AutoCloseable drawOn(Node gui) {
        AppMenuBar bar = new AppMenuBar(gui, AppMenuBarAppState.MENUS);
        bar.layout(SCREEN_WIDTH, SCREEN_HEIGHT);
        return bar::close;
      }
    },
    START_UP(18) {
      @Override
      AutoCloseable drawOn(Node gui) {
        DatasetBootScreen screen = new DatasetBootScreen();
        screen.center(SCREEN_WIDTH, SCREEN_HEIGHT);
        screen.attachTo(gui);
        return screen::detach;
      }
    },
    ABOUT(64) {
      @Override
      AutoCloseable drawOn(Node gui) {
        AboutDialog dialog = new AboutDialog("1.0.0", () -> {});
        dialog.update(new Camera(SCREEN_WIDTH, SCREEN_HEIGHT));
        dialog.attachTo(gui);
        return dialog;
      }
    };

    private final int side;

    Place(int side) {
      this.side = side;
    }

    /** Draws it, and returns what takes it away. */
    abstract AutoCloseable drawOn(Node gui);
  }

  private static HeadlessInterface app;

  @BeforeAll
  static void mountTheInterface() throws Exception {
    app = HeadlessInterface.mount();
  }

  @AfterAll
  static void unmountTheInterface() {
    app.stop(true);
  }

  /**
   * There is an image for each size: one that is scaled, or laid between two pixels, is blurred.
   */
  @ParameterizedTest
  @EnumSource(Place.class)
  void itIsDrawnAtItsOwnSizeOnWholePixels(Place place) throws Exception {
    Node gui = new Node("gui");
    try (AutoCloseable ignored = place.drawOn(gui)) {
      gui.updateLogicalState(0.016f);
      gui.updateGeometricState();

      assertSharp(iconOn(gui, place.side), place.side);
    }
  }

  private static Geometry iconOn(Node gui, int side) {
    List<Geometry> icons =
        gui.descendantMatches(Geometry.class).stream()
            .filter(geometry -> wears(geometry, "orbitlab-" + side))
            .toList();
    assertEquals(1, icons.size(), "one icon of " + side + " px");
    return icons.getFirst();
  }

  private static void assertSharp(Geometry icon, int side) {
    BoundingBox drawn = (BoundingBox) icon.getWorldBound();
    Vector3f corner = drawn.getMin(null);
    assertEquals(side, 2f * drawn.getXExtent(), EPS, "width");
    assertEquals(side, 2f * drawn.getYExtent(), EPS, "height");
    assertEquals(Math.round(corner.x), corner.x, EPS, "left");
    assertEquals(Math.round(corner.y), corner.y, EPS, "bottom");
  }

  private static boolean wears(Geometry geometry, String drawing) {
    for (MatParam param : geometry.getMaterial().getParams()) {
      if (param.getValue() instanceof Texture texture
          && texture.getKey() != null
          && drawing.equals(HeadlessInterface.drawing(texture))) {
        return true;
      }
    }
    return false;
  }
}
