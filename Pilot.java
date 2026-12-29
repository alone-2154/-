package com.noxeryn.chaos;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Enemy;

/** Turns chat words into player actions. Mining and crafting are done by Baritone and Baritone+. */
public class Pilot implements ClientModInitializer {
    // each step of auto play: command, then the item that means it is finished
    private static final String[][] PLAN = {
            {"/craft wooden_pickaxe", "wooden_pickaxe"},
            {"/craft stone_pickaxe", "stone_pickaxe"},
            {"/craft iron_pickaxe", "iron_pickaxe"},
            {"/craft shield", "shield"},
    };

    private KeyMapping held;
    private int holdTicks, inventoryTicks, fightTicks, step = -1, caveTicks;
    private boolean sent, searching;

    @Override
    public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    private void tick(Minecraft client) {
        if (client.player == null || client.level == null) return;
        String word = ShortChaos.COMMANDS.poll();
        if (word != null) obey(client, word);

        if (holdTicks > 0 && --holdTicks == 0) held.setDown(false);
        if (inventoryTicks > 0 && --inventoryTicks == 0 && client.gui.screen() instanceof InventoryScreen) {
            client.gui.setScreen(null);
        }
        if (fightTicks > 0 && --fightTicks % 12 == 0) attack(client);
        if (step >= 0) autoPlay(client);
        if (searching) lookForVillage(client);
    }

    private void obey(Minecraft client, String word) {
        switch (word) {
            case "امام" -> hold(client.options.keyUp);
            case "خلف" -> hold(client.options.keyDown);
            case "يمين" -> hold(client.options.keyRight);
            case "شمال" -> hold(client.options.keyLeft);
            case "انفنتوري" -> {
                client.gui.setScreen(new InventoryScreen(client.player));
                inventoryTicks = 60;
            }
            case "قاتل" -> fightTicks = 200;
            case "كل" -> eat(client);
            case "خشب" -> send(client, "#mine oak_log birch_log spruce_log");
            case "بيكاكس" -> send(client, "/craft wooden_pickaxe");
            case "ستون" -> send(client, "/craft stone_pickaxe");
            case "ايرون" -> send(client, "/craft iron_pickaxe");
            case "شيلد" -> send(client, "/craft shield");
            case "كهف" -> send(client, "#goto 30");
            case "قرية" -> {
                send(client, "#explore");
                searching = true;
            }
            case "العب" -> {
                step = 0;
                sent = false;
                searching = false;
            }
            default -> { // وقف
                step = -1;
                searching = false;
                fightTicks = 0;
                send(client, "#stop");
                send(client, "/cancel");
            }
        }
    }

    private void hold(KeyMapping key) {
        if (held != null) held.setDown(false);
        held = key;
        held.setDown(true);
        holdTicks = 40; // two seconds
    }

    private void send(Minecraft client, String text) {
        if (text.startsWith("/")) client.player.connection.sendCommand(text.substring(1));
        else client.player.connection.sendChat(text);
    }

    private void attack(Minecraft client) {
        for (Entity e : client.level.entitiesForRendering()) {
            if (e instanceof Enemy && e.isAlive() && client.player.distanceTo(e) < 3.5f) {
                client.gameMode.attack(client.player, e);
                client.player.swing(InteractionHand.MAIN_HAND);
                return;
            }
        }
    }

    private void eat(Minecraft client) {
        for (int i = 0; i < 9; i++) {
            if (client.player.getInventory().getItem(i).has(DataComponents.FOOD)) {
                client.player.getInventory().setSelectedSlot(i);
                hold(client.options.keyUse);
                return;
            }
        }
    }

    private boolean has(Minecraft client, String item) {
        var inventory = client.player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            if (inventory.getItem(i).getItem().getDescriptionId().endsWith("." + item)) return true;
        }
        return client.player.getOffhandItem().getItem().getDescriptionId().endsWith("." + item);
    }

    private void autoPlay(Minecraft client) {
        if (step < PLAN.length) {
            if (has(client, PLAN[step][1])) {
                step++;
                sent = false;
            } else if (!sent) {
                send(client, PLAN[step][0]);
                sent = true;
            }
        } else if (!sent) {
            send(client, "#goto 30"); // down to cave level
            caveTicks = 20 * 120;
            sent = true;
        } else if (--caveTicks <= 0) {
            step = -1;
            send(client, "#stop");
            send(client, "#explore");
            searching = true;
        }
    }

    private void lookForVillage(Minecraft client) {
        for (Entity e : client.level.entitiesForRendering()) {
            if (e.getType().getDescriptionId().endsWith(".villager")) {
                searching = false;
                send(client, "#stop");
                return;
            }
        }
    }
}
