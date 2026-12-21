package com.example.turtlefarmer;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import java.util.ArrayList;
import java.util.List;

public class BotMenuScreen extends Screen {
    private final Runnable onToggleBot;
    private int tab = 0; // 0 = Варка, 1 = Защита/Лив, 2 = Шахтёр, 3 = Профили/Бинд
    private boolean waitingForBind = false;
    private EditBox stackBox, defenderBox, friendsBox, profileNameBox;

    public BotMenuScreen(Runnable onToggleBot) {
        super(Component.literal("by_roma_brew 5.0"));
        this.onToggleBot = onToggleBot;
    }

    @Override
    protected void init() {
        int cx = this.width / 2, sy = 36;
        // Вкладки сверху
        addRenderableWidget(Button.builder(Component.literal((tab == 0 ? "§e" : "") + "Варка"), b -> { tab = 0; rebuildWidgets(); }).bounds(cx - 175, 12, 66, 18).build());
        addRenderableWidget(Button.builder(Component.literal((tab == 1 ? "§e" : "") + "Защита"), b -> { tab = 1; rebuildWidgets(); }).bounds(cx - 106, 12, 66, 18).build());
        addRenderableWidget(Button.builder(Component.literal((tab == 2 ? "§e" : "") + "Шахтёр"), b -> { tab = 2; rebuildWidgets(); }).bounds(cx - 37, 12, 66, 18).build());
        addRenderableWidget(Button.builder(Component.literal((tab == 3 ? "§e" : "") + "Профили"), b -> { tab = 3; rebuildWidgets(); }).bounds(cx + 32, 12, 70, 18).build());
        addRenderableWidget(Button.builder(Component.literal((tab == 4 ? "§b" : "") + "Античит"), b -> { tab = 4; rebuildWidgets(); }).bounds(cx + 105, 12, 70, 18).build());

        if (tab == 0) initBrewTab(cx, sy);
        else if (tab == 1) initSecurityTab(cx, sy);
        else if (tab == 2) initMinerTab(cx, sy);
        else if (tab == 3) initProfilesTab(cx, sy);
        else initAnticheatTab(cx, sy);

        // Нижняя панель управления
        addRenderableWidget(Button.builder(Component.literal("Режим: §b" + BotConfig.workMode.label), b -> {
            BotConfig.WorkMode[] m = BotConfig.WorkMode.values();
            BotConfig.workMode = m[(BotConfig.workMode.ordinal() + 1) % m.length];
            rebuildWidgets();
        }).bounds(cx - 155, this.height - 48, 150, 18).build());

        addRenderableWidget(Button.builder(Component.literal(BotConfig.enabled ? "§cСТОП БОТА" : "§aСТАРТ БОТА"), b -> {
            onToggleBot.run(); rebuildWidgets();
        }).bounds(cx + 5, this.height - 48, 150, 18).build());

        addRenderableWidget(Button.builder(Component.literal("Закрыть"), b -> onClose()).bounds(cx - 75, this.height - 26, 150, 18).build());
    }
    
    private void initAnticheatTab(int cx, int sy) {
        addRenderableWidget(Button.builder(Component.literal("Пресет: §b" + BotConfig.anticheatPreset), b -> { BotConfig.cycleAnticheatPreset(); ConfigManager.writeDisk(); rebuildWidgets(); }).bounds(cx - 155, sy, 150, 18).build());
        addRenderableWidget(Button.builder(Component.literal("MoveFix (Grim): " + (BotConfig.moveFix ? "§aВКЛ" : "§cВЫКЛ")), b -> { BotConfig.moveFix = !BotConfig.moveFix; ConfigManager.writeDisk(); rebuildWidgets(); }).bounds(cx + 5, sy, 150, 18).build());
        addRenderableWidget(Button.builder(Component.literal("Живая камера: " + (BotConfig.cameraJitter ? "§aВКЛ" : "§cВЫКЛ")), b -> { BotConfig.cameraJitter = !BotConfig.cameraJitter; ConfigManager.writeDisk(); rebuildWidgets(); }).bounds(cx - 155, sy + 22, 150, 18).build());
        addRenderableWidget(Button.builder(Component.literal("SprintFix: " + (BotConfig.sprintFix ? "§aВКЛ" : "§cВЫКЛ")), b -> { BotConfig.sprintFix = !BotConfig.sprintFix; ConfigManager.writeDisk(); rebuildWidgets(); }).bounds(cx + 5, sy + 22, 150, 18).build());
        addRenderableWidget(Button.builder(Component.literal(String.format("Камера: §e%.1f", BotConfig.rotationSpeed)), b -> {}).bounds(cx - 155, sy + 44, 100, 18).build());
        addRenderableWidget(Button.builder(Component.literal("-1"), b -> { BotConfig.rotationSpeed = Math.max(3.0F, BotConfig.rotationSpeed - 1.0F); ConfigManager.writeDisk(); rebuildWidgets(); }).bounds(cx - 52, sy + 44, 24, 18).build());
        addRenderableWidget(Button.builder(Component.literal("+1"), b -> { BotConfig.rotationSpeed = Math.min(18.0F, BotConfig.rotationSpeed + 1.0F); ConfigManager.writeDisk(); rebuildWidgets(); }).bounds(cx - 26, sy + 44, 24, 18).build());
        addRenderableWidget(Button.builder(Component.literal("Клики: §e" + BotConfig.clickDelayTicks + " тик"), b -> {}).bounds(cx + 5, sy + 44, 100, 18).build());
        addRenderableWidget(Button.builder(Component.literal("-1"), b -> { BotConfig.clickDelayTicks = Math.max(1, BotConfig.clickDelayTicks - 1); ConfigManager.writeDisk(); rebuildWidgets(); }).bounds(cx + 108, sy + 44, 23, 18).build());
        addRenderableWidget(Button.builder(Component.literal("+1"), b -> { BotConfig.clickDelayTicks = Math.min(12, BotConfig.clickDelayTicks + 1); ConfigManager.writeDisk(); rebuildWidgets(); }).bounds(cx + 133, sy + 44, 22, 18).build());
    }

    private void initBrewTab(int cx, int sy) {
        addPotionRow(cx, sy, "Огнестойкость", () -> BotConfig.targetFire, v -> BotConfig.targetFire = v, () -> BotConfig.modeFire, m -> BotConfig.modeFire = m, false, false);
        addPotionRow(cx, sy + 22, "Зелье силы", () -> BotConfig.targetStrength, v -> BotConfig.targetStrength = v, () -> BotConfig.modeStrength, m -> BotConfig.modeStrength = m, false, true);
        addPotionRow(cx, sy + 44, "Зелье скорости", () -> BotConfig.targetSpeed, v -> BotConfig.targetSpeed = v, () -> BotConfig.modeSpeed, m -> BotConfig.modeSpeed = m, false, true);
        addPotionRow(cx, sy + 66, "Черепашья мощь", () -> BotConfig.targetTurtle, v -> BotConfig.targetTurtle = v, () -> BotConfig.modeTurtle, m -> BotConfig.modeTurtle = m, true, true);

        addRenderableWidget(Button.builder(Component.literal("Стаки: " + (BotConfig.serverStackMode ? "§eСервер" : "§aВаниль (1)")), b -> {
            BotConfig.serverStackMode = !BotConfig.serverStackMode; rebuildWidgets();
        }).bounds(cx - 155, sy + 90, 120, 18).build());

        stackBox = new EditBox(this.font, cx - 30, sy + 90, 45, 18, Component.literal("Стак"));
        stackBox.setValue(String.valueOf(BotConfig.serverStackSize));
        stackBox.setResponder(s -> { try { BotConfig.serverStackSize = Math.max(1, Math.min(64, Integer.parseInt(s.trim()))); } catch (Exception ignored) {} });
        addRenderableWidget(stackBox);

        addRenderableWidget(Button.builder(Component.literal("Взрыв: " + (BotConfig.splash ? "§aДА" : "§7НЕТ")), b -> {
            BotConfig.splash = !BotConfig.splash; rebuildWidgets();
        }).bounds(cx + 22, sy + 90, 65, 18).build());

        addRenderableWidget(Button.builder(Component.literal("Чистка musor: " + (BotConfig.autoCleanStands ? "§aВКЛ" : "§7ВЫКЛ")), b -> {
            BotConfig.autoCleanStands = !BotConfig.autoCleanStands; rebuildWidgets();
        }).bounds(cx + 90, sy + 90, 75, 18).build());
    }

    private void addPotionRow(int cx, int y, String name, java.util.function.IntSupplier getV, java.util.function.IntConsumer setV, java.util.function.Supplier<BotConfig.BrewMode> getM, java.util.function.Consumer<BotConfig.BrewMode> setM, boolean allowHelmet, boolean allowStrong) {
        addRenderableWidget(Button.builder(Component.literal(name + ": " + getV.getAsInt()), b -> {}).bounds(cx - 155, y, 120, 18).build());
        addRenderableWidget(Button.builder(Component.literal("-1"), b -> { setV.accept(Math.max(0, getV.getAsInt() - 1)); rebuildWidgets(); }).bounds(cx - 32, y, 26, 18).build());
        addRenderableWidget(Button.builder(Component.literal("+1"), b -> { setV.accept(getV.getAsInt() + 1); rebuildWidgets(); }).bounds(cx - 4, y, 26, 18).build());
        addRenderableWidget(Button.builder(Component.literal("+9"), b -> { setV.accept(getV.getAsInt() + 9); rebuildWidgets(); }).bounds(cx + 24, y, 26, 18).build());
        addRenderableWidget(Button.builder(Component.literal(getM.get().label), b -> { setM.accept(getM.get().next(allowHelmet, allowStrong)); rebuildWidgets(); }).bounds(cx + 54, y, 52, 18).build());
        addRenderableWidget(Button.builder(Component.literal("0"), b -> { setV.accept(0); rebuildWidgets(); }).bounds(cx + 110, y, 22, 18).build());
    }

    private void initSecurityTab(int cx, int sy) {
        addRenderableWidget(Button.builder(Component.literal("Автолив: " + (BotConfig.autoLeaveEnabled ? "§aВКЛ" : "§cВЫКЛ")), b -> { BotConfig.autoLeaveEnabled = !BotConfig.autoLeaveEnabled; rebuildWidgets(); }).bounds(cx - 155, sy, 150, 18).build());
        addRenderableWidget(Button.builder(Component.literal("Анти-ТНТ (Рейд): " + (BotConfig.antiTntEnabled ? "§aВКЛ" : "§cВЫКЛ")), b -> { BotConfig.antiTntEnabled = !BotConfig.antiTntEnabled; rebuildWidgets(); }).bounds(cx + 5, sy, 150, 18).build());

        addRenderableWidget(Button.builder(Component.literal("Топер (Незер/Алм): " + BotConfig.distTopGear + "м (-5/+5)"), b -> { BotConfig.distTopGear = (BotConfig.distTopGear >= 100) ? 10 : BotConfig.distTopGear + 5; rebuildWidgets(); }).bounds(cx - 155, sy + 22, 150, 18).build());
        addRenderableWidget(Button.builder(Component.literal("Средний гир: " + BotConfig.distMidGear + "м (+5)"), b -> { BotConfig.distMidGear = (BotConfig.distMidGear >= 80) ? 5 : BotConfig.distMidGear + 5; rebuildWidgets(); }).bounds(cx + 5, sy + 22, 150, 18).build());

        addRenderableWidget(Button.builder(Component.literal("Голяк: " + BotConfig.distNaked + "м (+3)"), b -> { BotConfig.distNaked = (BotConfig.distNaked >= 45) ? 0 : BotConfig.distNaked + 3; rebuildWidgets(); }).bounds(cx - 155, sy + 44, 150, 18).build());
        addRenderableWidget(Button.builder(Component.literal("При тревоге: §e" + BotConfig.leaveAction.label), b -> {
            BotConfig.LeaveAction[] a = BotConfig.LeaveAction.values();
            BotConfig.leaveAction = a[(BotConfig.leaveAction.ordinal() + 1) % a.length]; rebuildWidgets();
        }).bounds(cx + 5, sy + 44, 150, 18).build());

        addRenderableWidget(Button.builder(Component.literal("Куда лив: §b" + BotConfig.leaveMethod.label), b -> {
            BotConfig.LeaveMethod[] m = BotConfig.LeaveMethod.values();
            BotConfig.leaveMethod = m[(BotConfig.leaveMethod.ordinal() + 1) % m.length]; rebuildWidgets();
        }).bounds(cx - 155, sy + 66, 150, 18).build());

        defenderBox = new EditBox(this.font, cx + 5, sy + 66, 150, 18, Component.literal("Ник защитника (/msg)"));
        defenderBox.setHint(Component.literal("Ник защитника (/msg)"));
        defenderBox.setValue(BotConfig.defenderNick);
        defenderBox.setResponder(s -> { BotConfig.defenderNick = s; ConfigManager.writeDisk(); });
        addRenderableWidget(defenderBox);

        friendsBox = new EditBox(this.font, cx - 155, sy + 88, 310, 18, Component.literal("Друзья через запятую"));
        friendsBox.setHint(Component.literal("Ники друзей через запятую (игнор лива)"));
        friendsBox.setValue(BotConfig.friendsRaw);
        friendsBox.setResponder(s -> { BotConfig.friendsRaw = s; ConfigManager.writeDisk(); });
        addRenderableWidget(friendsBox);

        addRenderableWidget(Button.builder(Component.literal("Авто-защита: " + (BotConfig.autoDefense ? "§aВКЛ" : "§cВЫКЛ")), b -> {
            BotConfig.autoDefense = !BotConfig.autoDefense; ConfigManager.writeDisk(); rebuildWidgets();
        }).bounds(cx - 155, sy + 110, 150, 18).build());

        addRenderableWidget(Button.builder(Component.literal("Цели: " + (BotConfig.defendPlayers ? "§eМобы + Игроки" : "§bТолько мобы")), b -> {
            BotConfig.defendPlayers = !BotConfig.defendPlayers; ConfigManager.writeDisk(); rebuildWidgets();
        }).bounds(cx + 5, sy + 110, 150, 18).build());
    }
    private void initMinerTab(int cx, int sy) {
        String p1 = BotConfig.minePos1 == null ? "не задана" : BotConfig.minePos1.toShortString();
        String p2 = BotConfig.minePos2 == null ? "не задана" : BotConfig.minePos2.toShortString();
        addRenderableWidget(Button.builder(Component.literal("Точка 1: " + p1), b -> {
            if (minecraft != null && minecraft.player != null) { BotConfig.minePos1 = minecraft.player.blockPosition(); rebuildWidgets(); }
        }).bounds(cx - 155, sy, 150, 18).build());

        addRenderableWidget(Button.builder(Component.literal("Точка 2: " + p2), b -> {
            if (minecraft != null && minecraft.player != null) { BotConfig.minePos2 = minecraft.player.blockPosition(); rebuildWidgets(); }
        }).bounds(cx + 5, sy, 150, 18).build());

        addRenderableWidget(Button.builder(Component.literal("Алмазы: " + (BotConfig.mineDiamond ? "§aДА" : "§7НЕТ")), b -> { BotConfig.mineDiamond = !BotConfig.mineDiamond; rebuildWidgets(); }).bounds(cx - 155, sy + 24, 100, 18).build());
        addRenderableWidget(Button.builder(Component.literal("Обломки: " + (BotConfig.mineDebris ? "§aДА" : "§7НЕТ")), b -> { BotConfig.mineDebris = !BotConfig.mineDebris; rebuildWidgets(); }).bounds(cx - 50, sy + 24, 100, 18).build());
        addRenderableWidget(Button.builder(Component.literal("Золото: " + (BotConfig.mineGold ? "§aДА" : "§7НЕТ")), b -> { BotConfig.mineGold = !BotConfig.mineGold; rebuildWidgets(); }).bounds(cx + 55, sy + 24, 100, 18).build());

        addRenderableWidget(Button.builder(Component.literal("Железо: " + (BotConfig.mineIron ? "§aДА" : "§7НЕТ")), b -> { BotConfig.mineIron = !BotConfig.mineIron; rebuildWidgets(); }).bounds(cx - 155, sy + 46, 100, 18).build());
        addRenderableWidget(Button.builder(Component.literal("Редстоун: " + (BotConfig.mineRedstone ? "§aДА" : "§7НЕТ")), b -> { BotConfig.mineRedstone = !BotConfig.mineRedstone; rebuildWidgets(); }).bounds(cx - 50, sy + 46, 100, 18).build());
        addRenderableWidget(Button.builder(Component.literal("Кварц: " + (BotConfig.mineQuartz ? "§aДА" : "§7НЕТ")), b -> { BotConfig.mineQuartz = !BotConfig.mineQuartz; rebuildWidgets(); }).bounds(cx + 55, sy + 46, 100, 18).build());
    }

    private void initProfilesTab(int cx, int sy) {
        String bindLabel = waitingForBind ? "§eНажмите клавишу или связку..." : "Бинд: §b" + getBindName();
        addRenderableWidget(Button.builder(Component.literal(bindLabel), b -> { waitingForBind = true; rebuildWidgets(); }).bounds(cx - 155, sy, 310, 18).build());

        profileNameBox = new EditBox(this.font, cx - 155, sy + 24, 200, 18, Component.literal("Название конфига"));
        profileNameBox.setHint(Component.literal("Название нового конфига..."));
        addRenderableWidget(profileNameBox);

        addRenderableWidget(Button.builder(Component.literal("§aСохранить"), b -> {
            ConfigManager.saveProfile(profileNameBox.getValue());
            rebuildWidgets();
        }).bounds(cx + 50, sy + 24, 105, 18).build());

        List<String> names = new ArrayList<>(ConfigManager.PROFILES.keySet());
        for (int i = 0; i < Math.min(3, names.size()); i++) {
            String pName = names.get(i);
            int rowY = sy + 48 + i * 20;
            addRenderableWidget(Button.builder(Component.literal("Загрузить: §e" + pName), b -> {
                ConfigManager.loadProfile(pName);
                rebuildWidgets();
            }).bounds(cx - 155, rowY, 250, 18).build());

            addRenderableWidget(Button.builder(Component.literal("§cX"), b -> {
                ConfigManager.deleteProfile(pName);
                rebuildWidgets();
            }).bounds(cx + 100, rowY, 55, 18).build());
        }
    }

    private String getBindName() {
        String mod = (BotConfig.bindModifier == GLFW.GLFW_MOD_CONTROL) ? "Ctrl + " : (BotConfig.bindModifier == GLFW.GLFW_MOD_ALT) ? "Alt + " : (BotConfig.bindModifier == GLFW.GLFW_MOD_SHIFT) ? "Shift + " : "";
        String key = GLFW.glfwGetKeyName(BotConfig.bindKey, 0);
        return mod + (key != null ? key.toUpperCase() : "KEY_" + BotConfig.bindKey);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (waitingForBind) {
            if (keyCode == GLFW.GLFW_KEY_LEFT_CONTROL || keyCode == GLFW.GLFW_KEY_RIGHT_CONTROL ||
                keyCode == GLFW.GLFW_KEY_LEFT_ALT || keyCode == GLFW.GLFW_KEY_RIGHT_ALT ||
                keyCode == GLFW.GLFW_KEY_LEFT_SHIFT || keyCode == GLFW.GLFW_KEY_RIGHT_SHIFT) {
                return true;
            }
            BotConfig.bindKey = keyCode;
            BotConfig.bindModifier = modifiers & (GLFW.GLFW_MOD_CONTROL | GLFW.GLFW_MOD_ALT | GLFW.GLFW_MOD_SHIFT);
            waitingForBind = false;
            ConfigManager.writeDisk();
            rebuildWidgets();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        renderBackground(g, mouseX, mouseY, delta);
        super.render(g, mouseX, mouseY, delta);
    }
}
