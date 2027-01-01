package dev.wolfiekyt.och.client.logic;

import dev.wolfiekyt.och.client.config.OCHConfig;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.EntityStatuses;
import net.minecraft.entity.passive.WolfEntity;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Dog Aura processes nearby wolves through normal client-side entity interactions.
 * Taming retries are driven by the server's actual tame success/failure status,
 * not by a fixed delay or the client's frame rate.
 */
public final class OrbitalDogCannonController {
    // Fallback timeout is essential: some servers/plugins do not send the
    // vanilla tame-result status. Never wait forever for that optional signal.
    private static final int TAME_RETRY_TICKS = 20;
    private final Map<UUID, Integer> tamePending = new HashMap<>();
    private int clientTick;
    private final Set<UUID> tameSucceeded = new HashSet<>();
    private final Set<UUID> armorAttempted = new HashSet<>();
    private boolean enabled;
    private int scanOffset;

    public boolean isEnabled() {
        return enabled;
    }

    public void toggle(MinecraftClient client) {
        enabled = !enabled;
        if (!enabled) {
            tamePending.clear();
            tameSucceeded.clear();
            armorAttempted.clear();
            scanOffset = 0;
        }
        if (client.player != null) {
            client.player.sendMessage(Text.literal(enabled
                    ? "§a[Dog Aura] Enabled. Nearby wolves will be prepared."
                    : "§c[Dog Aura] Disabled."), false);
        }
    }

    /**
     * Called by the WolfEntity client mixin when the server sends the vanilla
     * taming result status for this exact wolf.
     */
    public void onWolfStatus(WolfEntity wolf, byte status) {
        UUID id = wolf.getUuid();
        if (status == EntityStatuses.ADD_POSITIVE_PLAYER_REACTION_PARTICLES) {
            tamePending.remove(id);
            tameSucceeded.add(id);
        } else if (status == EntityStatuses.ADD_NEGATIVE_PLAYER_REACTION_PARTICLES) {
            // The server explicitly rejected this tame roll. A new bone attempt
            // is safe immediately; no stale-state timer is needed.
            tamePending.remove(id);
        }
    }

    public void tick(MinecraftClient client) {
        if (!enabled || client.player == null || client.world == null
                || client.interactionManager == null || client.currentScreen != null) return;

        clientTick++;
        double radius = Math.max(2, Math.min(12, OCHConfig.auraRadius));
        var player = client.player;

        // Configured radius is a scan radius, not interaction reach.
        double reach = player.isCreative() ? 5.0 : 3.0;
        double effectiveRadius = Math.min(radius, reach);
        var wolves = client.world.getEntitiesByClass(WolfEntity.class,
                player.getBoundingBox().expand(effectiveRadius),
                wolf -> wolf.isAlive()
                        && wolf.squaredDistanceTo(player) <= effectiveRadius * effectiveRadius);

        if (wolves.isEmpty()) return;

        // Send at most ONE entity interaction per client tick. This avoids
        // bursts on low-FPS machines while still allowing up to 20 actions/sec.
        // Rotating the starting point prevents one repeatedly-failing wolf from
        // starving the rest of the pack.
        int size = wolves.size();
        int start = Math.floorMod(scanOffset, size);
        for (int step = 0; step < size; step++) {
            int index = (start + step) % size;
            WolfEntity wolf = wolves.get(index);
            UUID id = wolf.getUuid();

            if (!wolf.isTamed()) {
                if (tameSucceeded.contains(id)) continue;
                Integer lastAttempt = tamePending.get(id);
                if (lastAttempt != null && clientTick - lastAttempt < TAME_RETRY_TICKS) continue;
                if (!selectHotbarItem(client, Items.BONE)) continue;

                rightClickWolf(client, wolf);
                tamePending.put(id, clientTick);
                scanOffset = (index + 1) % size;
                return;
            }

            // Tracked tame data can arrive just after the positive status.
            tamePending.remove(id);
            tameSucceeded.remove(id);

            if (!wolf.isOwner(player)) continue;

            if (wolf.isWearingBodyArmor()) {
                armorAttempted.add(id);
                continue;
            }

            if (!armorAttempted.contains(id) && selectHotbarItem(client, Items.WOLF_ARMOR)) {
                rightClickWolf(client, wolf);
                // Armor has no dedicated success/failure entity status. Send
                // only once, then let the server's tracked equipment state
                // confirm it. Never risk a second click on stale client data.
                armorAttempted.add(id);
                scanOffset = (index + 1) % size;
                return;
            }
        }

        scanOffset = (start + 1) % size;
    }

    private void rightClickWolf(MinecraftClient client, WolfEntity wolf) {
        client.interactionManager.interactEntity(client.player, wolf, Hand.MAIN_HAND);
    }

    private boolean selectHotbarItem(MinecraftClient client, Item item) {
        for (int slot = 0; slot < 9; slot++) {
            if (client.player.getInventory().getStack(slot).isOf(item)) {
                client.player.getInventory().setSelectedSlot(slot);
                // Flush the selected-slot packet before the interaction packet.
                // Integrated singleplayer shares inventory state and hides this race.
                client.getNetworkHandler().sendPacket(new UpdateSelectedSlotC2SPacket(slot));
                return true;
            }
        }
        return false;
    }
}
