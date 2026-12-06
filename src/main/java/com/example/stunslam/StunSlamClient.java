package com.example.stunslam;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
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
    private static final double RANGE = 2.8;

    private static boolean enabled = false;
    private static int cooldown = 0;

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
                if (client.player != null) {
                    client.gui.hud.setOverlayMessage(
                        Component.literal("Stun Slam: " + (enabled ? "on" : "off")), true);
                }
            }

            if (cooldown > 0) cooldown--;
            if (!enabled || cooldown > 0) return;

            LocalPlayer player = client.player;
            if (player == null || client.level == null || client.gameMode == null || client.gui.screen() != null) return;

            // Singleplayer practice only: does nothing on multiplayer servers
            if (client.getSingleplayerServer() == null) return;

            // Only while falling (the mace smash needs a fall)
            if (player.onGround() || player.getDeltaMovement().y > -0.3) return;

            // Nearest other player (bots included) within range that has its shield up
            Player target = null;
            double best = RANGE;
            for (Player other : client.level.players()) {
                if (other == player || !other.isAlive() || other.isSpectator()) continue;
                if (!other.isBlocking()) continue;
                double d = player.distanceTo(other);
                if (d <= best) {
                    best = d;
                    target = other;
                }
            }
            if (target == null) return;

            // Find axe and mace in the hotbar
            Inventory inv = player.getInventory();
            int axeSlot = -1;
            int maceSlot = -1;
            for (int i = 0; i < 9; i++) {
                var stack = inv.getItem(i);
                if (axeSlot < 0 && stack.is(ItemTags.AXES)) axeSlot = i;
                if (maceSlot < 0 && stack.is(Items.MACE)) maceSlot = i;
            }
            if (axeSlot < 0 || maceSlot < 0) return;

            // Aim at the target
            Vec3 eye = player.getEyePosition();
            Vec3 aim = target.getBoundingBox().getCenter();
            double dx = aim.x - eye.x;
            double dy = aim.y - eye.y;
            double dz = aim.z - eye.z;
            double horizontal = Math.sqrt(dx * dx + dz * dz);
            player.setYRot((float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0));
            player.setXRot((float) -Math.toDegrees(Math.atan2(dy, horizontal)));

            // Axe hit (disables the shield), then mace hit, all in this one tick
            inv.setSelectedSlot(axeSlot);
            client.gameMode.attack(player, target);
            player.swing(InteractionHand.MAIN_HAND);

            inv.setSelectedSlot(maceSlot);
            client.gameMode.attack(player, target);
            player.swing(InteractionHand.MAIN_HAND);

            cooldown = 20;
        });
    }
                        }
