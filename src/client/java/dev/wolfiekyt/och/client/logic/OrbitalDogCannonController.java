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
import java.util.concurrent.ThreadLocalRandom;

/**
 * Dog Aura: processes nearby wolves through normal client-side entity interactions.
 * It never spawns entities; it only works with wolves already around the player.
 */
public final class OrbitalDogCannonController {
    private static final int GLOBAL_ACTION_MIN_TICKS = 6;
    private static final int GLOBAL_ACTION_MAX_TICKS = 9;
    // Retry bone interactions every client tick until the server tames the wolf.
    private static final int TAME_RETRY_MIN_TICKS = 1;
    // Each preparation action is sent at most once per wolf per aura session.
    // This prevents stale client state from turning one right-click into an
    // endless sit/stand toggle. Other wolves continue to be processed.
    private final Map<UUID, Integer> lastTameAttempt = new HashMap<>();
    private final Set<UUID> armorAttempted = new HashSet<>();
    private final Map<UUID, Integer> lastSitInteraction = new HashMap<>();
    private boolean enabled;
    private int tick;
    private int nextActionTick;

    public boolean isEnabled() {
        return enabled;
    }

    public void toggle(MinecraftClient client) {
        enabled = !enabled;
        lastTameAttempt.clear();
        armorAttempted.clear();
        lastSitInteraction.clear();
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
                nextActionTick = tick + TAME_RETRY_MIN_TICKS;
                return;
            }

            // Never alter another player's tamed wolves.
            if (!wolf.isOwner(player)) continue;

            UUID wolfId = wolf.getUuid();

            // Equip armor BEFORE the final sit enforcement. In vanilla, interacting
            // with a sitting wolf to equip body armor can make it stand up.
            // If we sit first, armor interaction undoes that work.
            if (!wolf.isWearingBodyArmor() && !armorAttempted.contains(wolfId)
                    && tick >= nextActionTick
                    && selectHotbarItem(client, Items.WOLF_ARMOR)) {
                rightClickWolf(client, wolf, Hand.MAIN_HAND);
                armorAttempted.add(wolfId);
                // Wait for the server-side armor interaction to settle. Sitting
                // enforcement below will run only after this action has completed.
                nextActionTick = tick + 10;
                return;
            }

            if (wolf.isWearingBodyArmor()) {
                armorAttempted.add(wolfId);
            }

            // Final invariant: after the armor attempt, only send a sit toggle
            // when the latest synchronized entity state says the wolf is standing.
            // Never click a wolf that is already sitting.
            if (wolf.isSitting()) {
                lastSitInteraction.remove(wolfId);
            } else {
                Integer lastSit = lastSitInteraction.get(wolfId);
                if (lastSit == null || tick - lastSit >= 20) {
                    Hand emptyHand = findEmptyHand(client);
                    if (emptyHand != null) {
                        rightClickWolf(client, wolf, emptyHand);
                        lastSitInteraction.put(wolfId, tick);
                        scheduleNextAction();
                        return;
                    }
                }
            }
        }

        // Prune stale entries so the retry cache stays small during long sessions.
        lastTameAttempt.entrySet().removeIf(entry -> tick - entry.getValue() > 20 * 60);
        armorAttempted.removeIf(id -> client.world.getEntitiesByClass(WolfEntity.class,
                player.getBoundingBox().expand(radius * 2), wolf -> wolf.getUuid().equals(id)).isEmpty());
        lastSitInteraction.entrySet().removeIf(entry -> client.world.getEntitiesByClass(WolfEntity.class,
                player.getBoundingBox().expand(radius * 2), wolf -> wolf.getUuid().equals(entry.getKey())).isEmpty());
    }

    /**
     * Performs a real entity right-click using the vanilla interaction-manager path
     * and a precise hit position. The server first receives the temporary look
     * direction toward the wolf. The local camera rotation is restored immediately.
     */
    private void rightClickWolf(MinecraftClient client, WolfEntity wolf, Hand hand) {
        var player = client.player;
        float oldYaw = player.getYaw();
        float oldPitch = player.getPitch();

        Vec3d hitPos = wolf.getBoundingBox().getCenter();
        Vec3d eyePos = player.getEyePos();
        Vec3d direction = hitPos.subtract(eyePos);

        float targetYaw = (float) (MathHelper.atan2(direction.z, direction.x)
                * (180.0 / Math.PI)) - 90.0F;
        double horizontalLength = Math.sqrt(direction.x * direction.x + direction.z * direction.z);
        float targetPitch = (float) (-(MathHelper.atan2(direction.y, horizontalLength)
                * (180.0 / Math.PI)));

        player.setYaw(targetYaw);
        player.setPitch(targetPitch);
        player.networkHandler.sendPacket(new PlayerMoveC2SPacket.LookAndOnGround(
                targetYaw, targetPitch, player.isOnGround(), player.horizontalCollision));

        client.interactionManager.interactEntityAtLocation(
                player, wolf, new EntityHitResult(wolf, hitPos), hand);
        player.swingHand(hand);

        player.setYaw(oldYaw);
        player.setPitch(oldPitch);
    }

    private void scheduleNextAction() {
        nextActionTick = tick + randomBetween(GLOBAL_ACTION_MIN_TICKS, GLOBAL_ACTION_MAX_TICKS);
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
