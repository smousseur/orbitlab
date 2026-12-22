package com.smousseur.orbitlab.ui.menu;

import java.util.List;
import java.util.Objects;

/**
 * One menu of the bar at the top of the screen: its title in the band, the entries it opens on, and
 * whether a choice closes it.
 *
 * @param id stable identifier the bar reports back to its owner when the title is used
 * @param title text of the title in the band, in capitals like the other titles of the HUD
 * @param iconName icon drawn before the title in its own colours, relative to {@code interface/}
 *     and without extension, or {@code null} for a title drawn as text alone
 * @param staysOpen whether the menu stays open after a choice, so that several of its boxes can be
 *     ticked in a row; a menu that runs actions closes once one is chosen
 * @param atRightEnd whether the title stands at the right end of the band, away from the others,
 *     which follow one another from its left end
 * @param items the entries, in display order
 */
public record AppMenuSpec(
    String id,
    String title,
    String iconName,
    boolean staysOpen,
    boolean atRightEnd,
    List<AppMenuItem> items) {

  public AppMenuSpec {
    Objects.requireNonNull(id, "id");
    Objects.requireNonNull(title, "title");
    items = List.copyOf(Objects.requireNonNull(items, "items"));
    if (items.isEmpty()) {
      throw new IllegalArgumentException("A menu needs at least one entry: " + id);
    }
    long withIcon = items.stream().filter(AppMenuItem::hasIcon).count();
    if (withIcon != 0 && withIcon != items.size()) {
      throw new IllegalArgumentException(
          "Either every entry of a menu has an icon or none has: " + id);
    }
  }

  /** Builds a menu without a title icon, which closes after a choice. */
  public static AppMenuSpec of(String id, String title, List<AppMenuItem> items) {
    return new AppMenuSpec(id, title, null, false, false, items);
  }

  /** Returns the same menu, its title preceded by an icon. */
  public AppMenuSpec withIcon(String iconName) {
    return new AppMenuSpec(
        id, title, Objects.requireNonNull(iconName, "iconName"), staysOpen, atRightEnd, items);
  }

  /** Returns the same menu, left open after a choice. */
  public AppMenuSpec staysOpenAfterAChoice() {
    return new AppMenuSpec(id, title, iconName, true, atRightEnd, items);
  }

  /** Returns the same menu, its title at the right end of the band. */
  public AppMenuSpec standsAtTheRightEnd() {
    return new AppMenuSpec(id, title, iconName, staysOpen, true, items);
  }

  /** Whether the title of this menu is drawn with an icon. */
  public boolean hasIcon() {
    return iconName != null;
  }
}
