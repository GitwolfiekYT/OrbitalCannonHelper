package dev.wolfiekyt.och.client.logic;

import dev.wolfiekyt.och.client.config.OCHConfig;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.passive.WolfEntity;
import net.minecraft.item.Items;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Dog Aura: gently processes nearby wolves using ordinary player interactions.
 * It never spawns entities; it only works with wolves already around the player.
 */
public final class OrbitalDogCannonController {
    private static final int GLOBAL_ACTION_MIN_TICKS = 6;
    private static final int GLOBAL_ACTION_MAX_TICKS = 9;
    private static final int TAME_RETRY_MIN_TICKS = 24;
    private static final int TAME_RETRY_MAX_TICKS = 32;
    private static final int ENTITY_COOLDOWN_TICKS = 12;

    private final Map<UUID, Integer> lastTameAttempt = new HashMap<>();
    private boolean enabled;
    private int tick;
    private int nextActionTick;

    public boolean isEnabled() {
        return enabled;
    }

    public void toggle(MinecraftClient client) {
        enabled = !enabled;
        lastTameAttempt.clear();
        nextActionTick = 0;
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
        if (tick < nextActionTick) return;

        double radius = Math.max(2, Math.min(12, OCHConfig.auraRadius));
        var player = client.player;
        var nearbyWolves = client.world.getEntitiesByClass(WolfEntity.class,
                player.getBoundingBox().expand(radius),
                wolf -> wolf.isAlive() && wolf.squaredDistanceTo(player) <= radius * radius);

        for (WolfEntity wolf : nearbyWolves) {
            if (!wolf.isTamed()) {
                if (!selectHotbarItem(client, Items.BONE)) continue;
                Integer last = lastTameAttempt.get(wolf.getUuid());
                if (last != null && tick - last < TAME_RETRY_MIN_TICKS) continue;

                client.interactionManager.interactEntity(player, wolf, Hand.MAIN_HAND);
                player.swingHand(Hand.MAIN_HAND);
                lastTameAttempt.put(wolf.getUuid(), tick);
                nextActionTick = tick + randomBetween(GLOBAL_ACTION_MIN_TICKS, GLOBAL_ACTION_MAX_TICKS);
                return;
            }

            // Never alter another player's tamed wolves.
            if (!wolf.isOwner(player)) continue;

            if (!wolf.isWearingBodyArmor() && selectHotbarItem(client, Items.WOLF_ARMOR)) {
                client.interactionManager.interactEntity(player, wolf, Hand.MAIN_HAND);
                player.swingHand(Hand.MAIN_HAND);
                nextActionTick = tick + randomBetween(GLOBAL_ACTION_MIN_TICKS, GLOBAL_ACTION_MAX_TICKS);
                return;
            }

            if (!wolf.isSitting()) {
                Hand emptyHand = findEmptyHand(client);
                if (emptyHand == null) continue;
                client.interactionManager.interactEntity(player, wolf, emptyHand);
                player.swingHand(emptyHand);
                nextActionTick = tick + randomBetween(GLOBAL_ACTION_MIN_TICKS, GLOBAL_ACTION_MAX_TICKS);
                return;
            }
        }

        // Prune stale entries so the retry cache stays small during long sessions.
        lastTameAttempt.entrySet().removeIf(entry -> tick - entry.getValue() > 20 * 60);
    }

    private boolean selectHotbarItem(MinecraftClient client, net.minecraft.item.Item item) {
        for (int slot = 0; slot < 9; slot++) {
            if (client.player.getInventory().getStack(slot).isOf(item)) {
                client.player.getInventory().setSelectedSlot(slot);
                return true;
            }
        }
        return false;
    }

    private Hand findEmptyHand(MinecraftClient client) {
        if (client.player.getOffHandStack().isEmpty()) return Hand.OFF_HAND;
        for (int slot = 0; slot < 9; slot++) {
            if (client.player.getInventory().getStack(slot).isEmpty()) {
                client.player.getInventory().setSelectedSlot(slot);
                return Hand.MAIN_HAND;
            }
        }
        return null;
    }

    private int randomBetween(int min, int max) {
        return ThreadLocalRandom.current().nextInt(min, max + 1);
    }
}
