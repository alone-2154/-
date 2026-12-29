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
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.sdl.SDLScancode;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Stream chat panel. F8 opens the drag screen, arrows move it, F9 hides it. */
public class SubGoalClient implements ClientModInitializer {
    private static final int WIDTH = 140;
    private final Path file = FabricLoader.getInstance().getConfigDir().resolve("subgoal-chat.txt");
    private int x = -1; // -1 = stick to the right edge
    private boolean visible = true;
    private int y = 60;

    private KeyMapping left, rightKey, up, down, hide, edit;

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

        edit = key("edit", SDLScancode.SDL_SCANCODE_F8);

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            boolean changed = false;
            while (left.consumeClick()) { x = 4; changed = true; }
            while (rightKey.consumeClick()) { x = -1; changed = true; }
            while (up.consumeClick()) { y = Math.max(0, y - 10); changed = true; }
            while (down.consumeClick()) { y += 10; changed = true; }
            while (hide.consumeClick()) { visible = !visible; changed = true; }
            if (changed) save();
            while (edit.consumeClick()) client.gui.setScreen(new PositionScreen());
        });
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("subgoal", "chat"),
                (graphics, delta) -> draw(graphics));
    }

    private void draw(GuiGraphicsExtractor graphics) {
        if (!visible || Minecraft.getInstance().gui.screen() instanceof PositionScreen) return;
        Font font = Minecraft.getInstance().font;
        List<FormattedCharSequence> lines = new ArrayList<>();
        synchronized (SubGoal.CHAT) {
            for (String[] message : SubGoal.CHAT) {
                lines.addAll(font.split(Component.literal("§e" + message[0] + ": §f" + message[1]), WIDTH));
            }
        }
        if (!lines.isEmpty()) drawPanel(graphics, lines);
    }

    private int left(int screenWidth) {
        int max = Math.max(0, screenWidth - WIDTH - 4);
        return x < 0 ? Math.max(0, max - 4) : Math.min(x, max);
    }

    private void drawPanel(GuiGraphicsExtractor graphics, List<FormattedCharSequence> lines) {
        Font font = Minecraft.getInstance().font;
        int top = Math.min(y, graphics.guiHeight() - 40);
        int room = Math.max(1, (graphics.guiHeight() - top - 30) / 10);
        if (lines.size() > room) lines = lines.subList(lines.size() - room, lines.size());

        int x = left(graphics.guiWidth());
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
            int savedX = Integer.parseInt(p[0]);
            int savedY = Integer.parseInt(p[1]);
            visible = Boolean.parseBoolean(p[2]);
            x = savedX;
            y = savedY;
        } catch (IOException | RuntimeException e) {
            System.err.println("[SubGoal] Cannot read chat position: " + e.getMessage());
        }
    }

    private void save() {
        try {
            Files.writeString(file, x + " " + y + " " + visible);
        } catch (IOException e) {
            System.err.println("[SubGoal] Cannot save chat position: " + e.getMessage());
        }
    }

    /** Drag the chat box with the mouse; the game stays visible behind it. */
    private class PositionScreen extends Screen {
        private boolean dragging;
        private double grabX, grabY;

        PositionScreen() {
            super(Component.literal("مكان الشات"));
        }

        @Override
        protected void init() {
            int cx = width / 2;
            int by = height - 60;
            addRenderableWidget(Button.builder(Component.literal("إظهار / إخفاء"), b -> visible = !visible)
                    .bounds(cx - 154, by, 100, 20).build());
            addRenderableWidget(Button.builder(Component.literal("المكان الأصلي"), b -> { x = -1; y = 60; })
                    .bounds(cx - 50, by, 100, 20).build());
            addRenderableWidget(Button.builder(Component.literal("تم"), b -> onClose())
                    .bounds(cx + 54, by, 100, 20).build());
        }

        private List<FormattedCharSequence> preview() {
            List<FormattedCharSequence> lines = new ArrayList<>();
            String title = visible ? "§eالشات" : "§7الشات (مخفي)";
            lines.addAll(font.split(Component.literal(title), WIDTH));
            for (int i = 1; i <= 5; i++) {
                lines.addAll(font.split(Component.literal("§eAli: §fرسالة تجربة " + i), WIDTH));
            }
            return lines;
        }

        // no blur or dimming, so the map stays clear while you move the box
        @Override
        public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        }

        @Override
        public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
            drawPanel(graphics, preview());
            graphics.centeredText(font, "اسحب الشات بالماوس", width / 2, height - 74, 0xffffffff);
            super.extractRenderState(graphics, mouseX, mouseY, delta);
        }

        @Override
        public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
            if (super.mouseClicked(event, doubleClick)) return true;
            int bx = SubGoalClient.this.left(width);
            int top = Math.min(y, height - 40);
            int tall = preview().size() * 10 + 4;
            if (event.x() >= bx && event.x() <= bx + WIDTH + 4 && event.y() >= top && event.y() <= top + tall) {
                dragging = true;
                grabX = event.x() - bx;
                grabY = event.y() - top;
                return true;
            }
            return false;
        }

        @Override
        public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
            if (!dragging) return super.mouseDragged(event, dx, dy);
            x = (int) Math.max(0, Math.min(event.x() - grabX, width - WIDTH - 4));
            y = (int) Math.max(0, Math.min(event.y() - grabY, height - 40));
            return true;
        }

        @Override
        public boolean mouseReleased(MouseButtonEvent event) {
            dragging = false;
            return super.mouseReleased(event);
        }

        @Override
        public void removed() {
            save();
        }

        @Override
        public boolean isPauseScreen() {
            return false;
        }
    }
}
