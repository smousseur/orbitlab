package com.smousseur.orbitlab.app;

import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/**
 * Where the user has put the windows, from one launch to the next.
 *
 * <p>Only the windows the user has moved have a place here: the others open where the interface
 * puts them, and follow it if that ever changes.
 *
 * <p>The help is never kept. It finds a place by itself, beside the window it explains, until it is
 * moved; a place kept from another launch would end that for good.
 *
 * <p>Not thread-safe, like {@link HudWindows}: everything runs on the render thread.
 */
public final class WindowPlaces {

  /**
   * The top left corner of a window, in pixels from the bottom left of the screen.
   *
   * @param x the left edge
   * @param y the top edge
   */
  public record Place(float x, float y) {}

  private final Map<String, Place> places = new TreeMap<>();

  /**
   * Keeps the place the user has just given to a window.
   *
   * @param window the name of the window in {@link HudWindows}
   * @param x the left edge
   * @param y the top edge
   */
  public void keep(String window, float x, float y) {
    put(window, new Place(x, y));
  }

  /**
   * @param window the name of a window
   * @return where the user has put it, or empty when it was never moved
   */
  public Optional<Place> of(String window) {
    return Optional.ofNullable(places.get(window));
  }

  /**
   * @return a copy of the places, by the name of the window
   */
  public Map<String, Place> all() {
    return new TreeMap<>(places);
  }

  /**
   * Puts back the places of another launch, beside the ones already kept.
   *
   * @param saved the places, by the name of the window; one without a place is left out
   */
  public void putBack(Map<String, Place> saved) {
    saved.forEach(this::put);
  }

  /**
   * Forgets every place, as if no window had ever been moved. It moves none of them: {@link
   * HudWindows#placeAll} does.
   */
  public void forgetAll() {
    places.clear();
  }

  private void put(String window, Place place) {
    if (place != null && !HudWindow.HELP.equals(window)) {
      places.put(window, place);
    }
  }
}
