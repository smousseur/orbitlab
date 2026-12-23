package com.smousseur.orbitlab.ui.mission.panel;

import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.simsilica.lemur.Axis;
import com.simsilica.lemur.Button;
import com.simsilica.lemur.Container;
import com.simsilica.lemur.FillMode;
import com.simsilica.lemur.HAlignment;
import com.simsilica.lemur.Insets3f;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.Panel;
import com.simsilica.lemur.component.BoxLayout;
import com.simsilica.lemur.component.InsetsComponent;
import com.simsilica.lemur.component.QuadBackgroundComponent;
import com.smousseur.orbitlab.simulation.mission.MissionId;
import com.smousseur.orbitlab.simulation.mission.OptimizationType;
import com.smousseur.orbitlab.simulation.mission.context.MissionEntry;
import com.smousseur.orbitlab.ui.UiKit;
import com.smousseur.orbitlab.ui.component.ActionButton;
import com.smousseur.orbitlab.ui.component.ActionButton.Look;
import com.smousseur.orbitlab.ui.form.FormStyles;
import com.smousseur.orbitlab.ui.mission.component.PaginationBar;
import java.util.ArrayList;
import java.util.List;

public class MissionListView {

  public interface RowListener {
    void onSelect(MissionId missionId);

    void onEdit(MissionId missionId);

    void onCompute(MissionId missionId);

    void onStop(MissionId missionId);

    void onSetMode(MissionId missionId, OptimizationType type);

    void onDelete(MissionId missionId);
  }

  private static final float PAD_X = 32f;
  private static final float PAD_Y = 20f;
  private static final float COL_NAME = 220f;
  private static final float COL_TYPE = 90f;
  private static final float COL_STATUS = 130f;
  private static final float ACTIONS_TITLE_W = 60f;
  private static final float NEW_MISSION_BTN_W = 130f;
  private static final float ACTIONS_BAR_H = ActionButton.COMPACT_HEIGHT;
  private static final float ACTIONS_BAR_GAP = 16f;
  private static final float PAGINATION_WIDTH = 150f;
  private static final int PAGE_SIZE = 7;
  private static final float SENTENCE_H = 24f;

  record ColumnLayout(float name, float type, float status, float actions) {
    float totalWidth() {
      return name + type + status + actions;
    }
  }

  private final Container root;
  private final Container actionsBar;
  private final Container paginationSlot;

  /** What is under the bar once there is a mission: the titles, then the rows. */
  private final Container table;

  private final Container listContainer;

  /** What is under the bar until then. */
  private final Container firstStep;

  private final PaginationBar pagination;
  private final ColumnLayout columns;
  private final float innerWidth;

  /** The blue button is the next step of an empty list, and one action among others after that. */
  private final Button firstMissionButton = buildNewMissionButton(Look.PRIMARY);

  private final Button newMissionButton = buildNewMissionButton(Look.OUTLINE);

  private Runnable onNewMission = () -> {};
  private MissionListView.RowListener rowListener = noopRowListener();

  private int pageIndex = 0;
  private List<MissionEntry> lastEntries = List.of();

  /** The rows currently on screen, retained because they animate. */
  private final List<MissionRow> rows = new ArrayList<>();

  private MissionId lastSelectedId;

  public MissionListView(float width, float height) {
    this.innerWidth = width - 2 * PAD_X;
    float actionsW = innerWidth - COL_NAME - COL_TYPE - COL_STATUS;
    this.columns = new ColumnLayout(COL_NAME, COL_TYPE, COL_STATUS, actionsW);

    root = new Container(new BoxLayout(Axis.Y, FillMode.None));
    root.setBackground(null);
    root.setPreferredSize(new Vector3f(width, height, 0));
    root.setInsetsComponent(new InsetsComponent(new Insets3f(PAD_Y, PAD_X, PAD_Y, PAD_X)));

    actionsBar = root.addChild(new Container(new BoxLayout(Axis.X, FillMode.None)));
    actionsBar.setBackground(null);
    actionsBar.setPreferredSize(new Vector3f(innerWidth, ACTIONS_BAR_H, 0));

    paginationSlot = new Container(new BoxLayout(Axis.X, FillMode.None));
    paginationSlot.setBackground(null);
    paginationSlot.setPreferredSize(new Vector3f(PAGINATION_WIDTH, ACTIONS_BAR_H, 0));
    actionsBar.addChild(paginationSlot);

    pagination = new PaginationBar(PAGINATION_WIDTH, ACTIONS_BAR_H);
    pagination.setOnPrev(
        () -> {
          if (pageIndex > 0) {
            pageIndex--;
            rebuildList();
          }
        });
    pagination.setOnNext(
        () -> {
          pageIndex++;
          rebuildList();
        });

    actionsBar.addChild(UiKit.hSpacer(innerWidth - PAGINATION_WIDTH - NEW_MISSION_BTN_W));
    root.addChild(UiKit.vSpacer(ACTIONS_BAR_GAP));

    table = new Container(new BoxLayout(Axis.Y, FillMode.None));
    table.setBackground(null);
    table.setInsets(new Insets3f(0, 0, 0, 0));

    Container columnHeader = table.addChild(new Container(new BoxLayout(Axis.X, FillMode.None)));
    columnHeader.setBackground(null);
    columnHeader.setPreferredSize(new Vector3f(innerWidth, 14f, 0));
    columnHeader.addChild(UiKit.hSpacer(MissionRow.NAME_START));
    columnHeader.addChild(columnHeaderLabel("NAME", MissionRow.nameWidth(columns)));
    columnHeader.addChild(columnHeaderLabel("TYPE", COL_TYPE));
    columnHeader.addChild(columnHeaderLabel("STATUS", COL_STATUS));
    columnHeader.addChild(UiKit.hSpacer(RowActionIcons.PENCIL_MARGIN));
    columnHeader.addChild(columnHeaderLabel("ACTIONS", ACTIONS_TITLE_W));

    table.addChild(UiKit.vSpacer(6));
    table.addChild(divider());
    table.addChild(UiKit.vSpacer(6));

    listContainer = table.addChild(new Container(new BoxLayout(Axis.Y, FillMode.None)));
    listContainer.setBackground(null);
    listContainer.setPreferredSize(new Vector3f(innerWidth, 0, 0));

    firstStep = buildFirstStep(height - 2 * PAD_Y - ACTIONS_BAR_H - ACTIONS_BAR_GAP);
  }

  public Container getNode() {
    return root;
  }

  public void setOnNewMission(Runnable action) {
    this.onNewMission = action != null ? action : () -> {};
  }

  public void setRowListener(MissionListView.RowListener listener) {
    this.rowListener = listener != null ? listener : noopRowListener();
  }

  /**
   * Advances what the visible rows animate, without rebuilding any of them.
   *
   * @param tpf the frame time in seconds
   */
  public void update(float tpf) {
    for (MissionRow row : rows) {
      row.update(tpf);
    }
  }

  /**
   * Shows the missions as they are now. The list goes to the page of the selected mission when the
   * selection is not the one it last showed, and stays where the arrows left it otherwise.
   *
   * @param entries the missions of the session
   * @param selectedMissionId the selected one, or {@code null}
   */
  public void refresh(List<MissionEntry> entries, MissionId selectedMissionId) {
    if (selectedMissionId != null && !selectedMissionId.equals(lastSelectedId)) {
      for (int i = 0; i < entries.size(); i++) {
        if (entries.get(i).id().equals(selectedMissionId)) {
          pageIndex = i / PAGE_SIZE;
        }
      }
    }
    this.lastEntries = entries;
    this.lastSelectedId = selectedMissionId;
    rebuildList();
  }

  private void rebuildList() {
    listContainer.clearChildren();
    rows.clear();

    int total = lastEntries.size();
    int pageCount = Math.max(1, (total + PAGE_SIZE - 1) / PAGE_SIZE);
    pageIndex = Math.min(Math.max(0, pageIndex), pageCount - 1);

    boolean showPagination = pageCount > 1;
    boolean attached = pagination.getNode().getParent() != null;
    if (showPagination) {
      if (!attached) paginationSlot.addChild(pagination.getNode());
      pagination.refresh(pageIndex, pageCount);
    } else if (attached) {
      paginationSlot.clearChildren();
    }

    boolean empty = total == 0;
    swap(
        actionsBar,
        empty ? newMissionButton : firstMissionButton,
        empty ? firstMissionButton : newMissionButton);
    swap(root, empty ? table : firstStep, empty ? firstStep : table);

    int from = pageIndex * PAGE_SIZE;
    int to = Math.min(from + PAGE_SIZE, total);
    for (int i = from; i < to; i++) {
      MissionEntry entry = lastEntries.get(i);
      boolean selected = entry.id().equals(lastSelectedId);
      MissionRow row = new MissionRow(entry, columns, selected, rowListener);
      rows.add(row);
      listContainer.addChild(row.getNode());
      if (i < to - 1) {
        listContainer.addChild(divider());
      }
    }
  }

  /** Puts one element at the end of its parent, in place of another one or of nothing. */
  private static void swap(Container parent, Panel leaving, Panel coming) {
    if (coming.getParent() != null) {
      return;
    }
    leaving.removeFromParent();
    parent.addChild(coming);
  }

  private Button buildNewMissionButton(Look look) {
    Button btn = new ActionButton("+ New mission", look, NEW_MISSION_BTN_W, ACTIONS_BAR_H);
    btn.addClickCommands(src -> onNewMission.run());
    return btn;
  }

  /** The two sentences of an empty list, in the middle of the given height. */
  private Container buildFirstStep(float height) {
    Container sentences = new Container(new BoxLayout(Axis.Y, FillMode.None));
    sentences.setBackground(null);
    sentences.setInsets(new Insets3f(0, 0, 0, 0));
    sentences.addChild(UiKit.vSpacer((height - 2 * SENTENCE_H) / 2f));
    sentences.addChild(sentence("No missions yet", FormStyles.TEXT_PRIMARY));
    sentences.addChild(sentence("Create your first mission", FormStyles.TEXT_SECONDARY));
    return sentences;
  }

  private Label sentence(String text, ColorRGBA color) {
    Label sentence = new Label(text, FormStyles.STYLE);
    sentence.setFont(UiKit.sora(13));
    sentence.setColor(color);
    sentence.setTextHAlignment(HAlignment.Center);
    sentence.setPreferredSize(new Vector3f(innerWidth, SENTENCE_H, 0));
    return sentence;
  }

  private Label columnHeaderLabel(String text, float width) {
    Label l = new Label(text, FormStyles.STYLE);
    l.setFont(UiKit.ibmPlexMono(10));
    l.setColor(FormStyles.TEXT_LO);
    l.setPreferredSize(new Vector3f(width, 12, 0));
    l.setTextHAlignment(HAlignment.Left);
    return l;
  }

  private Container divider() {
    Container d = new Container();
    d.setPreferredSize(new Vector3f(innerWidth, 1, 0));
    d.setBackground(new QuadBackgroundComponent(FormStyles.BORDER));
    return d;
  }

  private static MissionListView.RowListener noopRowListener() {
    return new MissionListView.RowListener() {
      @Override
      public void onSelect(MissionId missionId) {}

      @Override
      public void onEdit(MissionId missionId) {}

      @Override
      public void onCompute(MissionId missionId) {}

      @Override
      public void onStop(MissionId missionId) {}

      @Override
      public void onSetMode(MissionId missionId, OptimizationType type) {}

      @Override
      public void onDelete(MissionId missionId) {}
    };
  }
}
