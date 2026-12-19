package com.smousseur.orbitlab.ui.component;

import com.jme3.font.BitmapFont;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.simsilica.lemur.Axis;
import com.simsilica.lemur.Container;
import com.simsilica.lemur.FillMode;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.Panel;
import com.simsilica.lemur.TextField;
import com.simsilica.lemur.VAlignment;
import com.simsilica.lemur.component.BoxLayout;
import com.simsilica.lemur.component.TbtQuadBackgroundComponent;
import com.simsilica.lemur.component.TextEntryComponent;
import com.simsilica.lemur.core.GuiControl;
import com.simsilica.lemur.event.MouseEventControl;
import com.simsilica.lemur.focus.FocusChangeEvent;
import com.simsilica.lemur.focus.FocusChangeListener;
import com.simsilica.lemur.text.DocumentModel;
import com.smousseur.orbitlab.ui.UiKit;
import com.smousseur.orbitlab.ui.form.FormStyles;
import java.util.Objects;

/**
 * The text field of every window, with its unit on the same line and its help below.
 *
 * <p>Its edge says how it stands: lit under the pointer, bright while it is typed in, red while its
 * value is refused, pale and without an inside when it can only be read.
 *
 * <p><b>A refusal lasts as long as the value it was raised on.</b> The field turns red with the
 * reason in place of its help, and goes back by itself as soon as the value changes, whether the
 * user or the program changed it.
 */
public final class ValueField {

  public static final float HEIGHT = 28f;

  /** Room between a field, or its unit, and the control standing beside it. */
  private static final float BESIDE_GAP = 16f;

  private static final float UNIT_GAP = 8f;
  private static final float HELP_GAP = 6f;
  private static final float TEXT_INSET_X = 8f;
  private static final int FONT_SIZE = 11;

  /** Height of a line of the font above. */
  private static final float LINE_HEIGHT = 15f;

  /** Corner of the two skins, in pixels: they are 18 pixels wide. */
  private static final int SKIN_BORDER = 8;

  private final Container node = column(Axis.Y);
  private final Container line = column(Axis.X);
  private final TextField input;
  private final TbtQuadBackgroundComponent edge = UiKit.commonBg9("button-edge", SKIN_BORDER);

  /** Absent from a field that has no line below it. */
  private final Label helpLabel;

  private final boolean readOnly;

  private Hover.State pointer = Hover.State.REST;
  private String help;

  /** What the program last wrote in the field. */
  private String written = "";

  /** The value that was refused, or {@code null} while nothing is. */
  private String refused;

  private String reason;

  /**
   * @param width the width of the box, in pixels
   * @param unit the unit of the value, or {@code null} for a value without one
   * @param help what stands below the field, or {@code null} for a field without a line below it;
   *     an empty help keeps the room of the line, for the refusal to come
   */
  public ValueField(float width, String unit, String help) {
    this(width, unit, help, false);
  }

  private ValueField(float width, String unit, String help, boolean readOnly) {
    this.readOnly = readOnly;
    this.help = help;
    input = readOnly ? new ReadOnlyText() : new TextField("", FormStyles.STYLE);

    dress(width);
    line.addChild(input);
    if (unit != null) {
      line.addChild(UiKit.hSpacer(UNIT_GAP));
      line.addChild(unitLabel(unit));
    }
    node.addChild(line);

    if (help == null) {
      helpLabel = null;
    } else {
      node.addChild(UiKit.vSpacer(HELP_GAP));
      Container helpLine = node.addChild(column(Axis.X));
      helpLine.addChild(UiKit.vSpacer(LINE_HEIGHT));
      helpLabel = helpLine.addChild(new Label(help, FormStyles.STYLE));
      helpLabel.setFont(UiKit.ibmPlexMono(FONT_SIZE));
    }

    if (!readOnly) {
      listen();
    }
    paint();
  }

  /** A field of the same look whose value is not the user's to change. */
  public static ValueField readOnly(float width, String unit, String help) {
    return new ValueField(width, unit, help, true);
  }

  private static Container column(Axis axis) {
    Container container = new Container(new BoxLayout(axis, FillMode.None));
    container.setBackground(null);
    return container;
  }

  private static Label unitLabel(String unit) {
    Label label = new Label(unit, FormStyles.STYLE);
    label.setFont(UiKit.ibmPlexMono(FONT_SIZE));
    label.setColor(FormStyles.TEXT_LO);
    label.setTextVAlignment(VAlignment.Center);
    label.setPreferredSize(new Vector3f(label.getPreferredSize().x, HEIGHT, 0f));
    return label;
  }

  private void dress(float width) {
    BitmapFont font = UiKit.ibmPlexMono(FONT_SIZE);
    input.setFont(font);
    input.setFontSize(font.getCharSet().getRenderedSize());
    input.setInsetsComponent(null);
    input.setPreferredSize(new Vector3f(width, HEIGHT, 0f));
    // Placed by the margins of the skin. Centred by Lemur, the text is right and its caret is not.
    input.setTextVAlignment(VAlignment.Top);
    edge.setMargin(TEXT_INSET_X, (HEIGHT - LINE_HEIGHT) / 2f);

    // Lemur lays the background layer over the border layer: the edge is drawn over the inside.
    TbtQuadBackgroundComponent inside = FormStyles.inputBg();
    inside.setMargin(0f, 0f);
    input.setBorder(readOnly ? null : inside);
    input.setBackground(edge);
  }

  private void listen() {
    Hover.on(
        input,
        state -> {
          pointer = state;
          paint();
        });
    GuiControl control = input.getControl(GuiControl.class);
    control.addFocusChangeListener(
        new FocusChangeListener() {
          @Override
          public void focusGained(FocusChangeEvent event) {
            paint();
          }

          @Override
          public void focusLost(FocusChangeEvent event) {
            paint();
          }
        });
    control.addUpdateListener((source, tpf) -> forgetAnOldRefusal());
  }

  public Container getNode() {
    return node;
  }

  /** Stands a control on the line of the field, after its unit and what is already there. */
  public void addBeside(Panel control) {
    line.addChild(UiKit.hSpacer(BESIDE_GAP));
    line.addChild(control);
  }

  public String getText() {
    return input.getText();
  }

  /** Writes a value, which {@link #isEdited()} compares what is typed next to. */
  public void setText(String text) {
    written = Objects.requireNonNull(text, "text");
    if (!text.equals(input.getText())) {
      input.setText(text);
    }
    forgetAnOldRefusal();
  }

  /** Whether the field holds something else than what the program last wrote in it. */
  public boolean isEdited() {
    return !input.getText().equals(written);
  }

  /** Whether the keyboard writes in this field. */
  public boolean isTyping() {
    return input.getControl(GuiControl.class).isFocused();
  }

  /** Changes the line below the field; a refusal standing there hides it until it is over. */
  public void setHelp(String text) {
    Objects.requireNonNull(text, "text");
    if (!text.equals(help)) {
      help = text;
      paint();
    }
  }

  /**
   * Marks the value on display as one that cannot be used.
   *
   * @param reason what stands below the field until the value changes
   */
  public void refuse(String reason) {
    this.reason = Objects.requireNonNull(reason, "reason");
    refused = input.getText();
    paint();
  }

  /** Takes the refusal back, if there is one. */
  public void accept() {
    if (refused != null) {
      refused = null;
      paint();
    }
  }

  public boolean isRefused() {
    return refused != null && refused.equals(input.getText());
  }

  private void forgetAnOldRefusal() {
    if (!isRefused()) {
      accept();
    }
  }

  private void paint() {
    boolean red = isRefused();
    edge.setColor(edgeColor(red));
    if (red) {
      input.setColor(FormStyles.DANGER);
    } else {
      input.setColor(readOnly ? FormStyles.TEXT_SECONDARY : FormStyles.TEXT_PRIMARY);
    }
    if (helpLabel != null) {
      helpLabel.setText(red ? reason : help);
      helpLabel.setColor(red ? FormStyles.DANGER : FormStyles.TEXT_LO);
    }
  }

  private ColorRGBA edgeColor(boolean red) {
    if (readOnly) {
      return FormStyles.DISABLED_EDGE;
    }
    if (red) {
      return FormStyles.DANGER;
    }
    if (isTyping()) {
      return FormStyles.ACCENT_BRIGHT;
    }
    return pointer == Hover.State.HOVERED ? FormStyles.EDGE_HOVER : FormStyles.NO_FILL;
  }

  /**
   * A text the keyboard cannot reach. It also leaves the pointer to what lies behind, so that a
   * window can be dragged by it.
   */
  private static final class ReadOnlyText extends TextField {

    ReadOnlyText() {
      super("", FormStyles.STYLE);
      removeControl(MouseEventControl.class);
    }

    @Override
    protected TextEntryComponent createTextEntryComponent(DocumentModel model) {
      return new TextEntryComponent(model, UiKit.ibmPlexMono(FONT_SIZE)) {
        @Override
        public boolean isFocusable() {
          return false;
        }
      };
    }
  }
}
