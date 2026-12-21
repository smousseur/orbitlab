package com.smousseur.orbitlab.measure;

import com.jme3.collision.CollisionResult;
import com.jme3.collision.CollisionResults;
import com.jme3.input.KeyInput;
import com.jme3.input.MouseInput;
import com.jme3.input.event.KeyInputEvent;
import com.jme3.input.event.MouseButtonEvent;
import com.jme3.input.event.MouseMotionEvent;
import com.jme3.math.Ray;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.simsilica.lemur.Button;
import com.simsilica.lemur.Label;
import com.simsilica.lemur.TextField;
import com.simsilica.lemur.event.CursorButtonEvent;
import com.simsilica.lemur.event.CursorEventControl;
import com.simsilica.lemur.event.CursorMotionEvent;
import com.simsilica.lemur.event.DefaultCursorListener;
import com.simsilica.lemur.event.DefaultMouseListener;
import com.simsilica.lemur.event.KeyAction;
import com.simsilica.lemur.event.MouseEventControl;
import com.smousseur.orbitlab.app.HudWindow;
import com.smousseur.orbitlab.app.HudWindows;
import com.smousseur.orbitlab.app.ScreenRect;
import com.smousseur.orbitlab.app.converters.TimeConverter;
import com.smousseur.orbitlab.engine.events.EventBus;
import com.smousseur.orbitlab.ui.AppStyles;
import com.smousseur.orbitlab.ui.HudWindowRoot;
import com.smousseur.orbitlab.ui.UiLayers;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/**
 * The time capsule before and after it becomes a free window: where it can be grabbed, what it
 * covers, and whether it moves, closes, reopens and stacks like the other windows.
 *
 * <p>A probe, not a test: run with {@code -Dorbitlab.probe=true -Dorbitlab.probe.set=<set> --tests
 * '*Ui17CapsuleWindowProbe*'}. The report goes to {@code build/ui17/<set>/}. No image is written:
 * the verdicts carry the check.
 *
 * <p>The grab surface is read through Lemur itself. A real pointer is moved over a grid of the
 * capsule, never pressed, and a measuring listener on every element that listens records which one
 * Lemur names as the element under it. A press is delivered to that element and to no parent of it,
 * so the points that name the root are exactly the points from which a drag of the root can start.
 *
 * <p>An answer that is not the wanted one is reported, not failed: the probe runs before the work
 * as well as after it.
 */
@EnabledIfSystemProperty(named = "orbitlab.probe", matches = "true")
class Ui17CapsuleWindowProbe {

  private static final Path OUT =
      Path.of("build", "ui17", System.getProperty("orbitlab.probe.set", "current"));

  /** The width of the speed track before the capsule had a cross, as this probe first read it. */
  private static final float BEFORE_TRACK_WIDTH = 125f;

  /** The room the cross takes from the track. */
  private static final float CROSS_ROOM = 24f;

  /** Where each root opened before the capsule became a window, as this probe first read it. */
  private static final Map<String, InterfaceProbeApp.Rect> L0_PLACES =
      Map.of(
          "capsule",
          new InterfaceProbeApp.Rect(340f, 26f, 940f, 78f),
          HudWindow.MISSION_PANEL,
          new InterfaceProbeApp.Rect(16f, 444f, 366f, 676f),
          HudWindow.MISSION_MANAGEMENT,
          new InterfaceProbeApp.Rect(280f, 87f, 1000f, 675f),
          HudWindow.TELEMETRY,
          new InterfaceProbeApp.Rect(996f, 413f, 1264f, 676f),
          HudWindow.MISSION_TIMELINE,
          new InterfaceProbeApp.Rect(340f, 86f, 940f, 158f));

  /** Spacing of the grab grid, in pixels. */
  private static final int GRID = 4;

  /**
   * Real time left to Lemur after each move of the grid: it looks for what is under the pointer at
   * most every 16.7 ms.
   */
  private static final long PICK_NANOS = 25_000_000L;

  /** Far enough to push any window past any edge of a 1280 x 720 screen. */
  private static final float PUSH = 2_000f;

  private static final String LOT = "L1";

  @Test
  void measureTheCapsuleAsAWindow() throws Exception {
    new CapsuleApp().play();
  }

  private static final class CapsuleApp extends InterfaceProbeApp {

    private final ProbeVerdicts verdicts = new ProbeVerdicts();
    private final List<String> measures = new ArrayList<>();

    private Spatial capsule;
    private Grab grab;
    private Rect track;
    private Rect dateBox;

    /** Where the pointer is a grab point of the capsule, from its top-left corner. */
    private Vector2f grabOffset;

    private float pointerX = WIDTH - 2f;
    private float pointerY = HEIGHT / 2f;

    private Vector3f movedFrom;
    private Vector3f leftAt;
    private boolean closedByCross;
    private boolean coveredBefore;

    CapsuleApp() {
      super(OUT);
    }

    @Override
    public void simpleUpdate(float tpf) {
      if (grab != null && !grab.done) {
        grab.advance();
        return;
      }
      super.simpleUpdate(tpf);
    }

    @Override
    void script() {
      openMissionPanel();
      then(
          () -> publish(new EventBus.UiNavigationEvent.OpenMissionManagement()),
          this::readDefaults);
      then(this::enterDate);
      then(this::rejectDate, this::readRefusedDate);
      then(() -> runKey(dateField(), KeyInput.KEY_ESCAPE));
      then(() -> grab = new Grab(), this::readGrab);
      scriptMenu();
      scriptStacking();
      scriptMoves();
      scriptCloseAndReopen();
      scriptWindowsToTheBottom();
      scriptEscape();
    }

    // -------------------------------------------------------------------------------------------
    // Script
    // -------------------------------------------------------------------------------------------

    private void readDefaults() {
      capsule = findCapsule();
      track = Rect.drawn(geometryWearing(capsule, "scrubber-track"));
      Spatial dateTarget =
          listeners(capsule).stream()
              .filter(s -> !(s instanceof Button) && s != capsule && crossOf(s) == null)
              .filter(s -> Rect.laidOut(s).left() > track.right())
              .findFirst()
              .orElseThrow();
      dateBox = Rect.laidOut(dateTarget);

      Map<String, Spatial> roots = roots();
      roots.forEach(
          (name, root) ->
              verdicts.note(
                  "default",
                  String.format(
                      Locale.ROOT,
                      "%s open %s, laid out %s, depth %.0f",
                      name,
                      yesNo(isShown(root)),
                      Rect.laidOut(root),
                      root.getWorldTranslation().z)));
      long unchanged =
          roots.entrySet().stream()
              .filter(root -> Rect.laidOut(root.getValue()).equals(L0_PLACES.get(root.getKey())))
              .count();
      verdicts.ask(
          "default",
          "13. every root opens where it opened in L0 (x and y)",
          unchanged + " of " + L0_PLACES.size(),
          L0_PLACES.size() + " of " + L0_PLACES.size(),
          LOT);

      String name = windowName(capsule);
      verdicts.ask(
          "capsule",
          "1. registered as a free window",
          name != null && context.hudWindows().isOpen(name),
          true,
          LOT);
      verdicts.ask(
          "capsule",
          "3. its parts stay within one window step of depth (running date)",
          deepestPart(capsule) < HudWindows.DEPTH_STEP,
          true,
          LOT);
      measures.add(
          String.format(
              Locale.ROOT, "Speed track: %s, width %.1f px", track, track.right() - track.left()));
      measures.add("Date box: " + dateBox);
      measures.add("Drawn area, date shown: " + describe(HudWindowRoot.drawnArea(capsule)));
      measures.add(
          String.format(
              Locale.ROOT, "Deepest part, date shown: %.1f above the root", deepestPart(capsule)));

      verdicts.ask(
          "capsule",
          "12. speed track width",
          px(track.right() - track.left()),
          px(BEFORE_TRACK_WIDTH - CROSS_ROOM),
          LOT);
    }

    private void readRefusedDate() {
      measures.add("Drawn area, date refused: " + describe(HudWindowRoot.drawnArea(capsule)));
      measures.add(
          String.format(
              Locale.ROOT,
              "Deepest part, date refused: %.1f above the root",
              deepestPart(capsule)));
      verdicts.ask(
          "capsule",
          "3. its parts stay within one window step of depth (date refused)",
          deepestPart(capsule) < HudWindows.DEPTH_STEP,
          true,
          LOT);
    }

    private void readGrab() {
      int root = 0;
      Map<Character, Integer> counts = new LinkedHashMap<>();
      for (char[] row : grab.map) {
        for (char c : row) {
          counts.merge(c, 1, Integer::sum);
          if (c == '#') {
            root++;
          }
        }
      }
      int points = grab.cols * grab.rows;
      measures.add(
          String.format(
              Locale.ROOT,
              "Grab surface: %d of %d points reach the root (%.1f %%), about %d px2 of %.0f;"
                  + " grid of %d x %d at %d px, walked in %.1f s",
              root,
              points,
              100.0 * root / points,
              root * GRID * GRID,
              (grab.area.right() - grab.area.left()) * (grab.area.top() - grab.area.bottom()),
              grab.cols,
              grab.rows,
              GRID,
              (grab.endedAt - grab.startedAt) / 1e9));
      measures.add("Points per element: " + counts);
      measures.add(
          "Map, top row first ('#' root, L LIVE, T transport, P playhead, + speed, D date,"
              + " X cross, ? other, . nothing of the capsule):");
      for (char[] row : grab.map) {
        measures.add("  " + new String(row));
      }
      grabOffset = grab.pointNearestTheMiddle();
      measures.add(
          grabOffset == null
              ? "No point of the capsule reaches its root: nothing to drag it by."
              : String.format(
                  Locale.ROOT,
                  "Drags start %.0f px right of the left edge and %.0f px below the top",
                  grabOffset.x,
                  grabOffset.y));
    }

    private void scriptMenu() {
      then(
          () -> click(context.guiGraph().getMissionPanelNode(), "WINDOWS"),
          () ->
              verdicts.ask(
                  "menu",
                  "8. WINDOWS lists",
                  String.join(", ", entries()),
                  "Missions, Mission management, Telemetry, Timeline, Mission timeline",
                  LOT));
      then(() -> click(context.guiGraph().getMissionPanelNode(), "WINDOWS"));
    }

    private void scriptStacking() {
      then(
          () -> context.hudWindows().bringToFront(HudWindow.MISSION_MANAGEMENT),
          () ->
              verdicts.ask(
                  "stacking",
                  "2. a window brought to the front stands in front of the capsule",
                  management().getWorldTranslation().z > capsule.getWorldTranslation().z,
                  true,
                  LOT));
    }

    private void scriptMoves() {
      then(() -> movedFrom = capsule.getLocalTranslation().clone());
      dragCapsule(40f, 200f);
      then(
          () -> {},
          () -> {
            Vector3f at = capsule.getLocalTranslation();
            verdicts.note(
                "move",
                "capsule top-left from " + xy(movedFrom) + " to " + xy(at) + " after +40, +200");
            verdicts.ask(
                "move",
                "4. dragging the capsule by its background moves it",
                at.x != movedFrom.x || at.y != movedFrom.y,
                true,
                LOT);
          });

      int[] edges = new int[1];
      pushCapsule(-PUSH, 0f, "left", () -> Rect.laidOut(capsule).left() == 0f, edges);
      pushCapsule(PUSH, 0f, "right", () -> Rect.laidOut(capsule).right() == WIDTH, edges);
      pushCapsule(
          0f,
          PUSH,
          "top",
          () -> Rect.laidOut(capsule).top() == HEIGHT - AppStyles.BREADCRUMB_BAND_HEIGHT_PX,
          edges);
      scriptRefusalUnderTheBand();
      pushCapsule(0f, -PUSH, "bottom", () -> Rect.laidOut(capsule).bottom() == 0f, edges);
      then(
          () -> {},
          () ->
              verdicts.ask(
                  "edges",
                  "5. pushed past each edge, the capsule stops whole against it",
                  edges[0] + " of 4",
                  "4 of 4",
                  LOT));
    }

    /**
     * A date refused while the capsule is pushed against the band: its explanation must be drawn
     * whole on screen, under the band and within the capsule's width.
     */
    private void scriptRefusalUnderTheBand() {
      then(this::enterDate);
      then(
          this::rejectDate,
          () -> {
            Rect box = Rect.laidOut(capsule);
            ScreenRect drawn = HudWindowRoot.drawnArea(capsule);
            verdicts.note(
                "refusal", "capsule " + box + ", drawn with the refusal card " + describe(drawn));
            boolean shown = drawn.top() > box.top() || drawn.bottom() < box.bottom();
            boolean whole =
                drawn.left() >= box.left()
                    && drawn.right() <= box.right()
                    && drawn.bottom() >= 0f
                    && drawn.top() <= HEIGHT - AppStyles.BREADCRUMB_BAND_HEIGHT_PX;
            verdicts.ask(
                "refusal",
                "14. against the band, the refusal card is whole on screen within the capsule",
                shown && whole,
                true,
                LOT);
          });
      then(() -> runKey(dateField(), KeyInput.KEY_ESCAPE));
    }

    private void pushCapsule(
        float dx, float dy, String edge, BooleanSupplier against, int[] edges) {
      dragCapsule(dx, dy);
      then(
          () -> {},
          () -> {
            Rect at = Rect.laidOut(capsule);
            boolean whole =
                at.left() >= 0f
                    && at.right() <= WIDTH
                    && at.bottom() >= 0f
                    && at.top() <= HEIGHT - AppStyles.BREADCRUMB_BAND_HEIGHT_PX;
            boolean stops = against.getAsBoolean() && whole;
            if (stops) {
              edges[0]++;
            }
            verdicts.note("edges", "pushed " + edge + ": " + at + (stops ? ", against it" : ""));
          });
    }

    private void scriptCloseAndReopen() {
      dragCapsule(0f, 250f);
      then(
          () -> {
            leftAt = capsule.getLocalTranslation().clone();
            Geometry cross = crossOf(capsule);
            if (cross != null) {
              click(listenerAbove(cross));
            }
          },
          () -> {
            Geometry cross = crossOf(capsule);
            Rect at = cross == null ? null : Rect.drawn(cross);
            boolean placed =
                at != null
                    && at.left() >= dateBox.right()
                    && at.right() <= Rect.laidOut(capsule).right();
            closedByCross = cross != null && !isShown(capsule);
            verdicts.note(
                "cross",
                cross == null
                    ? "no cross in the capsule"
                    : "cross at " + at + ", date box " + dateBox);
            verdicts.ask(
                "cross",
                "6. a cross right of the date closes the capsule",
                placed && closedByCross,
                true,
                LOT);
          });
      chooseFromWindows("Timeline");
      then(
          () -> {},
          () -> {
            Vector3f at = capsule.getLocalTranslation();
            verdicts.note("reopen", "left at " + xy(leftAt) + ", now at " + xy(at));
            verdicts.ask(
                "reopen",
                "9. moved, closed and reopened by Timeline, it comes back where it was",
                closedByCross && isShown(capsule) && at.x == leftAt.x && at.y == leftAt.y,
                true,
                LOT);
          });

      then(() -> context.hudWindows().bringToFront(HudWindow.MISSION_MANAGEMENT));
      then(
          () -> {},
          () -> {
            String name = windowName(capsule);
            coveredBefore = name != null && context.hudWindows().isCovered(name);
            verdicts.note(
                "cover",
                "capsule "
                    + Rect.laidOut(capsule)
                    + ", management "
                    + Rect.laidOut(management())
                    + ", capsule covered "
                    + yesNo(coveredBefore));
          });
      chooseFromWindows("Timeline");
      then(
          () -> {},
          () ->
              verdicts.ask(
                  "cover",
                  "10. covered, the capsule is brought to the front by Timeline",
                  coveredBefore
                      && isShown(capsule)
                      && capsule.getWorldTranslation().z > management().getWorldTranslation().z,
                  true,
                  LOT));
    }

    private void scriptWindowsToTheBottom() {
      int[] stopped = new int[1];
      for (String name :
          List.of(
              HudWindow.MISSION_PANEL,
              HudWindow.MISSION_MANAGEMENT,
              HudWindow.TELEMETRY,
              HudWindow.MISSION_TIMELINE)) {
        Vector3f[] from = new Vector3f[1];
        then(
            () ->
                from[0] =
                    context.hudWindows().isOpen(name)
                        ? windowRootNamed(name).getLocalTranslation().clone()
                        : null);
        drag(() -> from[0] == null ? null : grabPointOf(windowRootNamed(name)), 0f, -PUSH);
        then(
            () -> {},
            () -> {
              if (from[0] == null) {
                verdicts.note("bottom", name + " is not open: not dragged");
                return;
              }
              Spatial root = windowRootNamed(name);
              float header = headerHeight(root);
              float top = root.getLocalTranslation().y;
              boolean moved = top != from[0].y;
              if (top == header) {
                stopped[0]++;
              }
              verdicts.note(
                  "bottom",
                  String.format(
                      Locale.ROOT,
                      "%s: header %.0f px, top from %.1f to %.1f%s",
                      name,
                      header,
                      from[0].y,
                      top,
                      moved ? "" : " (did not move: no drag started)"));
            });
      }
      then(
          () -> {},
          () ->
              verdicts.ask(
                  "bottom",
                  "11. dragged to the bottom, a window stops with just its header on screen",
                  stopped[0] + " of 4",
                  "4 of 4",
                  LOT));
    }

    private void scriptEscape() {
      then(
          () -> {
            String name = windowName(capsule);
            if (name != null) {
              context.hudWindows().bringToFront(name);
            }
          });
      then(() -> pressKey(KeyInput.KEY_ESCAPE, true));
      then(
          () -> pressKey(KeyInput.KEY_ESCAPE, false),
          () ->
              verdicts.ask(
                  "escape",
                  "7. ESC closes the capsule when it is in front",
                  !isShown(capsule),
                  true,
                  LOT));
    }

    // -------------------------------------------------------------------------------------------
    // Gestures
    // -------------------------------------------------------------------------------------------

    /**
     * Brings the capsule to the front first, as the press would in the application: the input relay
     * that does it there is not installed here, and a window left in front of the capsule would
     * take the drag.
     */
    private void dragCapsule(float dx, float dy) {
      then(
          () -> {
            String name = windowName(capsule);
            if (name != null) {
              context.hudWindows().bringToFront(name);
            }
          });
      drag(
          () -> {
            if (grabOffset == null) {
              return null;
            }
            Vector3f corner = capsule.getWorldTranslation();
            return new Vector2f(corner.x + grabOffset.x, corner.y - grabOffset.y);
          },
          dx,
          dy);
    }

    /** A press, two moves and a release, each one a step so that Lemur sees every one of them. */
    private void drag(Supplier<Vector2f> from, float dx, float dy) {
      Vector2f[] start = new Vector2f[1];
      then(
          () -> {
            start[0] = from.get();
            if (start[0] != null) {
              moveTo(start[0].x, start[0].y);
            }
          });
      then(() -> pressIfStarted(start[0], true));
      then(() -> moveIfStarted(start[0], dx / 2f, dy / 2f));
      then(() -> moveIfStarted(start[0], dx, dy));
      then(() -> pressIfStarted(start[0], false));
    }

    private void pressIfStarted(Vector2f start, boolean down) {
      if (start != null) {
        asTheWindowWould(
            () ->
                inputManager.onMouseButtonEvent(
                    new MouseButtonEvent(
                        MouseInput.BUTTON_LEFT, down, (int) pointerX, (int) pointerY)));
      }
    }

    private void moveIfStarted(Vector2f start, float dx, float dy) {
      if (start != null) {
        moveTo(start.x + dx, start.y + dy);
      }
    }

    private void moveTo(float x, float y) {
      MouseMotionEvent event =
          new MouseMotionEvent(
              Math.round(x),
              Math.round(y),
              Math.round(x - pointerX),
              Math.round(y - pointerY),
              0,
              0);
      pointerX = x;
      pointerY = y;
      asTheWindowWould(() -> inputManager.onMouseMotionEvent(event));
    }

    private void pressKey(int keyCode, boolean down) {
      asTheWindowWould(
          () -> inputManager.onKeyEvent(new KeyInputEvent(keyCode, (char) 0, down, false)));
    }

    /** Opens WINDOWS and chooses an entry, or closes the menu again when it has no such entry. */
    private void chooseFromWindows(String entry) {
      then(() -> click(context.guiGraph().getMissionPanelNode(), "WINDOWS"));
      then(
          () -> {
            if (entries().contains(entry)) {
              click(menu(), entry);
            } else {
              verdicts.note("menu", "no entry " + entry + " in WINDOWS");
              click(context.guiGraph().getMissionPanelNode(), "WINDOWS");
            }
          });
    }

    private void enterDate() {
      String now = TimeConverter.formatDate(context.clock().now());
      Label date =
          all(capsule, Label.class).stream()
              .filter(label -> now.equals(label.getText()))
              .findFirst()
              .orElseThrow();
      Spatial target =
          ((Node) capsule)
              .getChildren().stream()
                  .filter(child -> child.getControl(MouseEventControl.class) != null)
                  .filter(child -> !Rect.laidOut(child).intersection(Rect.laidOut(date)).isEmpty())
                  .findFirst()
                  .orElseThrow();
      click(target);
    }

    private void rejectDate() {
      TextField field = dateField();
      field.setText("not a date");
      runKey(field, KeyInput.KEY_RETURN);
    }

    private TextField dateField() {
      return all(capsule, TextField.class).getFirst();
    }

    private static void runKey(TextField field, int keyCode) {
      KeyAction key = new KeyAction(keyCode);
      field.getActionMap().get(key).keyAction(null, key);
    }

    // -------------------------------------------------------------------------------------------
    // Surfaces
    // -------------------------------------------------------------------------------------------

    /**
     * The capsule shares its node with the mission timeline. It is found as the other child, marked
     * or not, so that the probe reads it the same way before and after it becomes a window.
     */
    private Spatial findCapsule() {
      return context.guiGraph().getTimelineNode().getChildren().stream()
          .filter(child -> !HudWindow.MISSION_TIMELINE.equals(windowName(child)))
          .findFirst()
          .orElseThrow();
    }

    private Map<String, Spatial> roots() {
      Map<String, Spatial> roots = new LinkedHashMap<>();
      roots.put("capsule", capsule);
      roots.put(HudWindow.MISSION_PANEL, displayPanel());
      roots.put(HudWindow.MISSION_MANAGEMENT, management());
      roots.put(HudWindow.TELEMETRY, telemetry());
      roots.put(HudWindow.MISSION_TIMELINE, missionTimeline());
      return roots;
    }

    private Spatial windowRootNamed(String name) {
      return switch (name) {
        case HudWindow.MISSION_PANEL -> displayPanel();
        case HudWindow.MISSION_MANAGEMENT -> management();
        case HudWindow.TELEMETRY -> telemetry();
        case HudWindow.MISSION_TIMELINE -> missionTimeline();
        default -> throw new IllegalArgumentException(name);
      };
    }

    private static String windowName(Spatial root) {
      return HudWindowRoot.containing(root)
          .filter(marked -> marked == root)
          .map(HudWindowRoot::nameOf)
          .orElse(null);
    }

    private static float headerHeight(Spatial root) {
      Float height = root.getUserData("hudWindow.header");
      return height == null ? 0f : height;
    }

    private boolean isMenuOpen() {
      return context.guiGraph().getMissionPanelNode().getChildren().stream()
          .anyMatch(child -> child.getLocalTranslation().z == UiLayers.MENU_DROPDOWN);
    }

    private List<String> entries() {
      if (!isMenuOpen()) {
        return List.of();
      }
      return all(menu(), Button.class).stream().map(Label::getText).toList();
    }

    private boolean isShown(Spatial spatial) {
      for (Spatial s = spatial; s != null; s = s.getParent()) {
        if (s.getCullHint() == Spatial.CullHint.Always) {
          return false;
        }
        if (s == guiNode) {
          return true;
        }
      }
      return false;
    }

    /** How far in front of its root the capsule draws its nearest part. */
    private static float deepestPart(Spatial root) {
      float base = root.getWorldTranslation().z;
      float deepest = 0f;
      for (Geometry geometry : all(root, Geometry.class)) {
        deepest = Math.max(deepest, geometry.getWorldTranslation().z - base);
      }
      return deepest;
    }

    private static Geometry geometryWearing(Spatial root, String texture) {
      return all(root, Geometry.class).stream()
          .filter(geometry -> texture.equals(textureOf(geometry)))
          .findFirst()
          .orElseThrow(() -> new IllegalStateException("nothing wears " + texture));
    }

    private static Geometry crossOf(Spatial root) {
      return all(root, Geometry.class).stream()
          .filter(geometry -> "icon-close".equals(textureOf(geometry)))
          .findFirst()
          .orElse(null);
    }

    private static Spatial listenerAbove(Spatial spatial) {
      for (Spatial s = spatial; s != null; s = s.getParent()) {
        if (s.getControl(MouseEventControl.class) != null) {
          return s;
        }
      }
      throw new IllegalStateException("nothing listens above " + spatial);
    }

    /** The elements Lemur can name under the pointer: those with an enabled listener control. */
    private static List<Spatial> listeners(Spatial root) {
      return all(root, Spatial.class).stream().filter(CapsuleApp::listens).toList();
    }

    private static boolean listens(Spatial spatial) {
      CursorEventControl cursor = spatial.getControl(CursorEventControl.class);
      MouseEventControl mouse = spatial.getControl(MouseEventControl.class);
      return cursor != null && cursor.isEnabled() || mouse != null && mouse.isEnabled();
    }

    /**
     * A point of a window's header that Lemur would hand to the window's root, found by Lemur's own
     * rule applied to a ray: the nearest geometry, then its first ancestor that listens. It only
     * chooses where a drag starts; whether the window moves is read afterwards.
     */
    private Vector2f grabPointOf(Spatial root) {
      Rect box = Rect.laidOut(root);
      float header = headerHeight(root);
      float width = box.right() - box.left();
      for (int row = 0; row * GRID < header / 2f; row++) {
        for (int col = 1; col * GRID < width - GRID; col++) {
          float x = box.left() + col * GRID;
          float y = box.top() - header / 2f - row * GRID;
          if (hitTargetAt(x, y) == root) {
            return new Vector2f(x, y);
          }
        }
      }
      verdicts.note("bottom", "no point of the header reaches " + windowName(root));
      return null;
    }

    private Spatial hitTargetAt(float x, float y) {
      CollisionResults hits = new CollisionResults();
      guiNode.collideWith(new Ray(new Vector3f(x, y, 1_000f), new Vector3f(0f, 0f, -1f)), hits);
      for (CollisionResult hit : hits) {
        for (Spatial s = hit.getGeometry(); s != null; s = s.getParent()) {
          if (listens(s)) {
            return s;
          }
        }
      }
      return null;
    }

    // -------------------------------------------------------------------------------------------
    // Report
    // -------------------------------------------------------------------------------------------

    @Override
    String report() {
      StringBuilder report = new StringBuilder(verdicts.report());
      report.append(System.lineSeparator()).append("Measures").append(System.lineSeparator());
      measures.forEach(line -> report.append(line).append(System.lineSeparator()));
      return report.toString();
    }

    private static String describe(ScreenRect area) {
      return String.format(
          Locale.ROOT,
          "x %.0f..%.0f, y %.0f..%.0f (%.0f x %.0f)",
          area.left(),
          area.right(),
          area.bottom(),
          area.top(),
          area.right() - area.left(),
          area.top() - area.bottom());
    }

    private static String xy(Vector3f at) {
      return String.format(Locale.ROOT, "(%.1f, %.1f)", at.x, at.y);
    }

    private static String px(float value) {
      return String.format(Locale.ROOT, "%.1f px", value);
    }

    private static String yesNo(boolean answer) {
      return answer ? "yes" : "no";
    }

    // -------------------------------------------------------------------------------------------
    // Grab grid
    // -------------------------------------------------------------------------------------------

    /**
     * Walks the pointer over the capsule, one point per pick of Lemur, and writes down the element
     * Lemur names under each point. The script waits while it runs.
     */
    private final class Grab {

      private final Rect area = Rect.laidOut(capsule);
      private final int cols = Math.round((area.right() - area.left()) / GRID);
      private final int rows = Math.round((area.top() - area.bottom()) / GRID);
      private final char[][] map = new char[rows][cols];
      private final Map<Spatial, Object> recorders = new LinkedHashMap<>();

      private char pointed = '.';
      private int index = -1;
      private int frames;
      private long movedAt;
      private long startedAt;
      private long endedAt;
      private boolean done;

      void advance() {
        if (index < 0) {
          listeners(capsule).forEach(this::record);
          startedAt = System.nanoTime();
          index = 0;
          moveToPoint();
          return;
        }
        frames++;
        if (frames < 2 || System.nanoTime() - movedAt < PICK_NANOS) {
          return;
        }
        map[index / cols][index % cols] = pointed;
        index++;
        if (index < cols * rows) {
          moveToPoint();
          return;
        }
        recorders.forEach(this::forget);
        moveTo(WIDTH - 2f, HEIGHT / 2f);
        endedAt = System.nanoTime();
        done = true;
      }

      private void moveToPoint() {
        int row = index / cols;
        int col = index % cols;
        moveTo(area.left() + GRID / 2f + col * GRID, area.top() - GRID / 2f - row * GRID);
        frames = 0;
        movedAt = System.nanoTime();
      }

      private void record(Spatial element) {
        char mark = markOf(element);
        if (element.getControl(MouseEventControl.class) != null) {
          DefaultMouseListener recorder =
              new DefaultMouseListener() {
                @Override
                public void mouseEntered(MouseMotionEvent event, Spatial target, Spatial capture) {
                  pointed = mark;
                }

                @Override
                public void mouseExited(MouseMotionEvent event, Spatial target, Spatial capture) {
                  if (pointed == mark) {
                    pointed = '.';
                  }
                }

                @Override
                public void mouseButtonEvent(
                    MouseButtonEvent event, Spatial target, Spatial capture) {}
              };
          MouseEventControl.addListenersToSpatial(element, recorder);
          recorders.put(element, recorder);
        } else {
          DefaultCursorListener recorder =
              new DefaultCursorListener() {
                @Override
                public void cursorEntered(
                    CursorMotionEvent event, Spatial target, Spatial capture) {
                  pointed = mark;
                }

                @Override
                public void cursorExited(CursorMotionEvent event, Spatial target, Spatial capture) {
                  if (pointed == mark) {
                    pointed = '.';
                  }
                }

                @Override
                public void cursorButtonEvent(
                    CursorButtonEvent event, Spatial target, Spatial capture) {}
              };
          CursorEventControl.addListenersToSpatial(element, recorder);
          recorders.put(element, recorder);
        }
      }

      private void forget(Spatial element, Object recorder) {
        if (recorder instanceof DefaultMouseListener mouse) {
          MouseEventControl.removeListenersFromSpatial(element, mouse);
        } else {
          CursorEventControl.removeListenersFromSpatial(element, (DefaultCursorListener) recorder);
        }
      }

      private char markOf(Spatial element) {
        if (element == capsule) {
          return '#';
        }
        if (element instanceof Button button && "LIVE".equals(button.getText())) {
          return 'L';
        }
        if (element.getControl(MouseEventControl.class) == null) {
          return 'P';
        }
        if (crossOf(element) != null) {
          return 'X';
        }
        Rect box = Rect.drawn(element);
        float centre = (box.left() + box.right()) / 2f;
        if (centre < track.left()) {
          return 'T';
        }
        if (centre > track.right()) {
          return element instanceof Button ? '+' : 'D';
        }
        return '?';
      }

      /** The root point nearest the middle of the capsule, from its top-left corner. */
      Vector2f pointNearestTheMiddle() {
        Vector2f best = null;
        float bestDistance = Float.MAX_VALUE;
        for (int row = 0; row < rows; row++) {
          for (int col = 0; col < cols; col++) {
            if (map[row][col] != '#') {
              continue;
            }
            float x = GRID / 2f + col * GRID;
            float y = GRID / 2f + row * GRID;
            float distance =
                Math.abs(x - (area.right() - area.left()) / 2f)
                    + Math.abs(y - (area.top() - area.bottom()) / 2f);
            if (distance < bestDistance) {
              bestDistance = distance;
              best = new Vector2f(x, y);
            }
          }
        }
        return best;
      }
    }
  }
}
