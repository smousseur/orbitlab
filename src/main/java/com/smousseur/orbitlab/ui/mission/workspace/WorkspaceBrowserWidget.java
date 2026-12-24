package com.smousseur.orbitlab.ui.mission.workspace;

import com.jme3.font.BitmapFont;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.scene.Node;
import com.simsilica.lemur.Axis;
import com.simsilica.lemur.Button;
import com.simsilica.lemur.Container;
import com.simsilica.lemur.FillMode;
import com.simsilica.lemur.HAlignment;
import com.simsilica.lemur.Insets3f;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.VAlignment;
import com.simsilica.lemur.component.BoxLayout;
import com.simsilica.lemur.component.InsetsComponent;
import com.simsilica.lemur.component.QuadBackgroundComponent;
import com.simsilica.lemur.component.TbtQuadBackgroundComponent;
import com.smousseur.orbitlab.app.ScreenRect;
import com.smousseur.orbitlab.engine.events.WorkspaceBrowserMode;
import com.smousseur.orbitlab.ui.HudWindowRoot;
import com.smousseur.orbitlab.ui.UiKit;
import com.smousseur.orbitlab.ui.UiLayers;
import com.smousseur.orbitlab.ui.component.ActionButton;
import com.smousseur.orbitlab.ui.component.ActionButton.Look;
import com.smousseur.orbitlab.ui.component.Hover;
import com.smousseur.orbitlab.ui.component.OneLineName;
import com.smousseur.orbitlab.ui.component.TextFit;
import com.smousseur.orbitlab.ui.component.ValueField;
import com.smousseur.orbitlab.ui.form.FormStyles;
import com.smousseur.orbitlab.ui.form.ModalBackdrop;
import com.smousseur.orbitlab.ui.form.ModalPlacement;
import com.smousseur.orbitlab.ui.form.WindowHeader;
import com.smousseur.orbitlab.ui.mission.component.PaginationBar;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * The workspace browser: one modal window in two modes.
 *
 * <p>Placement and skinning only, and it does not even hold the model: which row is selected,
 * whether the confirm button is live and whether confirming would overwrite something are decided
 * by {@code WorkspaceBrowserModel} and <b>pushed in</b> by the app state, the way {@code
 * AppMenuBar} is driven by {@code AppMenuModel}. That is what keeps the rules in a class a test can
 * reach without a render loop — and what keeps the {@code ui} package from depending on {@code
 * states}.
 *
 * <p>It is modal, unlike the mission management window: replacing the session is not something to
 * do with half an eye on a list that keeps moving underneath. The backdrop shields the scene and
 * the window can still be dragged, so it can be moved off whatever the user wants to look at before
 * confirming.
 */
public class WorkspaceBrowserWidget implements AutoCloseable {

  private static final float WIDTH = 620f;
  private static final float HEIGHT = 464f;
  private static final float PAD_X = 28f;
  private static final float FOOTER_PAD_Y = 10f;
  private static final float FOOTER_HEIGHT = 76f;

  /** Air between the edge of the footer strip and what stands on it, which centres the buttons. */
  private static final float STRIP_PAD =
      (FOOTER_HEIGHT - 2 * FOOTER_PAD_Y - ActionButton.HEIGHT) / 2f;

  private static final float ROW_HEIGHT = 34f;
  private static final float BUTTON_GAP = 12f;
  private static final float PAGINATION_WIDTH = 150f;

  private static final float GAP = 6f;
  private static final float COLUMN_HEADER_HEIGHT = 14f;
  private static final float DIVIDER_HEIGHT = 1f;

  /** Height of the icon-and-label row above the name field, measured a little generously. */
  private static final float FIELD_LABEL_HEIGHT = 18f;

  /** Air between the list and the name-field block below it. */
  private static final float FIELD_BLOCK_GAP = 14f;

  private static final float BODY_PAD_TOP = 16f;
  private static final float BODY_PAD_BOTTOM = 12f;

  /** How many lines the reason of an unreadable folder may take, as on a notice card. */
  private static final int REASON_LINES = 3;

  /** Kept free at the end of the column of the name, so that a cut one does not touch the date. */
  private static final float NAME_END_GAP = 12f;

  private static final float COL_SAVED = 170f;
  private static final float COL_MISSIONS = 90f;

  private final ModalBackdrop backdrop;
  private final Container root;
  private final ModalPlacement placement;
  private final Container listContainer;
  private final Container paginationSlot;
  private final PaginationBar pagination;
  private final Button confirmButton;
  private final float depth;
  private final float innerWidth;
  private final int pageSize;

  /** Null in {@link WorkspaceBrowserMode#OPEN}, where there is no name to type. */
  private final ValueField nameField;

  private Runnable onCancel = () -> {};
  private Runnable onHelp = () -> {};
  private Runnable onConfirm = () -> {};
  private Consumer<String> onRowClicked = name -> {};
  private Consumer<String> onNameChanged = name -> {};

  private List<Row> rows = List.of();
  private String selectedName;
  private String folderError;

  /** What the field held when it was last read, so a change is a change the user made. */
  private String lastReadName = "";

  private int pageIndex = 0;
  private boolean visible = false;

  /**
   * One line of the list. The window draws it and reports clicks by name; what a name means is the
   * app state's business.
   *
   * @param name the workspace name, without extension
   * @param savedAt when it was written, or {@code null} when the file says nothing
   * @param missionCount how many missions it holds
   */
  public record Row(String name, String savedAt, int missionCount) {
    public Row {
      Objects.requireNonNull(name, "name");
    }
  }

  /**
   * @param mode which mode the window opens in; it never changes afterwards
   */
  public WorkspaceBrowserWidget(WorkspaceBrowserMode mode) {
    this(mode, false);
  }

  /**
   * @param mode which mode the window opens in; it never changes afterwards
   * @param isOverAModal whether another modal is up, which this one is then drawn in front of
   */
  public WorkspaceBrowserWidget(WorkspaceBrowserMode mode, boolean isOverAModal) {
    Objects.requireNonNull(mode, "mode");
    this.depth = isOverAModal ? UiLayers.MODAL_OVER_MODAL : UiLayers.MODAL;
    this.innerWidth = WIDTH - 2 * PAD_X;
    this.pageSize = pageSizeFor(mode);

    backdrop =
        new ModalBackdrop(
            isOverAModal ? UiLayers.MODAL_OVER_MODAL_BACKDROP : UiLayers.MODAL_BACKDROP);

    root = new Container(new BoxLayout(Axis.Y, FillMode.None), FormStyles.STYLE);
    root.setPreferredSize(new Vector3f(WIDTH, HEIGHT, 0));
    root.setBackground(FormStyles.shellBg());
    root.getInsetsComponent().setInsets(new Insets3f(0, 0, 0, 0));
    root.setBorder(null);
    FormStyles.clearMargin(root.getBackground());

    placement = new ModalPlacement(root, WindowHeader.HEIGHT, depth);

    WindowHeader header =
        new WindowHeader(
            mode == WorkspaceBrowserMode.OPEN ? "OPEN WORKSPACE" : "SAVE WORKSPACE",
            WIDTH,
            () -> onCancel.run());
    header.addHelp(() -> onHelp.run());
    root.addChild(header.getNode());

    Container body = root.addChild(new Container(new BoxLayout(Axis.Y, FillMode.None)));
    body.setBackground(null);
    body.setPreferredSize(new Vector3f(WIDTH, HEIGHT - WindowHeader.HEIGHT - FOOTER_HEIGHT, 0));
    body.setInsetsComponent(
        new InsetsComponent(new Insets3f(BODY_PAD_TOP, PAD_X, BODY_PAD_BOTTOM, PAD_X)));

    body.addChild(columnHeader());
    body.addChild(UiKit.vSpacer(GAP));
    body.addChild(divider());
    body.addChild(UiKit.vSpacer(GAP));

    listContainer = body.addChild(new Container(new BoxLayout(Axis.Y, FillMode.None)));
    listContainer.setBackground(null);
    // Reserved, not measured from its children. Without this the block below rides up whenever the
    // list is short — an empty folder put the name field directly under the column header, halfway
    // up an otherwise empty window.
    listContainer.setPreferredSize(new Vector3f(innerWidth, pageSize * ROW_HEIGHT, 0));

    if (mode == WorkspaceBrowserMode.SAVE) {
      body.addChild(UiKit.vSpacer(FIELD_BLOCK_GAP));
      body.addChild(UiKit.fieldLabelRow("WORKSPACE NAME", "lbl-edit"));
      body.addChild(UiKit.vSpacer(GAP));
      nameField = new ValueField(innerWidth, null, null);
      body.addChild(nameField.getNode());
    } else {
      nameField = null;
    }

    Container footer = root.addChild(new Container(new BoxLayout(Axis.X, FillMode.None)));
    QuadBackgroundComponent strip = FormStyles.footerBg();
    strip.setMargin(STRIP_PAD, STRIP_PAD);
    footer.setBackground(strip);
    footer.setPreferredSize(new Vector3f(WIDTH, FOOTER_HEIGHT, 0));
    footer.setInsetsComponent(
        new InsetsComponent(new Insets3f(FOOTER_PAD_Y, PAD_X, FOOTER_PAD_Y, PAD_X)));

    // The pager lives in the footer rather than above the list: a band reserved at the top for a
    // control that only appears past one page is an empty stripe the rest of the time, and this
    // window has no second control to put beside it.
    paginationSlot = new Container(new BoxLayout(Axis.X, FillMode.None));
    paginationSlot.setBackground(null);
    paginationSlot.setPreferredSize(new Vector3f(PAGINATION_WIDTH, ActionButton.HEIGHT, 0));
    footer.addChild(paginationSlot);

    pagination = new PaginationBar(PAGINATION_WIDTH, ActionButton.HEIGHT);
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

    float clusterWidth = 2 * ActionButton.WIDTH + BUTTON_GAP;
    footer.addChild(
        UiKit.hSpacer(Math.max(0f, innerWidth - 2 * STRIP_PAD - PAGINATION_WIDTH - clusterWidth)));
    Button cancelButton = footer.addChild(new ActionButton("Cancel", Look.OUTLINE));
    cancelButton.addClickCommands(src -> onCancel.run());
    footer.addChild(UiKit.hSpacer(BUTTON_GAP));
    confirmButton =
        footer.addChild(
            new ActionButton(mode == WorkspaceBrowserMode.OPEN ? "Open" : "Save", Look.PRIMARY));
    confirmButton.addClickCommands(src -> onConfirm.run());
    confirmButton.setEnabled(false);

    rebuildList();
  }

  /**
   * How many rows fit, derived from what is left rather than chosen.
   *
   * <p>{@code BoxLayout} in {@code FillMode.None} neither shrinks nor clips its children: a list
   * one row too tall does not scroll, it draws over the footer. Computing the count from the space
   * that remains — instead of writing two numbers down and keeping them in step with every change
   * of padding — is what makes that impossible to get wrong later. Save mode gives up the room the
   * name field and its label take, which is worth about two rows.
   */
  private static int pageSizeFor(WorkspaceBrowserMode mode) {
    float bodyInner = HEIGHT - WindowHeader.HEIGHT - FOOTER_HEIGHT - BODY_PAD_TOP - BODY_PAD_BOTTOM;
    float aboveList = COLUMN_HEADER_HEIGHT + GAP + DIVIDER_HEIGHT + GAP;
    float belowList =
        mode == WorkspaceBrowserMode.SAVE
            ? FIELD_BLOCK_GAP + FIELD_LABEL_HEIGHT + GAP + ValueField.HEIGHT
            : 0f;
    return (int) ((bodyInner - aboveList - belowList) / ROW_HEIGHT);
  }

  /**
   * @param modalNode the node modals live in — {@code guiGraph().getModalNode()}
   */
  public void attachTo(Node modalNode) {
    modalNode.attachChild(backdrop.getNode());
    modalNode.attachChild(root);
    visible = true;
  }

  @Override
  public void close() {
    backdrop.getNode().removeFromParent();
    root.removeFromParent();
    visible = false;
  }

  public boolean isVisible() {
    return visible;
  }

  /**
   * @return the depth the window is drawn at
   */
  public float depth() {
    return depth;
  }

  /**
   * @return the rectangle the window covers on the screen, its backdrop left out
   */
  public ScreenRect drawnArea() {
    return HudWindowRoot.drawnArea(root);
  }

  /**
   * Advances the window: places it on the first frame, and reports what the user typed.
   *
   * <p>The field is polled rather than listened to. Lemur delivers no change event a caller can
   * hang a predicate on, and the confirm button has to follow the name letter by letter — a poll of
   * one string per frame is the honest price of that.
   */
  public void update(float tpf, Camera cam) {
    if (!visible) return;
    backdrop.update(cam);
    placement.update(cam.getWidth(), cam.getHeight());

    if (nameField != null) {
      String typed = nameField.getText();
      if (!typed.equals(lastReadName)) {
        lastReadName = typed;
        onNameChanged.accept(typed);
      }
    }
  }

  /**
   * Replaces the list and the highlighted row.
   *
   * @param rows the workspaces to draw, in listing order
   * @param selectedName the highlighted row, or {@code null} when none is
   */
  public void setRows(List<Row> rows, String selectedName) {
    this.rows = List.copyOf(Objects.requireNonNull(rows, "rows"));
    this.selectedName = selectedName;
    rebuildList();
  }

  /**
   * Says why the list is empty when the folder could not be read. Drawn on the next {@link
   * #setRows}, and only while there is no row.
   *
   * @param reason why the folder could not be read, or {@code null} when it could
   */
  public void setFolderError(String reason) {
    this.folderError = reason;
  }

  /**
   * Greys the confirm button out, or lights it up.
   *
   * @param enabled whether confirming would do anything
   */
  public void setConfirmEnabled(boolean enabled) {
    confirmButton.setEnabled(enabled);
  }

  /**
   * Writes the name field, which is how clicking a row fills it in save mode. A no-op in open mode,
   * where there is no field.
   *
   * @param name the text to show
   */
  public void setName(String name) {
    if (nameField == null) return;
    String value = name == null ? "" : name;
    lastReadName = value;
    nameField.setText(value);
  }

  /** Called with the name of a clicked row. */
  public void setOnRowClicked(Consumer<String> action) {
    this.onRowClicked = action != null ? action : name -> {};
  }

  /** Called with the field's content whenever the user changes it. */
  public void setOnNameChanged(Consumer<String> action) {
    this.onNameChanged = action != null ? action : name -> {};
  }

  /** Action run on Cancel, on the close icon and on ESC. The caller closes the window. */
  public void setOnCancel(Runnable action) {
    this.onCancel = action != null ? action : () -> {};
  }

  /** Action run on the header's "?". */
  public void setOnHelp(Runnable action) {
    this.onHelp = action != null ? action : () -> {};
  }

  /**
   * Action run on the confirm button, and only while it is enabled. What the confirmation acts on
   * is the caller's business — the window never decided it.
   */
  public void setOnConfirm(Runnable action) {
    this.onConfirm = action != null ? action : () -> {};
  }

  private void rebuildList() {
    listContainer.clearChildren();

    int total = rows.size();
    int pageCount = Math.max(1, (total + pageSize - 1) / pageSize);
    pageIndex = Math.min(Math.max(0, pageIndex), pageCount - 1);

    boolean attached = pagination.getNode().getParent() != null;
    if (pageCount > 1) {
      if (!attached) paginationSlot.addChild(pagination.getNode());
      pagination.refresh(pageIndex, pageCount);
    } else if (attached) {
      paginationSlot.clearChildren();
    }

    if (total == 0 && folderError != null) {
      listContainer.addChild(unreadableFolder());
      return;
    }
    if (total == 0) {
      Label empty = listContainer.addChild(new Label("No saved workspace", FormStyles.STYLE));
      empty.setFont(UiKit.sora(13));
      empty.setColor(FormStyles.TEXT_LO);
      empty.setTextHAlignment(HAlignment.Center);
      empty.setTextVAlignment(VAlignment.Center);
      // Sized to the whole reserved area rather than to one line: the message then sits in the
      // middle of the empty list instead of hanging off the divider above it.
      empty.setPreferredSize(new Vector3f(innerWidth, pageSize * ROW_HEIGHT, 0));
      return;
    }

    int from = pageIndex * pageSize;
    int to = Math.min(from + pageSize, total);
    for (int i = from; i < to; i++) {
      listContainer.addChild(buildRow(rows.get(i)));
    }
  }

  /**
   * The place of the list, saying the folder could not be read and why: the reason in the font of
   * the dates, cut to a few lines as a notice card cuts it, and the whole in the middle of the
   * list.
   */
  private Container unreadableFolder() {
    BitmapFont reasonFont = UiKit.ibmPlexMono(11);
    Label title =
        centred("Cannot read the workspace folder", UiKit.sora(13), FormStyles.TEXT_PRIMARY);
    List<Label> reason =
        TextFit.wrap(folderError, innerWidth, REASON_LINES, reasonFont::getLineWidth).stream()
            .map(line -> centred(line, reasonFont, FormStyles.TEXT_SECONDARY))
            .toList();
    float height = title.getPreferredSize().y + GAP;
    for (Label line : reason) {
      height += line.getPreferredSize().y;
    }

    Container told = new Container(new BoxLayout(Axis.Y, FillMode.None), FormStyles.STYLE);
    told.setBackground(null);
    told.setPreferredSize(new Vector3f(innerWidth, pageSize * ROW_HEIGHT, 0));
    told.addChild(UiKit.vSpacer(Math.max(0f, (pageSize * ROW_HEIGHT - height) / 2f)));
    told.addChild(title);
    told.addChild(UiKit.vSpacer(GAP));
    reason.forEach(told::addChild);
    return told;
  }

  private Label centred(String text, BitmapFont font, ColorRGBA color) {
    Label label = new Label(text, FormStyles.STYLE);
    label.setFont(font);
    label.setColor(color);
    label.setTextHAlignment(HAlignment.Center);
    label.setPreferredSize(new Vector3f(innerWidth, label.getPreferredSize().y, 0));
    return label;
  }

  private Container buildRow(Row entry) {
    boolean selected = entry.name().equals(selectedName);

    Container row = new Container(new BoxLayout(Axis.X, FillMode.None), FormStyles.STYLE);
    row.setPreferredSize(new Vector3f(innerWidth, ROW_HEIGHT, 0));
    row.setInsetsComponent(new InsetsComponent(new Insets3f(4, 12, 4, 12)));

    TbtQuadBackgroundComponent rowBg = UiKit.rowBg();
    row.setBackground(rowBg);

    float nameWidth = innerWidth - COL_SAVED - COL_MISSIONS - 24f;
    Label name = row.addChild(cell("", nameWidth, UiKit.sora(13), FormStyles.TEXT_PRIMARY));
    OneLineName.write(name, entry.name(), nameWidth - NAME_END_GAP, row);
    row.addChild(
        cell(
            entry.savedAt() == null ? "—" : entry.savedAt(),
            COL_SAVED,
            UiKit.ibmPlexMono(11),
            FormStyles.TEXT_SECONDARY));
    row.addChild(
        cell(
            String.valueOf(entry.missionCount()),
            COL_MISSIONS,
            UiKit.ibmPlexMono(11),
            FormStyles.TEXT_SECONDARY));

    Hover.on(
        row,
        state -> rowBg.setColor(FormStyles.rowFill(state, selected)),
        () -> onRowClicked.accept(entry.name()));
    return row;
  }

  private Container columnHeader() {
    Container header = new Container(new BoxLayout(Axis.X, FillMode.None));
    header.setBackground(null);
    header.setPreferredSize(new Vector3f(innerWidth, 14f, 0));
    header.setInsetsComponent(new InsetsComponent(new Insets3f(0, 12, 0, 12)));
    float nameWidth = innerWidth - COL_SAVED - COL_MISSIONS - 24f;
    header.addChild(columnLabel("NAME", nameWidth));
    header.addChild(columnLabel("SAVED", COL_SAVED));
    header.addChild(columnLabel("MISSIONS", COL_MISSIONS));
    return header;
  }

  private static Label columnLabel(String text, float width) {
    Label label = new Label(text, FormStyles.STYLE);
    label.setFont(UiKit.ibmPlexMono(10));
    label.setColor(FormStyles.TEXT_LO);
    label.setPreferredSize(new Vector3f(width, 12f, 0));
    label.setTextHAlignment(HAlignment.Left);
    return label;
  }

  private static Label cell(String text, float width, BitmapFont font, ColorRGBA c) {
    Label label = new Label(text, FormStyles.STYLE);
    label.setFont(font);
    label.setColor(c);
    label.setTextHAlignment(HAlignment.Left);
    label.setTextVAlignment(VAlignment.Center);
    label.setPreferredSize(new Vector3f(width, ROW_HEIGHT, 0));
    return label;
  }

  private Container divider() {
    Container line = new Container();
    line.setPreferredSize(new Vector3f(innerWidth, 1f, 0));
    line.setBackground(new QuadBackgroundComponent(FormStyles.BORDER));
    return line;
  }
}
