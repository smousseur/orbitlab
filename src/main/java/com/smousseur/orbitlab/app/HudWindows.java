package com.smousseur.orbitlab.app;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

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
 * <p>A modal is not in the list, and stands in front of it with a backdrop in between. A {@link
 * HudWindow#isCompanion companion} is the exception: while a modal is up it is drawn right behind
 * the modal or in front of it, whichever of the two the user touched last. Its rank does not change
 * for that, and it is back at it once the modal is gone.
 *
 * <p>Not thread-safe, and deliberately so, like {@link HudSurfaces}: everything runs on the render
 * thread.
 */
public final class HudWindows {

  /** Depth of the window at the back. */
  public static final float BASE_DEPTH = 20f;

  /** Depth between two consecutive ranks. */
  public static final float DEPTH_STEP = 20f;

  /**
   * Depth of the companion behind a modal: in front of the backdrop, so that it stays readable and
   * a click on it brings it back. A second modal opened over the first darkens it with the first.
   */
  public static final float COMPANION_UNDER_MODAL_DEPTH = 190f;

  /** Depth of the companion in front of a modal, and of the lists that open in front of it. */
  public static final float COMPANION_OVER_MODAL_DEPTH = 350f;

  private final HudSurfaces surfaces;
  private final List<HudWindow> windows = new ArrayList<>();

  /** The windows clicked or requested since they last closed. */
  private final Set<String> requested = new HashSet<>();

  private long requests;

  /** The area of the modal that is up, {@code null} when there is none. */
  private Supplier<ScreenRect> modalArea;

  /** Which of the modal and the companion is in front; means nothing without a modal. */
  private boolean modalInFront;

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
   * Puts a window in front of all the others, and of the modal if it is the companion. A companion
   * takes no focus, and is not counted in {@link #requests()}.
   *
   * @param name the window
   * @throws IllegalArgumentException if no window has that name
   */
  public void bringToFront(String name) {
    HudWindow window = require(name);
    windows.remove(window);
    windows.add(window);
    if (window.isCompanion()) {
      modalInFront = false;
    } else {
      requested.add(name);
      requests++;
    }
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
   * Tells that a modal opens, in front of the companion as of everything else.
   *
   * @param area gives the rectangle the modal draws on, asked at each reading
   */
  public void modalUp(Supplier<ScreenRect> area) {
    modalArea = Objects.requireNonNull(area, "area");
    modalInFront = true;
    pushDepths();
  }

  /** Tells that no modal is up any more. */
  public void modalDown() {
    modalArea = null;
    pushDepths();
  }

  /**
   * Puts the modal back in front of the companion, when a press lands on it. A press beside it, on
   * its backdrop for one, changes nothing.
   *
   * @param x x of the press in pixels
   * @param y y of the press in pixels
   */
  public void pressModal(float x, float y) {
    if (modalArea != null && modalArea.get().contains(x, y)) {
      modalInFront = true;
      pushDepths();
    }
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
   * Tells whether an open window stands in front of a named one and draws over its area. For the
   * companion, while a modal is up, tells whether the modal does.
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
    if (isBesideAModal(windows.get(index))) {
      return modalInFront && area.intersects(modalArea.get());
    }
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
   * open. A window that opened by itself — the timelines can be there from the start — has no focus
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
   * Closes a window the way its own close button would, so whatever its owner does on closing, such
   * as sending it to the back, happens as well. A closed window is left alone.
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

  /** Puts every window at its place, open or closed. Neither the order nor the focus changes. */
  public void placeAll() {
    windows.forEach(window -> window.placeAction().run());
  }

  private boolean isBesideAModal(HudWindow window) {
    return window.isCompanion() && modalArea != null;
  }

  private float depthOf(HudWindow window) {
    if (isBesideAModal(window)) {
      return modalInFront ? COMPANION_UNDER_MODAL_DEPTH : COMPANION_OVER_MODAL_DEPTH;
    }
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
