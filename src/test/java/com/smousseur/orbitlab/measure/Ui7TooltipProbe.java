package com.smousseur.orbitlab.measure;

import com.jme3.collision.CollisionResult;
import com.jme3.collision.CollisionResults;
import com.jme3.font.BitmapText;
import com.jme3.input.MouseInput;
import com.jme3.input.event.MouseButtonEvent;
import com.jme3.input.event.MouseMotionEvent;
import com.jme3.math.Ray;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.GuiGlobals;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.event.CursorEventControl;
import com.simsilica.lemur.event.MouseEventControl;
import com.smousseur.orbitlab.engine.events.EventBus;
import com.smousseur.orbitlab.ui.component.Tooltip;
import com.smousseur.orbitlab.ui.component.TooltipCard;
import com.smousseur.orbitlab.ui.form.WindowDragHandler;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/**
 * Opens every tooltip with the pointer of the application and reads it: whether its text stands
 * out, whether the screen cuts it, what a click on it reaches, and whether crossing a list opens
 * any.
 *
 * <p>A probe, not a test: run with {@code -Dorbitlab.probe=true --tests '*Ui7TooltipProbe*'}. The
 * report and the images go to {@code build/ui7-tooltips/}. A target that is missed is
 * <b>reported</b>, not failed.
 */
@EnabledIfSystemProperty(named = "orbitlab.probe", matches = "true")
class Ui7TooltipProbe {

  /** Below this, a text is hard to read: the threshold of WCAG 2, level AA. */
  private static final double CONTRAST_TARGET = 4.5;

  /** Steps of the script that leave a tooltip the time to open: one lasts 50 ms at least. */
  private static final int STEPS_TO_OPEN = (int) Math.ceil(Tooltip.DELAY / 0.05f) + 2;

  /** A hand that goes over a list without reading it, in pixels a second. */
  private static final float HAND_SPEED = 200f;

  /** Missions whose row holds the icons pointed at. */
  private static final String SHOWN = "Geostationary relay";

  private static final String NOT_SHOWN = "Ocean altimeter";
  private static final String EDITABLE = "Coastal imager";

  @Test
  void readEveryTooltip() throws Exception {
    new TooltipApp().play();
  }

  private static final class TooltipApp extends InterfaceProbeApp {

    private final List<String> lines = new ArrayList<>();

    private float pointerX;
    private float pointerY;

    /** The elements a moving pointer went over, to be sure that it did cross some. */
    private final Set<Spatial> passedOver = new HashSet<>();

    private int read;
    private int missing;
    private double lowestContrast = Double.MAX_VALUE;
    private int cut;
    private int crossed;
    private int openedEarly;
    private String clicked = "not clicked";

    private Vector2f sweeping;
    private float sweepLeft;

    TooltipApp() {
      super(Path.of("build", "ui7-tooltips"));
    }

    @Override
    void script() {
      then(
          () -> {
            inputManager.setCursorVisible(true);
            GuiGlobals.getInstance().setCursorEventsEnabled(true);
            leave();
            publish(new EventBus.UiNavigationEvent.OpenMissionDisplay());
          });
      scriptDisplayPanel();
      scriptCapsule();
      scriptTimeline();
      scriptTwoClicks("telemetry", () -> inPanel("icon-action-telemetry-white", NOT_SHOWN));
      scriptTwoClicks("play", () -> glyph("glyph-play"));
      then(() -> publish(new EventBus.UiNavigationEvent.OpenMissionManagement()));
      scriptManagement();
      scriptNextElement();
      scriptCrossing();
      scriptClickOnTheCard();
      scriptScreenEdges();
    }

    // -------------------------------------------------------------------------------------------
    // Script
    // -------------------------------------------------------------------------------------------

    private void scriptDisplayPanel() {
      tooltip("telemetry, shown", () -> inPanel("icon-action-telemetry", SHOWN));
      tooltip("telemetry, not shown", () -> inPanel("icon-action-telemetry-white", NOT_SHOWN));
      tooltip("scene, shown", () -> inPanel("icon-action-view", SHOWN));
      tooltip("scene, not shown", () -> inPanel("icon-action-view-white", NOT_SHOWN));
    }

    private void scriptCapsule() {
      tooltip("step back", () -> glyph("glyph-step-bw"));
      tooltip("play", () -> glyph("glyph-play"));
      tooltip("step forward", () -> glyph("glyph-step-fw"));
      tooltip("slower", () -> written(capsule(), "-"));
      tooltip("faster", () -> written(capsule(), "+"));
    }

    private void scriptTimeline() {
      then(() -> pointAt(track()), () -> readCard("mission timeline"));
      then(this::leave);
    }

    /**
     * Clicks an element twice without moving: the card has to say at once what the next click does.
     * The telemetry is the case of a list built again under the pointer.
     */
    private void scriptTwoClicks(String name, Supplier<Spatial> element) {
      then(() -> pointAt(element.get()));
      rest(() -> line("%n%s, pointed at: %s", name, texts()));
      then(this::clickHere, () -> line("  after a click: %s", texts()));
      then(this::clickHere, () -> line("  after another: %s", texts()));
      leaveForLong();
    }

    private void scriptManagement() {
      tooltip("edit", () -> inManagement("icon-action-edit-white", EDITABLE));
      tooltip("compute", () -> inManagement("icon-action-compute-white", EDITABLE));
      tooltip("delete", () -> inManagement("icon-action-delete-white", EDITABLE));
      tooltip("mode, fast", () -> inManagement("mode-fast-white", EDITABLE));
      tooltipOfAnOfferedMode("mode, balanced", "balanced");
      tooltipOfAnOfferedMode("mode, precise", "precise");
    }

    private void tooltip(String name, Supplier<Spatial> element) {
      then(() -> pointAt(element.get()), () -> openedEarly += cards().size());
      rest(() -> readCard(name));
      leaveForLong();
    }

    /** The modes a mission is not in are only there once the pointer is on the one it is in. */
    private void tooltipOfAnOfferedMode(String name, String mode) {
      then(() -> pointAt(inManagement("mode-fast-white", EDITABLE)));
      then(() -> pointAt(inManagement("mode-" + mode + "-white", EDITABLE)));
      rest(() -> readCard(name));
      leaveForLong();
    }

    private void scriptNextElement() {
      then(() -> pointAt(inManagement("icon-action-compute-white", EDITABLE)));
      rest(() -> {});
      then(
          () -> pointAt(inManagement("icon-action-delete-white", EDITABLE)),
          () -> line("%nfrom compute to delete, without waiting: %s", texts()));
      leaveForLong();
    }

    /** Goes down the list over its last icons, then along the icons of a row, without stopping. */
    private void scriptCrossing() {
      sweep(() -> inManagement("icon-action-delete-white", SHOWN), new Vector2f(0f, -HAND_SPEED));
      sweep(() -> inManagement("icon-action-edit-white", EDITABLE), new Vector2f(HAND_SPEED, 0f));
    }

    /** One second of a straight move, starting on an element. */
    private void sweep(Supplier<Spatial> from, Vector2f speed) {
      then(
          () -> {
            pointAt(from.get());
            sweeping = speed;
            sweepLeft = 1f;
          });
      for (int i = 0; i < 1f / 0.05f; i++) {
        then(() -> {});
      }
      leaveForLong();
    }

    /** Moves on every frame, as a hand does: a step of the script lasts several. */
    @Override
    public void simpleUpdate(float tpf) {
      if (sweepLeft > 0f) {
        float time = Math.min(tpf, sweepLeft);
        sweepLeft -= time;
        moveTo(pointerX + sweeping.x * time, pointerY + sweeping.y * time);
        if (!cards().isEmpty() && crossed == 0) {
          line("%nopened while crossing: %s, frame of %.3f s", texts(), tpf);
        }
        crossed = Math.max(crossed, cards().size());
        Spatial under = listenerAt(pointerX, pointerY);
        if (under != null && under.getControl(Tooltip.class) != null) {
          passedOver.add(under);
        }
      }
      super.simpleUpdate(tpf);
    }

    private void scriptClickOnTheCard() {
      then(() -> pointAt(inManagement("icon-action-delete-white", EDITABLE)));
      rest(() -> {});
      then(
          () -> {
            Rect card = Rect.drawn(cards().getFirst());
            moveTo((card.left() + card.right()) / 2f, (card.bottom() + card.top()) / 2f);
          });
      then(
          this::clickHere,
          () -> {
            clicked = dialogText();
            capture("card-clicked");
          });
      leaveForLong();
    }

    /** Puts the windows in the corners where their icons are nearest to the edge of the screen. */
    private void scriptScreenEdges() {
      then(
          () -> {
            push(management(), 1);
            push(displayPanel(), -1);
          });
      tooltip("edge, delete", () -> inManagement("icon-action-delete-white", SHOWN));
      tooltipOfAnOfferedMode("edge, mode balanced", "balanced");
      // The menu stands over the icons of the first row there.
      tooltip("edge, scene", () -> inPanel("icon-action-view-white", NOT_SHOWN));
      tooltip("edge, telemetry", () -> inPanel("icon-action-telemetry-white", NOT_SHOWN));
    }

    /** As far up as the window goes, and against one side. */
    private void push(Spatial window, int side) {
      window.move(side * WIDTH, HEIGHT, 0f);
      WindowDragHandler.clamp(window, WIDTH, HEIGHT, 36f);
    }

    /** Leaves the pointer where it is for long enough to open a tooltip. */
    private void rest(Runnable reading) {
      for (int i = 1; i < STEPS_TO_OPEN; i++) {
        then(() -> {});
      }
      then(() -> {}, reading);
    }

    /** Away from everything, until the next tooltip has to wait again. */
    private void leaveForLong() {
      then(this::leave);
      rest(() -> {});
    }

    // -------------------------------------------------------------------------------------------
    // Readings
    // -------------------------------------------------------------------------------------------

    private void readCard(String name) {
      if (cards().size() != 1) {
        missing++;
        line("%n%s: %d CARDS", name, cards().size());
        return;
      }
      read++;
      BufferedImage image =
          capture(String.format(Locale.ROOT, "%02d-%s", read, name.replaceAll("[^a-z]+", "-")));
      TooltipCard card = cards().getFirst();
      Rect rect = Rect.drawn(card);
      boolean whole =
          rect.left() >= 0 && rect.bottom() >= 0 && rect.right() <= WIDTH && rect.top() <= HEIGHT;
      cut += whole ? 0 : 1;
      line(
          "%n%s: %s, depth %.0f%s",
          name, rect, card.getWorldTranslation().z, whole ? "" : ", CUT BY THE SCREEN");
      for (BitmapText text : all(card, BitmapText.class)) {
        PixelReading.Contrast contrast = PixelReading.contrast(image, pixels(Rect.drawn(text)));
        lowestContrast = Math.min(lowestContrast, contrast.ratio());
        line(
            "  \"%s\", contrast %.2f (#%06x on #%06x)",
            text.getText(), contrast.ratio(), contrast.ink(), contrast.background());
      }
    }

    private List<String> texts() {
      return cards().stream()
          .flatMap(card -> all(card, Label.class).stream())
          .map(Label::getText)
          .toList();
    }

    private String dialogText() {
      try {
        return all(dialog(), Label.class).stream().map(Label::getText).toList().toString();
      } catch (IllegalStateException none) {
        return "nothing";
      }
    }

    private List<TooltipCard> cards() {
      return all(guiNode, TooltipCard.class);
    }

    // -------------------------------------------------------------------------------------------
    // Elements
    // -------------------------------------------------------------------------------------------

    private Geometry inPanel(String texture, String mission) {
      return wearing(displayPanel(), texture, mission);
    }

    private Geometry inManagement(String texture, String mission) {
      return wearing(management(), texture, mission);
    }

    private Geometry glyph(String texture) {
      return all(capsule(), Geometry.class).stream()
          .filter(geometry -> texture.equals(textureOf(geometry)))
          .findFirst()
          .orElseThrow();
    }

    private Spatial track() {
      return all(missionTimeline(), Spatial.class).stream()
          .filter(spatial -> spatial != missionTimeline())
          .filter(spatial -> spatial.getControl(CursorEventControl.class) != null)
          .findFirst()
          .orElseThrow();
    }

    // -------------------------------------------------------------------------------------------
    // Pointer
    // -------------------------------------------------------------------------------------------

    private void pointAt(Spatial drawn) {
      Vector3f center = drawn.getWorldBound().getCenter();
      if (listenerAt(center.x, center.y) != listenerOf(drawn)) {
        capture("out-of-reach");
        throw new IllegalStateException("the pointer cannot reach the element at " + center);
      }
      moveTo(center.x, center.y);
    }

    /** Who Lemur tells about the pointer at a place of the screen, {@code null} if nobody. */
    private Spatial listenerAt(float x, float y) {
      CollisionResults hits = new CollisionResults();
      guiNode.collideWith(new Ray(new Vector3f(x, y, 1000f), Vector3f.UNIT_Z.negate()), hits);
      CollisionResult first = hits.getClosestCollision();
      return first == null ? null : listenerOf(first.getGeometry());
    }

    /** Who Lemur tells about the pointer when it is on an element. */
    private static Spatial listenerOf(Spatial element) {
      Spatial target = element;
      while (target != null
          && target.getControl(MouseEventControl.class) == null
          && target.getControl(CursorEventControl.class) == null) {
        target = target.getParent();
      }
      return target;
    }

    private void leave() {
      moveTo(WIDTH - 2f, HEIGHT / 2f);
    }

    private void moveTo(float x, float y) {
      MouseMotionEvent event =
          new MouseMotionEvent((int) x, (int) y, (int) (x - pointerX), (int) (y - pointerY), 0, 0);
      pointerX = x;
      pointerY = y;
      asTheWindowWould(() -> inputManager.onMouseMotionEvent(event));
    }

    private void clickHere() {
      for (boolean down : new boolean[] {true, false}) {
        MouseButtonEvent event =
            new MouseButtonEvent(MouseInput.BUTTON_LEFT, down, (int) pointerX, (int) pointerY);
        asTheWindowWould(() -> inputManager.onMouseButtonEvent(event));
      }
    }

    // -------------------------------------------------------------------------------------------
    // Report
    // -------------------------------------------------------------------------------------------

    private void line(String format, Object... values) {
      lines.add(String.format(Locale.ROOT, format + "%n", values));
    }

    @Override
    String report() {
      line("%nverdict, on %d tooltips read", read);
      line("  cards that did not open: %d: %s", missing, verdict(missing == 0));
      line(
          "  lowest contrast %.2f, target %.1f: %s",
          lowestContrast, CONTRAST_TARGET, verdict(lowestContrast >= CONTRAST_TARGET));
      line("  cards cut by the screen: %d: %s", cut, verdict(cut == 0));
      line("  cards open before the wait is over: %d: %s", openedEarly, verdict(openedEarly == 0));
      line(
          "  cards opened by crossing a list at %.0f px/s, over %d icons: %d: %s",
          HAND_SPEED, passedOver.size(), crossed, verdict(crossed == 0 && !passedOver.isEmpty()));
      line(
          "  a click on the card of delete opens %s: %s",
          clicked, verdict("nothing".equals(clicked)));
      return String.join("", lines);
    }

    private static String verdict(boolean held) {
      return held ? "holds" : "DOES NOT HOLD";
    }
  }
}
