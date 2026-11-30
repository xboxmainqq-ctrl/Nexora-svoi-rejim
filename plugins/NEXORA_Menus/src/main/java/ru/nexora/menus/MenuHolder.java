package ru.nexora.menus;

import cn.nukkit.inventory.Inventory;
import cn.nukkit.inventory.InventoryHolder;

final class MenuHolder implements InventoryHolder {
    private Inventory inventory;
    void attach(Inventory inventory) { this.inventory = inventory; }
    @Override public Inventory getInventory() { return inventory; }
}