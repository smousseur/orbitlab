package com.smousseur.orbitlab.ui.mission.report;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.simulation.OrekitService;
import com.smousseur.orbitlab.simulation.mission.operation.MissionSpec;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightCurves.Stay;
import com.smousseur.orbitlab.simulation.mission.statistics.FreeOrbit;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.stage.StageRole;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Burn;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Cell;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Chart;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Curves;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Link;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Mark;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Row;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Table;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Tile;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Tiles;
import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** The tabs of the phases that follow the ascent, for each type of mission. */
class PhaseTabsTest {

  private static final MissionSpec LEO = MadeUpFlight.lowOrbit(400e3, 400e3);
  private static final MissionSpec GEO = MadeUpFlight.geostationary("GEO-001");

  @BeforeAll
  static void loadOrekit() {
    OrekitService.get().initialize();
  }

  static Stream<Arguments> missions() {
    return FlightLegsTest.missions();
  }

  /** One tab per phase that has one, between the overview and the figures. */
  @ParameterizedTest
  @MethodSource("missions")
  void eachPhaseHasItsTab(MissionSpec spec, MadeUpFlight flight) {
    List<String> expected =
        Stream.of(
                Stream.of("overview"),
                flight.legs(spec).legs().stream()
                    .filter(FlightLegs.Leg::hasTab)
                    .map(leg -> leg.kind().tab()),
                Stream.of("figures"))
            .flatMap(ids -> ids)
            .toList();

    assertEquals(expected, flight.page(spec).tabs().stream().map(ReportPage.Tab::id).toList());
  }

  /** A click on a row zooms on a burn: the one it names, in curves that show it whole. */
  @ParameterizedTest
  @MethodSource("missions")
  void everyRowLeadsToTheBurnItNames(MissionSpec spec, MadeUpFlight flight) {
    ReportPage page = flight.page(spec);
    int links = 0;
    for (ReportPage.Tab tab : page.tabs()) {
      for (Table table : blocks(tab, Table.class).toList()) {
        for (Row row : table.rows()) {
          if (row.link() == null) {
            continue;
          }
          links++;
          Curves curves = curves(page, row.link().tab());
          Burn burn = curves.burns().get(row.link().burn());
          assertEquals(row.cells().getFirst().text(), burn.name());
          assertTrue(burn.from() >= curves.from() && burn.to() <= curves.to(), burn::toString);
        }
      }
    }
    assertEquals(2 * flight.burns.size() - 3, links, "all in the overview, and in their phase");
  }

  @Test
  void theTilesOfTheTransfer() {
    assertEquals(
        List.of(
            new Tile("ORBIT REACHED", "399.7 \u00d7 400.3", "km", "400 km asked"),
            new Tile("TIME TO REACH IT", "1:51:40", null, "from the end of the ascent"),
            new Tile("\u0394V OF THE TRANSFER", "177", "m/s", "2 burns"),
            new Tile("UPPER STAGE DROPPED", "T+1:56:50", null, null)),
        tiles(MadeUpFlight.lowOrbitFlight().page(LEO), "transfer"));
  }

  @Test
  void anEllipticOrbitIsAskedByItsTwoHeights() {
    assertEquals(
        "250 \u00d7 700 km asked",
        tiles(MadeUpFlight.lowOrbitFlight().page(MadeUpFlight.lowOrbit(250e3, 700e3)), "transfer")
            .getFirst()
            .note());
  }

  /** The ascent reached it alone: there is neither a time nor a velocity to give. */
  @Test
  void aTransferWithoutABurnStillGivesItsOrbit() {
    MadeUpFlight flight = MadeUpFlight.lowOrbitFlight();
    flight.leaveTheGroundOnly();
    flight.orbits.set(2, new FreeOrbit(SolarSystemBody.EARTH, 398_000.0, 402_000.0, 5.3));
    ReportPage page = flight.page(LEO);

    assertEquals(List.of("ORBIT REACHED", "UPPER STAGE DROPPED"), labels(tiles(page, "transfer")));
    assertEquals("398.0 \u00d7 402.0", tiles(page, "transfer").getFirst().value());
    assertEquals(List.of("Altitude", "Speed"), titles(curves(page, "transfer")));
  }

  @Test
  void theTilesOfTheParkingAndOfTheInjection() {
    assertEquals(
        List.of(
            new Tile("PARKING ORBIT", "379.4 \u00d7 400.5", "km", "400 km asked"),
            new Tile("TIME ON PARKING", "1:38:11", null, null),
            new Tile("INJECTION \u0394V", "2\u202f440", "m/s", "1:35 of thrust"),
            new Tile("TRANSFER APOGEE", "35\u202f786", "km", null),
            new Tile("UPPER STAGE DROPPED", "T+2:31:40", null, null)),
        tiles(new MadeUpFlight().page(GEO), "parking"));
  }

  /** The upper stage goes with the probe, and the apogee is that of no orbit it stays on. */
  @Test
  void theParkingOfAFlybyHasNeitherAnApogeeNorASeparation() {
    ReportPage page = MadeUpFlight.flybyFlight().page(MadeUpFlight.flyby());

    assertEquals(
        List.of("PARKING ORBIT", "TIME ON PARKING", "INJECTION \u0394V"),
        labels(tiles(page, "parking")));
    assertEquals("185 km asked", tiles(page, "parking").getFirst().note());
    assertEquals(List.of(), curves(page, "parking").marks());
  }

  @Test
  void aParkingThatNoBurnLeavesIsAllThereIs() {
    MadeUpFlight flight = new MadeUpFlight();
    flight.burns.subList(5, 7).clear();
    flight.orbits.subList(5, 7).clear();
    flight.upperStageDropped = Double.NaN;
    flight.orbit = null;
    flight.flightSeconds = 5_000.0;

    assertEquals(
        List.of(new Tile("PARKING ORBIT", "379.4 \u00d7 400.5", "km", "400 km asked")),
        tiles(flight.page(GEO), "parking"));
  }

  @Test
  void theTilesOfTheCircularization() {
    assertEquals(
        List.of(
            new Tile(
                "ORBIT REACHED", "35\u202f785 \u00d7 35\u202f789", "km", "35\u202f786 km asked"),
            new Tile("\u0394V OF THE PAYLOAD", "< 0.1", "m/s", "1 burn"),
            new Tile("PLANE CHANGE", "5.3\u00b0", null, null),
            new Tile("PROPELLANT USED", "1.0", "t", null)),
        tiles(new MadeUpFlight().page(GEO), "circularization"));
  }

  @Test
  void theTilesOfAFlyby() {
    MadeUpFlight flight = MadeUpFlight.flybyFlight();

    assertEquals(
        List.of(
            new Tile("TRAVEL TIME", "3d 20h 51m", null, "from the injection to the perilune"),
            new Tile("ENTERS THE MOON'S SPHERE", "T+3d 05h 29m", null, null),
            new Tile("PERILUNE", "100.9", "km", "at T+3d 22h 03m"),
            new Tile(
                "TIME NEAR THE MOON", "1d 09h 21m", null, "leaves its sphere at T+4d 14h 51m")),
        tiles(flight.page(MadeUpFlight.flyby()), "moon"));

    flight.nearTheMoon = new Stay(278_969.0, 604_800.0, false);
    assertEquals(
        new Tile("TIME NEAR THE MOON", "3d 18h 30m", null, "until the end of the flight"),
        tiles(flight.page(MadeUpFlight.flyby()), "moon").getLast());
  }

  @Test
  void theTilesOfALunarOrbit() {
    assertEquals(
        List.of(
            new Tile("TRAVEL TIME", "3d 20h 30m", null, "from the injection to the insertion"),
            new Tile("ENTERS THE MOON'S SPHERE", "T+3d 05h 12m", null, null),
            new Tile("INSERTION \u0394V", "837", "m/s", "5:55 of thrust"),
            new Tile("ORBIT REACHED", "99.7 \u00d7 100.0", "km", "100 km asked")),
        tiles(MadeUpFlight.lunarOrbitFlight().page(MadeUpFlight.lunarOrbit()), "moon"));
  }

  @Test
  void theTilesOfTheDeorbit() {
    MadeUpFlight flight = MadeUpFlight.deorbitedFlight();

    assertEquals(
        List.of(
            new Tile("\u0394V OF THE DEORBIT", "108", "m/s", "2 burns"),
            new Tile("FIRST BURN", "T+3d 03h 00m", null, null),
            new Tile("TIME TO THE GROUND", "2:46:40", null, null),
            new Tile("PROPELLANT USED", "2.0", "t", null)),
        tiles(flight.page(MadeUpFlight.deorbited()), "deorbit"));

    flight.complete = false;
    assertFalse(
        labels(tiles(flight.page(MadeUpFlight.deorbited()), "deorbit"))
            .contains("TIME TO THE GROUND"),
        "it never got there");
  }

  @Test
  void theBurnsOfAPhaseSayWhatOrbitTheyLeave() {
    Table burns = burns(new MadeUpFlight().page(GEO), "parking");

    assertEquals(
        List.of(
            "Burn",
            "Ignition",
            "Duration",
            "\u0394V",
            "Propellant",
            "Thrust",
            "Orbit after",
            "Inclination"),
        burns.head());
    assertEquals(
        List.of(
            List.of("End of the ascent", "", "", "", "", "", "suborbital", "5.30\u00b0"),
            List.of(
                "Parking 1",
                "T+6:40",
                "12.0 s",
                "60.0 m/s",
                "1.0 t",
                "934 kN",
                "134.0 \u00d7 379.5 km",
                "5.30\u00b0"),
            List.of(
                "Parking 2",
                "T+51:40",
                "9.0 s",
                "45.0 m/s",
                "1.0 t",
                "934 kN",
                "379.4 \u00d7 400.5 km",
                "5.30\u00b0"),
            List.of(
                "GTO injection",
                "T+2:30:00",
                "1:35",
                "2\u202f440 m/s",
                "1.0 t",
                "934 kN",
                "398 \u00d7 35\u202f786 km",
                "5.31\u00b0")),
        texts(burns));
    assertEquals(new Link("parking", 0), burns.rows().get(1).link());
  }

  /** The end of the ascent is where a transfer starts from, not a circularization. */
  @Test
  void onlyThePhaseThatFollowsTheAscentRecallsItsOrbit() {
    assertEquals(
        List.of("Trim"), firstColumn(burns(new MadeUpFlight().page(GEO), "circularization")));
    assertEquals(
        "End of the ascent",
        firstColumn(burns(MadeUpFlight.lowOrbitFlight().page(LEO), "transfer")).getFirst());
  }

  @Test
  void aTrajectoryThatDoesNotCloseIsSaidInWords() {
    MadeUpFlight flyby = MadeUpFlight.flybyFlight();
    List<String> injection = texts(burns(flyby.page(MadeUpFlight.flyby()), "parking")).getLast();
    assertEquals(List.of("towards the Moon", ""), injection.subList(6, 8));

    MadeUpFlight lost = new MadeUpFlight();
    lost.orbits.set(6, new FreeOrbit(SolarSystemBody.EARTH, 400e3, Double.POSITIVE_INFINITY, 28.0));
    assertEquals(
        List.of("no closed orbit", "28.00\u00b0"),
        texts(burns(lost.page(GEO), "circularization")).getLast().subList(6, 8));
    assertEquals(
        List.of("\u0394V OF THE PAYLOAD", "PLANE CHANGE", "PROPELLANT USED"),
        labels(tiles(lost.page(GEO), "circularization")));
  }

  @Test
  void aPhaseWithoutABurnHasNoTableOfThem() {
    ReportPage page = MadeUpFlight.flybyFlight().page(MadeUpFlight.flyby());

    assertEquals(0, blocks(tab(page, "moon"), Table.class).count());
    assertEquals(List.of("Altitude", "Speed"), titles(curves(page, "moon")));
    assertEquals("Near the Moon", curves(page, "moon").title());
    assertEquals(List.of(new Mark(338_597.0, "Perilune")), curves(page, "moon").marks());
  }

  @Test
  void theCurvesOfAPhase() {
    Curves curves = curves(new MadeUpFlight().page(GEO), "parking");

    assertEquals("Curves", curves.title());
    assertEquals(301.0, curves.from());
    assertEquals(9_275.98, curves.to(), 1e-9);
    assertEquals(List.of("Thrust", "Acceleration", "Altitude", "Speed"), titles(curves));
    assertEquals(
        List.of("Parking 1", "Parking 2", "GTO injection"),
        curves.burns().stream().map(Burn::name).toList());
    assertEquals(List.of(new Mark(9_100.0, "Upper stage separation")), curves.marks());
    assertTrue(
        IntStream.range(1, curves.seconds().length)
            .allMatch(i -> curves.seconds()[i] >= curves.seconds()[i - 1]));
  }

  /** The satellites push with 400 N, a hundred thousand times less than a launcher. */
  @Test
  void eachPhaseIsDrawnInTheUnitOfItsThrust() {
    MadeUpFlight flight = new MadeUpFlight();
    flight.burns.set(
        6, MadeUpFlight.burn("Trim", 120_000.0, 60.0, StageRole.KICK, 0.5, 400.0, 0.0042));
    ReportPage page = flight.page(GEO);

    assertEquals("MN", curves(page, "ascent").charts().getFirst().unit());
    assertEquals("kN", curves(page, "parking").charts().getFirst().unit());
    List<Chart> faint = curves(page, "circularization").charts();
    assertEquals("N", faint.getFirst().unit());
    assertEquals(400.0, highest(faint.getFirst()));
    assertEquals(4, faint.get(1).decimals());
    assertEquals(0.0042, highest(faint.get(1)));
  }

  /** The curves are held against the target, the last ones against the ground they end on. */
  @Test
  void anAltitudeIsCountedLikeTheVerdictExceptOnTheWayDown() {
    ReportPage page = MadeUpFlight.deorbitedFlight().page(MadeUpFlight.deorbited());

    assertEquals(430.1, curves(page, "transfer").charts().get(2).series().getFirst().values()[0]);
    assertEquals(27_401.0, curves(page, "deorbit").charts().get(2).series().getFirst().values()[0]);
  }

  private static double highest(Chart chart) {
    return Arrays.stream(chart.series().getFirst().values()).max().orElseThrow();
  }

  private static ReportPage.Tab tab(ReportPage page, String id) {
    return page.tabs().stream()
        .filter(tab -> tab.id().equals(id))
        .findFirst()
        .orElseThrow(() -> new AssertionError("no tab " + id));
  }

  private static List<Tile> tiles(ReportPage page, String tab) {
    return blocks(tab(page, tab), Tiles.class).findFirst().orElseThrow().tiles();
  }

  private static Table burns(ReportPage page, String tab) {
    return blocks(tab(page, tab), Table.class)
        .filter(table -> "Burns".equals(table.title()))
        .findFirst()
        .orElseThrow();
  }

  private static Curves curves(ReportPage page, String tab) {
    return blocks(tab(page, tab), Curves.class).findFirst().orElseThrow();
  }

  private static <B extends ReportBlock> Stream<B> blocks(ReportPage.Tab tab, Class<B> kind) {
    return tab.rows().stream().flatMap(List::stream).filter(kind::isInstance).map(kind::cast);
  }

  private static List<String> labels(List<Tile> tiles) {
    return tiles.stream().map(Tile::label).toList();
  }

  private static List<String> titles(Curves curves) {
    return curves.charts().stream().map(Chart::title).toList();
  }

  private static List<List<String>> texts(Table table) {
    return table.rows().stream().map(row -> row.cells().stream().map(Cell::text).toList()).toList();
  }

  private static List<String> firstColumn(Table table) {
    return texts(table).stream().map(List::getFirst).toList();
  }
}
