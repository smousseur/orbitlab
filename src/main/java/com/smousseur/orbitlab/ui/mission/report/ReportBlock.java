package com.smousseur.orbitlab.ui.mission.report;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.smousseur.orbitlab.ui.mission.report.ReportPage.Tone;
import java.util.List;
import java.util.stream.Stream;

/**
 * One block of a tab. The page knows how to draw these eight kinds and nothing else.
 *
 * <p>A component that is {@code null} is left out of the page, which draws nothing for it.
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "kind")
@JsonSubTypes({
  @JsonSubTypes.Type(value = ReportBlock.Tiles.class, name = "tiles"),
  @JsonSubTypes.Type(value = ReportBlock.Table.class, name = "table"),
  @JsonSubTypes.Type(value = ReportBlock.Curves.class, name = "curves"),
  @JsonSubTypes.Type(value = ReportBlock.Tanks.class, name = "tanks"),
  @JsonSubTypes.Type(value = ReportBlock.Parameters.class, name = "parameters"),
  @JsonSubTypes.Type(value = ReportBlock.Flight.class, name = "flight"),
  @JsonSubTypes.Type(value = ReportBlock.Path.class, name = "path"),
  @JsonSubTypes.Type(value = ReportBlock.Column.class, name = "column")
})
public sealed interface ReportBlock {

  /** The colours the phases of a flight are told apart by. */
  enum Colour {
    WHITE,
    AMBER,
    PINK,
    BLUE
  }

  /** The main figures of a tab. */
  record Tiles(List<Tile> tiles) implements ReportBlock {
    public Tiles {
      tiles = List.copyOf(tiles);
    }
  }

  /**
   * One figure.
   *
   * @param label what it is
   * @param value the figure
   * @param unit its unit, or {@code null}
   * @param note what completes it, or {@code null}
   */
  @JsonInclude(JsonInclude.Include.NON_NULL)
  record Tile(String label, String value, String unit, String note) {}

  /**
   * A table, its first column being the names of its rows.
   *
   * @param title its title
   * @param head the titles of its columns
   * @param rows its rows
   * @param note what is said under it, or {@code null}
   */
  @JsonInclude(JsonInclude.Include.NON_NULL)
  record Table(String title, List<String> head, List<Row> rows, String note)
      implements ReportBlock {
    public Table {
      head = List.copyOf(head);
      rows = List.copyOf(rows);
    }
  }

  /**
   * @param cells the cells
   * @param link where a click on the row leads, or {@code null}
   */
  @JsonInclude(JsonInclude.Include.NON_NULL)
  record Row(List<Cell> cells, Link link) {
    public Row {
      cells = List.copyOf(cells);
    }

    static Row of(String... texts) {
      return new Row(Stream.of(texts).map(Cell::of).toList(), null);
    }

    static Row of(Cell... cells) {
      return new Row(List.of(cells), null);
    }

    Row leadingTo(Link target) {
      return new Row(cells, target);
    }
  }

  /**
   * @param text what the cell says
   * @param tone its colour, or {@code null} for a cell like the others
   */
  @JsonInclude(JsonInclude.Include.NON_NULL)
  record Cell(String text, Tone tone) {
    static Cell of(String text) {
      return new Cell(text, null);
    }

    static Cell value(String text) {
      return new Cell(text, Tone.VALUE);
    }
  }

  /**
   * The curves of a tab, zoomed on one burn.
   *
   * @param tab the id of the tab
   * @param burn the index of the burn among those of its {@link Curves}
   */
  record Link(String tab, int burn) {}

  /**
   * Curves over one time axis and one cursor.
   *
   * @param title the title of the block
   * @param from the first second shown (s since lift-off)
   * @param to the last one
   * @param seconds the dates of the points of every curve, two of them equal where one jumps
   * @param charts the charts, from top to bottom
   * @param marks what happens at a date
   * @param burns the burns, which each have a button that zooms on them
   */
  record Curves(
      String title,
      double from,
      double to,
      double[] seconds,
      List<Chart> charts,
      List<Mark> marks,
      List<Burn> burns)
      implements ReportBlock {
    public Curves {
      charts = List.copyOf(charts);
      marks = List.copyOf(marks);
      burns = List.copyOf(burns);
    }
  }

  /**
   * One chart, with its own vertical axis.
   *
   * @param title what it draws
   * @param unit the unit of its values
   * @param decimals how many decimals a value read on it has
   * @param series its curves
   */
  record Chart(String title, String unit, int decimals, List<Series> series) {
    public Chart {
      series = List.copyOf(series);
    }
  }

  /**
   * One curve.
   *
   * @param name what tells it from the others of its chart, or {@code null} when it is alone
   * @param values its value at each date
   */
  @JsonInclude(JsonInclude.Include.NON_NULL)
  record Series(String name, double[] values) {}

  record Mark(double seconds, String name) {}

  record Burn(String name, double from, double to) {}

  /** What the tanks of the vehicle held, and how much of it was burnt. */
  record Tanks(String title, List<Tank> tanks) implements ReportBlock {
    public Tanks {
      tanks = List.copyOf(tanks);
    }
  }

  /**
   * @param name the stage
   * @param burntPercent the share of its load that was burnt, from 0 to 100
   * @param text the same in masses
   */
  record Tank(String name, double burntPercent, String text) {}

  /** What the mission was asked to be. */
  record Parameters(String title, List<Parameter> parameters) implements ReportBlock {
    public Parameters {
      parameters = List.copyOf(parameters);
    }
  }

  record Parameter(String name, String value) {}

  /** The flight cut into its phases, side by side whatever they last. */
  record Flight(String title, List<Card> cards, String note) implements ReportBlock {
    public Flight {
      cards = List.copyOf(cards);
    }
  }

  /**
   * One phase of the flight.
   *
   * @param name what it is for
   * @param text how long it lasts and how many burns it has
   * @param colour its colour, that of its part of the path
   * @param tab the id of the tab it opens, or {@code null}
   */
  @JsonInclude(JsonInclude.Include.NON_NULL)
  record Card(String name, String text, Colour colour, String tab) {}

  /**
   * The flight seen from above, to scale. Every length is in kilometers, to the right of the Earth
   * and above it.
   *
   * @param title the title of the block
   * @param box what the drawing has to hold
   * @param globes the bodies
   * @param lines the path, one line per phase in flight order
   * @param dots its burns
   * @param note what is said under it
   */
  record Path(
      String title, Box box, List<Globe> globes, List<Line> lines, List<Dot> dots, String note)
      implements ReportBlock {
    public Path {
      globes = List.copyOf(globes);
      lines = List.copyOf(lines);
      dots = List.copyOf(dots);
    }
  }

  /** A rectangle, from its left and lower edges. */
  record Box(long x, long y, long width, long height) {}

  /**
   * @param name the name of the body
   * @param x where it is
   * @param y the same, upwards
   * @param radius its radius
   * @param sphere the radius of its sphere of influence, or {@code null} for one not to be drawn
   */
  @JsonInclude(JsonInclude.Include.NON_NULL)
  record Globe(String name, long x, long y, long radius, Long sphere) {}

  record Line(Colour colour, long[] x, long[] y) {}

  /**
   * @param name the name of the burn
   * @param x where it is made
   * @param y the same, upwards
   * @param link where its curves are, or {@code null}
   */
  @JsonInclude(JsonInclude.Include.NON_NULL)
  record Dot(String name, long x, long y, Link link) {}

  /** Blocks one above the other, beside another one. */
  record Column(List<ReportBlock> blocks) implements ReportBlock {
    public Column {
      blocks = List.copyOf(blocks);
    }
  }
}
