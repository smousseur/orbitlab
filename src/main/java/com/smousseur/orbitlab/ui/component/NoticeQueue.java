package com.smousseur.orbitlab.ui.component;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Which notices are on screen and which wait their turn: three at most are shown, the others enter
 * in the order they came as soon as a place is free.
 *
 * <p>A notice lasts until it is dismissed, or passes: a passing notice leaves by itself once it has
 * been seen for {@link #PASSING_SECONDS}, and its countdown stops while the pointer is on it. It
 * starts when the notice is shown, not when it is queued: one that waited has its seconds whole.
 *
 * <p>Pure logic, with no Lemur and no JME: the state that draws the cards hands it the time of each
 * frame and the cards the pointer is on.
 *
 * @param <T> what a notice says
 */
public final class NoticeQueue<T> {

  /** How many notices are on screen at once. */
  public static final int MAX_SHOWN = 3;

  /**
   * How long a passing notice is seen for. Long enough to read a title and reach its button, short
   * enough not to stay over the scene; set by eye.
   */
  public static final float PASSING_SECONDS = 8f;

  /**
   * One notice in the queue.
   *
   * @param id what tells it apart, in the order notices were added
   * @param content what it says
   * @param owner what it belongs to, removed with it; or {@code null}
   * @param lasting whether it stays until dismissed, rather than passing
   */
  public record Notice<T>(long id, T content, Object owner, boolean lasting) {}

  private static final class Held<T> {
    private final Notice<T> notice;
    private float secondsLeft = PASSING_SECONDS;

    private Held(Notice<T> notice) {
      this.notice = notice;
    }
  }

  private final List<Held<T>> shown = new ArrayList<>();
  private final List<Held<T>> waiting = new ArrayList<>();
  private long nextId;

  /**
   * Queues a notice; it is shown at once when there is a place.
   *
   * @param content what it says
   * @param owner what it belongs to, or {@code null}
   * @param lasting whether it stays until dismissed, rather than passing
   * @return the id of the notice
   */
  public long add(T content, Object owner, boolean lasting) {
    Objects.requireNonNull(content, "content");
    Notice<T> notice = new Notice<>(nextId++, content, owner, lasting);
    waiting.add(new Held<>(notice));
    fill();
    return notice.id();
  }

  /**
   * Lets time pass for the passing notices on screen, except those under the pointer, and lets the
   * waiting ones take the places freed.
   *
   * @param seconds the time of the frame
   * @param pointed the ids of the notices the pointer is on
   */
  public void advance(float seconds, Set<Long> pointed) {
    for (Held<T> held : shown) {
      if (!held.notice.lasting() && !pointed.contains(held.notice.id())) {
        held.secondsLeft -= seconds;
      }
    }
    shown.removeIf(held -> held.secondsLeft <= 0f);
    fill();
  }

  /**
   * Takes a notice off the screen, or out of the queue.
   *
   * @param id the notice
   * @return whether there was such a notice
   */
  public boolean dismiss(long id) {
    boolean removed =
        shown.removeIf(held -> held.notice.id() == id)
            || waiting.removeIf(held -> held.notice.id() == id);
    fill();
    return removed;
  }

  /**
   * Takes every notice of an owner off the screen and out of the queue.
   *
   * @param owner the owner gone
   */
  public void removeOwnedBy(Object owner) {
    Objects.requireNonNull(owner, "owner");
    shown.removeIf(held -> owner.equals(held.notice.owner()));
    waiting.removeIf(held -> owner.equals(held.notice.owner()));
    fill();
  }

  /**
   * @return the notices on screen, the oldest first
   */
  public List<Notice<T>> shown() {
    return shown.stream().map(held -> held.notice).toList();
  }

  /**
   * @return how many notices wait for a place
   */
  public int waitingCount() {
    return waiting.size();
  }

  private void fill() {
    while (shown.size() < MAX_SHOWN && !waiting.isEmpty()) {
      shown.add(waiting.removeFirst());
    }
  }
}
