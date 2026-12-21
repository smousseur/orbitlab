package com.smousseur.orbitlab.ui.mission.wizard.step.planning;

import static com.smousseur.orbitlab.ui.UiKit.fieldLabelRow;
import static com.smousseur.orbitlab.ui.mission.wizard.step.StepParameters.*;

import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.simsilica.lemur.Axis;
import com.simsilica.lemur.Button;
import com.simsilica.lemur.Container;
import com.simsilica.lemur.FillMode;
import com.simsilica.lemur.HAlignment;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.Panel;
import com.simsilica.lemur.VAlignment;
import com.simsilica.lemur.component.BoxLayout;
import com.simsilica.lemur.component.QuadBackgroundComponent;
import com.smousseur.orbitlab.app.converters.TimeConverter;
import com.smousseur.orbitlab.ui.UiKit;
import com.smousseur.orbitlab.ui.component.ActionButton;
import com.smousseur.orbitlab.ui.component.ActionButton.Look;
import com.smousseur.orbitlab.ui.component.ValueField;
import com.smousseur.orbitlab.ui.form.FormStyles;
import java.util.function.Consumer;
import org.orekit.time.AbsoluteDate;

/**
 * The parameters step's second page: the launch opportunities that follow the launch date, for a
 * mission that waits for one.
 *
 * <p>It holds no value of its own. The target node it searches for is typed on the fields page,
 * beside the inclination, and a chosen opportunity is written into the launch date field there: the
 * step reads both and hands this page what to draw.
 */
public final class PlanningPage {

  private static final float BACK_BTN_W = 60f;
  private static final float BACK_BTN_H = 22f;

  /** Room for the 19 characters of {@code yyyy-MM-dd HH:mm:ss}, and air. */
  private static final float DATE_ECHO_W = 160f;

  /** Shown when the floor does not parse; the axis says why on its own line. */
  private static final String NO_DATE = "--";

  private final Container root;
  private final LaunchWindowTimeline timeline;
  private final ValueField dateEcho;

  private final PlanningModel model = new PlanningModel();

  private Runnable onBack = () -> {};
  private Consumer<AbsoluteDate> onDateChosen = date -> {};

  public PlanningPage() {
    root = new Container(new BoxLayout(Axis.Y, FillMode.None));
    root.setBackground(new QuadBackgroundComponent(new ColorRGBA(0, 0, 0, 0)));
    root.setPreferredSize(new Vector3f(FormStyles.CONTENT_WIDTH, FormStyles.CONTENT_HEIGHT, 0));

    root.addChild(buildHeader());
    root.addChild(UiKit.vSpacer(6));

    Label subtitle = root.addChild(new Label("// launch opportunities", FormStyles.STYLE));
    subtitle.setFont(UiKit.ibmPlexMono(11));
    subtitle.setColor(FormStyles.TEXT_SECONDARY);

    root.addChild(UiKit.vSpacer(ROW_GAP));

    timeline = new LaunchWindowTimeline();
    timeline.setOnSelected(this::onWindowSelected);
    root.addChild(unstretched(timeline.getNode()));

    root.addChild(UiKit.vSpacer(ROW_GAP));
    root.addChild(fieldLabelRow("LAUNCH DATE", "lbl-clock", LABEL_ICON_SIZE, LABEL_FIELD_GAP));
    root.addChild(UiKit.vSpacer(LABEL_FIELD_GAP));
    dateEcho = ValueField.readOnly(DATE_ECHO_W, "UTC", "");
    root.addChild(dateEcho.getNode());
  }

  /**
   * Points the zoom pane at the opportunity that was clicked, then hands its optimal instant to
   * whoever owns the launch date.
   *
   * <p><b>The axis re-anchors on the next frame, and that is the intended image.</b> The instant
   * just written becomes the floor, so the chosen opportunity moves to the head of the axis, as
   * many later ones come into view as were skipped, and the floor's rule ends up under the selected
   * marker — which is exactly what has just happened. Remembering the original date to hold the
   * axis still would be the second source of truth about "when" that spec exists to refuse.
   *
   * @param index the opportunity clicked on the axis
   */
  private void onWindowSelected(int index) {
    model.select(index);
    timeline.render(model.state());
    if (model.state() instanceof PlanningState.Windows windows) {
      onDateChosen.accept(windows.current().date());
    }
  }

  /**
   * A row holding {@code child} at its own width. The root's vertical {@code BoxLayout} stretches
   * every child it holds across the page's full {@link FormStyles#CONTENT_WIDTH}: a frame of the
   * timeline would get its tint drawn past its right border.
   */
  private static Container unstretched(Panel child) {
    Container row = new Container(new BoxLayout(Axis.X, FillMode.None));
    row.setBackground(null);
    row.addChild(child);
    return row;
  }

  /** The back band, on {@code MissionDetailView}'s recipe. */
  private Container buildHeader() {
    Container header = new Container(new BoxLayout(Axis.X, FillMode.None));
    header.setBackground(null);

    Button back = new ActionButton("< Back", Look.TEXT, BACK_BTN_W, BACK_BTN_H);
    back.setTextHAlignment(HAlignment.Left);
    back.addClickCommands(source -> onBack.run());
    header.addChild(back);

    Label title = new Label("LAUNCH WINDOW", FormStyles.STYLE);
    title.setFont(UiKit.sora(13));
    title.setColor(FormStyles.TEXT_PRIMARY);
    // Read after the font is set: the preferred width is measured from the glyphs. Grown to the
    // button's height so the two sit on one baseline, as MissionDetailView's header does.
    title.setPreferredSize(new Vector3f(title.getPreferredSize().x, BACK_BTN_H, 0));
    title.setTextVAlignment(VAlignment.Center);
    header.addChild(title);

    return header;
  }

  public Container getNode() {
    return root;
  }

  public void setOnBack(Runnable action) {
    this.onBack = action != null ? action : () -> {};
  }

  /**
   * What a click on an opportunity writes. The page holds no date of its own: the launch date field
   * on the main page is the single channel between the wizard and the planner.
   *
   * @param action the sink for the chosen instant
   */
  public void setOnDateChosen(Consumer<AbsoluteDate> action) {
    this.onDateChosen = action != null ? action : date -> {};
  }

  /**
   * Recomputes the timeline, at most once per change of inputs.
   *
   * @param inputs the window inputs the step assembled, or the reason it could not
   * @param floor the launch date read as a floor, or null when the field does not parse
   * @param dateHelp when the mission leaves, in the words of the fields page
   */
  public void refresh(PlanningInputs inputs, AbsoluteDate floor, String dateHelp) {
    model.refresh(inputs, floor);
    timeline.render(model.state());
    dateEcho.setText(floor != null ? TimeConverter.formatDate(floor) : NO_DATE);
    dateEcho.setHelp(floor != null ? dateHelp : "");
  }
}
