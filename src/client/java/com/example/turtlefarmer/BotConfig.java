package com.example.turtlefarmer;

import net.minecraft.core.BlockPos;
import org.lwjgl.glfw.GLFW;
import java.util.*;

public class BotConfig {
    public enum PotionType {
        FIRE_RESISTANCE("Огнестойкость"), STRENGTH("Зелье силы"), SPEED("Зелье скорости"), TURTLE("Черепашья мощь");
        public final String label;
        PotionType(String label) { this.label = label; }
    }

    public enum BrewMode {
        NORMAL("Обыч."), STRONG("Усил."), EXTENDED("Прод."), HELMET_ONLY("Шлем");
        public final String label;
        BrewMode(String label) { this.label = label; }
        public BrewMode next(boolean allowHelmet, boolean allowStrong) {
            BrewMode n = values()[(this.ordinal() + 1) % values().length];
            if (n == HELMET_ONLY && !allowHelmet) n = values()[(n.ordinal() + 1) % values().length];
            if (n == STRONG && !allowStrong) n = values()[(n.ordinal() + 1) % values().length];
            return n;
        }
    }

    public enum WorkMode { BREWER("Зельеварка"), MINE_AREA("Выкопать зону"), MINE_ORES("Добыча руд");
        public final String label;
        WorkMode(String label) { this.label = label; }
    }

    public enum LeaveAction { INSTANT("Лив сразу"), SHULKERS("Забрать шалкеры"), VALUABLES("Шалкеры + ценное");
        public final String label;
        LeaveAction(String label) { this.label = label; }
    }

    public enum LeaveMethod { SPAWN("/spawn"), HOME("/home"), DISCONNECT("Выход с сервера");
        public final String label;
        LeaveMethod(String label) { this.label = label; }
    }
    public static boolean enabled = false;
    public static WorkMode workMode = WorkMode.BREWER;
    public static int targetFire = 9, targetStrength = 9, targetSpeed = 9, targetTurtle = 0;
    public static BrewMode modeFire = BrewMode.EXTENDED, modeStrength = BrewMode.STRONG, modeSpeed = BrewMode.STRONG, modeTurtle = BrewMode.EXTENDED;
    public static boolean splash = false;
    public static boolean serverStackMode = false;
    public static int serverStackSize = 16;
    public static boolean autoCleanStands = true;

    public static int bindKey = GLFW.GLFW_KEY_R;
    public static int bindModifier = 0;

    public static boolean autoLeaveEnabled = true;
    public static boolean antiTntEnabled = true;
    public static boolean autoDefense = false;
    public static boolean defendPlayers = true;
    public static int distTopGear = 65;
    public static int distMidGear = 35;
    public static int distNaked = 12;
    public static LeaveAction leaveAction = LeaveAction.SHULKERS;
    public static LeaveMethod leaveMethod = LeaveMethod.SPAWN;
    public static String customLeaveCmd = "/spawn";
    public static String defenderNick = "";
    public static String friendsRaw = "";

    public static BlockPos minePos1 = null, minePos2 = null;
    public static boolean mineDiamond = true, mineDebris = true, mineGold = false, mineIron = false, mineRedstone = false, mineQuartz = false;

    
    public static String anticheatPreset = "GrimAC";
    public static boolean moveFix = true, cameraJitter = true, sprintFix = true;
    public static float rotationSpeed = 9.0F;
    public static int clickDelayTicks = 3;
    public static void cycleAnticheatPreset() {
        if ("GrimAC".equals(anticheatPreset)) { anticheatPreset = "Matrix"; rotationSpeed = 11.0F; clickDelayTicks = 2; }
        else if ("Matrix".equals(anticheatPreset)) { anticheatPreset = "Legit"; rotationSpeed = 6.0F; clickDelayTicks = 5; }
        else { anticheatPreset = "GrimAC"; rotationSpeed = 9.0F; clickDelayTicks = 3; }
        moveFix = cameraJitter = sprintFix = true;
    }

    public static boolean showHud = true, showChunkBorder = true;
    public static int completedCount = 0;
    public static String statusText = "Ожидание запуска";
    public static final Map<BlockPos, PotionType> standRoles = new LinkedHashMap<>();
    public static PotionType currentStandType = PotionType.FIRE_RESISTANCE;

    public static int getMaxStorageStack() { return serverStackMode ? Math.max(1, Math.min(64, serverStackSize)) : 1; }
    public static int getTotalTarget() { return Math.max(1, targetFire + targetStrength + targetSpeed + targetTurtle); }
    public static BrewMode getModeFor(PotionType t) {
        return switch (t) { case FIRE_RESISTANCE -> modeFire; case STRENGTH -> modeStrength; case SPEED -> modeSpeed; case TURTLE -> modeTurtle; };
    }
    public static boolean isFriend(String name) {
        if (friendsRaw == null || friendsRaw.isBlank()) return false;
        for (String f : friendsRaw.split(",")) if (f.trim().equalsIgnoreCase(name)) return true;
        return false;
    }

    public static void assignStands(List<BlockPos> stands) {
        standRoles.clear();
        if (stands.isEmpty()) return;
        int limit = Math.min(10, stands.size()), total = getTotalTarget();
        List<PotionType> pool = new ArrayList<>();
        int f = Math.round((float) targetFire / total * limit), st = Math.round((float) targetStrength / total * limit);
        int sp = Math.round((float) targetSpeed / total * limit), tu = Math.round((float) targetTurtle / total * limit);
        for (int i = 0; i < f && pool.size() < limit; i++) pool.add(PotionType.FIRE_RESISTANCE);
        for (int i = 0; i < st && pool.size() < limit; i++) pool.add(PotionType.STRENGTH);
        for (int i = 0; i < sp && pool.size() < limit; i++) pool.add(PotionType.SPEED);
        for (int i = 0; i < tu && pool.size() < limit; i++) pool.add(PotionType.TURTLE);
        PotionType fb = targetFire > 0 ? PotionType.FIRE_RESISTANCE : targetStrength > 0 ? PotionType.STRENGTH : targetSpeed > 0 ? PotionType.SPEED : PotionType.TURTLE;
        while (pool.size() < limit) pool.add(fb);
        for (int i = 0; i < limit; i++) standRoles.put(stands.get(i), pool.get(i));
        currentStandType = pool.get(0);
    }
}
