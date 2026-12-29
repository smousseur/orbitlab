package com.smousseur.orbitlab.ui.mission.report;

import com.smousseur.orbitlab.core.SolarSystemBody;
import com.smousseur.orbitlab.simulation.mission.operation.MissionComposer;
import com.smousseur.orbitlab.simulation.mission.operation.MissionSpec;
import com.smousseur.orbitlab.simulation.mission.stage.StageNames;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightBurn;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightCurves;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightCurves.Stay;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightJettison;
import com.smousseur.orbitlab.simulation.mission.statistics.FlightStatistics;
import com.smousseur.orbitlab.simulation.mission.statistics.FlownOrbit;
import com.smousseur.orbitlab.simulation.mission.vehicle.model.stage.StageRole;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Colour;
import com.smousseur.orbitlab.ui.mission.report.ReportBlock.Link;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.stream.IntStream;
import org.hipparchus.util.FastMath;

/**
 * The phases a report tells a flight in. They are what the mission set out to do in turn, not the
 * stages it was computed by, which a flight has up to thirty of.
 *
 * <p>They follow one another without a gap from lift-off to the end of the flight, and each burn is
 * in one of them.
 *
 * @param legs the phases, in flight order, never empty
 */
record FlightLegs(List<Leg> legs) {

  /** The burn that leaves the Earth for the Moon, as the missions name its stage. */
  static final String TO_THE_MOON = "Translunar injection";

  /** The burns that leave a parking orbit, named likewise. */
  static final Set<String> INJECTIONS = Set.of("GTO injection", TO_THE_MOON);

  /** What a phase of the flight is for. The first ones have a tab, once they are flown. */
  enum Kind {
    ASCENT("ascent", "Ascent", Colour.WHITE),
    TRANSFER("transfer", "Transfer", Colour.AMBER),
    PARKING("parking", "Parking & injection", Colour.AMBER),
    CIRCULARIZATION("circularization", "Circularization", Colour.PINK),
    MOON("moon", "Moon", Colour.BLUE),
    DEORBIT("deorbit", "Deorbit", Colour.PINK),
    ON_ORBIT(null, "On orbit", Colour.BLUE),
    TOWARDS_THE_MOON(null, "Towards the Moon", Colour.BLUE),
    /** What is left of a flight that stops before its next phase. */
    COASTING(null, "Coasting", Colour.BLUE);

    private final String tab;
    private final String title;
    private final Colour colour;

    Kind(String tab, String title, Colour colour) {
      this.tab = tab;
      this.title = title;
      this.colour = colour;
    }

    /** The id of its tab, or {@code null} for a phase nothing is to be said of. */
    String tab() {
      return tab;
    }

    String title() {
      return title;
    }

    Colour colour() {
      return colour;
    }
  }

  /**
   * A part of the flight that is drawn.
   *
   * @param from its first second (s since lift-off)
   * @param to its last one
   */
  record Window(double from, double to) {}

  /**
   * One phase.
   *
   * @param kind what it is for
   * @param from when it starts (s since lift-off)
   * @param to when it ends
   * @param burns the indices of its burns among those of the flight
   * @param curves the part of the flight its tab draws, or {@code null} when it has no tab
   */
  record Leg(Kind kind, double from, double to, List<Integer> burns, Window curves) {
    Leg {
      Objects.requireNonNull(kind, "kind");
      burns = List.copyOf(burns);
    }

    boolean hasTab() {
      return curves != null;
    }

    double seconds() {
      return to - from;
    }
  }

  FlightLegs {
    legs = List.copyOf(legs);
  }

  /**
   * Cuts a flight into its phases.
   *
   * @param figures the flight
   * @return its phases
   */
  static FlightLegs of(ReportFigures figures) {
    return new FlightLegs(new Cutter(figures).cut());
  }

  /**
   * The phase a burn is flown in.
   *
   * @param burn its index among the burns of the flight
   * @return its phase
   */
  Leg of(int burn) {
    return legs.stream().filter(leg -> leg.burns().contains(burn)).findFirst().orElseThrow();
  }

  /**
   * Where the curves of a burn are.
   *
   * @param burn its index among the burns of the flight
   * @return the link to them, or {@code null} when its phase has no tab
   */
  Link linkTo(int burn) {
    Leg leg = of(burn);
    return leg.hasTab() ? new Link(leg.kind().tab(), leg.burns().indexOf(burn)) : null;
  }

  /**
   * The last burn ignited before a date.
   *
   * @param seconds the date, that of the start of a phase other than the first one
   * @return its index among the burns of the flight
   */
  int lastBurnBefore(double seconds) {
    return legs.stream()
        .filter(leg -> leg.from() < seconds)
        .flatMap(leg -> leg.burns().stream())
        .max(Comparator.naturalOrder())
        .orElseThrow();
  }

  /** Lays the phases down one after the other, from where the last one ends. */
  private static final class Cutter {

    /** How long the curves of the ascent go on after it (s). */
    private static final double SECONDS_AFTER_ASCENT = 60.0;

    /** How long those of another phase do, as a share of it. */
    private static final double SHARE_AFTER = 0.02;

    private final MissionSpec spec;
    private final FlightStatistics flight;
    private final FlightCurves curves;
    private final List<Leg> legs = new ArrayList<>();

    /** The end of the flight, or the first burn of its disposal. */
    private final double end;

    private double reached;

    private Cutter(ReportFigures figures) {
      this.spec = figures.spec();
      this.flight = figures.flight();
      this.curves = figures.curves();
      this.end =
          flight.burns().stream()
              .filter(burn -> StageNames.DEORBIT_BURN.equals(burn.phase()))
              .mapToDouble(FlightBurn::startSeconds)
              .findFirst()
              .orElse(flight.flightSeconds());
    }

    private List<Leg> cut() {
      if (!flight.hasAscent()) {
        add(Kind.ASCENT, flight.flightSeconds(), null);
        return legs;
      }
      double ascentEnd = flight.ascent().endSeconds();
      add(Kind.ASCENT, ascentEnd, new Window(0.0, ascentEnd + SECONDS_AFTER_ASCENT));
      switch (spec) {
        case MissionSpec.EarthOrbit orbit -> {
          if (MissionComposer.needsParkingOrbit(orbit.apogeeAltitude())) {
            addParking();
            addCircularization();
          } else {
            addTransfer();
          }
        }
        case MissionSpec.Geo ignored -> {
          addParking();
          addCircularization();
        }
        case MissionSpec.Lunar ignored -> {
          addParking();
          addMoon();
        }
        case MissionSpec.LunarOrbit ignored -> {
          addParking();
          addMoon();
        }
      }
      if (reached < end) {
        boolean onOrbit = flight.hasFinalOrbit() || flight.cutOrbitBody() != null;
        add(onOrbit ? Kind.ON_ORBIT : Kind.COASTING, end, null);
      }
      if (end < flight.flightSeconds()) {
        add(Kind.DEORBIT, flight.flightSeconds(), new Window(end, flight.flightSeconds()));
      }
      return legs;
    }

    private void addTransfer() {
      double last =
          FastMath.max(
              upperStageDropped().orElse(Double.NEGATIVE_INFINITY),
              lastCutoff(null).orElse(Double.NEGATIVE_INFINITY));
      if (last > reached) {
        add(Kind.TRANSFER, last, drawnFrom(reached, last));
      }
    }

    private void addParking() {
      OptionalDouble last = upperStageDropped();
      if (last.isEmpty()) {
        last = lastCutoff(StageRole.UPPER);
      }
      if (last.isPresent()) {
        add(Kind.PARKING, last.getAsDouble(), drawnFrom(reached, last.getAsDouble()));
      }
    }

    /** Its curves start once the upper stage has fired: they would be flat beside its thrust. */
    private void addCircularization() {
      double upperStageOff =
          flight.burns().stream()
              .filter(burn -> burn.role() == StageRole.UPPER)
              .mapToDouble(FlightBurn::endSeconds)
              .max()
              .orElse(reached);
      OptionalDouble last = lastCutoff(null);
      if (last.isPresent()) {
        add(Kind.CIRCULARIZATION, last.getAsDouble(), drawnFrom(upperStageOff, last.getAsDouble()));
      }
    }

    private void addMoon() {
      Optional<Stay> stay = curves.stayAround(SolarSystemBody.MOON);
      if (stay.isPresent()) {
        FlownOrbit orbit = flight.finalOrbit();
        double last =
            orbit != null && orbit.body() == SolarSystemBody.MOON
                ? orbit.startSeconds() + orbit.seconds()
                : stay.get().toSeconds();
        add(Kind.MOON, end, new Window(stay.get().fromSeconds(), last));
      } else if (flight.burns().stream().anyMatch(burn -> INJECTIONS.contains(burn.phase()))) {
        add(Kind.TOWARDS_THE_MOON, end, null);
      }
    }

    private OptionalDouble upperStageDropped() {
      return flight.jettisons().stream()
          .filter(jettison -> jettison.role() == StageRole.UPPER)
          .mapToDouble(FlightJettison::seconds)
          .filter(seconds -> seconds >= reached)
          .findFirst();
    }

    /**
     * The end of the last burn before the disposal, among those still in no phase.
     *
     * @param role the stage that fires it, or {@code null} for any
     */
    private OptionalDouble lastCutoff(StageRole role) {
      return flight.burns().stream()
          .filter(burn -> role == null || burn.role() == role)
          .filter(burn -> burn.startSeconds() >= reached && burn.startSeconds() < end)
          .mapToDouble(FlightBurn::endSeconds)
          .max();
    }

    /** What is drawn of a phase goes on a little after it, for its last burn to be seen to end. */
    private Window drawnFrom(double from, double to) {
      return new Window(from, FastMath.min(end, to + SHARE_AFTER * (to - from)));
    }

    private void add(Kind kind, double to, Window curves) {
      double from = reached;
      boolean isLast = to >= flight.flightSeconds();
      List<Integer> burns =
          IntStream.range(0, flight.burns().size())
              .filter(
                  i -> {
                    double ignition = flight.burns().get(i).startSeconds();
                    return ignition >= from && (isLast || ignition < to);
                  })
              .boxed()
              .toList();
      legs.add(new Leg(kind, from, to, burns, curves));
      reached = to;
    }
  }
}
