package dev.wolfiekyt.och.client.logic;

import dev.wolfiekyt.och.client.config.OCHConfig;
import dev.wolfiekyt.och.mixin.KeyBindingAccessor;
import dev.wolfiekyt.och.mixin.MinecraftClientAccessor;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.passive.WolfEntity;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.text.Text;
import net.minecraft.util.hit.EntityHitResult;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Dog Aura: processes nearby wolves through Minecraft's queued vanilla use-key input.
 */
public final class OrbitalDogCannonController {
    // Retry twice per second; the vanilla item-use cooldown still gates each click.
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
        double reach = player.isCreative() ? 5.0 : 3.0;
        double effectiveRadius = Math.min(radius, reach);
        var nearbyWolves = client.world.getEntitiesByClass(WolfEntity.class,
                player.getBoundingBox().expand(effectiveRadius),
                wolf -> wolf.isAlive()
                        && wolf.squaredDistanceTo(player) <= effectiveRadius * effectiveRadius);

        for (WolfEntity wolf : nearbyWolves) {
            // Dog Aura only acts on the wolf the player is already looking at.
            if (!(client.crosshairTarget instanceof EntityHitResult hit)
                    || hit.getEntity() != wolf) continue;

            UUID wolfId = wolf.getUuid();

            // A successful-tame status packet is authoritative before tame metadata arrives.
            if (!wolf.isTamed() && tameConfirmed.contains(wolfId)) continue;

            if (!wolf.isTamed()) {
                if (!selectHotbarItem(client, Items.BONE)) continue;
                Integer last = lastTameAttempt.get(wolfId);
                if (last != null && tick - last < TAME_RETRY_TICKS) continue;

                if (queueVanillaUseClick(client, wolf)) {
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
                if (queueVanillaUseClick(client, wolf)) {
                    armorAttempted.add(wolfId);
                    return;
                }
                continue;
            }
            if (wolf.isWearingBodyArmor()) {
                armorAttempted.add(wolfId);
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
     * Queues the currently bound use-key as a normal press/release pair.
     * Minecraft's own handleInputEvents consumes the queued press and runs
     * doItemUse() against the real crosshair target on the next client tick.
     * No target redirection, camera movement, or direct interaction call occurs.
     */
    private boolean queueVanillaUseClick(MinecraftClient client, WolfEntity wolf) {
        if (!(client.crosshairTarget instanceof EntityHitResult hit)
                || hit.getEntity() != wolf) {
            return false;
        }

        MinecraftClientAccessor clientAccessor = (MinecraftClientAccessor) client;
        if (clientAccessor.och$getItemUseCooldown() > 0) return false;

        InputUtil.Key useKey = ((KeyBindingAccessor) client.options.useKey).och$getBoundKey();

        // This is the same KeyBinding event sequence used by vanilla input callbacks.
        KeyBinding.setKeyPressed(useKey, true);
        KeyBinding.onKeyPressed(useKey);
        KeyBinding.setKeyPressed(useKey, false);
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
}
