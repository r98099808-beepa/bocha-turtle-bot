package com.example.turtlefarmer;

import net.minecraft.core.BlockPos;
import java.util.*;

public class BotConfig {
    public enum PotionType {
        FIRE_RESISTANCE("Огнестойкость"),
        STRENGTH("Зелье силы"),
        SPEED("Зелье скорости"),
        TURTLE("Черепашья мощь");

        public final String label;
        PotionType(String label) { this.label = label; }
    }

    public enum BrewMode {
        NORMAL("Обыч."),
        STRONG("Усил."),
        EXTENDED("Прод."),
        HELMET_ONLY("Шлем");

        public final String label;
        BrewMode(String label) { this.label = label; }
        public BrewMode next(boolean allowHelmet, boolean allowStrong) {
            BrewMode n = values()[(this.ordinal() + 1) % values().length];
            if (n == HELMET_ONLY && !allowHelmet) n = values()[(n.ordinal() + 1) % values().length];
            if (n == STRONG && !allowStrong) n = values()[(n.ordinal() + 1) % values().length];
            return n;
        }
    }

    public static boolean enabled = false;
    public static int targetFire = 9;
    public static int targetStrength = 9;
    public static int targetSpeed = 9;
    public static int targetTurtle = 0;

    public static BrewMode modeFire = BrewMode.EXTENDED;
    public static BrewMode modeStrength = BrewMode.STRONG;
    public static BrewMode modeSpeed = BrewMode.STRONG;
    public static BrewMode modeTurtle = BrewMode.EXTENDED;

    public static boolean splash = false;
    public static boolean showHud = true;
    public static boolean showChunkBorder = true;
    public static int completedCount = 0;
    public static String statusText = "Ожидание запуска";

    public static final Map<BlockPos, PotionType> standRoles = new LinkedHashMap<>();
    public static PotionType currentStandType = PotionType.FIRE_RESISTANCE;

    public static int getTotalTarget() {
        return Math.max(1, targetFire + targetStrength + targetSpeed + targetTurtle);
    }

    public static PotionType getActivePotion() {
        if (!standRoles.isEmpty()) return currentStandType;
        if (completedCount < targetFire) return PotionType.FIRE_RESISTANCE;
        if (completedCount < targetFire + targetStrength) return PotionType.STRENGTH;
        if (completedCount < targetFire + targetStrength + targetSpeed) return PotionType.SPEED;
        return PotionType.TURTLE;
    }

    public static BrewMode getModeFor(PotionType type) {
        return switch (type) {
            case FIRE_RESISTANCE -> modeFire;
            case STRENGTH -> modeStrength;
            case SPEED -> modeSpeed;
            case TURTLE -> modeTurtle;
        };
    }

    public static BrewMode getActiveMode() {
        return getModeFor(getActivePotion());
    }

    public static void assignStands(List<BlockPos> stands) {
        standRoles.clear();
        if (stands.isEmpty()) return;
        int limit = Math.min(10, stands.size());
        List<PotionType> pool = new ArrayList<>();
        int total = getTotalTarget();
        int fCount = Math.round((float) targetFire / total * limit);
        int stCount = Math.round((float) targetStrength / total * limit);
        int spCount = Math.round((float) targetSpeed / total * limit);
        int tCount = Math.round((float) targetTurtle / total * limit);

        for (int i = 0; i < fCount && pool.size() < limit; i++) pool.add(PotionType.FIRE_RESISTANCE);
        for (int i = 0; i < stCount && pool.size() < limit; i++) pool.add(PotionType.STRENGTH);
        for (int i = 0; i < spCount && pool.size() < limit; i++) pool.add(PotionType.SPEED);
        for (int i = 0; i < tCount && pool.size() < limit; i++) pool.add(PotionType.TURTLE);

        PotionType fallback = targetFire > 0 ? PotionType.FIRE_RESISTANCE : targetStrength > 0 ? PotionType.STRENGTH : targetSpeed > 0 ? PotionType.SPEED : PotionType.TURTLE;
        while (pool.size() < limit) pool.add(fallback);

        for (int i = 0; i < limit; i++) {
            standRoles.put(stands.get(i), pool.get(i));
        }
        currentStandType = pool.get(0);
    }

    public static void resetProgress() { completedCount = 0; }
}
