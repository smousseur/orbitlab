package com.smousseur.orbitlab.app;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * The stacking order of the free HUD windows, held by {@link ApplicationContext}.
 *
 * <p>The list keeps closed windows too, so a window keeps a rank while it is away. Rank 0 is the
 * back; a window's depth is {@code BASE_DEPTH + rank * DEPTH_STEP}, and every change of order
 * pushes the depth of <em>all</em> windows again, even when the order did not change — a window
 * whose depth was reset by something else is thus always put right by the next call.
 *
 * <p>Each window is also registered in {@link HudSurfaces} under the same name, with a depth read
 * from the list at the moment of the key, so {@code ESC} closes the window drawn in front.
 *
 * <p>Three rules decide who is in front, and the owner of a window applies them by calling {@link
 * #bringToFront} and {@link #sendToBack}: a window that is requested, clicked or moved goes to the
 * front; a window that is closed, whatever the cause, goes to the back; a window that opens by
 * itself changes nothing, and so stays behind the one the user is working in.
 *
 * <p>Not thread-safe, and deliberately so, like {@link HudSurfaces}: everything runs on the render
 * thread.
 */
public final class HudWindows {

  /** Depth of the window at the back. */
  public static final float BASE_DEPTH = 20f;

  /** Depth between two consecutive ranks. */
  public static final float DEPTH_STEP = 20f;

  private final HudSurfaces surfaces;
  private final List<HudWindow> windows = new ArrayList<>();

  /** The windows clicked or requested since they last closed. */
  private final Set<String> requested = new HashSet<>();

  private long requests;

  /**
   * @param surfaces the registry the windows are also registered in, for {@code ESC}
   */
  public HudWindows(HudSurfaces surfaces) {
    this.surfaces = Objects.requireNonNull(surfaces, "surfaces");
  }

  /**
   * Registers a window in front of the ones already registered, and in {@link HudSurfaces}.
   *
   * @param window the window to register
   * @return a handle that removes it from both, to be closed in the owner's {@code cleanup()}
   * @throws IllegalArgumentException if a window of that name is already registered
   */
  // PMD.CloseResource: the surface handle belongs to the handle returned here, which closes it.
  // Closing it now would take the window out of the ESC order at once.
  @SuppressWarnings("PMD.CloseResource")
  public AutoCloseable register(HudWindow window) {
    Objects.requireNonNull(window, "window");
    if (indexOf(window.name()) >= 0) {
      throw new IllegalArgumentException("HUD window already registered: " + window.name());
    }
    windows.add(window);
    AutoCloseable surfaceHandle =
        surfaces.register(
            new HudSurface(
                window.name(), () -> depthOf(window), window::isOpen, window.closeAction()));
    pushDepths();
    return () -> {
      windows.remove(window);
      requested.remove(window.name());
      surfaceHandle.close();
      pushDepths();
    };
  }

  /**
   * Puts a window in front of all the others.
   *
   * @param name the window
   * @throws IllegalArgumentException if no window has that name
   */
  public void bringToFront(String name) {
    HudWindow window = require(name);
    windows.remove(window);
    windows.add(window);
    requested.add(name);
    requests++;
    pushDepths();
  }

  /**
   * Puts a window behind all the others. Called by the owner whenever the window closes.
   *
   * @param name the window
   * @throws IllegalArgumentException if no window has that name
   */
  public void sendToBack(String name) {
    HudWindow window = require(name);
    windows.remove(window);
    windows.add(0, window);
    requested.remove(name);
    pushDepths();
  }

  /**
   * Tells whether a named window is open.
   *
   * @param name the window
   * @return {@code true} if the window is registered and open
   */
  public boolean isOpen(String name) {
    int index = indexOf(name);
    return index >= 0 && windows.get(index).isOpen();
  }

  /**
   * Tells whether an open window stands in front of a named one and draws over its area.
   *
   * @param name the window
   * @return {@code true} if the window is registered and covered
   */
  public boolean isCovered(String name) {
    int index = indexOf(name);
    if (index < 0) {
      return false;
    }
    ScreenRect area = windows.get(index).drawnArea().get();
    for (int i = index + 1; i < windows.size(); i++) {
      HudWindow inFront = windows.get(i);
      if (inFront.isOpen() && area.intersects(inFront.drawnArea().get())) {
        return true;
      }
    }
    return false;
  }

  /**
   * Returns the window the user is working in: the last one clicked or requested that is still
   * open. A window that opened by itself — both timelines are there from the start — has no focus
   * until the user touches it, and a window that closes loses its own.
   *
   * @return the name of that window, or empty when the user has touched none of the open ones
   */
  public Optional<String> focused() {
    for (int i = windows.size() - 1; i >= 0; i--) {
      HudWindow window = windows.get(i);
      if (requested.contains(window.name()) && window.isOpen()) {
        return Optional.of(window.name());
      }
    }
    return Optional.empty();
  }

  /**
   * Counts the times a window was clicked or requested. It grows on a click on the window already
   * in front too, which changes neither the order nor {@link #focused()}, so a reader that keeps
   * the last value it saw can tell that the user came back to a window.
   *
   * @return the number of calls to {@link #bringToFront} so far
   */
  public long requests() {
    return requests;
  }

  /**
   * Returns the area a window draws on.
   *
   * @param name the window
   * @return its rectangle as it is now, {@link ScreenRect#EMPTY} while it is closed
   * @throws IllegalArgumentException if no window has that name
   */
  public ScreenRect drawnArea(String name) {
    HudWindow window = require(name);
    return window.isOpen() ? window.drawnArea().get() : ScreenRect.EMPTY;
  }

  /**
   * Applies a menu entry to a window: a closed window is opened by {@code open} and brought to the
   * front; an open one that is covered is brought to the front; an open one that is fully visible
   * is closed, focused or not.
   *
   * @param name the window
   * @param open opens the window; run only when it is closed
   * @throws IllegalArgumentException if no window has that name
   */
  public void activateFromMenu(String name, Runnable open) {
    HudWindow window = require(name);
    if (!window.isOpen()) {
      open.run();
      bringToFront(name);
    } else if (isCovered(name)) {
      bringToFront(name);
    } else {
      window.closeAction().run();
    }
  }

  /**
   * Closes a window the way its own close button would, so whatever its owner does on closing — a
   * remembered position, sending it to the back — happens as well. A closed window is left alone.
   *
   * @param name the window
   * @throws IllegalArgumentException if no window has that name
   */
  public void close(String name) {
    HudWindow window = require(name);
    if (window.isOpen()) {
      window.closeAction().run();
    }
  }

  private float depthOf(HudWindow window) {
    return BASE_DEPTH + windows.indexOf(window) * DEPTH_STEP;
  }

  private void pushDepths() {
    for (HudWindow window : windows) {
      window.depthSink().accept(depthOf(window));
    }
  }

  private int indexOf(String name) {
    for (int i = 0; i < windows.size(); i++) {
      if (windows.get(i).name().equals(name)) {
        return i;
      }
    }
    return -1;
  }

  private HudWindow require(String name) {
    int index = indexOf(name);
    if (index < 0) {
      throw new IllegalArgumentException("Unknown HUD window: " + name);
    }
    return windows.get(index);
  }
}
