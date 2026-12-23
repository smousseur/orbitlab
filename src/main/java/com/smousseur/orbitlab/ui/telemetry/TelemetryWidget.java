package com.smousseur.orbitlab.ui.telemetry;

import com.jme3.font.BitmapFont;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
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
import com.simsilica.lemur.component.IconComponent;
import com.simsilica.lemur.component.InsetsComponent;
import com.simsilica.lemur.component.QuadBackgroundComponent;
import com.smousseur.orbitlab.app.ApplicationContext;
import com.smousseur.orbitlab.app.HudWindow;
import com.smousseur.orbitlab.app.ScreenRect;
import com.smousseur.orbitlab.app.WindowPlaces;
import com.smousseur.orbitlab.simulation.mission.FollowedObject;
import com.smousseur.orbitlab.simulation.mission.Mission;
import com.smousseur.orbitlab.simulation.mission.MissionId;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemeris;
import com.smousseur.orbitlab.simulation.mission.ephemeris.MissionEphemerisPoint;
import com.smousseur.orbitlab.ui.AppStyles;
import com.smousseur.orbitlab.ui.HudWindowRoot;
import com.smousseur.orbitlab.ui.UiKit;
import com.smousseur.orbitlab.ui.form.FormStyles;
import com.smousseur.orbitlab.ui.form.WindowHeader;
import com.smousseur.orbitlab.ui.mission.MissionResultText;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Consumer;
import org.orekit.time.AbsoluteDate;

/**
 * A Lemur-based HUD widget displaying basic telemetry of the followed object. All values come from
 * pre-computed ephemeris — no Orekit calls at runtime.
 */
public class TelemetryWidget implements AutoCloseable {

  private static final float MARGIN_PX = AppStyles.HUD_MARGIN_PX;

  /** Space between the widget's position and what it draws, on the sides then above and below. */
  private static final float OUTER_X = 14f;

  private static final float OUTER_Y = 12f;

  /**
   * Height kept above the time capsule when the widget is moved: down to the foot of the header.
   */
  public static final float HEADER_BAND = OUTER_Y + WindowHeader.HEIGHT;

  private static final float WIDTH = 240f;
  private static final float HEIGHT = 239f;
  private static final float PAD_Y = 10f;
  private static final float INNER_WIDTH = WIDTH - 2 * WindowHeader.PAD_X;
  private static final float IDENTITY_HEIGHT = 14f;

  private static final String RETURN_MARK = "< ";
  private static final float RETURN_GAP = 8f;
  private static final float SECTION_GAP = 8f;
  private static final float LABEL_VALUE_GAP = 2f;

  /** What puts a unit on the line its value is written on, the two being of different sizes. */
  private static final float UNIT_DROP = 2f;

  /** step-dot-active.png is 32x32; scale to ~6.4 px so the cyan dot stays a clean small circle. */
  private static final float DOT_ICON_SCALE = 0.4f;

  private static final float DOT_LABEL_GAP = 5f;

  private static final float PHASE_HEIGHT = 14f;

  private final Node telemetryNode;
  private final WindowPlaces places;
  private final Container root;
  private boolean attached;

  /**
   * The identity / return row's content container (SEL-1 / L2). Rebuilt only when the followed
   * object or the mission name changes, never every frame.
   */
  private final Container identityRow;

  private final Consumer<MissionId> onReturnToPrimary;
  private FollowedObject lastIdentityObject;
  private String lastIdentityMission;

  private final Label phaseLabel;
  private final Label metValue;
  private final Label altValue;
  private final Label altUnit;
  private final Label velValue;
  private final Label velUnit;
  private final Label massValue;
  private final Label massUnit;

  /**
   * Builds the widget.
   *
   * @param context the application context, for the GUI graph
   * @param onReturnToPrimary invoked with a mission id when the identity row's mission segment is
   *     clicked — only reachable while a debris is followed — to return to that mission's primary
   * @param onClose run when the closing cross is clicked
   */
  public TelemetryWidget(
      ApplicationContext context, Consumer<MissionId> onReturnToPrimary, Runnable onClose) {
    Objects.requireNonNull(context, "context");
    this.onReturnToPrimary = Objects.requireNonNull(onReturnToPrimary, "onReturnToPrimary");
    this.telemetryNode = context.guiGraph().getTelemetryNode();
    this.places = context.windowPlaces();

    this.root = new Container(new BoxLayout(Axis.Y, FillMode.None), FormStyles.STYLE);
    this.root.setBackground(FormStyles.shellBg());
    FormStyles.clearMargin(root.getBackground());
    this.root.setPreferredSize(new Vector3f(WIDTH + 2 * OUTER_X, HEIGHT + 2 * OUTER_Y, 0));
    this.root.setInsetsComponent(
        new InsetsComponent(new Insets3f(OUTER_Y, OUTER_X, OUTER_Y, OUTER_X)));
    UiKit.shield(root);
    HudWindowRoot.mark(root, HudWindow.TELEMETRY, HEADER_BAND, places);
    telemetryNode.attachChild(root);
    this.attached = true;

    root.addChild(new WindowHeader("TELEMETRY", WIDTH, onClose).getNode());
    Container body =
        root.addChild(new Container(new BoxLayout(Axis.Y, FillMode.None), FormStyles.STYLE));
    body.setBackground(null);
    body.setInsetsComponent(
        new InsetsComponent(new Insets3f(PAD_Y, WindowHeader.PAD_X, PAD_Y, WindowHeader.PAD_X)));

    // Identity / return row: who this telemetry is for, and — for a debris — a click back to the
    // mission's primary. Fixed height, so the widget never resizes with the followed object.
    this.identityRow =
        body.addChild(new Container(new BoxLayout(Axis.X, FillMode.None), FormStyles.STYLE));
    this.identityRow.setPreferredSize(new Vector3f(INNER_WIDTH, IDENTITY_HEIGHT, 0));
    body.addChild(UiKit.vSpacer(SECTION_GAP));

    this.phaseLabel = body.addChild(buildDotLabel("—"));
    this.phaseLabel.setPreferredSize(new Vector3f(INNER_WIDTH, PHASE_HEIGHT, 0));

    body.addChild(UiKit.vSpacer(SECTION_GAP));
    body.addChild(hDivider(INNER_WIDTH));
    body.addChild(UiKit.vSpacer(SECTION_GAP));

    // MET section
    body.addChild(smallLabel("MISSION ELAPSED TIME", INNER_WIDTH));
    body.addChild(UiKit.vSpacer(LABEL_VALUE_GAP));
    this.metValue = body.addChild(buildMetLabel("—"));
    this.metValue.setPreferredSize(new Vector3f(INNER_WIDTH, 18f, 0));

    body.addChild(UiKit.vSpacer(SECTION_GAP));
    body.addChild(hDivider(INNER_WIDTH));
    body.addChild(UiKit.vSpacer(SECTION_GAP));

    // ALT | VEL row
    float halfWidth = (INNER_WIDTH - 1f) / 2f;
    Container altVelRow =
        body.addChild(new Container(new BoxLayout(Axis.X, FillMode.None), FormStyles.STYLE));
    altVelRow.setPreferredSize(new Vector3f(INNER_WIDTH, 36f, 0));

    Container altCell = altVelRow.addChild(buildValueCell("ALT", halfWidth));
    this.altValue = (Label) ((Container) altCell.getChild(2)).getChild(0);
    this.altUnit = (Label) ((Container) altCell.getChild(2)).getChild(2);

    altVelRow.addChild(vDivider(36f));

    Container velCell = altVelRow.addChild(buildValueCell("VEL", halfWidth));
    this.velValue = (Label) ((Container) velCell.getChild(2)).getChild(0);
    this.velUnit = (Label) ((Container) velCell.getChild(2)).getChild(2);

    body.addChild(UiKit.vSpacer(SECTION_GAP));
    body.addChild(hDivider(INNER_WIDTH));
    body.addChild(UiKit.vSpacer(SECTION_GAP));

    // MASS section
    body.addChild(smallLabel("MASS", INNER_WIDTH));
    body.addChild(UiKit.vSpacer(LABEL_VALUE_GAP));
    Container massRow = body.addChild(buildValueUnitRow(INNER_WIDTH));
    this.massValue = (Label) massRow.getChild(0);
    this.massUnit = (Label) massRow.getChild(2);
  }

  /**
   * Rebuilds the identity / return row when the followed object or the mission name changes — not
   * every frame. Following the primary shows the mission name, plain; following a debris shows a
   * clickable {@code "< Mission"} that returns to the primary, then the piece label. Whatever does
   * not fit in the row is cut from the mission name, never from the piece.
   */
  private void refreshIdentity(Mission mission, FollowedObject object) {
    String missionName = mission.getName();
    if (object.equals(lastIdentityObject) && missionName.equals(lastIdentityMission)) {
      return;
    }
    lastIdentityObject = object;
    lastIdentityMission = missionName;
    identityRow.clearChildren();
    BitmapFont font = UiKit.mono(12);
    if (object instanceof FollowedObject.Debris debris) {
      Label piece = identityLabel(FollowedObject.debrisLabel(debris.role(), debris.exemplar()));
      float room = INNER_WIDTH - piece.getPreferredSize().x - RETURN_GAP;
      String name =
          MissionResultText.fit(missionName, room, text -> font.getLineWidth(RETURN_MARK + text));
      Button back = identityRow.addChild(identitySegment(RETURN_MARK + name));
      back.addClickCommands(source -> onReturnToPrimary.accept(debris.mission()));
      identityRow.addChild(UiKit.hSpacer(RETURN_GAP));
      identityRow.addChild(piece);
    } else {
      identityRow.addChild(
          identityLabel(MissionResultText.fit(missionName, INNER_WIDTH, font::getLineWidth)));
    }
  }

  /**
   * A clickable identity segment, styled as accent text rather than a raised button. Its insets are
   * zeroed and its height pinned to the row's so it matches {@link #identityLabel} exactly — a
   * plain Lemur button is taller (its default insets), which pushed the back segment off the
   * identity line and onto the header.
   */
  private Button identitySegment(String text) {
    Button button = new Button(text, FormStyles.STYLE);
    button.setBackground(null);
    button.setInsetsComponent(new InsetsComponent(new Insets3f(0, 0, 0, 0)));
    button.setFont(UiKit.mono(12));
    button.setColor(FormStyles.CYAN);
    button.setTextVAlignment(VAlignment.Center);
    button.setPreferredSize(new Vector3f(button.getPreferredSize().x, IDENTITY_HEIGHT, 0));
    return button;
  }

  private Label identityLabel(String text) {
    Label label = new Label(text, FormStyles.STYLE);
    label.setFont(UiKit.mono(12));
    label.setColor(FormStyles.TEXT_PRIMARY);
    label.setTextVAlignment(VAlignment.Center);
    label.setPreferredSize(new Vector3f(label.getPreferredSize().x, IDENTITY_HEIGHT, 0));
    return label;
  }

  private Label buildDotLabel(String text) {
    Label label = new Label(text, FormStyles.STYLE);
    label.setFont(UiKit.mono(12));
    label.setColor(FormStyles.TEXT_PRIMARY);
    IconComponent dot = UiKit.wizardIconComponent("step-dot-active");
    dot.setIconScale(DOT_ICON_SCALE);
    dot.setMargin(DOT_LABEL_GAP, 0f);
    dot.setHAlignment(HAlignment.Left);
    dot.setVAlignment(VAlignment.Center);
    label.setIcon(dot);
    return label;
  }

  private Label smallLabel(String text, float width) {
    Label l = new Label(text, FormStyles.STYLE);
    l.setFont(UiKit.mono(12));
    l.setColor(FormStyles.TEXT_LO);
    l.setPreferredSize(new Vector3f(width, 10f, 0));
    l.setTextHAlignment(HAlignment.Left);
    return l;
  }

  private Label buildMetLabel(String text) {
    Label l = new Label(text, FormStyles.STYLE);
    l.setFont(UiKit.mono(14));
    l.setColor(FormStyles.CYAN);
    l.setTextHAlignment(HAlignment.Left);
    return l;
  }

  private Container buildValueCell(String labelText, float width) {
    Container cell = new Container(new BoxLayout(Axis.Y, FillMode.None), FormStyles.STYLE);
    cell.setPreferredSize(new Vector3f(width, 36f, 0));
    cell.setInsetsComponent(new InsetsComponent(new Insets3f(0, 4, 0, 4)));
    cell.addChild(smallLabel(labelText, width - 8f));
    cell.addChild(UiKit.vSpacer(LABEL_VALUE_GAP));
    cell.addChild(buildValueUnitRow(width - 8f));
    return cell;
  }

  private Container buildValueUnitRow(float width) {
    Container row = new Container(new BoxLayout(Axis.X, FillMode.None), FormStyles.STYLE);
    row.setPreferredSize(new Vector3f(width, 18f, 0));
    Label value = row.addChild(new Label("—", FormStyles.STYLE));
    value.setFont(UiKit.mono(14));
    value.setColor(FormStyles.CYAN);
    value.setTextHAlignment(HAlignment.Left);
    row.addChild(UiKit.hSpacer(4f));
    Label unit = row.addChild(new Label("", FormStyles.STYLE));
    unit.setFont(UiKit.mono(12));
    unit.setColor(FormStyles.TEXT_LO);
    unit.setInsets(new Insets3f(UNIT_DROP, 0f, 0f, 0f));
    return row;
  }

  private Container hDivider(float width) {
    Container d = new Container(FormStyles.STYLE);
    d.setPreferredSize(new Vector3f(width, 1f, 0));
    d.setBackground(new QuadBackgroundComponent(FormStyles.BORDER));
    return d;
  }

  private Container vDivider(float height) {
    Container d = new Container(FormStyles.STYLE);
    d.setPreferredSize(new Vector3f(1f, height, 0));
    d.setBackground(new QuadBackgroundComponent(FormStyles.BORDER));
    return d;
  }

  /**
   * Updates telemetry display from ephemeris data. All values come from pre-computed ephemeris.
   *
   * @param eph the followed object's ephemeris
   * @param now the current simulation time
   * @param mission the parent mission (for the initial date / MET and the identity row's name)
   * @param object the followed object, for the identity / return row
   */
  public void updateFromEphemeris(
      MissionEphemeris eph, AbsoluteDate now, Mission mission, FollowedObject object) {
    refreshIdentity(mission, object);

    if (now.compareTo(eph.startDate()) < 0) {
      metValue.setText("--:--:--");
      phaseLabel.setText("BEFORE LAUNCH");
      setValueUnit(altValue, altUnit, "—", "");
      setValueUnit(velValue, velUnit, "—", "");
      setValueUnit(massValue, massUnit, "—", "");
      return;
    }

    if (now.compareTo(eph.endDate()) > 0) {
      MissionEphemerisPoint last = eph.lastPoint();
      updateFields(last, mission);
      phaseLabel.setText("COMPLETE");
      return;
    }

    MissionEphemerisPoint pt = eph.interpolate(now);
    updateFields(pt, mission);
  }

  private void updateFields(MissionEphemerisPoint pt, Mission mission) {
    double elapsedS = pt.time().durationFrom(mission.getInitialDate());
    metValue.setText(formatMet(elapsedS));
    phaseLabel.setText(pt.stageName().toUpperCase(Locale.ROOT));
    setValueUnit(altValue, altUnit, String.format("%.1f", pt.altitudeMeters() / 1000.0), "km");
    setValueUnit(velValue, velUnit, String.format("%.0f", pt.velocity().getNorm()), "m/s");
    setValueUnit(massValue, massUnit, String.format("%.0f", pt.mass()), "kg");
  }

  private static void setValueUnit(Label value, Label unit, String v, String u) {
    value.setText(v);
    unit.setText(u);
  }

  /**
   * Shows or hides the widget by attaching its root to the telemetry node or detaching it. A
   * detached root is out of the picking, which a cull hint is not: Lemur picks culled geometry, so
   * a hidden widget would keep acting on clicks. The root keeps its position, its depth and its
   * contents while it is away. Called every frame, it does nothing when the state does not change.
   *
   * @param visible whether the widget is on screen
   */
  public void setVisible(boolean visible) {
    if (visible == attached) {
      return;
    }
    if (visible) {
      telemetryNode.attachChild(root);
    } else {
      root.removeFromParent();
    }
    attached = visible;
  }

  /**
   * Places the widget where the user left it, or top right when it was never moved.
   *
   * @param screenWidth width of the render surface in pixels
   * @param screenHeight height of the render surface in pixels
   */
  public void layoutTopRight(int screenWidth, int screenHeight) {
    var size = root.getPreferredSize();
    float x = screenWidth - size.x - MARGIN_PX;
    // The breadcrumb band owns the top of the screen across its full width, so the top-right corner
    // anchors under it exactly as the MISSIONS panel does on the other side.
    float y = screenHeight - AppStyles.HUD_TOP_OFFSET_PX;
    HudWindowRoot.place(root, places, new Vector2f(x, y), screenWidth, screenHeight);
  }

  /**
   * Draws the widget at the depth the window list assigned to it.
   *
   * @param z the depth
   */
  public void setDepth(float z) {
    HudWindowRoot.setDepth(root, z);
  }

  /**
   * @return the rectangle the widget draws on, as it is now; empty while it is hidden
   */
  public ScreenRect drawnArea() {
    return isVisible() ? HudWindowRoot.drawnArea(root) : ScreenRect.EMPTY;
  }

  /**
   * @return {@code true} while the widget's root is attached to the telemetry node
   */
  public boolean isVisible() {
    return attached;
  }

  @Override
  public void close() {
    root.removeFromParent();
    attached = false;
  }

  private static String formatMet(double totalSeconds) {
    long s = (long) Math.abs(totalSeconds);
    return String.format("%02d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60);
  }
}
