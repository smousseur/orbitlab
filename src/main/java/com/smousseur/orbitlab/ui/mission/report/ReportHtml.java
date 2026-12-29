package com.smousseur.orbitlab.ui.mission.report;

import com.jme3.math.ColorRGBA;
import com.smousseur.orbitlab.core.OrbitlabException;
import com.smousseur.orbitlab.ui.form.FormStyles;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Locale;
import org.hipparchus.util.FastMath;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/** Fills the page model: one file that holds its colours, its two icons and its data. */
final class ReportHtml {

  private static final String MODEL = "report/flight-report.html";
  private static final String BRAND_ICON = "interface/brand/orbitlab-48.png";

  private static final ObjectMapper MAPPER = JsonMapper.shared();

  private ReportHtml() {}

  /**
   * Writes a page.
   *
   * <p>The data goes in last: a mission named after a placeholder is not filled in. Its "less than"
   * signs are escaped, so that no name can close the element it lies in.
   *
   * @param page what the page shows
   * @return the text of the file
   */
  static String of(ReportPage page) {
    return new String(resource(MODEL), StandardCharsets.UTF_8)
        .replace("@colors@", colors())
        .replace("@brandIcon@", image(BRAND_ICON))
        .replace("@missionIcon@", image(page.icon()))
        .replace("@report@", MAPPER.writeValueAsString(page).replace("<", "\\u003c"));
  }

  private static String colors() {
    return color("text", FormStyles.TEXT_PRIMARY)
        + color("text-2", FormStyles.TEXT_SECONDARY)
        + color("text-lo", FormStyles.TEXT_LO)
        + color("value", FormStyles.CYAN)
        + color("accent", FormStyles.ACCENT_BRIGHT)
        + color("good", FormStyles.SUCCESS)
        + color("warning", FormStyles.WARNING)
        + color("bad", FormStyles.DANGER);
  }

  private static String color(String name, ColorRGBA color) {
    return String.format(
        Locale.ROOT,
        "--%s:#%02x%02x%02x;",
        name,
        onScreen(color.r),
        onScreen(color.g),
        onScreen(color.b));
  }

  /** The renderer takes these components as linear light, a browser takes them as displayed. */
  private static int onScreen(float linear) {
    double displayed =
        linear <= 0.0031308
            ? 12.92 * linear
            : 1.055 * FastMath.pow((double) linear, 1.0 / 2.4) - 0.055;
    return (int) FastMath.round(255.0 * displayed);
  }

  private static String image(String path) {
    return "data:image/png;base64," + Base64.getEncoder().encodeToString(resource(path));
  }

  private static byte[] resource(String path) {
    try (InputStream stream = ReportHtml.class.getClassLoader().getResourceAsStream(path)) {
      if (stream == null) {
        throw new OrbitlabException("Missing resource: " + path);
      }
      return stream.readAllBytes();
    } catch (IOException e) {
      throw new OrbitlabException("Cannot read the resource " + path, e);
    }
  }
}
