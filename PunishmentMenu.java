package com.outlands.pvpstaff;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

import java.util.UUID;

public final class PunishmentMenu implements InventoryHolder {
    private final UUID target;
    private final String targetName;
    private final PunishmentLadder.Type type;
    private Inventory inventory;

    public PunishmentMenu(UUID target, String targetName, PunishmentLadder.Type type) {
        this.target = target;
        this.targetName = targetName;
        this.type = type;
    }

    public UUID target() { return target; }
    public String targetName() { return targetName; }
    public PunishmentLadder.Type type() { return type; }
    public void inventory(Inventory inventory) { this.inventory = inventory; }

    @Override
    public Inventory getInventory() { return inventory; }
}
