package com.example.turtlefarmer;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public class BotMenuScreen extends Screen {
    private final Runnable onToggleStart;

    public BotMenuScreen(Runnable onToggleStart) {
        super(Component.literal("Настройка by_roma_brew"));
        this.onToggleStart = onToggleStart;
    }

    @Override
    protected void init() {
        int cx = this.width / 2, y = this.height / 2 - 96;

        addRow(cx, y, () -> BotConfig.targetFire = Math.max(0, BotConfig.targetFire - 3), () -> BotConfig.targetFire = Math.max(0, BotConfig.targetFire - 1), () -> BotConfig.targetFire += 1, () -> BotConfig.targetFire += 3);
        this.addRenderableWidget(Button.builder(Component.literal("§d" + BotConfig.modeFire.label), b -> { BotConfig.modeFire = BotConfig.modeFire.next(false, false); b.setMessage(Component.literal("§d" + BotConfig.modeFire.label)); }).bounds(cx + 84, y, 41, 19).build());

        addRow(cx, y + 22, () -> BotConfig.targetStrength = Math.max(0, BotConfig.targetStrength - 3), () -> BotConfig.targetStrength = Math.max(0, BotConfig.targetStrength - 1), () -> BotConfig.targetStrength += 1, () -> BotConfig.targetStrength += 3);
        this.addRenderableWidget(Button.builder(Component.literal("§d" + BotConfig.modeStrength.label), b -> { BotConfig.modeStrength = BotConfig.modeStrength.next(false, true); b.setMessage(Component.literal("§d" + BotConfig.modeStrength.label)); }).bounds(cx + 84, y + 22, 41, 19).build());

        addRow(cx, y + 44, () -> BotConfig.targetSpeed = Math.max(0, BotConfig.targetSpeed - 3), () -> BotConfig.targetSpeed = Math.max(0, BotConfig.targetSpeed - 1), () -> BotConfig.targetSpeed += 1, () -> BotConfig.targetSpeed += 3);
        this.addRenderableWidget(Button.builder(Component.literal("§d" + BotConfig.modeSpeed.label), b -> { BotConfig.modeSpeed = BotConfig.modeSpeed.next(false, true); b.setMessage(Component.literal("§d" + BotConfig.modeSpeed.label)); }).bounds(cx + 84, y + 44, 41, 19).build());

        addRow(cx, y + 66, () -> BotConfig.targetTurtle = Math.max(0, BotConfig.targetTurtle - 3), () -> BotConfig.targetTurtle = Math.max(0, BotConfig.targetTurtle - 1), () -> BotConfig.targetTurtle += 1, () -> BotConfig.targetTurtle += 3);
        this.addRenderableWidget(Button.builder(Component.literal("§d" + BotConfig.modeTurtle.label), b -> { BotConfig.modeTurtle = BotConfig.modeTurtle.next(true, true); b.setMessage(Component.literal("§d" + BotConfig.modeTurtle.label)); }).bounds(cx + 84, y + 66, 41, 19).build());

        this.addRenderableWidget(Button.builder(Component.literal("Взрывное: " + (BotConfig.splash ? "§aДА" : "§cНЕТ")), btn -> {
            BotConfig.splash = !BotConfig.splash;
            btn.setMessage(Component.literal("Взрывное: " + (BotConfig.splash ? "§aДА" : "§cНЕТ")));
        }).bounds(cx - 125, y + 92, 122, 20).build());

        this.addRenderableWidget(Button.builder(Component.literal("HUD: " + (BotConfig.showHud ? "§aВКЛ" : "§cВЫКЛ")), btn -> {
            BotConfig.showHud = !BotConfig.showHud;
            btn.setMessage(Component.literal("HUD: " + (BotConfig.showHud ? "§aВКЛ" : "§cВЫКЛ")));
        }).bounds(cx + 3, y + 92, 122, 20).build());

        this.addRenderableWidget(Button.builder(Component.literal("Рамка чанка (16x16): " + (BotConfig.showChunkBorder ? "§aВКЛ" : "§cВЫКЛ")), btn -> {
            BotConfig.showChunkBorder = !BotConfig.showChunkBorder;
            btn.setMessage(Component.literal("Рамка чанка (16x16): " + (BotConfig.showChunkBorder ? "§aВКЛ" : "§cВЫКЛ")));
        }).bounds(cx - 125, y + 115, 250, 20).build());

        this.addRenderableWidget(Button.builder(Component.literal(BotConfig.enabled ? "§c§lОСТАНОВИТЬ БОТА" : "§a§lЗАПУСТИТЬ БОТА"), btn -> {
            onToggleStart.run();
            btn.setMessage(Component.literal(BotConfig.enabled ? "§c§lОСТАНОВИТЬ БОТА" : "§a§lЗАПУСТИТЬ БОТА"));
        }).bounds(cx - 125, y + 141, 165, 22).build());

        this.addRenderableWidget(Button.builder(Component.literal("§eСброс"), btn -> BotConfig.resetProgress()).bounds(cx + 45, y + 141, 80, 22).build());
    }

    private void addRow(int cx, int y, Runnable m3, Runnable m1, Runnable p1, Runnable p3) {
        this.addRenderableWidget(Button.builder(Component.literal("-3"), b -> m3.run()).bounds(cx - 10, y, 22, 19).build());
        this.addRenderableWidget(Button.builder(Component.literal("-1"), b -> m1.run()).bounds(cx + 14, y, 20, 19).build());
        this.addRenderableWidget(Button.builder(Component.literal("+1"), b -> p1.run()).bounds(cx + 36, y, 20, 19).build());
        this.addRenderableWidget(Button.builder(Component.literal("+3"), b -> p3.run()).bounds(cx + 58, y, 23, 19).build());
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float d) {
        this.renderBackground(g, mx, my, d);
        super.render(g, mx, my, d);
        int cx = this.width / 2, y = this.height / 2 - 96;
        g.drawCenteredString(this.font, "§6§l=== by_roma_brew ===", cx, y - 15, 0xFFFFFF);
        g.drawString(this.font, "§61. Огнест.: §e" + BotConfig.targetFire, cx - 125, y + 5, 0xFFFFFF);
        g.drawString(this.font, "§c2. Сила: §e" + BotConfig.targetStrength, cx - 125, y + 27, 0xFFFFFF);
        g.drawString(this.font, "§b3. Скорость: §e" + BotConfig.targetSpeed, cx - 125, y + 49, 0xFFFFFF);
        g.drawString(this.font, "§a4. Черепаха: §e" + BotConfig.targetTurtle, cx - 125, y + 71, 0xFFFFFF);
        g.drawCenteredString(this.font, "§7Сейчас: §b" + BotConfig.getActivePotion().label + " (" + BotConfig.getActiveMode().label + ") §8| §a" + BotConfig.completedCount + "/" + BotConfig.getTotalTarget(), cx, y + 169, 0xFFFFFF);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
