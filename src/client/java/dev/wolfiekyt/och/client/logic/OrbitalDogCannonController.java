package dev.wolfiekyt.och.client.logic;

import dev.wolfiekyt.och.client.config.OCHConfig;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.passive.WolfEntity;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Uses the same normal entity interaction for bones and wolf armor.
 * Taming success is determined only by the wolf's synchronized vanilla
 * tame/owner data, exactly as it is in an integrated singleplayer world.
 */
public final class OrbitalDogCannonController {
    private static final int TAME_RETRY_TICKS = 20;

    private final Map<UUID, Integer> tameAttempts = new HashMap<>();
    private final Set<UUID> armorAttempted = new HashSet<>();
    private boolean enabled;
    private int clientTick;
    private int scanOffset;

    public boolean isEnabled() {
        return enabled;
    }

    public void toggle(MinecraftClient client) {
        enabled = !enabled;
        if (!enabled) {
            tameAttempts.clear();
            armorAttempted.clear();
            scanOffset = 0;
        }
        if (client.player != null) {
            client.player.sendMessage(Text.literal(enabled
                    ? "§a[Dog Aura] Enabled. Nearby wolves will be prepared."
                    : "§c[Dog Aura] Disabled."), false);
        }
    }

    public void tick(MinecraftClient client) {
        if (!enabled || client.player == null || client.world == null
                || client.interactionManager == null || client.currentScreen != null) return;

        clientTick++;
        var player = client.player;
        double radius = Math.max(2, Math.min(12, OCHConfig.auraRadius));
        double reach = player.isCreative() ? 5.0 : 3.0;
        double effectiveRadius = Math.min(radius, reach);

        var wolves = client.world.getEntitiesByClass(WolfEntity.class,
                player.getBoundingBox().expand(effectiveRadius),
                wolf -> wolf.isAlive()
                        && wolf.squaredDistanceTo(player) <= effectiveRadius * effectiveRadius);

        if (wolves.isEmpty()) return;

        int size = wolves.size();
        int start = Math.floorMod(scanOffset, size);

        for (int step = 0; step < size; step++) {
            int index = (start + step) % size;
            WolfEntity wolf = wolves.get(index);
            UUID id = wolf.getUuid();

            // The server's synchronized vanilla entity data is the source of
            // truth. Until it says tamed, use the same normal right-click as
            // armor, with a retry interval to avoid duplicate clicks in flight.
            if (!wolf.isTamed()) {
                Integer lastAttempt = tameAttempts.get(id);
                if (lastAttempt != null && clientTick - lastAttempt < TAME_RETRY_TICKS) continue;
                if (!selectHotbarItem(client, Items.BONE)) continue;

                rightClickWolf(client, wolf);
                tameAttempts.put(id, clientTick);
                scanOffset = (index + 1) % size;
                return;
            }

            tameAttempts.remove(id);
            if (!wolf.isOwner(player)) continue;

            if (wolf.isWearingBodyArmor()) {
                armorAttempted.add(id);
                continue;
            }

            if (!armorAttempted.contains(id) && selectHotbarItem(client, Items.WOLF_ARMOR)) {
                rightClickWolf(client, wolf);
                armorAttempted.add(id);
                scanOffset = (index + 1) % size;
                return;
            }
        }

        scanOffset = (start + 1) % size;
    }

    /**
     * Both taming and armor use precisely the same vanilla entity right-click.
     * Only the selected hotbar item differs.
     */
    private void rightClickWolf(MinecraftClient client, WolfEntity wolf) {
        client.interactionManager.interactEntity(client.player, wolf, Hand.MAIN_HAND);
    }

    private boolean selectHotbarItem(MinecraftClient client, Item item) {
        for (int slot = 0; slot < 9; slot++) {
            if (client.player.getInventory().getStack(slot).isOf(item)) {
                client.player.getInventory().setSelectedSlot(slot);
                return true;
            }
        }
        return false;
    }
}
