package com.smousseur.orbitlab.ui.mission.report;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.math.ColorRGBA;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.ui.form.FormStyles;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The file itself: one page that needs nothing else, holding exactly what was composed. */
class ReportHtmlTest {

  private static final Pattern DATA =
      Pattern.compile(
          "<script type=\"application/json\" id=\"report\">(.*?)</script>", Pattern.DOTALL);

  @BeforeAll
  static void loadOrekit() {
    OrekitService.get().initialize();
  }

  @Test
  void aNameThatLooksLikeThePageStaysAName() {
    String trap = "</script><script>alert(1)</script><!-- @colors@ @report@ \"\\ \u00e9 $1";

    String html = htmlOf(MadeUpFlight.geostationary(trap).name());

    assertEquals(trap, dataOf(html).get("mission").asString());
    assertFalse(html.contains("alert(1)</script>"), "the name does not close the script");
  }

  @Test
  void thePageHoldsWhatWasComposedAndNothingLeftToFill() {
    String html = htmlOf("GEO-001");
    JsonNode data = dataOf(html);

    assertEquals("OBJECTIVE REACHED", data.get("verdict").get("text").asString());
    assertEquals("GOOD", data.get("verdict").get("tone").asString());
    List<String> kinds = new ArrayList<>();
    data.get("tabs")
        .forEach(
            tab ->
                tab.get("rows")
                    .forEach(row -> row.forEach(block -> kinds.add(block.get("kind").asString()))));
    assertEquals(
        List.of(
            "column",
            "path",
            "flight",
            "table",
            "parameters",
            "tiles",
            "curves",
            "table",
            "table",
            "tiles",
            "table",
            "curves",
            "tiles",
            "table",
            "curves",
            "table",
            "tanks",
            "table"),
        kinds);
    assertFalse(
        Pattern.compile("@[a-zA-Z]+@").matcher(html).find(), "every placeholder has its content");
  }

  /** The page reads its data by name: a component renamed here alone would leave a blank there. */
  @Test
  void thePageReadsEveryNameItsDataHas() {
    String html = ReportHtml.of(MadeUpFlight.flybyFlight().page(MadeUpFlight.flyby()));
    String script = html.substring(html.lastIndexOf("<script>"));
    Set<String> names = new TreeSet<>();
    collectNames(dataOf(html), names);
    collectNames(dataOf(htmlOf("GEO-001")), names);

    assertTrue(
        names.containsAll(Set.of("burntPercent", "decimals", "seconds", "link", "note", "sphere")));
    assertEquals(
        List.of(),
        names.stream()
            .filter(name -> !Pattern.compile("\\." + name + "\\b").matcher(script).find())
            .toList());
  }

  /** The page is opened from a folder, with or without a network. */
  @Test
  void thePageAsksForNothingOutsideItself() {
    Matcher address =
        Pattern.compile("(?:https?:)?//[a-z0-9.-]+\\.[a-z]{2,}[^\"' )]*")
            .matcher(htmlOf("GEO-001"));

    while (address.find()) {
      assertEquals("http://www.w3.org/2000/svg", address.group());
    }
    Matcher resource = Pattern.compile("(?:src|href)=\"([^\"]*)\"").matcher(htmlOf("GEO-001"));
    while (resource.find()) {
      assertTrue(resource.group(1).startsWith("data:"), resource::group);
    }
  }

  @Test
  void theColoursAreThoseOfTheApplicationAsTheScreenShowsThem() {
    String html = htmlOf("GEO-001");

    assertColour(html, "text", FormStyles.TEXT_PRIMARY);
    assertColour(html, "text-2", FormStyles.TEXT_SECONDARY);
    assertColour(html, "text-lo", FormStyles.TEXT_LO);
    assertColour(html, "value", FormStyles.CYAN);
    assertColour(html, "accent", FormStyles.ACCENT_BRIGHT);
    assertColour(html, "good", FormStyles.SUCCESS);
    assertColour(html, "warning", FormStyles.WARNING);
    assertColour(html, "bad", FormStyles.DANGER);
    assertTrue(html.contains("--text:#f2f8ff;"), "lighter than the #e2f0ff its components read as");
  }

  /** The page picks the colour of a phase by its name, like that of a tone. */
  @Test
  void thePageHasEveryColourOfThePhases() {
    String html = htmlOf("GEO-001");

    for (ReportBlock.Colour colour : ReportBlock.Colour.values()) {
      assertTrue(
          html.contains("." + colour.name().toLowerCase(Locale.ROOT) + " { --phase:"),
          colour::name);
    }
  }

  private static String htmlOf(String mission) {
    return ReportHtml.of(new MadeUpFlight().page(MadeUpFlight.geostationary(mission)));
  }

  private static void collectNames(JsonNode node, Set<String> names) {
    names.addAll(node.propertyNames());
    node.forEach(child -> collectNames(child, names));
  }

  private static JsonNode dataOf(String html) {
    Matcher data = DATA.matcher(html);
    assertTrue(data.find(), "the page carries its data");
    return JsonMapper.shared().readTree(data.group(1));
  }

  private static void assertColour(String html, String name, ColorRGBA colour) {
    String hex =
        String.format(
            Locale.ROOT,
            "#%02x%02x%02x",
            onScreen(colour.r),
            onScreen(colour.g),
            onScreen(colour.b));
    assertTrue(html.contains("--" + name + ":" + hex + ";"), () -> name + " is not " + hex);
  }

  /** What a component handed to the renderer as it is comes out as, on a screen in sRGB. */
  private static int onScreen(float linear) {
    return (int) Math.round(255.0 * (1.055 * Math.pow(linear, 1.0 / 2.4) - 0.055));
  }
}
