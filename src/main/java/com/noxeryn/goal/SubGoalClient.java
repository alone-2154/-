package com.noxeryn.goal;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.sdl.SDLScancode;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Stream chat panel. Arrows move it, F9 hides it. */
public class SubGoalClient implements ClientModInitializer {
    private static final int WIDTH = 140;
    private final Path file = FabricLoader.getInstance().getConfigDir().resolve("subgoal-chat.txt");
    private boolean right = true;
    private boolean visible = true;
    private int y = 60;

    private KeyMapping left, rightKey, up, down, hide;

    private static KeyMapping key(String name, int code) {
        return KeyMappingHelper.registerKeyMapping(
                new KeyMapping("key.subgoal." + name, InputConstants.Type.KEYBOARD, code, KeyMapping.Category.MISC));
    }

    @Override
    public void onInitializeClient() {
        load();
        left = key("left", SDLScancode.SDL_SCANCODE_LEFT);
        rightKey = key("right", SDLScancode.SDL_SCANCODE_RIGHT);
        up = key("up", SDLScancode.SDL_SCANCODE_UP);
        down = key("down", SDLScancode.SDL_SCANCODE_DOWN);
        hide = key("hide", SDLScancode.SDL_SCANCODE_F9);

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            boolean changed = false;
            while (left.consumeClick()) { right = false; changed = true; }
            while (rightKey.consumeClick()) { right = true; changed = true; }
            while (up.consumeClick()) { y = Math.max(0, y - 10); changed = true; }
            while (down.consumeClick()) { y += 10; changed = true; }
            while (hide.consumeClick()) { visible = !visible; changed = true; }
            if (changed) save();
        });
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("subgoal", "chat"),
                (graphics, delta) -> draw(graphics));
    }

    private void draw(GuiGraphicsExtractor graphics) {
        if (!visible) return;
        Font font = Minecraft.getInstance().font;
        List<FormattedCharSequence> lines = new ArrayList<>();
        synchronized (SubGoal.CHAT) {
            for (String[] message : SubGoal.CHAT) {
                lines.addAll(font.split(Component.literal("§e" + message[0] + ": §f" + message[1]), WIDTH));
            }
        }
        if (lines.isEmpty()) return;
        int top = Math.min(y, graphics.guiHeight() - 40);
        int room = Math.max(1, (graphics.guiHeight() - top - 30) / 10);
        if (lines.size() > room) lines = lines.subList(lines.size() - room, lines.size());

        int x = right ? graphics.guiWidth() - WIDTH - 8 : 4;
        graphics.fill(x, top, x + WIDTH + 4, top + lines.size() * 10 + 4, 0x90000000);
        int line = top + 3;
        for (FormattedCharSequence text : lines) {
            graphics.text(font, text, x + 2, line, 0xffffffff, true);
            line += 10;
        }
    }

    private void load() {
        try {
            if (!Files.exists(file)) return;
            String[] p = Files.readString(file).trim().split(" ");
            right = Boolean.parseBoolean(p[0]);
            visible = Boolean.parseBoolean(p[1]);
            y = Integer.parseInt(p[2]);
        } catch (IOException | RuntimeException e) {
            System.err.println("[SubGoal] Cannot read chat position: " + e.getMessage());
        }
    }

    private void save() {
        try {
            Files.writeString(file, right + " " + visible + " " + y);
        } catch (IOException e) {
            System.err.println("[SubGoal] Cannot save chat position: " + e.getMessage());
        }
    }
}
