package com.smousseur.orbitlab.ui;

import com.smousseur.orbitlab.app.HudWindows;

/**
 * Depth scale of the GUI bucket. The base and the step of the free windows are defined by {@code
 * HudWindows} and mirrored here; every other layer is held here.
 *
 * <p>Every GUI surface shares one depth space. {@code GuiGraph} attaches its nodes to one frame and
 * translates none of them, so a node's position in the graph decides nothing: the bucket sorts on
 * world {@code z}, in rendering as in picking, and the higher {@code z} wins both.
 *
 * <p>The scale also orders dismissal. {@code HudSurfaces} ranks registered surfaces by their layer,
 * so the surface {@code ESC} sends away is by construction the one drawn in front. One ordering,
 * two uses.
 */
public final class UiLayers {

  /**
   * The scene sensor, behind every other surface: it is under the cursor exactly when nothing in
   * front of the scene is, which is when the orbits may be hovered.
   */
  public static final float SCENE = -10f;

  /** Permanent HUD under the free windows: breadcrumb band, planet billboards. */
  public static final float HUD = 0f;

  /**
   * Depth of the free window at the back; the others follow every {@link #WINDOW_STEP}. The free
   * windows (mission management, mission panel, telemetry, mission timeline, time capsule, help)
   * are not fixed here: {@code HudWindows} ranks them by focus and hands each one its depth. Their
   * step is defined there, and only mirrored here, because {@code app/} does not depend on {@code
   * ui/}.
   */
  public static final float WINDOW = HudWindows.BASE_DEPTH;

  /** Depth between two consecutive ranks of the free windows. */
  public static final float WINDOW_STEP = HudWindows.DEPTH_STEP;

  /**
   * Full-screen click catcher of the open menu. Deliberately below the titles, so that clicking a
   * title while a menu is open toggles it instead of being swallowed, and that passing over another
   * title switches menus.
   */
  public static final float MENU_CATCHER = 130f;

  /** The titles of the menu bar and its divider, permanently on screen in the band. */
  public static final float MENU_TITLE = 135f;

  /** The open menu. */
  public static final float MENU_DROPDOWN = 140f;

  /**
   * Full-screen click catcher behind the list of the mission timeline's track. In front of the
   * titles, unlike the menu's: any click outside the list closes it, one on a title included, so a
   * menu and the list are never open together.
   */
  public static final float TRACK_LIST_CATCHER = 150f;

  /** The list of transitions the track of the mission timeline opens. */
  public static final float TRACK_LIST = 160f;

  /** Backdrop of a modal surface. */
  public static final float MODAL_BACKDROP = 180f;

  /**
   * The help while a modal is up and in front of it. Between the modal and its backdrop, it is not
   * darkened, and a click on what the modal leaves in sight brings it back; behind a modal opened
   * over another, it is under both. Without a modal, the help is one of the free windows.
   */
  public static final float HELP_UNDER_MODAL = HudWindows.COMPANION_UNDER_MODAL_DEPTH;

  /** A modal surface: the mission wizard, the workspace browser. */
  public static final float MODAL = 201f;

  /**
   * The help while a modal is up and behind it. Far in front of the modal, whose lists open a
   * hundred units before it; behind a dialog, which asks something first.
   */
  public static final float HELP_OVER_MODAL = HudWindows.COMPANION_OVER_MODAL_DEPTH;

  /**
   * Backdrop of a modal opened while another one is up: the list of the workspaces, when the
   * application is left with the wizard open. In front of the lists the wizard opens, and behind
   * the help.
   */
  public static final float MODAL_OVER_MODAL_BACKDROP = 320f;

  /** A modal opened while another one is up. */
  public static final float MODAL_OVER_MODAL = 321f;

  /**
   * The notice cards: in front of every window and of the modal ones, behind the help, and behind a
   * dialog, which darkens them and keeps their clicks while it asks something. The wizard, the one
   * modal window that reaches their corner, has them put away while it is open, but for a failure
   * told meanwhile.
   */
  public static final float NOTICE = 335f;

  /** A blocking dialog shields whatever modal opened it, hence a second pair above. */
  public static final float DIALOG_BACKDROP = 400f;

  public static final float DIALOG = 401f;

  /**
   * The tooltips, in front of everything: one belongs to whatever the pointer is on, and may hang
   * out of its window over another. They never take the pointer, so nothing under them is blocked.
   */
  public static final float TOOLTIP = 500f;

  private UiLayers() {}
}
