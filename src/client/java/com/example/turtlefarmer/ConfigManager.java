package com.example.turtlefarmer;

import com.google.gson.*;
import net.fabricmc.loader.api.FabricLoader;
import java.nio.file.*;
import java.util.*;

public class ConfigManager {
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("by_roma_brew.json");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    public static final Map<String, JsonObject> PROFILES = new LinkedHashMap<>();

    public static void init() {
        try {
            if (!Files.exists(FILE)) { saveProfile("По умолчанию"); return; }
            JsonObject root = JsonParser.parseString(Files.readString(FILE)).getAsJsonObject();
            if (root.has("bindKey")) BotConfig.bindKey = root.get("bindKey").getAsInt();
            if (root.has("bindModifier")) BotConfig.bindModifier = root.get("bindModifier").getAsInt();
            if (root.has("defenderNick")) BotConfig.defenderNick = root.get("defenderNick").getAsString();
            if (root.has("friendsRaw")) BotConfig.friendsRaw = root.get("friendsRaw").getAsString();
            if (root.has("profiles")) {
                PROFILES.clear();
                JsonObject profs = root.getAsJsonObject("profiles");
                for (String k : profs.keySet()) PROFILES.put(k, profs.getAsJsonObject(k));
            }
        } catch (Exception ignored) {}
    }

    public static void saveProfile(String name) {
        if (name == null || name.isBlank()) name = "Профиль_" + (PROFILES.size() + 1);
        JsonObject p = new JsonObject();
        p.addProperty("targetFire", BotConfig.targetFire);
        p.addProperty("targetStrength", BotConfig.targetStrength);
        p.addProperty("targetSpeed", BotConfig.targetSpeed);
        p.addProperty("targetTurtle", BotConfig.targetTurtle);
        p.addProperty("modeFire", BotConfig.modeFire.name());
        p.addProperty("modeStrength", BotConfig.modeStrength.name());
        p.addProperty("modeSpeed", BotConfig.modeSpeed.name());
        p.addProperty("modeTurtle", BotConfig.modeTurtle.name());
        p.addProperty("splash", BotConfig.splash);
        p.addProperty("serverStackMode", BotConfig.serverStackMode);
        p.addProperty("serverStackSize", BotConfig.serverStackSize);
        p.addProperty("autoLeaveEnabled", BotConfig.autoLeaveEnabled);
        p.addProperty("antiTntEnabled", BotConfig.antiTntEnabled);
        p.addProperty("distTopGear", BotConfig.distTopGear);
        p.addProperty("distMidGear", BotConfig.distMidGear);
        p.addProperty("distNaked", BotConfig.distNaked);
        p.addProperty("leaveAction", BotConfig.leaveAction.name());
        p.addProperty("leaveMethod", BotConfig.leaveMethod.name());
        PROFILES.put(name.trim(), p);
        writeDisk();
    }
    public static void loadProfile(String name) {
        JsonObject p = PROFILES.get(name);
        if (p == null) return;
        BotConfig.targetFire = p.get("targetFire").getAsInt();
        BotConfig.targetStrength = p.get("targetStrength").getAsInt();
        BotConfig.targetSpeed = p.get("targetSpeed").getAsInt();
        BotConfig.targetTurtle = p.get("targetTurtle").getAsInt();
        BotConfig.modeFire = BotConfig.BrewMode.valueOf(p.get("modeFire").getAsString());
        BotConfig.modeStrength = BotConfig.BrewMode.valueOf(p.get("modeStrength").getAsString());
        BotConfig.modeSpeed = BotConfig.BrewMode.valueOf(p.get("modeSpeed").getAsString());
        BotConfig.modeTurtle = BotConfig.BrewMode.valueOf(p.get("modeTurtle").getAsString());
        BotConfig.splash = p.get("splash").getAsBoolean();
        BotConfig.serverStackMode = p.get("serverStackMode").getAsBoolean();
        BotConfig.serverStackSize = p.get("serverStackSize").getAsInt();
        BotConfig.autoLeaveEnabled = p.get("autoLeaveEnabled").getAsBoolean();
        BotConfig.antiTntEnabled = p.get("antiTntEnabled").getAsBoolean();
        BotConfig.distTopGear = p.get("distTopGear").getAsInt();
        BotConfig.distMidGear = p.get("distMidGear").getAsInt();
        BotConfig.distNaked = p.get("distNaked").getAsInt();
        BotConfig.leaveAction = BotConfig.LeaveAction.valueOf(p.get("leaveAction").getAsString());
        BotConfig.leaveMethod = BotConfig.LeaveMethod.valueOf(p.get("leaveMethod").getAsString());
    }

    public static void deleteProfile(String name) {
        PROFILES.remove(name);
        writeDisk();
    }

    public static void writeDisk() {
        try {
            JsonObject root = new JsonObject();
            root.addProperty("bindKey", BotConfig.bindKey);
            root.addProperty("bindModifier", BotConfig.bindModifier);
            root.addProperty("defenderNick", BotConfig.defenderNick);
            root.addProperty("friendsRaw", BotConfig.friendsRaw);
            root.addProperty("autoDefense", BotConfig.autoDefense);
            root.addProperty("defendPlayers", BotConfig.defendPlayers);
            JsonObject profs = new JsonObject();
            for (var e : PROFILES.entrySet()) profs.add(e.getKey(), e.getValue());
            root.add("profiles", profs);
            Files.writeString(FILE, GSON.toJson(root));
        } catch (Exception ignored) {}
    }
}
