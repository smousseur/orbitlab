package com.smousseur.orbitlab.ui.breadcrumb;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.math.ColorRGBA;
import com.simsilica.lemur.GuiGlobals;
import com.simsilica.lemur.component.QuadBackgroundComponent;
import com.simsilica.lemur.style.Attributes;
import com.simsilica.lemur.style.ElementId;
import com.smousseur.orbitlab.ui.HeadlessInterface;
import com.smousseur.orbitlab.ui.form.FormStyles;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The band at the top of the screen, over which the menus and the breadcrumb are written. */
class BreadcrumbStylesTest {

  /** The luminance of the sky measured behind the band at noon on the launch pad. */
  private static final double NOON_SKY = 0.53;

  /** Under this, a text of that size takes an effort to read (WCAG 2, level AA). */
  private static final double READABLE = 4.5;

  private static HeadlessInterface app;

  @BeforeAll
  static void mountTheInterface() throws Exception {
    app = HeadlessInterface.mount();
  }

  @AfterAll
  static void unmountTheInterface() {
    app.stop(true);
  }

  @Test
  void everyTextOfTheBandIsReadableOverTheSkyOfNoon() {
    assertReadable("a title of the menus", FormStyles.TEXT_PRIMARY);
    assertReadable("the title of the open menu", FormStyles.ACCENT_BRIGHT);
    assertReadable("a segment", (ColorRGBA) style(BreadcrumbStyles.SEGMENT).get("color"));
    assertReadable("the body followed", (ColorRGBA) style(BreadcrumbStyles.CURRENT).get("color"));
  }

  private static void assertReadable(String text, ColorRGBA color) {
    ColorRGBA band =
        ((QuadBackgroundComponent) style(BreadcrumbStyles.BAND).get("background")).getColor();
    double behind = band.a * luminance(band) + (1 - band.a) * NOON_SKY;
    double contrast = (luminance(color) + 0.05) / (behind + 0.05);
    assertTrue(contrast >= READABLE, text + ": " + contrast);
  }

  private static Attributes style(ElementId element) {
    return GuiGlobals.getInstance().getStyles().getSelector(element, FormStyles.STYLE);
  }

  /** Of a colour as the renderer takes it, which is linear. */
  private static double luminance(ColorRGBA color) {
    return 0.2126 * color.r + 0.7152 * color.g + 0.0722 * color.b;
  }
}
