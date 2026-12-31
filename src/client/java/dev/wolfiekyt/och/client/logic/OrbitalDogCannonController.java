package dev.wolfiekyt.och.client.logic;

import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.passive.WolfEntity;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

public final class OrbitalDogCannonController {
    private enum Stage { IDLE, SPAWNING, WAITING_FOR_SPAWNS, TAMING, ARMORING, SITTING, VERIFYING }

    private static final int ENTITY_SEARCH_RADIUS = 128;
    private static final int SPAWN_CONFIRM_TICKS = 30;
    private static final int MAX_SPAWN_ROUNDS = 4;
    private static final int MAX_STAGE_TICKS = 20 * 180;
    private static final int MAX_TAME_ATTEMPTS = 8;
    private static final int MAX_ARMOR_ATTEMPTS = 3;
    private static final int MAX_SIT_ATTEMPTS = 3;

    private Stage stage = Stage.IDLE;
    private final Set<UUID> before = new HashSet<>();
    private final List<WolfEntity> wolves = new ArrayList<>();
    private BlockHitResult target;
    private int requested;
    private int tick;
    private int spawnRounds;
    private int spawnSent;
    private int spawnBatchTarget;
    private int previousSelectedSlot;
    private int temporaryInventorySlot = -1;
    private int temporaryHotbarSlot = -1;
    private int stageStartedAt;
    private int nextActionTick;
    private int actionIndex;
    private int actionAttempts;
    private boolean waitingForResponse;

    public void start(MinecraftClient client, int count) {
        if (stage != Stage.IDLE) {
            feedback(client, "§eOCH is already working.");
            return;
        }
        if (client.player == null || client.world == null || client.interactionManager == null) return;
        if (!(client.crosshairTarget instanceof BlockHitResult blockHit)) {
            feedback(client, "§cLook directly at the block where the dogs should spawn.");
            return;
        }

        target = blockHit;
        requested = Math.max(1, Math.min(100, count));
        previousSelectedSlot = client.player.getInventory().getSelectedSlot();
        before.clear();
        wolves.clear();
        client.world.getEntitiesByClass(WolfEntity.class,
                client.player.getBoundingBox().expand(ENTITY_SEARCH_RADIUS), wolf -> true)
                .forEach(wolf -> before.add(wolf.getUuid()));

        tick = spawnSent = 0;
        spawnRounds = 1;
        spawnBatchTarget = requested;
        stageStartedAt = 0;
        nextActionTick = 0;
        stage = Stage.SPAWNING;
        feedback(client, "§bOCH §7Preparing " + requested + " wolves...");
    }

    public void tick(MinecraftClient client) {
        if (stage == Stage.IDLE) return;
        if (client.player == null || client.world == null || client.interactionManager == null) {
            reset(null);
            return;
        }

        tick++;
        refreshWolves(client);
        if (tick - stageStartedAt > MAX_STAGE_TICKS) {
            fail(client, "Operation timed out during " + stage.name().toLowerCase() + ".");
            return;
        }

        switch (stage) {
            case SPAWNING -> {
                if (wolves.size() >= requested) {
                    enter(Stage.TAMING);
                    return;
                }
                if (tick < nextActionTick) return;

                if (spawnSent < spawnBatchTarget) {
                    if (!selectItem(client, Items.WOLF_SPAWN_EGG)) {
                        fail(client, "Wolf spawn eggs not found in inventory.");
                        return;
                    }
                    client.interactionManager.interactBlock(client.player, Hand.MAIN_HAND, target);
                    client.player.swingHand(Hand.MAIN_HAND);
                    spawnSent++;
                    // A normal-paced use interval instead of sending a packet every tick.
                    nextActionTick = tick + randomBetween(6, 10);
                } else {
                    enter(Stage.WAITING_FOR_SPAWNS);
                }
            }
            case WAITING_FOR_SPAWNS -> {
                if (tick - stageStartedAt >= SPAWN_CONFIRM_TICKS) {
                    if (wolves.size() >= requested) {
                        enter(Stage.TAMING);
                    } else if (spawnRounds >= MAX_SPAWN_ROUNDS) {
                        fail(client, "Could not spawn the requested amount. Spawned "
                                + wolves.size() + "/" + requested + ".");
                    } else {
                        spawnRounds++;
                        spawnSent = 0;
                        spawnBatchTarget = requested - wolves.size();
                        enter(Stage.SPAWNING);
                    }
                }
            }
            case TAMING -> tickTaming(client);
            case ARMORING -> tickArmoring(client);
            case SITTING -> tickSitting(client);
            case VERIFYING -> {
                long ready = wolves.stream().filter(w -> w.isAlive() && w.isTamed()
                        && w.isOwner(client.player) && w.isWearingBodyArmor() && w.isSitting()).count();
                if (wolves.size() == requested && ready == requested) {
                    feedback(client, "§aOCH complete: " + ready + "/" + requested + " wolves ready.");
                    reset(client);
                } else {
                    enter(Stage.TAMING);
                }
            }
            default -> { }
        }
    }

    private void tickTaming(MinecraftClient client) {
        while (actionIndex < wolves.size()) {
            WolfEntity wolf = wolves.get(actionIndex);
            if (!wolf.isAlive()) {
                fail(client, "A spawned wolf died before preparation completed.");
                return;
            }
            if (wolf.isTamed()) {
                if (!wolf.isOwner(client.player)) {
                    fail(client, "A spawned wolf is owned by another player; stopping safely.");
                    return;
                }
                actionIndex++;
                actionAttempts = 0;
                waitingForResponse = false;
                nextActionTick = tick + randomBetween(2, 4);
                return;
            }
            break;
        }

        if (actionIndex >= wolves.size()) {
            enter(Stage.ARMORING);
            return;
        }
        if (waitingForResponse) {
            if (tick < nextActionTick) return;
            waitingForResponse = false;
            if (actionAttempts >= MAX_TAME_ATTEMPTS) {
                fail(client, "Could not tame wolf " + (actionIndex + 1) + "/" + wolves.size()
                        + " after " + MAX_TAME_ATTEMPTS + " bone attempts.");
                return;
            }
            nextActionTick = tick + randomBetween(3, 6);
            return;
        }
        if (tick < nextActionTick) return;
        if (!selectItem(client, Items.BONE)) {
            fail(client, "Bones not found in inventory.");
            return;
        }

        WolfEntity wolf = wolves.get(actionIndex);
        client.interactionManager.interactEntity(client.player, wolf, Hand.MAIN_HAND);
        client.player.swingHand(Hand.MAIN_HAND);
        actionAttempts++;
        waitingForResponse = true;
        // Wait for the server's tame result before attempting this wolf again.
        nextActionTick = tick + randomBetween(16, 22);
    }

    private void tickArmoring(MinecraftClient client) {
        while (actionIndex < wolves.size()) {
            WolfEntity wolf = wolves.get(actionIndex);
            if (!wolf.isAlive() || !wolf.isTamed() || !wolf.isOwner(client.player)) {
                fail(client, "Taming verification failed.");
                return;
            }
            if (wolf.isWearingBodyArmor()) {
                actionIndex++;
                actionAttempts = 0;
                waitingForResponse = false;
                nextActionTick = tick + randomBetween(2, 4);
                return;
            }
            break;
        }

        if (actionIndex >= wolves.size()) {
            enter(Stage.SITTING);
            return;
        }
        if (waitingForResponse) {
            if (tick < nextActionTick) return;
            waitingForResponse = false;
            if (actionAttempts >= MAX_ARMOR_ATTEMPTS) {
                fail(client, "Could not equip wolf armor on wolf " + (actionIndex + 1) + ".");
                return;
            }
            nextActionTick = tick + randomBetween(3, 6);
            return;
        }
        if (tick < nextActionTick) return;
        if (!selectItem(client, Items.WOLF_ARMOR)) {
            fail(client, "Wolf armor not found in inventory.");
            return;
        }

        WolfEntity wolf = wolves.get(actionIndex);
        client.interactionManager.interactEntity(client.player, wolf, Hand.MAIN_HAND);
        client.player.swingHand(Hand.MAIN_HAND);
        actionAttempts++;
        waitingForResponse = true;
        nextActionTick = tick + randomBetween(10, 14);
    }

    private void tickSitting(MinecraftClient client) {
        while (actionIndex < wolves.size()) {
            WolfEntity wolf = wolves.get(actionIndex);
            if (!wolf.isAlive() || !wolf.isTamed() || !wolf.isOwner(client.player)) {
                fail(client, "A wolf lost its owner state during preparation.");
                return;
            }
            if (wolf.isSitting()) {
                actionIndex++;
                actionAttempts = 0;
                waitingForResponse = false;
                nextActionTick = tick + randomBetween(2, 4);
                return;
            }
            break;
        }

        if (actionIndex >= wolves.size()) {
            enter(Stage.VERIFYING);
            return;
        }
        if (waitingForResponse) {
            if (tick < nextActionTick) return;
            waitingForResponse = false;
            if (actionAttempts >= MAX_SIT_ATTEMPTS) {
                fail(client, "Could not make wolf " + (actionIndex + 1) + " sit.");
                return;
            }
            nextActionTick = tick + randomBetween(3, 6);
            return;
        }
        if (tick < nextActionTick) return;
        if (!selectEmptyHand(client)) {
            fail(client, "An empty hotbar slot is required to make wolves sit.");
            return;
        }

        WolfEntity wolf = wolves.get(actionIndex);
        client.interactionManager.interactEntity(client.player, wolf, Hand.MAIN_HAND);
        client.player.swingHand(Hand.MAIN_HAND);
        actionAttempts++;
        waitingForResponse = true;
        nextActionTick = tick + randomBetween(8, 12);
    }

    private void refreshWolves(MinecraftClient client) {
        List<WolfEntity> found = client.world.getEntitiesByClass(WolfEntity.class,
                client.player.getBoundingBox().expand(ENTITY_SEARCH_RADIUS),
                wolf -> !before.contains(wolf.getUuid())
                        && wolf.squaredDistanceTo(target.getPos()) <= 64.0);
        for (WolfEntity wolf : found) {
            if (wolves.stream().noneMatch(existing -> existing.getUuid().equals(wolf.getUuid()))) {
                wolves.add(wolf);
            }
        }
    }

    private boolean selectItem(MinecraftClient client, Item item) {
        var inventory = client.player.getInventory();

        for (int slot = 0; slot < 9; slot++) {
            if (inventory.getStack(slot).isOf(item)) {
                inventory.setSelectedSlot(slot);
                return true;
            }
        }

        if (temporaryInventorySlot >= 0) restoreTemporarySwap(client);

        for (int slot = 9; slot < 36; slot++) {
            if (!inventory.getStack(slot).isOf(item)) continue;

            int hotbarSlot = -1;
            for (int candidate = 0; candidate < 9; candidate++) {
                if (inventory.getStack(candidate).isEmpty()) {
                    hotbarSlot = candidate;
                    break;
                }
            }
            if (hotbarSlot < 0) hotbarSlot = previousSelectedSlot;

            client.interactionManager.clickSlot(client.player.playerScreenHandler.syncId,
                    slot + 1, hotbarSlot, SlotActionType.SWAP, client.player);
            temporaryInventorySlot = slot;
            temporaryHotbarSlot = hotbarSlot;
            inventory.setSelectedSlot(hotbarSlot);
            return true;
        }
        return false;
    }

    private void restoreTemporarySwap(MinecraftClient client) {
        if (temporaryInventorySlot < 0 || client.player == null || client.interactionManager == null) return;
        client.interactionManager.clickSlot(client.player.playerScreenHandler.syncId,
                temporaryInventorySlot + 1, temporaryHotbarSlot, SlotActionType.SWAP, client.player);
        temporaryInventorySlot = -1;
        temporaryHotbarSlot = -1;
    }

    private boolean selectEmptyHand(MinecraftClient client) {
        restoreTemporarySwap(client);
        var inventory = client.player.getInventory();
        for (int slot = 0; slot < 9; slot++) {
            if (inventory.getStack(slot).isEmpty()) {
                inventory.setSelectedSlot(slot);
                return true;
            }
        }
        return false;
    }

    private void enter(Stage next) {
        stage = next;
        stageStartedAt = tick;
        actionIndex = 0;
        actionAttempts = 0;
        waitingForResponse = false;
        nextActionTick = tick + randomBetween(2, 4);
    }

    private int randomBetween(int minInclusive, int maxInclusive) {
        return ThreadLocalRandom.current().nextInt(minInclusive, maxInclusive + 1);
    }

    private void feedback(MinecraftClient client, String message) {
        if (client.player != null) client.player.sendMessage(Text.literal(message), false);
    }

    private void fail(MinecraftClient client, String message) {
        feedback(client, "§cOCH stopped: " + message);
        reset(client);
    }

    private void reset(MinecraftClient client) {
        if (client != null && client.player != null) {
            restoreTemporarySwap(client);
            client.player.getInventory().setSelectedSlot(previousSelectedSlot);
        }
        stage = Stage.IDLE;
        target = null;
        before.clear();
        wolves.clear();
        temporaryInventorySlot = temporaryHotbarSlot = -1;
        tick = spawnSent = spawnRounds = spawnBatchTarget = stageStartedAt = 0;
        nextActionTick = actionIndex = actionAttempts = 0;
        waitingForResponse = false;
    }
}
