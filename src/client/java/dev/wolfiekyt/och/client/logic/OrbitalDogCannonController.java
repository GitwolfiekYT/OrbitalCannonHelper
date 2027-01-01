package dev.wolfiekyt.och.client.logic;

import dev.wolfiekyt.och.client.config.OCHConfig;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.passive.WolfEntity;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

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
    // Retry once per client tick (20 attempts/second) until server state confirms taming.
    private static final int TAME_RETRY_TICKS = 1;

    private final Map<UUID, Integer> lastTameAttempt = new HashMap<>();
    private final Set<UUID> armorAttempted = new HashSet<>();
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
                Integer last = lastTameAttempt.get(wolf.getUuid());
                if (last != null && tick - last < TAME_RETRY_TICKS) continue;

                rightClickWolf(client, wolf, Hand.MAIN_HAND);
                lastTameAttempt.put(wolf.getUuid(), tick);
                return;
            }

            // Never alter another player's tamed wolves.
            if (!wolf.isOwner(player)) continue;

            // Taming already makes the wolf sit in vanilla. Once tame is
            // confirmed, never use bones on it again. Equip armor exactly once,
            // then leave this wolf completely alone (especially do not toggle sit).
            UUID wolfId = wolf.getUuid();
            if (!wolf.isWearingBodyArmor() && !armorAttempted.contains(wolfId)
                    && selectHotbarItem(client, Items.WOLF_ARMOR)) {
                rightClickWolf(client, wolf, Hand.MAIN_HAND);
                armorAttempted.add(wolfId);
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
     * Aim the server-side player rotation at the wolf, then use the vanilla
     * hit-position entity interaction. Packet order matters on multiplayer
     * servers: the look update is queued immediately before the interaction.
     * The local camera is restored synchronously, so the player never sees a turn.
     */
    private void rightClickWolf(MinecraftClient client, WolfEntity wolf, Hand hand) {
        var player = client.player;
        float oldYaw = player.getYaw();
        float oldPitch = player.getPitch();

        Vec3d hitPos = wolf.getBoundingBox().getCenter();
        Vec3d direction = hitPos.subtract(player.getEyePos());
        float targetYaw = (float) (MathHelper.atan2(direction.z, direction.x)
                * (180.0 / Math.PI)) - 90.0F;
        double horizontalLength = Math.sqrt(direction.x * direction.x + direction.z * direction.z);
        float targetPitch = (float) -(MathHelper.atan2(direction.y, horizontalLength)
                * (180.0 / Math.PI));

        player.setYaw(targetYaw);
        player.setPitch(targetPitch);
        player.networkHandler.sendPacket(new PlayerMoveC2SPacket.LookAndOnGround(
                targetYaw, targetPitch, player.isOnGround(), player.horizontalCollision));
        client.interactionManager.interactEntityAtLocation(
                player, wolf, new EntityHitResult(wolf, hitPos), hand);

        player.setYaw(oldYaw);
        player.setPitch(oldPitch);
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
