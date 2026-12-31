package dev.wolfiekyt.och.client.logic;

import dev.wolfiekyt.och.client.config.OCHConfig;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.passive.WolfEntity;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.network.packet.c2s.play.PlayerInteractEntityC2SPacket;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;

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
    // Retry bone interactions every client tick until the server tames the wolf.
    private static final int TAME_RETRY_MIN_TICKS = 1;
    // Each preparation action is sent at most once per wolf per aura session.
    // This prevents stale client state from turning one right-click into an
    // endless sit/stand toggle. Other wolves continue to be processed.
    private final Map<UUID, Integer> lastTameAttempt = new HashMap<>();
    private final Set<UUID> armorAttempted = new HashSet<>();
    // Retry seating until the server confirms the wolf is sitting.
    private final Map<UUID, Integer> lastSitAttempt = new HashMap<>();
    private static final int SIT_RETRY_TICKS = 5;
    private boolean enabled;
    private int tick;

    public boolean isEnabled() {
        return enabled;
    }

    public void toggle(MinecraftClient client) {
        enabled = !enabled;
        lastTameAttempt.clear();
        armorAttempted.clear();
        lastSitAttempt.clear();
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
                Integer last = lastTameAttempt.get(wolf.getUuid());
                if (last != null && tick - last < TAME_RETRY_MIN_TICKS) continue;

                rightClickWolf(client, wolf, Hand.MAIN_HAND);
                lastTameAttempt.put(wolf.getUuid(), tick);
                return;
            }

            // Never alter another player's tamed wolves.
            if (!wolf.isOwner(player)) continue;

            UUID wolfId = wolf.getUuid();

            // Finish armor interaction first. Never send the sit click in the
            // same tick as armor: the server may still apply the armor and stand
            // the wolf up. Continue immediately with other wolves instead of
            // imposing a global delay on the whole aura.
            if (!wolf.isWearingBodyArmor() && !armorAttempted.contains(wolfId)
                    && selectHotbarItem(client, Items.WOLF_ARMOR)) {
                rightClickWolf(client, wolf, Hand.MAIN_HAND);
                armorAttempted.add(wolfId);
                continue;
            }

            if (wolf.isWearingBodyArmor()) {
                armorAttempted.add(wolfId);
            }

            // One fast seating click per wolf. No shared cooldown and no return:
            // every eligible wolf in range is handled during this tick.
            if (wolf.isSitting()) {
                lastSitAttempt.remove(wolfId);
            } else {
                Integer lastSit = lastSitAttempt.get(wolfId);
                if (lastSit == null || tick - lastSit >= SIT_RETRY_TICKS) {
                    Hand emptyHand = findEmptyHand(client);
                    if (emptyHand != null) {
                        sendVanillaEntityInteract(client, wolf, emptyHand);
                        lastSitAttempt.put(wolfId, tick);
                    }
                }
            }
        }

        // Prune stale entries so the retry cache stays small during long sessions.
        lastTameAttempt.entrySet().removeIf(entry -> tick - entry.getValue() > 20 * 60);
        lastSitAttempt.entrySet().removeIf(entry -> tick - entry.getValue() > 20 * 60);
        armorAttempted.removeIf(id -> client.world.getEntitiesByClass(WolfEntity.class,
                player.getBoundingBox().expand(radius * 2), wolf -> wolf.getUuid().equals(id)).isEmpty());
    }

    /**
     * Sends the same direct entity-interaction action used by a normal player
     * right-click. No synthetic look packet, forced hit position, or direct
     * modification of the wolf's sitting state is used.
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

    /**
     * Sends the vanilla entity-interaction packet directly. This avoids the
     * client-side interaction result short-circuiting the empty-hand wolf click.
     * The selected hotbar slot is synchronized first so the server sees AIR.
     */
    private void sendVanillaEntityInteract(MinecraftClient client, WolfEntity wolf, Hand hand) {
        if (hand == Hand.MAIN_HAND) {
            client.getNetworkHandler().sendPacket(
                    new UpdateSelectedSlotC2SPacket(client.player.getInventory().getSelectedSlot()));
        }
        client.getNetworkHandler().sendPacket(PlayerInteractEntityC2SPacket.interact(
                wolf, client.player.isSneaking(), hand));
    }

    private Hand findEmptyHand(MinecraftClient client) {
        // Prefer the normal main-hand empty slot, exactly like selecting a
        // bone or wolf armor before the same interactEntity call.
        for (int slot = 0; slot < 9; slot++) {
            if (client.player.getInventory().getStack(slot).isEmpty()) {
                client.player.getInventory().setSelectedSlot(slot);
                return Hand.MAIN_HAND;
            }
        }
        // Fall back to the offhand only when the hotbar has no empty slot.
        return client.player.getOffHandStack().isEmpty() ? Hand.OFF_HAND : null;
    }

    private int randomBetween(int min, int max) {
        return ThreadLocalRandom.current().nextInt(min, max + 1);
    }
}
