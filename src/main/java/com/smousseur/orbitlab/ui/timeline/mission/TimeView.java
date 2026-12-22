package com.smousseur.orbitlab.ui.timeline.mission;

/**
 * The part of a flight the mission track shows, in seconds from the start of the flight. It never
 * leaves the flight, and every change of it gives another one.
 *
 * <p>Free of any JME dependency on purpose, like {@link TimeAxis}, which projects it.
 *
 * @param flight the length of the whole flight
 * @param from where the part shown starts
 * @param length the length of the part shown
 */
record TimeView(double flight, double from, double length) {

  /**
   * The shortest part shown, in seconds: on the 572 px of the track, two transitions 2 s apart, as
   * a separation and the ignition that follows it are, then stand 19 px from each other.
   */
  static final double SHORTEST_SECONDS = 60.0;

  TimeView {
    if (!(flight > 0.0)) {
      throw new IllegalArgumentException("flight length must be > 0, got " + flight);
    }
    length = Math.clamp(length, Math.min(SHORTEST_SECONDS, flight), flight);
    from = Math.clamp(from, 0.0, flight - length);
  }

  /** The whole of a flight. */
  static TimeView whole(double flight) {
    return new TimeView(flight, 0.0, flight);
  }

  /** Where the part shown ends. */
  double to() {
    return from + length;
  }

  boolean isWhole() {
    return length >= flight;
  }

  /** Whether the part shown can still get shorter. */
  boolean canZoomIn() {
    return length > SHORTEST_SECONDS;
  }

  boolean contains(double offset) {
    return offset >= from && offset <= to();
  }

  /**
   * Changes the scale around a date, which keeps its place on the track.
   *
   * @param factor how many times closer, under 1 to stand back
   * @param anchor the date that does not move, an offset inside this view
   */
  TimeView zoomed(double factor, double anchor) {
    TimeView scaled = new TimeView(flight, from, length / factor);
    double place = (anchor - from) / length;
    return new TimeView(flight, anchor - place * scaled.length, scaled.length);
  }

  /** The same length, {@code seconds} later in the flight. */
  TimeView movedBy(double seconds) {
    return startingAt(from + seconds);
  }

  TimeView startingAt(double offset) {
    return new TimeView(flight, offset, length);
  }

  TimeView endingAt(double offset) {
    return startingAt(offset - length);
  }

  TimeView centredOn(double offset) {
    return startingAt(offset - length / 2.0);
  }
}
