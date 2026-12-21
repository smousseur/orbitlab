package com.smousseur.orbitlab.states.mission;

import com.smousseur.orbitlab.ui.menu.AppMenuItem;
import com.smousseur.orbitlab.ui.menu.AppMenuSpec;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Pure logic of the menu bar: which menu is open, check marks and per-entry availability. Knows
 * nothing of Lemur or JME so it can be unit-tested outside the render loop, the way {@link
 * MissionDisplayPanelRules} is for the display panel.
 *
 * <p>At most one menu is open at a time. Once one is, passing over another title opens that one
 * instead, the way a desktop menu bar behaves; while every menu is closed, passing over a title
 * does nothing.
 *
 * <p>The model does not own the truth behind a check mark — the surface or the setting the entry
 * commands does. The owning app state pushes that state in through {@link #setChecked(String,
 * boolean)}; the model only remembers it so the view has a single place to read from.
 */
public final class AppMenuModel {

  private final Map<String, AppMenuSpec> menusById = new LinkedHashMap<>();
  private final Map<String, AppMenuItem> itemsById = new LinkedHashMap<>();
  private final Map<String, AppMenuSpec> menuOfItem = new LinkedHashMap<>();
  private final List<AppMenuSpec> menus;
  private final List<AppMenuItem> items;
  private final Set<String> checked = new HashSet<>();
  private final Set<String> disabled = new HashSet<>();

  /** The open menu, or {@code null} while every menu is closed. */
  private AppMenuSpec open;

  /**
   * @param menus the menus, in display order; menu ids must be unique, and entry ids unique across
   *     all menus
   */
  public AppMenuModel(List<AppMenuSpec> menus) {
    Objects.requireNonNull(menus, "menus");
    List<AppMenuItem> all = new ArrayList<>();
    for (AppMenuSpec menu : menus) {
      if (menusById.put(menu.id(), menu) != null) {
        throw new IllegalArgumentException("Duplicate menu id: " + menu.id());
      }
      for (AppMenuItem item : menu.items()) {
        if (itemsById.put(item.id(), item) != null) {
          throw new IllegalArgumentException("Duplicate menu item id: " + item.id());
        }
        menuOfItem.put(item.id(), menu);
        all.add(item);
      }
    }
    this.menus = List.copyOf(menus);
    this.items = List.copyOf(all);
  }

  /** The menus, in display order. */
  public List<AppMenuSpec> menus() {
    return menus;
  }

  /** Every entry of every menu, menu after menu, in display order. */
  public List<AppMenuItem> items() {
    return items;
  }

  /** Whether any menu is open. */
  public boolean isOpen() {
    return open != null;
  }

  public boolean isOpen(String menuId) {
    return open != null && open.id().equals(menuId);
  }

  /**
   * @return the id of the open menu, or empty while every menu is closed
   */
  public Optional<String> openMenu() {
    return open == null ? Optional.empty() : Optional.of(open.id());
  }

  /**
   * Records a click on a title: opens its menu, closing any other, or closes it when it is the one
   * already open.
   *
   * @throws IllegalArgumentException if {@code menuId} is unknown
   */
  public void clickTitle(String menuId) {
    AppMenuSpec menu = requireMenu(menuId);
    open = open == menu ? null : menu;
  }

  /**
   * Records the pointer entering a title: opens its menu in place of the one open, and does nothing
   * while every menu is closed.
   *
   * @throws IllegalArgumentException if {@code menuId} is unknown
   */
  public void hoverTitle(String menuId) {
    AppMenuSpec menu = requireMenu(menuId);
    if (open != null) {
      open = menu;
    }
  }

  /** Closes the open menu; a no-op when every menu is already closed. */
  public void close() {
    open = null;
  }

  public boolean isChecked(String itemId) {
    return checked.contains(itemId);
  }

  /**
   * Mirrors into the model the state of the surface or setting a toggle entry commands.
   *
   * @throws IllegalArgumentException if {@code itemId} is unknown or is not a toggle entry
   */
  public void setChecked(String itemId, boolean value) {
    AppMenuItem item = requireItem(itemId);
    if (!item.isToggle()) {
      throw new IllegalArgumentException("Not a toggle menu item: " + itemId);
    }
    if (value) {
      checked.add(itemId);
    } else {
      checked.remove(itemId);
    }
  }

  public boolean isEnabled(String itemId) {
    return itemsById.containsKey(itemId) && !disabled.contains(itemId);
  }

  /**
   * Enables or disables an entry. A disabled entry is shown greyed out and swallows its click
   * without closing its menu.
   *
   * @throws IllegalArgumentException if {@code itemId} is unknown
   */
  public void setEnabled(String itemId, boolean value) {
    requireItem(itemId);
    if (value) {
      disabled.remove(itemId);
    } else {
      disabled.add(itemId);
    }
  }

  /**
   * Records a click on an entry.
   *
   * @param itemId the clicked entry
   * @return the id of the entry to run, closing its menu unless that menu {@linkplain
   *     AppMenuSpec#staysOpen() stays open}; empty — and the menu left as it is — when the entry is
   *     unknown or disabled
   */
  public Optional<String> select(String itemId) {
    if (!isEnabled(itemId)) {
      return Optional.empty();
    }
    if (!menuOfItem.get(itemId).staysOpen()) {
      close();
    }
    return Optional.of(itemId);
  }

  private AppMenuSpec requireMenu(String menuId) {
    AppMenuSpec menu = menusById.get(menuId);
    if (menu == null) {
      throw new IllegalArgumentException("Unknown menu: " + menuId);
    }
    return menu;
  }

  private AppMenuItem requireItem(String itemId) {
    AppMenuItem item = itemsById.get(itemId);
    if (item == null) {
      throw new IllegalArgumentException("Unknown menu item: " + itemId);
    }
    return item;
  }
}
