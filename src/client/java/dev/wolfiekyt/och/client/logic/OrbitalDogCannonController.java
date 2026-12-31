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
import java.util.concurrent.ThreadLocalRandom;

/**
 * Dog Aura: processes nearby wolves through normal client-side entity interactions.
 * It never spawns entities; it only works with wolves already around the player.
 */
public final class OrbitalDogCannonController {
    // Give the server time to process the bone and replicate the tame state.
    // Never spam interactions while the client still has a stale untamed snapshot.
    private static final int TAME_RETRY_MIN_TICKS = 40;
    // Each preparation action is sent at most once per wolf per aura session.
    // This prevents stale client state from turning one right-click into an
    // endless sit/stand toggle. Other wolves continue to be processed.
    private final Map<UUID, Integer> lastTameAttempt = new HashMap<>();
    private final Set<UUID> armorAttempted = new HashSet<>();
    // One seating click per wolf per aura session; never spam a toggle action.
    private final Set<UUID> sitAttempted = new HashSet<>();
    private boolean enabled;
    private int tick;

    public boolean isEnabled() {
        return enabled;
    }

    public void toggle(MinecraftClient client) {
        enabled = !enabled;
        lastTameAttempt.clear();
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
            if (!wolf.isTamed()) {
                if (!selectHotbarItem(client, Items.BONE)) continue;
                UUID wildWolfId = wolf.getUuid();
                Integer last = lastTameAttempt.get(wildWolfId);
                if (last == null || tick - last >= TAME_RETRY_MIN_TICKS) {
                    rightClickWolf(client, wolf, Hand.MAIN_HAND);
                    lastTameAttempt.put(wildWolfId, tick);
                }
                continue;
            }

            // The server has now confirmed taming. Forget the pending tame
            // attempt and never send another bone interaction to this wolf.
            lastTameAttempt.remove(wolf.getUuid());

            // Never alter another player's tamed wolves.
            if (!wolf.isOwner(player)) continue;

            UUID wolfId = wolf.getUuid();

            // Equip only after the tame state has arrived from the server.
            // armorAttempted prevents a second right-click while the armor state
            // is still travelling back to a low-FPS / high-latency client.
            if (!wolf.isWearingBodyArmor() && !armorAttempted.contains(wolfId)
                    && selectHotbarItem(client, Items.WOLF_ARMOR)) {
                rightClickWolf(client, wolf, Hand.MAIN_HAND);
                armorAttempted.add(wolfId);
                continue;
            }

            if (wolf.isWearingBodyArmor()) {
                armorAttempted.add(wolfId);
            }


        }

        // Prune stale entries so the retry cache stays small during long sessions.
        lastTameAttempt.entrySet().removeIf(entry -> tick - entry.getValue() > 20 * 60);
        armorAttempted.removeIf(id -> client.world.getEntitiesByClass(WolfEntity.class,
                player.getBoundingBox().expand(radius * 2), wolf -> wolf.getUuid().equals(id)).isEmpty());
    }

    /**
     * Sends the same direct entity-interaction action used by a normal player
     * right-click. This helper is used only for taming and equipping armor;
     * the aura never right-clicks a tamed wolf with an empty hand.
     */
    private void rightClickWolf(MinecraftClient client, WolfEntity wolf, Hand hand) {
        client.interactionManager.interactEntity(client.player, wolf, hand);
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

    private int randomBetween(int min, int max) {
        return ThreadLocalRandom.current().nextInt(min, max + 1);
    }
}
