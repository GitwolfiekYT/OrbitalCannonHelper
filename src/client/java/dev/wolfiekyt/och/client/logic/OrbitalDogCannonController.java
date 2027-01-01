package dev.wolfiekyt.och.client.logic;

import dev.wolfiekyt.och.client.config.OCHConfig;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.passive.WolfEntity;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.EntityHitResult;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Dog Aura: prepares every eligible wolf in range without requiring the player
 * to aim at it. Entity interactions go through the vanilla interaction manager.
 */
public final class OrbitalDogCannonController {
    private static final int TAME_RETRY_TICKS = 10;

    private final Map<UUID, Integer> lastTameAttempt = new HashMap<>();
    private final Set<UUID> tameConfirmed = new HashSet<>();
    private final Set<UUID> armorAttempted = new HashSet<>();
    private final Set<UUID> sitAttempted = new HashSet<>();
    private boolean enabled;
    private int tick;

    public boolean isEnabled() {
        return enabled;
    }

    public void toggle(MinecraftClient client) {
        enabled = !enabled;
        lastTameAttempt.clear();
        tameConfirmed.clear();
        armorAttempted.clear();
        sitAttempted.clear();
        if (client.player != null) {
            client.player.sendMessage(Text.literal(enabled
                    ? "§a[Dog Aura] Enabled. Nearby wolves will be prepared."
                    : "§c[Dog Aura] Disabled."), false);
        }
    }

    public void tick(MinecraftClient client) {
        if (!enabled || client.player == null || client.world == null
                || client.interactionManager == null || client.currentScreen != null) return;

        tick++;

        double radius = Math.max(2, Math.min(12, OCHConfig.auraRadius));
        var player = client.player;
        double reach = player.isCreative() ? 5.0 : 3.0;
        double effectiveRadius = Math.min(radius, reach);
        var nearbyWolves = client.world.getEntitiesByClass(WolfEntity.class,
                player.getBoundingBox().expand(effectiveRadius),
                wolf -> wolf.isAlive()
                        && wolf.squaredDistanceTo(player) <= effectiveRadius * effectiveRadius);

        for (WolfEntity wolf : nearbyWolves) {
            UUID wolfId = wolf.getUuid();

            // The successful-tame status arrives before tame metadata is synchronized.
            if (!wolf.isTamed() && tameConfirmed.contains(wolfId)) continue;

            if (!wolf.isTamed()) {
                if (!selectHotbarItem(client, Items.BONE)) continue;
                Integer last = lastTameAttempt.get(wolfId);
                if (last != null && tick - last < TAME_RETRY_TICKS) continue;

                if (interactWithWolf(client, wolf)) {
                    lastTameAttempt.put(wolfId, tick);
                    return;
                }
                continue;
            }

            // Never alter another player's tamed wolves.
            if (!wolf.isOwner(player)) continue;

            tameConfirmed.remove(wolfId);

            if (!wolf.isWearingBodyArmor() && !armorAttempted.contains(wolfId)
                    && selectHotbarItem(client, Items.WOLF_ARMOR)) {
                if (interactWithWolf(client, wolf)) {
                    armorAttempted.add(wolfId);
                    return;
                }
                continue;
            }
            if (wolf.isWearingBodyArmor()) {
                armorAttempted.add(wolfId);
            }

            // Sitting is a separate vanilla empty-hand interaction, performed once.
            if (wolf.isInSittingPose()) {
                sitAttempted.add(wolfId);
                continue;
            }
            if (!sitAttempted.contains(wolfId) && selectEmptyHotbarSlot(client)) {
                if (interactWithWolf(client, wolf)) {
                    sitAttempted.add(wolfId);
                    return;
                }
            }
        }

        lastTameAttempt.entrySet().removeIf(entry -> tick - entry.getValue() > 20 * 60);
    }

    /**
     * Called for vanilla's successful-taming status (7), stopping bone retries
     * before the tame-state metadata update arrives.
     */
    public void onWolfTameSuccess(WolfEntity wolf) {
        tameConfirmed.add(wolf.getUuid());
        lastTameAttempt.remove(wolf.getUuid());
    }

    /**
     * Uses the same vanilla interaction-manager path used by normal entity
     * interactions, but supplies the selected nearby wolf directly. This does
     * not depend on crosshairTarget and never changes the camera.
     */
    private boolean interactWithWolf(MinecraftClient client, WolfEntity wolf) {
        var player = client.player;
        var hit = new EntityHitResult(wolf, wolf.getBoundingBox().getCenter());
        client.interactionManager.interactEntityAtLocation(
                player, wolf, hit, Hand.MAIN_HAND);
        return true;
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

    private boolean selectEmptyHotbarSlot(MinecraftClient client) {
        for (int slot = 0; slot < 9; slot++) {
            if (client.player.getInventory().getStack(slot).isEmpty()) {
                client.player.getInventory().setSelectedSlot(slot);
                return true;
            }
        }
        return false;
    }
}
