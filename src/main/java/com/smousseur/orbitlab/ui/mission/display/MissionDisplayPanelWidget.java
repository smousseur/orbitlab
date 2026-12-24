package com.smousseur.orbitlab.ui.mission.display;

import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import com.simsilica.lemur.Axis;
import com.simsilica.lemur.Container;
import com.simsilica.lemur.FillMode;
import com.simsilica.lemur.HAlignment;
import com.simsilica.lemur.Insets3f;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.component.BoxLayout;
import com.simsilica.lemur.component.InsetsComponent;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.HudWindow;
import com.smousseur.orbitlab.app.ScreenRect;
import com.smousseur.orbitlab.app.WindowPlaces;
import com.smousseur.orbitlab.simulation.mission.MissionId;
import com.smousseur.orbitlab.simulation.mission.MissionStatus;
import com.smousseur.orbitlab.simulation.mission.context.MissionContext;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.ui.AppStyles;
import com.smousseur.orbitlab.ui.HudWindowRoot;
import com.smousseur.orbitlab.ui.UiKit;
import com.smousseur.orbitlab.ui.form.FormStyles;
import com.smousseur.orbitlab.ui.form.WindowHeader;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Non-modal HUD widget anchored top-left that lists READY missions and lets the user toggle each
 * mission's visibility and telemetry focus. The widget is purely presentation; routing of UI
 * actions to the rest of the app is done via callbacks set by {@code MissionDisplayPanelAppState}.
 */
public final class MissionDisplayPanelWidget implements AutoCloseable {

  /** Space between the panel's position and what it draws, above and below. */
  private static final float OUTER_Y = 5f;

  /** Height kept above the time capsule when the panel is moved: down to the foot of the header. */
  public static final float HEADER_BAND = OUTER_Y + WindowHeader.HEIGHT;

  static final float WINDOW_WIDTH = 350f;
  static final float WINDOW_HEIGHT = 232f;

  private static final float HEADER_GAP = 12f;
  private static final float PAD_X = 16f;
  static final float BODY_HEIGHT = 120f;
  private static final int PAGE_SIZE = 3;
  private static final float FOOTER_GAP = 4f;

  /** What the panel says while no mission is ready to be shown. */
  static final String EMPTY_TEXT = "No computed mission yet";

  private final MissionContext missionContext;
  private final WindowPlaces places;
  private final Container root;
  private final Container content;
  private final Container body;
  private final DisplayPanelFooter footer;
  private final Container footerGap;
  private Container listContainer;
  private int pageIndex = 0;

  private boolean attached = false;
  private boolean visible = true;

  /** Null until the first look at the missions, so that an empty list is drawn as one. */
  private List<RowSnapshot> lastSnapshot;

  private Runnable onManageClicked = () -> {};
  private Runnable onClose = () -> {};
  private Runnable onHideAll = () -> {};
  private RowListener rowListener =
      new RowListener() {
        @Override
        public void onToggleTelemetry(MissionId missionId, boolean currentlyTelemetered) {}

        @Override
        public void onToggleVisibility(MissionId missionId) {}
      };

  /** Listener for row-level actions exposed by the widget. */
  public interface RowListener {
    void onToggleTelemetry(MissionId missionId, boolean currentlyTelemetered);

    void onToggleVisibility(MissionId missionId);
  }

  public MissionDisplayPanelWidget(ApplicationContext context) {
    Objects.requireNonNull(context, "context");
    this.missionContext = context.missionContext();
    this.places = context.windowPlaces();

    root = new Container(new BoxLayout(Axis.Y, FillMode.None), FormStyles.STYLE);
    root.setPreferredSize(new Vector3f(WINDOW_WIDTH, WINDOW_HEIGHT, 0));
    root.setBackground(FormStyles.shellBg());
    FormStyles.clearMargin(root.getBackground());
    root.setInsetsComponent(new InsetsComponent(new Insets3f(OUTER_Y, 0, OUTER_Y, 0)));
    UiKit.shield(root);
    HudWindowRoot.mark(root, HudWindow.MISSION_PANEL, HEADER_BAND, places);

    WindowHeader header = new WindowHeader("MISSIONS", WINDOW_WIDTH, () -> onClose.run());
    header.addAction("Manage", () -> onManageClicked.run());
    root.addChild(header.getNode());
    root.addChild(UiKit.vSpacer(HEADER_GAP));

    content = root.addChild(new Container(new BoxLayout(Axis.Y, FillMode.None), FormStyles.STYLE));
    content.setBackground(null);
    content.setInsetsComponent(new InsetsComponent(new Insets3f(0, PAD_X, 0, PAD_X)));

    body = new Container(new BoxLayout(Axis.Y, FillMode.None), FormStyles.STYLE);
    body.setBackground(null);
    body.setPreferredSize(new Vector3f(WINDOW_WIDTH - 2 * PAD_X, BODY_HEIGHT, 0));
    content.addChild(body);

    listContainer = newListContainer();

    footer = new DisplayPanelFooter(WINDOW_WIDTH);
    footer.setOnHideAll(() -> onHideAll.run());
    footer.setOnPrev(
        () -> {
          if (pageIndex > 0) {
            pageIndex--;
            rebuildBody(lastSnapshot);
          }
        });
    footer.setOnNext(
        () -> {
          pageIndex++;
          rebuildBody(lastSnapshot);
        });
    footerGap = UiKit.vSpacer(FOOTER_GAP);
  }

  private Container newListContainer() {
    Container c = new Container(new BoxLayout(Axis.Y, FillMode.None), FormStyles.STYLE);
    c.setBackground(null);
    return c;
  }

  /** Attach to the given GUI node and make visible. */
  public void attachTo(Node parent) {
    if (!attached) {
      parent.attachChild(root);
      attached = true;
    }
    visible = true;
  }

  @Override
  public void close() {
    if (attached) {
      root.removeFromParent();
      attached = false;
    }
    visible = false;
  }

  public boolean isVisible() {
    return visible;
  }

  public void setVisible(boolean v) {
    if (v == visible) return;
    visible = v;
    if (v) {
      if (!attached) return; // attachTo() must be called first
      // ensure node is attached visually; attachTo handles attachment, here we just toggle
      // by reattaching root to its previous parent if needed.
      // attached==true means root is in the scene graph; nothing to do.
    } else {
      if (attached) {
        // detach but keep "attached" semantic for re-show? We'll just remove from parent.
        root.removeFromParent();
        attached = false;
      }
    }
  }

  /**
   * Reattach this widget to its parent node if it was hidden. Combined helper for callers that keep
   * the parent reference.
   */
  public void show(Node parent) {
    if (!attached) {
      parent.attachChild(root);
      attached = true;
    }
    visible = true;
  }

  public void setOnManageClicked(Runnable r) {
    this.onManageClicked = r != null ? r : () -> {};
  }

  /**
   * @param r run when the cross of the header is clicked
   */
  public void setOnClose(Runnable r) {
    this.onClose = r != null ? r : () -> {};
  }

  public void setOnHideAll(Runnable r) {
    this.onHideAll = r != null ? r : () -> {};
  }

  public void setRowListener(RowListener listener) {
    this.rowListener = Objects.requireNonNull(listener, "listener");
  }

  /**
   * Places the panel where the user left it, or, when it was never moved, top-left, under the band
   * at the top of the screen, the way the telemetry window stands in the other corner.
   *
   * @param screenWidth width of the render surface in pixels
   * @param screenHeight height of the render surface in pixels
   * @param topOffset pixels between the top of the screen and the top of the panel
   */
  public void layoutTopLeft(int screenWidth, int screenHeight, float topOffset) {
    Vector2f topLeft = new Vector2f(AppStyles.HUD_MARGIN_PX, screenHeight - topOffset);
    HudWindowRoot.place(root, places, topLeft, screenWidth, screenHeight);
  }

  /**
   * Draws the panel at the depth the window list assigned to it.
   *
   * @param z the depth
   */
  public void setDepth(float z) {
    HudWindowRoot.setDepth(root, z);
  }

  /**
   * @return the rectangle the panel draws on, as it is now; empty while it is not on screen
   */
  public ScreenRect drawnArea() {
    return attached ? HudWindowRoot.drawnArea(root) : ScreenRect.EMPTY;
  }

  /** Called every frame; rebuilds the body only when the snapshot key changes. */
  public void update() {
    if (!attached) return;
    List<RowSnapshot> snapshot = buildSnapshot();
    if (!snapshot.equals(lastSnapshot)) {
      lastSnapshot = snapshot;
      rebuildBody(snapshot);
    }
  }

  private List<RowSnapshot> buildSnapshot() {
    List<RowSnapshot> snapshot = new ArrayList<>();
    MissionId telemeteredId = missionContext.getTelemetryFocusMissionId();
    for (MissionEntry entry : missionContext.getMissions()) {
      if (entry.mission().getStatus() != MissionStatus.READY) continue;
      ColorRGBA c = entry.getColor() != null ? entry.getColor() : ColorRGBA.Cyan;
      snapshot.add(
          new RowSnapshot(
              entry.id(),
              entry.mission().getName(),
              entry.mission().getStatus(),
              c,
              entry.isVisible(),
              entry.id().equals(telemeteredId),
              subtitleFor(entry)));
    }
    return snapshot;
  }

  private static String subtitleFor(MissionEntry entry) {
    return entry.mission().getObjective().body().name();
  }

  private void rebuildBody(List<RowSnapshot> snapshot) {
    body.clearChildren();
    listContainer = newListContainer();

    int total = snapshot.size();
    if (total == 0) {
      body.addChild(emptySentence());
      content.removeChild(footerGap);
      content.removeChild(footer.getNode());
      return;
    }
    int pageCount = Math.max(1, (total + PAGE_SIZE - 1) / PAGE_SIZE);
    pageIndex = Math.min(Math.max(0, pageIndex), pageCount - 1);
    int from = pageIndex * PAGE_SIZE;
    int to = Math.min(from + PAGE_SIZE, total);

    int visibleCount = 0;
    for (RowSnapshot s : snapshot) {
      if (s.visible()) visibleCount++;
    }
    for (int i = from; i < to; i++) {
      DisplayRow row = new DisplayRow(snapshot.get(i), WINDOW_WIDTH - 2 * PAD_X, rowListener);
      listContainer.addChild(row.getNode());
    }
    body.addChild(listContainer);

    if (footer.getNode().getParent() == null) {
      content.addChild(footerGap);
      content.addChild(footer.getNode());
    }
    footer.refresh(visibleCount, pageIndex, pageCount);
  }

  /**
   * Says why the list is empty, in the middle of its place, as the mission list says it has no
   * mission yet. The panel lists the missions ready to be shown: one being computed, or one that
   * failed, is not one of them.
   */
  private Container emptySentence() {
    float width = WINDOW_WIDTH - 2 * PAD_X;
    Label sentence = new Label(EMPTY_TEXT, FormStyles.STYLE);
    sentence.setFont(UiKit.sora(13));
    sentence.setColor(FormStyles.TEXT_PRIMARY);
    sentence.setTextHAlignment(HAlignment.Center);
    float height = sentence.getPreferredSize().y;
    sentence.setPreferredSize(new Vector3f(width, height, 0));

    Container place = new Container(new BoxLayout(Axis.Y, FillMode.None), FormStyles.STYLE);
    place.setBackground(null);
    place.addChild(UiKit.vSpacer((BODY_HEIGHT - height) / 2f));
    place.addChild(sentence);
    return place;
  }

  /**
   * Row snapshot key — equality drives whether the body needs a rebuild. Carries both the id (what
   * the row's actions target) and the name (what the row displays), since names may be duplicated.
   */
  public record RowSnapshot(
      MissionId missionId,
      String name,
      MissionStatus status,
      ColorRGBA color,
      boolean visible,
      boolean telemetered,
      String subtitle) {}
}
