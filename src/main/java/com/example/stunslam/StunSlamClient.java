package com.example.stunslam;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

public class StunSlamClient implements ClientModInitializer {
    // Axe crit fires at this distance, mace hit fires at the closer one
    private static final double AXE_RANGE = 2.0;
    private static final double MACE_RANGE = 1.8;

    private static boolean enabled = false;
    private static int cooldown = 0;
    private static Player lockedTarget = null;
    private static boolean axeHit = false;

    @Override
    public void onInitializeClient() {
        KeyMapping.Category category = KeyMapping.Category.register(
            Identifier.fromNamespaceAndPath("stun-slam", "main"));

        KeyMapping toggleKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
            "key.stun-slam.toggle",
            InputConstants.Type.KEYSYM,
            InputConstants.KEY_R,
            category));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (toggleKey.consumeClick()) {
                enabled = !enabled;
                lockedTarget = null;
                if (client.player != null) {
                    client.gui.hud.setOverlayMessage(
                        Component.literal("Stun Slam: " + (enabled ? "on" : "off")), true);
                }
            }

            if (cooldown > 0) cooldown--;

            LocalPlayer player = client.player;
            if (!enabled || player == null || client.level == null || client.gameMode == null
                    || client.gui.screen() != null) {
                lockedTarget = null;
                return;
            }

            // Singleplayer practice only: does nothing on multiplayer servers
            if (client.getSingleplayerServer() == null) return;

            // Landing ends the combo
            if (player.onGround()) {
                lockedTarget = null;
                return;
            }

            // Drop the target if it died or got away
            if (lockedTarget != null
                    && (!lockedTarget.isAlive() || player.distanceTo(lockedTarget) > 4.0f)) {
                lockedTarget = null;
            }

            // Pick a target: nearest other player (bots included) with its shield up, while falling
            if (lockedTarget == null) {
                if (cooldown > 0) return;
                if (player.getDeltaMovement().y > -0.3) return;

                Player found = null;
                double best = AXE_RANGE;
                for (Player other : client.level.players()) {
                    if (other == player || !other.isAlive() || other.isSpectator()) continue;
                    if (!other.isBlocking()) continue;
                    double d = player.distanceTo(other);
                    if (d <= best) {
                        best = d;
                        found = other;
                    }
                }
                if (found == null) return;
                lockedTarget = found;
                axeHit = false;
            }

            Player target = lockedTarget;

            // Find axe and mace in the hotbar
            Inventory inv = player.getInventory();
            int axeSlot = -1;
            int maceSlot = -1;
            for (int i = 0; i < 9; i++) {
                var stack = inv.getItem(i);
                if (axeSlot < 0 && stack.is(ItemTags.AXES)) axeSlot = i;
                if (maceSlot < 0 && stack.is(Items.MACE)) maceSlot = i;
            }
            if (axeSlot < 0 || maceSlot < 0) {
                lockedTarget = null;
                return;
            }

            double dist = player.distanceTo(target);

            // Stage 1: at 2.0 blocks, swap to the axe and hit (falling crit, breaks the shield)
            if (!axeHit && dist <= AXE_RANGE) {
                strike(client, player, target, axeSlot);
                axeHit = true;
                dist = player.distanceTo(target);
            }

            // Stage 2: at 1.8 blocks, swap to the mace and hit
            if (axeHit && dist <= MACE_RANGE) {
                strike(client, player, target, maceSlot);
                lockedTarget = null;
                cooldown = 20;
            }
        });
    }

    private static void strike(Minecraft client, LocalPlayer player, Player target, int slot) {
        Vec3 eye = player.getEyePosition();
        Vec3 aim = target.getBoundingBox().getCenter();
        double dx = aim.x - eye.x;
        double dy = aim.y - eye.y;
        double dz = aim.z - eye.z;
        double horizontal = Math.sqrt(dx * dx + dz * dz);
        player.setYRot((float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0));
        player.setXRot((float) -Math.toDegrees(Math.atan2(dy, horizontal)));

        player.getInventory().setSelectedSlot(slot);
        client.gameMode.attack(player, target);
        player.swing(InteractionHand.MAIN_HAND);
    }
}
