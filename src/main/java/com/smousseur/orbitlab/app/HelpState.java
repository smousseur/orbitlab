package com.smousseur.orbitlab.app;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Whether the help is open and what it is about, held by {@link ApplicationContext}.
 *
 * <p>The help is itself one of {@link HudWindows}, the companion, registered by its owner under
 * {@link HudWindow#HELP}: the user goes from it to what it explains and back, each coming in front
 * when it is clicked. This class tells that list when a modal is up.
 *
 * <p>The subject is the modal that is up, if there is one, and otherwise the free window that has
 * the focus. A modal's owner gives its topic with {@link #explain} when it opens the modal, and
 * withdraws it when it closes it, the way it registers a {@link HudSurface}; a wizard is asked for
 * its topic at each reading, so a change of step needs no event.
 *
 * <p>The user may ask for the general help over the subject. That request lasts until they turn to
 * something else, which {@link #update} notices.
 *
 * <p>Not thread-safe, and deliberately so, like {@link HudWindows}: everything runs on the render
 * thread.
 */
public final class HelpState {

  private record Owner(Supplier<HelpTopic> topic, Supplier<ScreenRect> area) {}

  private final HudWindows windows;
  private final List<Owner> modals = new ArrayList<>();

  private boolean open;
  private boolean generalAsked;

  /** What the user was on when they asked for the general help. */
  private HelpTopic askedOver = HelpTopic.GENERAL;

  private long requestsWhenAsked;

  /**
   * @param windows the free windows, whose focus chooses the subject when no modal is up
   */
  public HelpState(HudWindows windows) {
    this.windows = Objects.requireNonNull(windows, "windows");
  }

  public boolean isOpen() {
    return open;
  }

  /**
   * What the "?" of a modal and the Help entry of the menu bar do: opens the help on its subject,
   * in front; brings it back in front when something hides it; closes it otherwise.
   */
  public void toggle() {
    generalAsked = false;
    windows.activateFromMenu(HudWindow.HELP, () -> open = true);
  }

  public void close() {
    open = false;
    windows.sendToBack(HudWindow.HELP);
  }

  /**
   * Makes a modal the subject of the help for as long as it is up. The last one opened wins.
   *
   * @param topic gives the modal's topic, asked at each reading
   * @param area gives the rectangle the modal draws on, asked when the help opens
   * @return a handle that withdraws it, to be closed when the modal closes
   */
  public AutoCloseable explain(Supplier<HelpTopic> topic, Supplier<ScreenRect> area) {
    Owner owner =
        new Owner(Objects.requireNonNull(topic, "topic"), Objects.requireNonNull(area, "area"));
    modals.add(owner);
    windows.modalUp(this::subjectArea);
    return () -> {
      modals.remove(owner);
      if (modals.isEmpty()) {
        windows.modalDown();
      }
    };
  }

  /**
   * @return what the user is on, {@link HelpTopic#GENERAL} when they have touched nothing that is
   *     still open
   */
  public HelpTopic subject() {
    return modals.isEmpty()
        ? windows.focused().map(HelpTopic::ofWindow).orElse(HelpTopic.GENERAL)
        : modals.getLast().topic().get();
  }

  /**
   * @return the rectangle the subject draws on, {@link ScreenRect#EMPTY} when there is none
   */
  public ScreenRect subjectArea() {
    return modals.isEmpty()
        ? windows.focused().map(windows::drawnArea).orElse(ScreenRect.EMPTY)
        : modals.getLast().area().get();
  }

  /** Shows the general help in place of the subject's, until the user turns to something else. */
  public void askGeneral() {
    generalAsked = true;
    askedOver = subject();
    requestsWhenAsked = windows.requests();
  }

  /** Goes back from the general help to the subject's. */
  public void backToSubject() {
    generalAsked = false;
  }

  /**
   * @return {@code true} while the general help stands in for the subject's
   */
  public boolean isGeneralAsked() {
    return generalAsked;
  }

  /**
   * Drops the request for the general help once the user has touched a window, the same one
   * included, or moved to another step or another modal. To be called on every frame.
   */
  public void update() {
    if (generalAsked && (subject() != askedOver || windows.requests() != requestsWhenAsked)) {
      generalAsked = false;
    }
  }
}
