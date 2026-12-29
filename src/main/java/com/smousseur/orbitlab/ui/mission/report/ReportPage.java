package com.smousseur.orbitlab.ui.mission.report;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import java.util.Objects;

/**
 * Everything the page of a flight report shows, already judged, worded and laid out in tabs: the
 * page only draws it.
 *
 * <p>The page reads these records by the names of their components.
 *
 * @param mission the name of the mission, whatever it holds
 * @param icon the classpath of the icon of its profile, whose image the page holds
 * @param subtitle what flew, from where and when
 * @param computed when the flight was computed
 * @param verdict whether it reached its objective
 * @param tabs the tabs, in the order they are shown
 */
public record ReportPage(
    String mission,
    @JsonIgnore String icon,
    String subtitle,
    String computed,
    Verdict verdict,
    List<Tab> tabs) {

  /** What a colour of the page means. */
  public enum Tone {
    /** A figure to be read first. */
    VALUE,
    GOOD,
    WARNING,
    BAD
  }

  /**
   * The answer at the top of the page.
   *
   * @param text the answer
   * @param tone its colour
   * @param reasons why it is not a plain success, one sentence each
   */
  public record Verdict(String text, Tone tone, List<String> reasons) {
    public Verdict {
      Objects.requireNonNull(text, "text");
      Objects.requireNonNull(tone, "tone");
      reasons = List.copyOf(reasons);
    }
  }

  /**
   * One tab.
   *
   * @param id what the address of the page and the links between tabs call it
   * @param name what its label says
   * @param rows its blocks from top to bottom, those of one row side by side
   */
  @JsonInclude(JsonInclude.Include.NON_NULL)
  public record Tab(String id, String name, List<List<ReportBlock>> rows) {
    public Tab {
      Objects.requireNonNull(id, "id");
      Objects.requireNonNull(name, "name");
      rows = rows.stream().map(List::copyOf).toList();
    }
  }

  public ReportPage {
    Objects.requireNonNull(mission, "mission");
    Objects.requireNonNull(verdict, "verdict");
    tabs = List.copyOf(tabs);
  }
}
