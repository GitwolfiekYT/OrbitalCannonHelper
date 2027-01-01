package dev.wolfiekyt.och.client.logic;

import dev.wolfiekyt.och.client.config.OCHConfig;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.passive.WolfEntity;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import dev.wolfiekyt.och.mixin.MinecraftClientAccessor;
import net.minecraft.text.Text;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Dog Aura: processes nearby wolves through normal client-side entity interactions.
 * It never spawns entities; it only works with wolves already around the player.
 */
public final class OrbitalDogCannonController {
    // Give the server time to synchronize a successful tame before another bone
    // interaction can reach the now-tamed wolf and toggle its sitting state.
    // Failed attempts are retried twice per second.
    private static final int TAME_RETRY_TICKS = 10;

    private final Map<UUID, Integer> lastTameAttempt = new HashMap<>();
    private final Set<UUID> tameConfirmed = new HashSet<>();
    private final Set<UUID> armorAttempted = new HashSet<>();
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

        // The configured aura radius is a scan radius, not interaction reach.
        // Vanilla servers reject entity interactions that are beyond actual reach.
        // Vanilla entity interaction reach: 3 blocks in Survival/Adventure,
        // 5 blocks in Creative. Keep this local constant instead of calling a
        // method that is not present on ClientPlayerInteractionManager in Yarn.
        double reach = player.isCreative() ? 5.0 : 3.0;
        double effectiveRadius = Math.min(radius, reach);
        var nearbyWolves = client.world.getEntitiesByClass(WolfEntity.class,
                player.getBoundingBox().expand(effectiveRadius),
                wolf -> wolf.isAlive()
                        && wolf.squaredDistanceTo(player) <= effectiveRadius * effectiveRadius);

        for (WolfEntity wolf : nearbyWolves) {
            UUID wolfId = wolf.getUuid();

            // A successful-tame status packet is authoritative even if the
            // entity's tame flag has not arrived in metadata yet. Never send
            // another bone interaction during that synchronization window.
            if (!wolf.isTamed() && tameConfirmed.contains(wolfId)) continue;

            if (!wolf.isTamed()) {
                if (!selectHotbarItem(client, Items.BONE)) continue;
                Integer last = lastTameAttempt.get(wolf.getUuid());
                if (last != null && tick - last < TAME_RETRY_TICKS) continue;

                if (rightClickWolf(client, wolf)) {
                    lastTameAttempt.put(wolf.getUuid(), tick);
                }
                return;
            }

            // Never alter another player's tamed wolves.
            if (!wolf.isOwner(player)) continue;

            // Taming already makes the wolf sit in vanilla. Once tame is
            // confirmed, never use bones on it again. Equip armor exactly once,
            // then leave this wolf completely alone (especially do not toggle sit).
            tameConfirmed.remove(wolfId);
            if (!wolf.isWearingBodyArmor() && !armorAttempted.contains(wolfId)
                    && selectHotbarItem(client, Items.WOLF_ARMOR)) {
                if (rightClickWolf(client, wolf)) {
                    armorAttempted.add(wolfId);
                }
                return;
            }
            if (wolf.isWearingBodyArmor()) {
                armorAttempted.add(wolfId);
            }
        }

        // Prune stale entries so the retry cache stays small during long sessions.
        lastTameAttempt.entrySet().removeIf(entry -> tick - entry.getValue() > 20 * 60);
    }

    /**
     * Called by the tameable-entity status mixin when vanilla reports the
     * successful-taming hearts status (7). This stops bone retries immediately,
     * before a delayed tame-state metadata update can cause another click.
     */
    public void onWolfTameSuccess(WolfEntity wolf) {
        tameConfirmed.add(wolf.getUuid());
        lastTameAttempt.remove(wolf.getUuid());
    }

    /**
     * Run Minecraft's own right-click handler against the selected wolf.
     * The handler reads the player's real held stack, applies vanilla item-use
     * rules/cooldowns, performs the normal entity interaction sequence, and
     * sends the packets through the normal interaction manager.
     *
     * Only the temporary hit result is redirected; player rotation and camera
     * are never changed.
     */
    private boolean rightClickWolf(MinecraftClient client, WolfEntity wolf) {
        MinecraftClientAccessor accessor = (MinecraftClientAccessor) client;
        if (accessor.och$getItemUseCooldown() > 0) return false;

        HitResult previousTarget = client.crosshairTarget;
        try {
            client.crosshairTarget = new EntityHitResult(wolf, wolf.getBoundingBox().getCenter());
            accessor.och$invokeDoItemUse();
            return true;
        } finally {
            client.crosshairTarget = previousTarget;
        }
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
