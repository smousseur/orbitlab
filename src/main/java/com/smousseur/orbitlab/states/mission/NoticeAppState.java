package com.smousseur.orbitlab.states.mission;

import com.jme3.app.Application;
import com.jme3.app.state.BaseAppState;
import com.jme3.math.Vector2f;
import com.jme3.scene.Node;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.HudSurface;
import com.smousseur.orbitlab.engine.events.EventBus;
import com.smousseur.orbitlab.simulation.mission.MissionId;
import com.smousseur.orbitlab.ui.UiLayers;
import com.smousseur.orbitlab.ui.component.NoticeCard;
import com.smousseur.orbitlab.ui.component.NoticeCard.Content;
import com.smousseur.orbitlab.ui.component.NoticeQueue;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Draws the notice cards in the bottom right corner of the screen: a computation that succeeded,
 * with "Watch", a workspace saved, and every failure, with its reason.
 *
 * <p>The cards of a mission come from {@link MissionNotices}, which looks at the session on every
 * frame; the failures no mission carries come from {@link EventBus#pollNotice()}, and the
 * workspaces saved from {@link EventBus#pollWorkspaceSaved()}. A success passes by itself, a
 * failure stays until its cross; {@link NoticeQueue} decides which are on screen.
 *
 * <p>Attached last: after the workspace state, so that a workspace that opens has published the
 * missions it computes again before the first frame this state sees them, and after the wizard,
 * which opens in its own update.
 *
 * <p>The cards stand between the modal windows and the dialogs: in front of every window, darkened
 * and out of reach under a dialog that asks something. The wizard reaches down to their corner,
 * where its buttons are: the cards are put away while it is open, and a success does not pass
 * meanwhile. They come back over it for a failure told while it is open, which is a save that
 * failed on the way out: the application stays open, and nothing else says why. "Watch" is greyed
 * while either is open, since the camera would leave behind a window waiting for an answer. ESC
 * leaves the cards alone: they are not surfaces it sends away.
 */
public final class NoticeAppState extends BaseAppState {

  /** Name of the node the cards hang from. */
  public static final String NODE_NAME = "notices";

  /** Owns the card of the last save, which the next one replaces instead of piling up on it. */
  private static final Object LAST_SAVE = new Object();

  private static final float MARGIN = 16f;
  private static final float STACK_GAP = 8f;

  private final ApplicationContext context;
  private final MissionNotices missions = new MissionNotices();
  private final NoticeQueue<Content> queue = new NoticeQueue<>();
  private final Map<Long, NoticeCard> cards = new HashMap<>();
  private final Node layer = new Node(NODE_NAME);
  private Node modalNode;

  /** Whether the cards stand in front of the wizard, until the last failure is dismissed. */
  private boolean overTheWizard;

  /**
   * @param context the application context
   */
  public NoticeAppState(ApplicationContext context) {
    this.context = Objects.requireNonNull(context, "context");
  }

  @Override
  protected void initialize(Application app) {
    layer.setLocalTranslation(0f, 0f, UiLayers.NOTICE);
    modalNode = context.guiGraph().getModalNode();
    modalNode.attachChild(layer);
  }

  @Override
  public void update(float tpf) {
    boolean wizardOpen = context.hudSurfaces().isOpen(HudSurface.MISSION_WIZARD);
    overTheWizard = readTheBus() || overTheWizard;
    MissionNotices.Observation observation =
        missions.observe(context.missionContext().getMissions());
    observation.gone().forEach(queue::removeOwnedBy);
    for (MissionNotices.Notice notice : observation.notices()) {
      queue.add(notice.content(), notice.mission(), isLasting(notice.content()));
    }
    overTheWizard &= wizardOpen && queue.shown().stream().anyMatch(NoticeQueue.Notice::lasting);
    boolean putAway = wizardOpen && !overTheWizard;
    queue.advance(putAway ? 0f : tpf, pointed());
    show(!putAway);
    draw(!wizardOpen && !context.hudSurfaces().isOpen(HudSurface.WORKSPACE_BROWSER));
  }

  /** Detached rather than culled: Lemur still picks a geometry that is not drawn. */
  private void show(boolean shown) {
    if (shown && layer.getParent() == null) {
      modalNode.attachChild(layer);
    } else if (!shown && layer.getParent() != null) {
      layer.removeFromParent();
    }
  }

  /**
   * @return whether a failure came in
   */
  private boolean readTheBus() {
    EventBus bus = context.eventBus();
    for (EventBus.RelaunchedMissions relaunched = bus.pollRelaunchedMissions();
        relaunched != null;
        relaunched = bus.pollRelaunchedMissions()) {
      missions.relaunched(relaunched.missionIds());
    }
    boolean hasFailed = false;
    for (EventBus.Notice notice = bus.pollNotice(); notice != null; notice = bus.pollNotice()) {
      // It may be the next save that failed, which "saved" beside it would deny.
      queue.removeOwnedBy(LAST_SAVE);
      queue.add(
          Content.failure(notice.before(), notice.name(), notice.after(), notice.reason()),
          null,
          true);
      hasFailed = true;
    }
    for (EventBus.WorkspaceSaved saved = bus.pollWorkspaceSaved();
        saved != null;
        saved = bus.pollWorkspaceSaved()) {
      tellSaved(saved.name());
    }
    return hasFailed;
  }

  /**
   * Shows the card of a save at once or not at all: waiting behind failures that stay until they
   * are dismissed, it would tell the save long after it happened.
   */
  private void tellSaved(String workspace) {
    queue.removeOwnedBy(LAST_SAVE);
    Content content = Content.saved(workspace);
    long id = queue.add(content, LAST_SAVE, isLasting(content));
    if (queue.shown().stream().noneMatch(notice -> notice.id() == id)) {
      queue.dismiss(id);
    }
  }

  private static boolean isLasting(Content content) {
    return content.tone() == NoticeCard.Tone.FAILURE;
  }

  private Set<Long> pointed() {
    Vector2f cursor = getApplication().getInputManager().getCursorPosition();
    Set<Long> pointed = new HashSet<>();
    cards.forEach(
        (id, card) -> {
          if (card.covers(cursor)) {
            pointed.add(id);
          }
        });
    return pointed;
  }

  /**
   * Builds the cards that came in, drops those that left, and stacks the others from the bottom
   * right corner, the newest at the bottom.
   *
   * @param watchable whether the camera may leave for the mission of a card
   */
  private void draw(boolean watchable) {
    List<NoticeQueue.Notice<Content>> shown = queue.shown();
    Set<Long> kept = new HashSet<>();
    for (NoticeQueue.Notice<Content> notice : shown) {
      kept.add(notice.id());
      cards.computeIfAbsent(notice.id(), id -> attach(notice));
    }
    cards
        .entrySet()
        .removeIf(
            entry -> {
              if (kept.contains(entry.getKey())) {
                return false;
              }
              entry.getValue().removeFromParent();
              return true;
            });

    float left = getApplication().getCamera().getWidth() - MARGIN - NoticeCard.WIDTH;
    float bottom = MARGIN;
    for (int i = shown.size() - 1; i >= 0; i--) {
      NoticeCard card = cards.get(shown.get(i).id());
      float height = card.getSize().y;
      card.setLocalTranslation(left, bottom + height, 0f);
      card.setWatchEnabled(watchable);
      bottom += height + STACK_GAP;
    }
  }

  private NoticeCard attach(NoticeQueue.Notice<Content> notice) {
    long id = notice.id();
    NoticeCard card =
        new NoticeCard(notice.content(), () -> queue.dismiss(id), () -> watch(notice));
    layer.attachChild(card);
    return card;
  }

  private void watch(NoticeQueue.Notice<Content> notice) {
    if (notice.owner() instanceof MissionId missionId) {
      context
          .eventBus()
          .publishUiNavigation(new EventBus.UiNavigationEvent.WatchMission(missionId));
    }
    queue.dismiss(notice.id());
  }

  @Override
  protected void cleanup(Application app) {
    cards.values().forEach(NoticeCard::removeFromParent);
    cards.clear();
    layer.removeFromParent();
  }

  @Override
  protected void onEnable() {}

  @Override
  protected void onDisable() {}
}
