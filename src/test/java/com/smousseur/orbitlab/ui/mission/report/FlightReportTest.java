package com.smousseur.orbitlab.ui.mission.report;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.operation.MissionSpec;
import com.smousseur.orbitlab.simulation.mission.operation.NodeBranch;
import com.smousseur.orbitlab.simulation.mission.statistics.ClosestApproach;
import com.smousseur.orbitlab.simulation.mission.statistics.StageTank;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.stage.StageRole;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Cell;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Chart;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Column;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Curves;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Flight;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Link;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Mark;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Parameter;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Parameters;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Path;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Row;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Table;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Tanks;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Tile;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Tiles;
import com.smousseur.orbitlab.ui.mission.report.ReportPage.Tone;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** What each tab of the report holds, and what leaves it when the flight has no figure for it. */
class FlightReportTest {

  private final MadeUpFlight flight = new MadeUpFlight();

  @BeforeAll
  static void loadOrekit() {
    OrekitService.get().initialize();
  }

  @Test
  void theHeaderSaysWhatFlewFromWhereAndWhenItWasComputed() {
    ReportPage page =
        FlightReport.of(
            flight.figuresOf(MadeUpFlight.geostationary("GEO-001")), ZoneId.of("Europe/Paris"));

    assertEquals("GEO-001", page.mission());
    assertEquals(
        "Falcon Heavy from Kourou - French Guiana, lift-off 2026-01-01 12:00:00 UTC",
        page.subtitle());
    assertEquals("Computed 2026-12-29 14:32:05", page.computed());
    assertEquals(
        List.of("OVERVIEW", "ASCENT", "PARKING & INJECTION", "CIRCULARIZATION", "FIGURES"),
        page.tabs().stream().map(ReportPage.Tab::name).toList());
  }

  @Test
  void aSiteWithoutANameIsGivenByItsCoordinates() {
    assertEquals(
        "Falcon Heavy from 5.236\u00b0 N 52.769\u00b0 W, lift-off 2026-01-01 12:00:00 UTC",
        flight.page(MadeUpFlight.lowOrbit(400e3, 400e3)).subtitle());
  }

  /** The answer on the left, what was flown on the right, then what leads to the other tabs. */
  @Test
  void theOverviewStartsWithTheVerdictBesideTheTrajectory() {
    List<List<ReportBlock>> rows = flight.page().tabs().getFirst().rows();

    assertEquals(
        List.of(
            List.of(Column.class, Path.class),
            List.of(Flight.class),
            List.of(Table.class),
            List.of(Parameters.class)),
        rows.stream().map(row -> row.stream().map(Object::getClass).toList()).toList());
    assertEquals(
        List.of(Table.class, Tiles.class),
        ((Column) rows.getFirst().getFirst()).blocks().stream().map(Object::getClass).toList());
  }

  @Test
  void theOverviewComparesEveryCriterionWithItsTarget() {
    Table objective = table("overview", "Objective: Geostationary Orbit");

    assertEquals(
        List.of(
            List.of("Trajectory", "complete", "complete", "", "", "\u2713 OK"),
            List.of(
                "Lowest altitude",
                "35\u202f784.8 km",
                "35\u202f786.0 km",
                "\u22121.2 km",
                "\u00b17.5 km",
                "\u2713 OK"),
            List.of(
                "Highest altitude",
                "35\u202f789.4 km",
                "35\u202f786.0 km",
                "+3.4 km",
                "\u00b17.5 km",
                "\u2713 OK"),
            List.of(
                "Inclination",
                "0.004\u00b0",
                "0.000\u00b0",
                "+0.004\u00b0",
                "\u00b10.12\u00b0",
                "\u2713 OK")),
        texts(objective));
    assertEquals(Tone.GOOD, objective.rows().getFirst().cells().getLast().tone());
  }

  @Test
  void aNodeIsShownWithoutBeingJudged() {
    flight.orbit = MadeUpFlight.orbit(SolarSystemBody.EARTH, 400_000.0, 400_000.0);
    MissionSpec.EarthOrbit east = (MissionSpec.EarthOrbit) MadeUpFlight.lowOrbit(400e3, 400e3);
    MissionSpec noded =
        new MissionSpec.EarthOrbit(
            east.name(),
            east.configuration(),
            400_000.0,
            400_000.0,
            east.targetInclination(),
            NodeBranch.ASCENDING,
            11.0,
            null,
            east.latitude(),
            east.longitude(),
            14.0,
            null);

    List<List<String>> rows =
        texts(table(flight.page(noded), "overview", "Objective: Low Earth Orbit"));

    assertTrue(
        rows.contains(
            List.of("RAAN", "12.00\u00b0", "11.00\u00b0", "+1.00\u00b0", "", "Shown only")),
        rows::toString);
  }

  @Test
  void whatIsMissedAndWhatIsNotMeasuredStandOut() {
    flight.orbit = null;
    Table missed = table("overview", "Objective: Geostationary Orbit");
    assertEquals(
        List.of("Lowest altitude", "-", "35\u202f786.0 km", "", "\u00b17.5 km", "\u2717 Missed"),
        texts(missed).get(1));
    assertEquals(Tone.BAD, missed.rows().get(1).cells().getLast().tone());

    flight.cut = true;
    Table cut = table("overview", "Objective: Geostationary Orbit");
    assertEquals("Not measured", texts(cut).get(1).getLast());
    assertEquals(Tone.WARNING, cut.rows().get(1).cells().getLast().tone());
  }

  @Test
  void theFourTilesOfTheOverview() {
    assertEquals(
        List.of(
            new Tile("TOTAL \u0394V", "10\u202f095", "m/s", null),
            new Tile("ORBIT REACHED", "T+1d 09h 20m", null, null),
            new Tile("UPPER STAGE LEFT", "10.0", "t", "9.3 % of its load"),
            new Tile("PAYLOAD LEFT", "56", "kg", "of 1.3 t")),
        tiles("overview"));
  }

  /** A probe burns nothing, and an upper stage that is not there leaves nothing. */
  @Test
  void aTileWithoutAFigureIsNotThere() {
    flight.orbit = null;
    flight.tanks.set(3, new StageTank(3, StageRole.KICK, 0.0, 0.0, 0.0));
    flight.tanks.remove(2);

    assertEquals(List.of("TOTAL \u0394V"), labels(tiles("overview")));
  }

  /** Whatever orbit it is left on, a flyby is not flown for it. */
  @Test
  void aFlybyShowsItsPeriluneInPlaceOfAnOrbit() {
    flight.approach = new ClosestApproach(SolarSystemBody.MOON, 380_000.0, 100_200.0);

    List<Tile> tiles = tiles(flight.page(MadeUpFlight.flyby()), "overview");

    assertTrue(tiles.contains(new Tile("PERILUNE", "100.2", "km", "at T+4d 09h 33m")));
    assertFalse(labels(tiles).contains("ORBIT REACHED"));

    flight.approach = null;
    assertEquals(
        List.of("TOTAL \u0394V", "UPPER STAGE LEFT", "PAYLOAD LEFT"),
        labels(tiles(flight.page(MadeUpFlight.flyby()), "overview")));
  }

  @Test
  void theBurnsAreAllThereDownToTheSmallest() {
    Table burns = table("overview", "Burns");

    assertEquals(7, burns.rows().size());
    assertEquals(
        List.of(
            "Boosters and core", "Ascent", "T+0:00", "2:29", "3\u202f400 m/s", "22.8 MN", "5.3 g"),
        texts(burns).getFirst());
    assertEquals(
        List.of(
            "Trim", "Circularization", "T+1d 09h 20m", "< 0.1 s", "< 0.1 m/s", "400 N", "< 0.01 g"),
        texts(burns).getLast());
  }

  /** Counted again from the first one in each tab, whose curves know only their own. */
  @Test
  void everyBurnOpensItsCurves() {
    assertEquals(
        List.of(
            new Link("ascent", 0),
            new Link("ascent", 1),
            new Link("ascent", 2),
            new Link("parking", 0),
            new Link("parking", 1),
            new Link("parking", 2),
            new Link("circularization", 0)),
        table("overview", "Burns").rows().stream().map(Row::link).toList());
    assertEquals(149.0, curves(flight.page()).burns().getFirst().to());
  }

  @Test
  void theMissionIsRecalledAtTheEndOfTheOverview() {
    assertEquals(
        List.of(
            new Parameter("Launcher", "Falcon Heavy, 1\u202f413.8 t at lift-off"),
            new Parameter(
                "Payload", "GEO communications satellite, 2.0 t dry, 1.3 t of propellant"),
            new Parameter("Launch site", "Kourou - French Guiana, 5.236\u00b0 N 52.769\u00b0 W"),
            new Parameter("Lift-off", "2026-01-01 12:00:00 UTC"),
            new Parameter("Parking orbit asked", "400 km"),
            new Parameter("Atmosphere", "NRLMSISE-00")),
        parameters(flight.page()));
  }

  @Test
  void aLowOrbitAsksForNoParkingOrbit() {
    List<Parameter> parameters = parameters(flight.page(MadeUpFlight.lowOrbit(400e3, 400e3)));

    assertFalse(parameters.stream().anyMatch(p -> "Parking orbit asked".equals(p.name())));
    assertTrue(parameters.contains(new Parameter("Atmosphere", "none")));
    assertTrue(parameters.contains(new Parameter("Launch site", "5.236\u00b0 N 52.769\u00b0 W")));
    assertTrue(parameters.contains(new Parameter("Payload", "2.0 t dry, 1.3 t of propellant")));
  }

  @Test
  void theTilesOfTheAscent() {
    assertEquals(
        List.of(
            new Tile("MAX Q", "37.0", "kPa", "T+1:09, 13.2 km"),
            new Tile("PEAK ACCELERATION", "6.0", "g", "T+3:07, Core"),
            new Tile("MACH 1", "T+0:48", null, null),
            new Tile("THRUST / WEIGHT", "1.53", null, "at lift-off"),
            new Tile("END OF ASCENT", "T+5:01", null, "112.0 km, 6\u202f886 m/s")),
        tiles("ascent"));
  }

  /** The peak of a burn made later, a deorbit one included, is not one of the ascent. */
  @Test
  void onlyTheAscentCountsInItsPeakAcceleration() {
    flight.burns.set(
        5, MadeUpFlight.burn("GTO injection", 9_000.0, 95.0, StageRole.UPPER, 2e3, 9e5, 7.7));

    assertEquals("6.0", tiles("ascent").get(1).value());
  }

  @Test
  void aFlightWithoutAnAtmosphereLosesItsPressure() {
    assertEquals(
        List.of("Thrust", "Acceleration", "Dynamic pressure", "Altitude", "Speed"),
        titles(curves(flight.page())));

    flight.withAir = false;
    flight.ascent = MadeUpFlight.ascent(Double.NaN, Double.NaN, Double.NaN);
    ReportPage page = flight.page();

    assertEquals(List.of("Thrust", "Acceleration", "Altitude", "Speed"), titles(curves(page)));
    assertEquals(
        List.of("PEAK ACCELERATION", "THRUST / WEIGHT", "END OF ASCENT"),
        labels(tiles(page, "ascent")));
    assertEquals(
        List.of("Booster separation", "Core separation"),
        curves(page).marks().stream().map(Mark::name).toList());
    assertTrue(blocks(page, "ascent", Table.class).noneMatch(t -> t.title().startsWith("Where")));
  }

  @Test
  void theCurvesPeakAtTheFiguresOfTheTiles() {
    Curves curves = curves(flight.page());

    assertEquals(5, curves.seconds().length, "those of the ascent, and the minute after it");
    assertEquals(0.0, curves.from());
    assertEquals(361.0, curves.to());
    assertEquals(21.3, top(curves, "Thrust"));
    assertEquals(5.98, top(curves, "Acceleration"));
    assertEquals(37.0, top(curves, "Dynamic pressure"));
    assertEquals(95.0004, curves.charts().get(3).series().getFirst().values()[1], 1e-3);
    assertEquals(2, curves.charts().get(4).series().size());
  }

  @Test
  void theMarksTellWhatHappensInTheAscent() {
    assertEquals(
        List.of(
            new Mark(48.0, "Mach 1"),
            new Mark(69.0, "Max Q"),
            new Mark(149.0, "Booster separation"),
            new Mark(187.0, "Core separation")),
        curves(flight.page()).marks());
  }

  @Test
  void theMarksFollowTheFlightWhicheverPeakComesFirst() {
    flight.ascent = MadeUpFlight.ascent(37_000.0, 75.0, 1_111.0);

    assertEquals(
        List.of("Max Q", "Mach 1", "Booster separation", "Core separation"),
        curves(flight.page()).marks().stream().map(Mark::name).toList());
  }

  /** A point dated past the end it is held against would be neither read nor counted. */
  @Test
  void theDatesOfTheCurvesAreAllRoundedAlike() {
    flight.ascent = MadeUpFlight.ascent(301.1237, 37_000.0, 48.0, 1_111.0);
    flight.burns.set(
        1,
        MadeUpFlight.burn(
            "Gravity turn core", 149.0014, 37.9983, StageRole.CORE, 2_100.0, 7_600_000.0, 5.98));

    Curves curves = curves(flight.page());

    assertEquals(301.124, curves.seconds()[2]);
    assertEquals(361.124, curves.seconds()[4]);
    assertEquals(361.124, curves.to());
    assertEquals(149.001, curves.burns().get(1).from());
    assertEquals(187.0, curves.burns().get(1).to());
  }

  /** Read to one decimal, and drawn on a zoom that shows much less than that. */
  @Test
  void aCurveIsFinerThanItIsRead() {
    Chart altitude =
        curves(flight.page()).charts().stream()
            .filter(chart -> "Altitude".equals(chart.title()))
            .findFirst()
            .orElseThrow();

    assertEquals(1, altitude.decimals());
    assertEquals(113.457, altitude.series().getFirst().values()[2]);
  }

  @Test
  void theSeparationsAndTheLossesOfTheAscent() {
    assertEquals(
        List.of(
            List.of("Boosters", "T+2:29", "62.0 km", "2\u202f000 m/s", "7.0 t"),
            List.of("Core", "T+3:07", "95.0 km", "4\u202f000 m/s", "6.0 t")),
        texts(table("ascent", "Separations")));
    assertEquals(
        List.of(
            List.of("Delivered by the engines", "7\u202f566 m/s"),
            List.of("Lost to gravity", "1\u202f111 m/s"),
            List.of("Lost to drag and steering", "127 m/s"),
            List.of("Speed gained over the ground", "6\u202f328 m/s")),
        texts(table("ascent", "Where the \u0394V went")));
  }

  @Test
  void aFlightWithoutAnAscentHasNoTabForIt() {
    flight.ascent = null;

    ReportPage page = flight.page();

    assertEquals(
        List.of("overview", "figures"), page.tabs().stream().map(ReportPage.Tab::id).toList());
    assertTrue(table(page, "overview", "Burns").rows().stream().allMatch(r -> r.link() == null));
  }

  @Test
  void theFiguresHoldEveryPhaseEveryTankAndTheWholeMass() {
    assertEquals(
        List.of(
            List.of(
                "Vertical Ascent", "T+0:00", "7.0 s", "90.0 m/s", "60.0 t", "0.3 km", "480 m/s"),
            List.of("S1 separation", "T+2:29", "< 0.1 s", "-", "-", "62.0 km", "2\u202f700 m/s"),
            List.of(
                "Coasting",
                "T+1d 09h 20m",
                "2d 23h 48m",
                "-",
                "-",
                "35\u202f786 km",
                "3\u202f075 m/s")),
        texts(table("figures", "Phases of the flight")));
    assertEquals(
        List.of(
            List.of("At lift-off", "1\u202f413.8 t"),
            List.of("Propellant burnt", "1\u202f318.7 t"),
            List.of("Dropped with the stages", "93.1 t"),
            List.of("At the end of the flight", "2.1 t")),
        texts(table("figures", "Mass balance")));

    Tanks tanks = blocks(flight.page(), "figures", Tanks.class).findFirst().orElseThrow();
    assertEquals(
        List.of("Boosters", "Core", "Upper stage", "Payload"),
        tanks.tanks().stream().map(ReportBlock.Tank::name).toList());
    assertEquals(90.7, tanks.tanks().get(2).burntPercent(), 0.05);
    assertEquals("97.5 t burnt of 107.5 t", tanks.tanks().get(2).text());
  }

  @Test
  void anEmptyPayloadHasNoTank() {
    flight.tanks.set(3, new StageTank(3, StageRole.KICK, 0.0, 0.0, 0.0));

    Tanks tanks = blocks(flight.page(), "figures", Tanks.class).findFirst().orElseThrow();

    assertEquals(3, tanks.tanks().size());
    assertNull(
        tanks.tanks().stream().filter(t -> "Payload".equals(t.name())).findAny().orElse(null));
  }

  private List<Tile> tiles(String tab) {
    return tiles(flight.page(), tab);
  }

  private static List<Tile> tiles(ReportPage page, String tab) {
    return blocks(page, tab, Tiles.class).findFirst().orElseThrow().tiles();
  }

  private static List<String> labels(List<Tile> tiles) {
    return tiles.stream().map(Tile::label).toList();
  }

  private Table table(String tab, String title) {
    return table(flight.page(), tab, title);
  }

  private static Table table(ReportPage page, String tab, String title) {
    return blocks(page, tab, Table.class)
        .filter(table -> table.title().equals(title))
        .findFirst()
        .orElseThrow(() -> new AssertionError("no table " + title));
  }

  private static List<List<String>> texts(Table table) {
    return table.rows().stream().map(row -> row.cells().stream().map(Cell::text).toList()).toList();
  }

  private static Curves curves(ReportPage page) {
    return blocks(page, "ascent", Curves.class).findFirst().orElseThrow();
  }

  private static List<String> titles(Curves curves) {
    return curves.charts().stream().map(Chart::title).toList();
  }

  private static double top(Curves curves, String title) {
    return curves.charts().stream()
        .filter(chart -> chart.title().equals(title))
        .flatMap(chart -> chart.series().stream())
        .flatMapToDouble(series -> Arrays.stream(series.values()))
        .max()
        .orElseThrow();
  }

  private static List<Parameter> parameters(ReportPage page) {
    return blocks(page, "overview", Parameters.class).findFirst().orElseThrow().parameters();
  }

  private static <B extends ReportBlock> Stream<B> blocks(
      ReportPage page, String tab, Class<B> kind) {
    return page.tabs().stream()
        .filter(candidate -> candidate.id().equals(tab))
        .flatMap(candidate -> candidate.rows().stream())
        .flatMap(List::stream)
        .flatMap(block -> block instanceof Column c ? c.blocks().stream() : Stream.of(block))
        .filter(kind::isInstance)
        .map(kind::cast);
  }
}
