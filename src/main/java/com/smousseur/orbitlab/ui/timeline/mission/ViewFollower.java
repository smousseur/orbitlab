package com.smousseur.orbitlab.ui.timeline.mission;

/**
 * Decides when the part of the flight shown goes along with the clock.
 *
 * <p>A jump always takes the view with it: it is the user going somewhere. A clock that plays takes
 * it a page further when it reaches the edge, but only if it was on screen until then, so that a
 * user who has moved the view elsewhere can go on looking there; and only if the page can be read
 * before the next one.
 */
final class ViewFollower {

  /** The least time a page stays on screen, in real seconds. Under it, pages would only flicker. */
  static final double LEAST_PAGE_SECONDS = 1.0;

  private double lastNow;
  private boolean onScreen;

  /**
   * The clock has been sent somewhere.
   *
   * @param view the part shown
   * @param date where it went, in seconds from the start of the flight
   * @return the part to show
   */
  TimeView jumped(TimeView view, double date) {
    return view.contains(date) ? view : view.centredOn(date);
  }

  /**
   * The clock has run on, or stands still.
   *
   * @param view the part shown
   * @param now the date of the clock, in seconds from the start of the flight
   * @param speed the simulated seconds that pass in a real one, negative in a rewind
   * @return the part to show
   */
  TimeView ran(TimeView view, double now, double speed) {
    TimeView next = view;
    boolean inFlight = now >= 0.0 && now <= view.flight();
    boolean readable = view.length() >= LEAST_PAGE_SECONDS * Math.abs(speed);
    if (onScreen && inFlight && readable && !view.contains(now)) {
      next = now > view.to() ? view.startingAt(now) : view.endingAt(now);
    }
    lastNow = now;
    onScreen = next.contains(now);
    return next;
  }

  /** The user has moved or scaled the view: it stays with the clock only if it still shows it. */
  void changedByHand(TimeView view) {
    onScreen = view.contains(lastNow);
  }
}
