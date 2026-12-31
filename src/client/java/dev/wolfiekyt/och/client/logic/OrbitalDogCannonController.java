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

public final class OrbitalDogCannonController {
    private enum Stage { IDLE, SPAWNING, WAITING_FOR_SPAWNS, TAMING, ARMORING, SITTING, VERIFYING }
    private Stage stage = Stage.IDLE;
    private final Set<UUID> before = new HashSet<>();
    private final List<WolfEntity> wolves = new ArrayList<>();
    private BlockHitResult target;
    private int requested;
    private int tick;
    private int cursor;
    private int retries;
    private int spawnRoundTarget;
    private int spawnSent;
    private UUID actionTarget;
    private int actionTick;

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
        before.clear();
        wolves.clear();
        client.world.getEntitiesByClass(WolfEntity.class, client.player.getBoundingBox().expand(128), wolf -> true)
                .forEach(wolf -> before.add(wolf.getUuid()));
        stage = Stage.SPAWNING;
        tick = cursor = retries = spawnSent = 0;
        actionTarget = null;
        actionTick = -100;
        spawnRoundTarget = requested;
        feedback(client, "§bOCH §7Preparing " + requested + " wolves...");
    }

    public void tick(MinecraftClient client) {
        if (stage == Stage.IDLE) return;
        if (client.player == null || client.world == null || client.interactionManager == null) {
            reset();
            return;
        }
        tick++;
        refreshWolves(client);

        switch (stage) {
            case SPAWNING -> {
                if (wolves.size() >= requested) {
                    stage = Stage.TAMING;
                    cursor = 0;
                    return;
                }
                // Send the whole current batch as quickly as the client tick loop allows.
                if (spawnSent < spawnRoundTarget) {
                    if (!selectItem(client, Items.WOLF_SPAWN_EGG)) {
                        fail(client, "Wolf spawn eggs not found in inventory.");
                        return;
                    }
                    client.interactionManager.interactBlock(client.player, Hand.MAIN_HAND, target);
                    client.player.swingHand(Hand.MAIN_HAND);
                    spawnSent++;
                } else {
                    stage = Stage.WAITING_FOR_SPAWNS;
                    tick = 0;
                }
            }
            case WAITING_FOR_SPAWNS -> {
                if (wolves.size() >= requested) {
                    stage = Stage.TAMING;
                    cursor = 0;
                } else if (tick >= 8) {
                    if (retries++ >= 3) {
                        fail(client, "Could not spawn the requested amount. Spawned " + wolves.size() + "/" + requested + ".");
                    } else {
                        spawnRoundTarget = requested - wolves.size();
                        spawnSent = 0;
                        stage = Stage.SPAWNING;
                    }
                }
            }
            case TAMING -> {
                if (cursor >= wolves.size()) {
                    cursor = 0;
                    stage = Stage.ARMORING;
                    return;
                }
                WolfEntity wolf = wolves.get(cursor);
                if (!wolf.isAlive()) { cursor++; return; }
                if (wolf.isTamed() && wolf.isOwner(client.player)) { cursor++; return; }
                if (wolf.isTamed() && !wolf.isOwner(client.player)) {
                    fail(client, "A spawned wolf is owned by another player; stopping safely.");
                    return;
                }
                if (canActOn(wolf)) {
                    if (!selectItem(client, Items.BONE)) {
                        fail(client, "Bones not found in inventory.");
                        return;
                    }
                    client.interactionManager.interactEntity(client.player, wolf, Hand.MAIN_HAND);
                    client.player.swingHand(Hand.MAIN_HAND);
                    markAction(wolf);
                }
            }
            case ARMORING -> {
                if (cursor >= wolves.size()) {
                    cursor = 0;
                    stage = Stage.SITTING;
                    return;
                }
                WolfEntity wolf = wolves.get(cursor);
                if (!wolf.isAlive() || !wolf.isTamed() || !wolf.isOwner(client.player)) {
                    fail(client, "Taming verification failed.");
                    return;
                }
                if (wolf.isWearingBodyArmor()) cursor++;
                else if (canActOn(wolf)) {
                    if (!selectItem(client, Items.WOLF_ARMOR)) {
                        fail(client, "Wolf armor not found in inventory.");
                        return;
                    }
                    client.interactionManager.interactEntity(client.player, wolf, Hand.MAIN_HAND);
                    client.player.swingHand(Hand.MAIN_HAND);
                    markAction(wolf);
                }
            }
            case SITTING -> {
                if (cursor >= wolves.size()) {
                    cursor = 0;
                    stage = Stage.VERIFYING;
                    return;
                }
                WolfEntity wolf = wolves.get(cursor);
                if (!wolf.isAlive() || !wolf.isTamed() || !wolf.isOwner(client.player)) {
                    fail(client, "A wolf lost its owner state during preparation.");
                    return;
                }
                if (wolf.isSitting()) cursor++;
                else if (canActOn(wolf)) {
                    if (!selectEmptyHand(client)) {
                        fail(client, "An empty hotbar slot is required to make wolves sit.");
                        return;
                    }
                    client.interactionManager.interactEntity(client.player, wolf, Hand.MAIN_HAND);
                    client.player.swingHand(Hand.MAIN_HAND);
                    markAction(wolf);
                }
            }
            case VERIFYING -> {
                long ready = wolves.stream().filter(w -> w.isAlive() && w.isTamed() && w.isOwner(client.player)
                        && w.isWearingBodyArmor() && w.isSitting()).count();
                if (wolves.size() == requested && ready == requested) {
                    feedback(client, "§aOCH complete: " + ready + "/" + requested + " wolves ready.");
                    reset();
                } else if (tick > 240) fail(client, "Final check failed: " + ready + "/" + requested + " wolves are ready.");
                else {
                    cursor = 0;
                    stage = Stage.TAMING;
                }
            }
            default -> { }
        }
    }

    private void refreshWolves(MinecraftClient client) {
        List<WolfEntity> found = client.world.getEntitiesByClass(WolfEntity.class,
                client.player.getBoundingBox().expand(128), wolf -> !before.contains(wolf.getUuid()));
        for (WolfEntity wolf : found) {
            if (wolves.stream().noneMatch(existing -> existing.getUuid().equals(wolf.getUuid()))) wolves.add(wolf);
        }
    }

    private boolean canActOn(WolfEntity wolf) {
        return !wolf.getUuid().equals(actionTarget) || tick - actionTick >= 8;
    }

    private void markAction(WolfEntity wolf) {
        actionTarget = wolf.getUuid();
        actionTick = tick;
    }

    private boolean selectItem(MinecraftClient client, Item item) {
        var inventory = client.player.getInventory();
        for (int slot = 0; slot < inventory.size(); slot++) {
            if (inventory.getStack(slot).isOf(item)) {
                if (slot < 9) inventory.setSelectedSlot(slot);
                else {
                    client.interactionManager.clickSlot(client.player.playerScreenHandler.syncId,
                            slot, 8, SlotActionType.SWAP, client.player);
                    inventory.setSelectedSlot(8);
                }
                return true;
            }
        }
        return false;
    }

    private boolean selectEmptyHand(MinecraftClient client) {
        var inventory = client.player.getInventory();
        for (int slot = 0; slot < 9; slot++) {
            if (inventory.getStack(slot).isEmpty()) {
                inventory.setSelectedSlot(slot);
                return true;
            }
        }
        return false;
    }

    private void feedback(MinecraftClient client, String message) {
        if (client.player != null) client.player.sendMessage(Text.literal(message), false);
    }

    private void fail(MinecraftClient client, String message) {
        feedback(client, "§cOCH stopped: " + message);
        reset();
    }

    private void reset() {
        stage = Stage.IDLE;
        target = null;
        before.clear();
        wolves.clear();
        cursor = tick = retries = spawnSent = spawnRoundTarget = 0;
        actionTarget = null;
        actionTick = -100;
    }
}
