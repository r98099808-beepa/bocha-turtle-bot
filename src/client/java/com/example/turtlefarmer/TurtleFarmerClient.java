package com.example.turtlefarmer;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.*;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Turtle;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.BrewingStandMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.*;
import org.lwjgl.glfw.GLFW;
import java.util.*;

public class TurtleFarmerClient implements ClientModInitializer {
    private static KeyMapping toggleKey, menuKey;
    private static boolean openMenuNextTick = false;
    private enum State { DECIDE, COLLECT_SCUTES, MILK_COW, FEED_TURTLES, WAIT_GROWTH, CRAFT_HELMET, RESTOCK_CHEST, HARVEST_WART, PLANT_WART, HARVEST_CANE, CRAFT_SUGAR, CRAFT_MAGMA, FILL_WATER, BREW_POTIONS, STORE_STORAGE }
    private State state = State.DECIDE;
    private final Set<UUID> fedTurtles = new HashSet<>();
    private final Set<BlockPos> fullStorages = new HashSet<>();
    private final Set<BlockPos> checkedChests = new HashSet<>();
    private final Map<BlockPos, Integer> standReadyTick = new HashMap<>();
    private BlockPos currentStoragePos = null, activeStoragePos = null, currentChestPos = null, targetStandPos = null;
    private int cooldown = 0, waitTimer = 0, tickCounter = 0, totalWaterFilled = 0;
    private AABB chunkBox = null;
    private static final double REACH = 3.0;

    @Override
    public void onInitializeClient() {
        toggleKey = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.turtlefarmer.toggle", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_R, "category.turtlefarmer"));
        menuKey = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.turtlefarmer.menu", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_K, "category.turtlefarmer"));
        ClientTickEvents.END_CLIENT_TICK.register(this::onTick);

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            dispatcher.register(ClientCommandManager.literal("turtle")
                .executes(ctx -> { openMenuNextTick = true; return 1; })
                .then(ClientCommandManager.literal("start").executes(ctx -> { toggleBot(Minecraft.getInstance()); return 1; }))
            );
        });

        HudRenderCallback.EVENT.register((g, delta) -> {
            Minecraft mc = Minecraft.getInstance();
            if (!BotConfig.showHud || mc.player == null || (!BotConfig.enabled && BotConfig.completedCount == 0)) return;
            g.fill(6, 6, 185, 50, 0x88000000);
            g.drawString(mc.font, "§6§lby_roma_brew §7(" + BotConfig.getActivePotion().label + ")", 12, 11, 0xFFFFFF);
            g.drawString(mc.font, "§fСтатус: §b" + BotConfig.statusText, 12, 24, 0xFFFFFF);
            g.drawString(mc.font, "§fПрогресс: §a" + BotConfig.completedCount + " / " + BotConfig.getTotalTarget() + " §8| §eСтойки: " + BotConfig.standRoles.size(), 12, 37, 0xFFFFFF);
        });

        WorldRenderEvents.AFTER_TRANSLUCENT.register(ctx -> {
            if (!BotConfig.enabled || !BotConfig.showChunkBorder || chunkBox == null || ctx.consumers() == null) return;
            PoseStack pose = ctx.matrixStack();
            Vec3 cam = ctx.camera().getPosition();
            pose.pushPose();
            pose.translate(-cam.x, -cam.y, -cam.z);
            LevelRenderer.renderLineBox(pose, ctx.consumers().getBuffer(RenderType.lines()), chunkBox, 0.2F, 1.0F, 0.4F, 0.85F);
            pose.popPose();
        });
    }

    private void toggleBot(Minecraft client) {
        if (client.player == null) return;
        BotConfig.enabled = !BotConfig.enabled;
        totalWaterFilled = 0; fedTurtles.clear(); fullStorages.clear(); checkedChests.clear(); standReadyTick.clear();
        currentStoragePos = null; activeStoragePos = null; currentChestPos = null; targetStandPos = null;
        state = State.DECIDE; BotUtils.stopMove(client);
        if (BotConfig.enabled) {
            ChunkPos cp = client.player.chunkPosition();
            chunkBox = new AABB(cp.getMinBlockX(), client.player.getY() - 8, cp.getMinBlockZ(), cp.getMaxBlockX() + 1, client.player.getY() + 8, cp.getMaxBlockZ() + 1);
            List<BlockPos> stands = BotUtils.findAllBrewingStands(client, client.player, chunkBox);
            BotConfig.assignStands(stands);
            client.player.displayClientMessage(Component.literal("§6[by_roma_brew] §aЗАПУЩЕН (Зельеварок: " + BotConfig.standRoles.size() + ")"), true);
        } else {
            BotConfig.statusText = "Остановлен";
            client.player.displayClientMessage(Component.literal("§6[by_roma_brew] §cОСТАНОВЛЕН"), true);
        }
    }

    private void onTick(Minecraft client) {
        if (client.player == null || client.level == null) return;
        tickCounter++;
        if (openMenuNextTick) { openMenuNextTick = false; client.setScreen(new BotMenuScreen(() -> toggleBot(client))); }
        while (menuKey.consumeClick()) client.setScreen(new BotMenuScreen(() -> toggleBot(client)));
        while (toggleKey.consumeClick()) toggleBot(client);

        if (!BotConfig.enabled || chunkBox == null) return;
        if (BotConfig.completedCount >= BotConfig.getTotalTarget()) {
            BotConfig.enabled = false; BotConfig.statusText = "Заказ выполнен!"; BotUtils.stopMove(client);
            client.player.displayClientMessage(Component.literal("§6[by_roma_brew] §aЗаказ выполнен (" + BotConfig.completedCount + " шт.)!"), false);
            return;
        }
        if (cooldown > 0) { cooldown--; return; }

        LocalPlayer p = client.player;
        switch (state) {
            case DECIDE -> decideNext(client, p);
            case COLLECT_SCUTES -> doCollect(client, p);
            case MILK_COW -> doMilk(client, p);
            case FEED_TURTLES -> doFeed(client, p);
            case WAIT_GROWTH -> doWait(client);
            case CRAFT_HELMET -> doCraft(client, p);
            case RESTOCK_CHEST -> doRestock(client, p);
            case HARVEST_WART -> doHarvestWart(client, p);
            case PLANT_WART -> doPlantWart(client, p);
            case HARVEST_CANE -> doHarvestCane(client, p);
            case CRAFT_SUGAR -> doCraftSugar(client, p);
            case CRAFT_MAGMA -> doCraftMagma(client, p);
            case FILL_WATER -> doFillWater(client, p);
            case BREW_POTIONS -> doBrew(client, p);
            case STORE_STORAGE -> doStoreStorage(client, p);
        }
    }
    private void decideNext(Minecraft client, LocalPlayer p) {
        if (BotUtils.countFinishedPotions(p) >= 6) { state = State.STORE_STORAGE; return; }
        if (BotConfig.standRoles.isEmpty()) BotConfig.assignStands(BotUtils.findAllBrewingStands(client, p, chunkBox));

        BlockPos bestStand = null;
        int earliest = Integer.MAX_VALUE;
        for (BlockPos pos : BotConfig.standRoles.keySet()) {
            int ready = standReadyTick.getOrDefault(pos, 0);
            if (ready < earliest) { earliest = ready; bestStand = pos; }
        }
        if (bestStand == null) { BotConfig.statusText = "Нет зельеварок!"; return; }

        if (earliest > tickCounter) {
            if (BotUtils.countFinishedPotions(p) > 0) { state = State.STORE_STORAGE; return; }
            BotConfig.statusText = "Жду варку (" + ((earliest - tickCounter) / 20 + 1) + "с)";
            return;
        }

        targetStandPos = bestStand;
        BotConfig.currentStandType = BotConfig.standRoles.get(bestStand);
        BotConfig.PotionType active = BotConfig.currentStandType;
        BotConfig.BrewMode activeMode = BotConfig.getModeFor(active);

        if (active == BotConfig.PotionType.TURTLE) {
            if (activeMode == BotConfig.BrewMode.HELMET_ONLY) {
                if (BotUtils.countItem(p, Items.TURTLE_HELMET) > 0) state = State.STORE_STORAGE;
                else if (BotUtils.countItem(p, Items.TURTLE_SCUTE) >= 5) state = State.CRAFT_HELMET;
                else state = State.COLLECT_SCUTES;
                return;
            }
            if (BotUtils.countItem(p, Items.TURTLE_HELMET) == 0) {
                state = BotUtils.countItem(p, Items.TURTLE_SCUTE) >= 5 ? State.CRAFT_HELMET : State.COLLECT_SCUTES;
                return;
            }
        }
        if (active == BotConfig.PotionType.SPEED && BotUtils.countItem(p, Items.SUGAR) < 1 && BotUtils.countItem(p, Items.SUGAR_CANE) > 0) {
            state = State.CRAFT_SUGAR; return;
        }
        if (active == BotConfig.PotionType.FIRE_RESISTANCE && BotUtils.countItem(p, Items.MAGMA_CREAM) < 1 && BotUtils.countItem(p, Items.SLIME_BALL) > 0 && BotUtils.countItem(p, Items.BLAZE_POWDER) >= 2) {
            state = State.CRAFT_MAGMA; return;
        }
        if (!hasAllBrewIngredients(p, active, activeMode)) { state = State.RESTOCK_CHEST; return; }
        if (BotUtils.countWaterBottles(p) < 3) { state = State.FILL_WATER; return; }
        state = State.BREW_POTIONS;
    }

    private boolean hasAllBrewIngredients(LocalPlayer p, BotConfig.PotionType type, BotConfig.BrewMode mode) {
        if (BotUtils.countItem(p, Items.GLASS_BOTTLE) + BotUtils.countWaterBottles(p) < 3) return false;
        if (BotUtils.countItem(p, Items.NETHER_WART) < 1) return false;
        int neededBlaze = (type == BotConfig.PotionType.STRENGTH) ? 2 : 1;
        if (BotUtils.countItem(p, Items.BLAZE_POWDER) < neededBlaze) return false;
        if (type == BotConfig.PotionType.SPEED && BotUtils.countItem(p, Items.SUGAR) < 1) return false;
        if (type == BotConfig.PotionType.FIRE_RESISTANCE && BotUtils.countItem(p, Items.MAGMA_CREAM) < 1) return false;
        if (mode == BotConfig.BrewMode.STRONG && BotUtils.countItem(p, Items.GLOWSTONE_DUST) < 1) return false;
        if (mode == BotConfig.BrewMode.EXTENDED && BotUtils.countItem(p, Items.REDSTONE) < 1) return false;
        if (BotConfig.splash && BotUtils.countItem(p, Items.GUNPOWDER) < 1) return false;
        return true;
    }

    private void doCollect(Minecraft client, LocalPlayer p) {
        BotConfig.statusText = "Сбор щитков";
        if (BotUtils.countItem(p, Items.TURTLE_SCUTE) >= 5 && BotUtils.countItem(p, Items.TURTLE_HELMET) == 0) { BotUtils.stopMove(client); state = State.CRAFT_HELMET; return; }
        List<ItemEntity> scutes = client.level.getEntitiesOfClass(ItemEntity.class, chunkBox, i -> i.getItem().is(Items.TURTLE_SCUTE) && i.isAlive());
        if (!scutes.isEmpty()) {
            ItemEntity nearest = scutes.stream().min(Comparator.comparingDouble(p::distanceToSqr)).orElse(null);
            if (nearest != null) { BotUtils.moveTowards(client, p, nearest.position(), 0.5); return; }
        }
        BotUtils.stopMove(client); state = State.MILK_COW;
    }

    private void doMilk(Minecraft client, LocalPlayer p) {
        BotConfig.statusText = "Дойка коровы";
        if (BotUtils.selectHotbar(p, Items.MILK_BUCKET)) { BotUtils.stopMove(client); state = State.FEED_TURTLES; return; }
        if (!BotUtils.selectHotbar(p, Items.BUCKET)) { BotConfig.statusText = "Нет ведра!"; return; }
        Cow cow = client.level.getEntitiesOfClass(Cow.class, chunkBox, Entity::isAlive).stream().min(Comparator.comparingDouble(p::distanceToSqr)).orElse(null);
        if (cow == null) { BotConfig.statusText = "Нет коровы!"; return; }
        if (p.distanceTo(cow) > REACH) BotUtils.moveTowards(client, p, cow.position(), REACH - 0.5);
        else {
            BotUtils.stopMove(client);
            if (BotUtils.smoothLookAt(p, cow.getEyePosition(), 20.0F)) {
                client.gameMode.interact(p, cow, InteractionHand.MAIN_HAND); p.swing(InteractionHand.MAIN_HAND); cooldown = 8;
            }
        }
    }

    private void doFeed(Minecraft client, LocalPlayer p) {
        BotConfig.statusText = "Кормление черепах";
        List<Turtle> adults = client.level.getEntitiesOfClass(Turtle.class, chunkBox, t -> t.isAlive() && !t.isBaby() && !fedTurtles.contains(t.getUUID()));
        if (adults.isEmpty()) { BotUtils.stopMove(client); totalWaterFilled = 0; fedTurtles.clear(); waitTimer = 200; state = State.WAIT_GROWTH; return; }
        if (!BotUtils.selectHotbar(p, Items.MILK_BUCKET)) { BotUtils.stopMove(client); state = State.MILK_COW; return; }
        Turtle target = adults.stream().min(Comparator.comparingDouble(p::distanceToSqr)).orElse(null);
        if (target != null) {
            if (p.distanceTo(target) > REACH) BotUtils.moveTowards(client, p, target.position(), REACH - 0.5);
            else {
                BotUtils.stopMove(client);
                if (BotUtils.smoothLookAt(p, target.getEyePosition(), 20.0F)) {
                    client.gameMode.attack(p, target); p.swing(InteractionHand.MAIN_HAND); fedTurtles.add(target.getUUID()); cooldown = 10;
                }
            }
        }
    }

    private void doWait(Minecraft client) {
        BotConfig.statusText = "Ожидание роста";
        boolean hasScutes = !client.level.getEntitiesOfClass(ItemEntity.class, chunkBox, i -> i.getItem().is(Items.TURTLE_SCUTE) && i.isAlive()).isEmpty();
        if (hasScutes || waitTimer <= 0) state = State.DECIDE; else waitTimer--;
    }

    private void doCraft(Minecraft client, LocalPlayer p) {
        BotConfig.statusText = "Крафт шлема";
        if (client.screen instanceof CraftingScreen screen) {
            for (int gs : new int[]{1, 2, 3, 4, 6}) {
                if (!screen.getMenu().getSlot(gs).hasItem()) {
                    for (int i = 10; i < 46; i++) {
                        if (screen.getMenu().getSlot(i).getItem().is(Items.TURTLE_SCUTE)) {
                            client.gameMode.handleInventoryMouseClick(screen.getMenu().containerId, i, 0, ClickType.PICKUP, p);
                            client.gameMode.handleInventoryMouseClick(screen.getMenu().containerId, gs, 1, ClickType.PICKUP, p);
                            client.gameMode.handleInventoryMouseClick(screen.getMenu().containerId, i, 0, ClickType.PICKUP, p);
                            cooldown = 3; return;
                        }
                    }
                }
            }
            if (screen.getMenu().getSlot(0).getItem().is(Items.TURTLE_HELMET)) {
                client.gameMode.handleInventoryMouseClick(screen.getMenu().containerId, 0, 0, ClickType.QUICK_MOVE, p);
                p.closeContainer(); cooldown = 5; state = State.DECIDE;
            }
            return;
        }
        BlockPos table = BotUtils.findCraftingTable(client, p, chunkBox);
        if (table == null) { BotConfig.statusText = "Нет верстака!"; return; }
        openBlock(client, p, table);
    }

    private void doRestock(Minecraft client, LocalPlayer p) {
        BotConfig.statusText = "Беру ресурсы";
        if (client.screen instanceof ContainerScreen screen) {
            int chestSlots = screen.getMenu().getRowCount() * 9;
            Item needed = getNextNeededItem(p, BotConfig.currentStandType, BotConfig.getModeFor(BotConfig.currentStandType));
            if (needed == null) { checkedChests.clear(); p.closeContainer(); cooldown = 5; state = State.DECIDE; return; }
            for (int i = 0; i < chestSlots; i++) {
                ItemStack st = screen.getMenu().getSlot(i).getItem();
                if (st.is(needed) || (needed == Items.GLASS_BOTTLE && BotUtils.isWaterBottle(st))) {
                    client.gameMode.handleInventoryMouseClick(screen.getMenu().containerId, i, 0, ClickType.QUICK_MOVE, p);
                    cooldown = 4; return;
                }
            }
            if (needed == Items.SUGAR) {
                if (BotUtils.countItem(p, Items.SUGAR_CANE) > 0) {
                    p.closeContainer(); cooldown = 4; state = State.CRAFT_SUGAR; return;
                }
                for (int i = 0; i < chestSlots; i++) {
                    if (screen.getMenu().getSlot(i).getItem().is(Items.SUGAR_CANE)) {
                        client.gameMode.handleInventoryMouseClick(screen.getMenu().containerId, i, 0, ClickType.QUICK_MOVE, p);
                        cooldown = 4; return;
                    }
                }
            }
            if (needed == Items.MAGMA_CREAM) {
                if (BotUtils.countItem(p, Items.SLIME_BALL) > 0 && BotUtils.countItem(p, Items.BLAZE_POWDER) >= 2) {
                    p.closeContainer(); cooldown = 4; state = State.CRAFT_MAGMA; return;
                }
                for (int i = 0; i < chestSlots; i++) {
                    ItemStack st = screen.getMenu().getSlot(i).getItem();
                    if ((st.is(Items.SLIME_BALL) && BotUtils.countItem(p, Items.SLIME_BALL) < 1) || (st.is(Items.BLAZE_POWDER) && BotUtils.countItem(p, Items.BLAZE_POWDER) < 2)) {
                        client.gameMode.handleInventoryMouseClick(screen.getMenu().containerId, i, 0, ClickType.QUICK_MOVE, p);
                        cooldown = 4; return;
                    }
                }
            }
if (currentChestPos != null) { checkedChests.add(currentChestPos); p.closeContainer(); cooldown = 4; return; }
BotConfig.statusText = "Мало ресурсов в сундуке!"; return;
}
currentChestPos = BotUtils.findChest(client, p, chunkBox, checkedChests);
if (currentChestPos == null) {
checkedChests.clear();
Item needed = getNextNeededItem(p, BotConfig.currentStandType, BotConfig.getModeFor(BotConfig.currentStandType));
if (needed == Items.NETHER_WART) { state = State.HARVEST_WART; return; }
if (needed == Items.SUGAR) { state = BotUtils.countItem(p, Items.SUGAR_CANE) > 0 ? State.CRAFT_SUGAR : State.HARVEST_CANE; return; }
BotConfig.statusText = "Нет ресурсов в сундуках!"; return;
}
openBlock(client, p, currentChestPos);
}
    private Item getNextNeededItem(LocalPlayer p, BotConfig.PotionType type, BotConfig.BrewMode mode) {
        if (BotUtils.countItem(p, Items.GLASS_BOTTLE) + BotUtils.countWaterBottles(p) < 3) return Items.GLASS_BOTTLE;
        if (BotUtils.countItem(p, Items.NETHER_WART) < 1) return Items.NETHER_WART;
        int neededBlaze = (type == BotConfig.PotionType.STRENGTH) ? 2 : 1;
        if (BotUtils.countItem(p, Items.BLAZE_POWDER) < neededBlaze) return Items.BLAZE_POWDER;
        if (type == BotConfig.PotionType.SPEED && BotUtils.countItem(p, Items.SUGAR) < 1) return Items.SUGAR;
        if (type == BotConfig.PotionType.FIRE_RESISTANCE && BotUtils.countItem(p, Items.MAGMA_CREAM) < 1) return Items.MAGMA_CREAM;
        if (mode == BotConfig.BrewMode.STRONG && BotUtils.countItem(p, Items.GLOWSTONE_DUST) < 1) return Items.GLOWSTONE_DUST;
        if (mode == BotConfig.BrewMode.EXTENDED && BotUtils.countItem(p, Items.REDSTONE) < 1) return Items.REDSTONE;
        if (BotConfig.splash && BotUtils.countItem(p, Items.GUNPOWDER) < 1) return Items.GUNPOWDER;
        return null;
    }

    private void doHarvestWart(Minecraft client, LocalPlayer p) {
        BotConfig.statusText = "Сбор нароста";
        List<ItemEntity> drops = client.level.getEntitiesOfClass(ItemEntity.class, chunkBox, i -> i.getItem().is(Items.NETHER_WART) && i.isAlive());
        if (!drops.isEmpty()) {
            ItemEntity nearest = drops.stream().min(Comparator.comparingDouble(p::distanceToSqr)).orElse(null);
            if (nearest != null) { BotUtils.moveTowards(client, p, nearest.position(), 0.5); return; }
        }
        BlockPos wart = BotUtils.findMatureWart(client, p, chunkBox);
        if (wart == null) {
            BotUtils.stopMove(client);
            if (BotUtils.countItem(p, Items.NETHER_WART) >= 2) state = State.PLANT_WART;
            else if (BotUtils.countItem(p, Items.NETHER_WART) == 1) state = State.DECIDE;
            else BotConfig.statusText = "Жду рост нароста...";
            return;
        }
        Vec3 center = Vec3.atCenterOf(wart);
        if (p.getEyePosition().distanceTo(center) > REACH) BotUtils.moveTowards(client, p, center, REACH - 0.6);
        else {
            BotUtils.stopMove(client);
            if (BotUtils.smoothLookAt(p, center, 22.0F)) {
                client.gameMode.startDestroyBlock(wart, Direction.UP);
                p.swing(InteractionHand.MAIN_HAND); cooldown = 4;
            }
        }
    }

    private void doPlantWart(Minecraft client, LocalPlayer p) {
        BotConfig.statusText = "Посадка нароста";
        if (BotUtils.countItem(p, Items.NETHER_WART) <= 1) { BotUtils.stopMove(client); state = State.DECIDE; return; }
        BlockPos sand = BotUtils.findEmptySoulSand(client, p, chunkBox);
        if (sand == null) { BotUtils.stopMove(client); state = State.DECIDE; return; }
        Vec3 top = Vec3.atCenterOf(sand).add(0, 0.5, 0);
        if (p.position().distanceTo(top) > REACH) BotUtils.moveTowards(client, p, top, REACH - 0.5);
        else {
            BotUtils.stopMove(client);
            if (BotUtils.selectHotbar(p, Items.NETHER_WART) && BotUtils.smoothLookAt(p, top, 22.0F)) {
                client.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(top, Direction.UP, sand, false));
                p.swing(InteractionHand.MAIN_HAND); cooldown = 4;
            }
        }
    }

    private void doHarvestCane(Minecraft client, LocalPlayer p) {
        BotConfig.statusText = "Добыча тростника";
        if (BotUtils.countItem(p, Items.SUGAR_CANE) >= 3) { BotUtils.stopMove(client); state = State.CRAFT_SUGAR; return; }
        List<ItemEntity> drops = client.level.getEntitiesOfClass(ItemEntity.class, chunkBox, i -> i.getItem().is(Items.SUGAR_CANE) && i.isAlive());
        if (!drops.isEmpty()) {
            ItemEntity nearest = drops.stream().min(Comparator.comparingDouble(p::distanceToSqr)).orElse(null);
            if (nearest != null) { BotUtils.moveTowards(client, p, nearest.position(), 0.5); return; }
        }
        BlockPos cane = BotUtils.findSugarCane(client, p, chunkBox);
        if (cane == null) {
            BotUtils.stopMove(client);
            if (BotUtils.countItem(p, Items.SUGAR_CANE) > 0) state = State.CRAFT_SUGAR;
            else BotConfig.statusText = "Жду рост тростника...";
            return;
        }
        Vec3 center = Vec3.atCenterOf(cane);
        if (p.getEyePosition().distanceTo(center) > REACH) BotUtils.moveTowards(client, p, center, REACH - 0.6);
        else {
            BotUtils.stopMove(client);
            if (BotUtils.smoothLookAt(p, center, 22.0F)) {
                client.gameMode.startDestroyBlock(cane, Direction.UP);
                p.swing(InteractionHand.MAIN_HAND); cooldown = 4;
            }
        }
    }

    private void doCraftSugar(Minecraft client, LocalPlayer p) {
        BotConfig.statusText = "Крафт сахара";
        if (BotUtils.countItem(p, Items.SUGAR_CANE) == 0 || BotUtils.countItem(p, Items.SUGAR) >= 8) {
            if (client.screen instanceof InventoryScreen) p.closeContainer();
            cooldown = 3; state = State.DECIDE; return;
        }
        if (!(client.screen instanceof InventoryScreen)) { client.setScreen(new InventoryScreen(p)); cooldown = 3; return; }
        var menu = p.inventoryMenu;
        for (int i = 9; i < 45; i++) {
            if (menu.getSlot(i).getItem().is(Items.SUGAR_CANE)) {
                client.gameMode.handleInventoryMouseClick(menu.containerId, i, 0, ClickType.PICKUP, p);
                client.gameMode.handleInventoryMouseClick(menu.containerId, 1, 0, ClickType.PICKUP, p);
                client.gameMode.handleInventoryMouseClick(menu.containerId, 0, 0, ClickType.QUICK_MOVE, p);
                cooldown = 3; return;
            }
        }
    }

    private void doCraftMagma(Minecraft client, LocalPlayer p) {
        BotConfig.statusText = "Крафт сгустка магмы";
        if (BotUtils.countItem(p, Items.MAGMA_CREAM) >= 1 || BotUtils.countItem(p, Items.SLIME_BALL) == 0 || BotUtils.countItem(p, Items.BLAZE_POWDER) < 2) {
            if (client.screen instanceof InventoryScreen) p.closeContainer();
            cooldown = 3; state = State.DECIDE; return;
        }
        if (!(client.screen instanceof InventoryScreen)) { client.setScreen(new InventoryScreen(p)); cooldown = 3; return; }
        var menu = p.inventoryMenu;
        if (!menu.getSlot(1).hasItem()) {
            for (int i = 9; i < 45; i++) {
                if (menu.getSlot(i).getItem().is(Items.SLIME_BALL)) {
                    client.gameMode.handleInventoryMouseClick(menu.containerId, i, 0, ClickType.PICKUP, p);
                    client.gameMode.handleInventoryMouseClick(menu.containerId, 1, 1, ClickType.PICKUP, p);
                    client.gameMode.handleInventoryMouseClick(menu.containerId, i, 0, ClickType.PICKUP, p);
                    cooldown = 3; return;
                }
            }
        }
        if (!menu.getSlot(2).hasItem()) {
            for (int i = 9; i < 45; i++) {
                if (menu.getSlot(i).getItem().is(Items.BLAZE_POWDER)) {
                    client.gameMode.handleInventoryMouseClick(menu.containerId, i, 0, ClickType.PICKUP, p);
                    client.gameMode.handleInventoryMouseClick(menu.containerId, 2, 1, ClickType.PICKUP, p);
                    client.gameMode.handleInventoryMouseClick(menu.containerId, i, 0, ClickType.PICKUP, p);
                    cooldown = 3; return;
                }
            }
        }
        if (menu.getSlot(0).getItem().is(Items.MAGMA_CREAM)) {
            client.gameMode.handleInventoryMouseClick(menu.containerId, 0, 0, ClickType.QUICK_MOVE, p);
            cooldown = 3;
        }
    }
    private void doFillWater(Minecraft client, LocalPlayer p) {
        BotConfig.statusText = "Набираю воду";
        int remW = Math.max(0, BotConfig.getTotalTarget() - totalWaterFilled);
        int reqW = Math.min(3, remW);
        if (BotUtils.countWaterBottles(p) >= Math.max(1, reqW) || BotUtils.countItem(p, Items.GLASS_BOTTLE) == 0) { BotUtils.stopMove(client); state = State.DECIDE; return; }
        BlockPos water = BotUtils.findWater(client, p, chunkBox);
        if (water == null) { BotUtils.stopMove(client); BotConfig.statusText = "Нет воды/котла!"; return; }
        Vec3 target = Vec3.atBottomCenterOf(water).add(0, 0.75, 0);
        if (p.getEyePosition().distanceTo(target) > 3.0) BotUtils.moveTowards(client, p, target, 2.0);
        else {
            BotUtils.stopMove(client);
            BotUtils.smoothLookAt(p, target, 6.0F);
            double dx = target.x - p.getX(), dy = target.y - p.getEyeY(), dz = target.z - p.getZ(), xz = Math.sqrt(dx * dx + dz * dz);
            float yawDiff = Math.abs(net.minecraft.util.Mth.wrapDegrees(((float)(net.minecraft.util.Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0F) - p.getYRot()));
            float pitchDiff = Math.abs(net.minecraft.util.Mth.wrapDegrees(((float)(-(net.minecraft.util.Mth.atan2(dy, xz) * (180.0 / Math.PI)))) - p.getXRot()));
            if (yawDiff < 3.0F && pitchDiff < 3.0F && BotUtils.selectHotbar(p, Items.GLASS_BOTTLE)) {
                if (client.level.getBlockState(water).is(net.minecraft.world.level.block.Blocks.WATER_CAULDRON)) {
                    client.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(target, Direction.UP, water, false));
                } else {
                    client.gameMode.useItem(p, InteractionHand.MAIN_HAND);
                }
                p.swing(InteractionHand.MAIN_HAND);
                cooldown = 6;
            }
        }
    }

    private void doBrew(Minecraft client, LocalPlayer p) {
        BotConfig.PotionType type = BotConfig.currentStandType;
        BotConfig.BrewMode mode = BotConfig.getModeFor(type);
        BotConfig.statusText = "Варка: " + type.label;

        if (client.screen instanceof BrewingStandScreen screen) {
            BrewingStandMenu menu = screen.getMenu();
            if (menu.getFuel() <= 0) {
                if (moveOne(client, p, menu, Items.BLAZE_POWDER, 4, false)) return;
                p.closeContainer(); cooldown = 5; state = State.RESTOCK_CHEST; return;
            }
            if (menu.getBrewingTicks() > 0) {
                if (targetStandPos != null) standReadyTick.put(targetStandPos, tickCounter + menu.getBrewingTicks() + 10);
                p.closeContainer(); cooldown = 5; state = State.DECIDE; return;
            }

            int bottleCount = 0;
            boolean allDone = true;
            for (int s = 0; s < 3; s++) {
                ItemStack st = menu.getSlot(s).getItem();
                if (!st.isEmpty()) {
                    bottleCount++;
                    if (!BotUtils.isBrewCompleteFor(st, type)) allDone = false;
                }
            }
            if (bottleCount > 0 && allDone) {
                for (int s = 0; s < 3; s++) {
                    if (menu.getSlot(s).hasItem()) {
                        client.gameMode.handleInventoryMouseClick(menu.containerId, s, 0, ClickType.QUICK_MOVE, p);
                        cooldown = 3; return;
                    }
                }
            }
            if (bottleCount < 3 && BotUtils.countWaterBottles(p) > 0) {
                if (bottleCount == 0 && BotUtils.countWaterBottles(p) == 0) {
                    p.closeContainer(); cooldown = 5; state = State.DECIDE; return;
                }
                for (int s = 0; s < 3; s++) {
                    if (!menu.getSlot(s).hasItem() && moveOne(client, p, menu, null, s, true)) { totalWaterFilled++; return; }
                }
            }
            if (!menu.getSlot(3).hasItem() && bottleCount > 0) {
                Item nextIng = null;
                for (int s = 0; s < 3; s++) {
                    if (menu.getSlot(s).hasItem()) { nextIng = getNextBrewIng(menu.getSlot(s).getItem(), type, mode); break; }
                }
                if (nextIng != null && !moveOne(client, p, menu, nextIng, 3, false)) {
                    p.closeContainer(); cooldown = 5; state = State.RESTOCK_CHEST; return;
                }
            }
            cooldown = 5; return;
        }
        if (targetStandPos == null) { state = State.DECIDE; return; }
        openBlock(client, p, targetStandPos);
    }

    private Item getNextBrewIng(ItemStack b, BotConfig.PotionType type, BotConfig.BrewMode mode) {
        if (BotUtils.isWaterBottle(b)) return Items.NETHER_WART;
        if (!BotUtils.isPotionOfType(b, type)) {
            return switch (type) {
                case TURTLE -> Items.TURTLE_HELMET;
                case SPEED -> Items.SUGAR;
                case STRENGTH -> Items.BLAZE_POWDER;
                case FIRE_RESISTANCE -> Items.MAGMA_CREAM;
            };
        }
        var pc = b.get(net.minecraft.core.component.DataComponents.POTION_CONTENTS);
        boolean isStrong = pc != null && (pc.is(net.minecraft.world.item.alchemy.Potions.STRONG_TURTLE_MASTER) || pc.is(net.minecraft.world.item.alchemy.Potions.STRONG_SWIFTNESS) || pc.is(net.minecraft.world.item.alchemy.Potions.STRONG_STRENGTH));
        boolean isLong = pc != null && (pc.is(net.minecraft.world.item.alchemy.Potions.LONG_TURTLE_MASTER) || pc.is(net.minecraft.world.item.alchemy.Potions.LONG_SWIFTNESS) || pc.is(net.minecraft.world.item.alchemy.Potions.LONG_STRENGTH) || pc.is(net.minecraft.world.item.alchemy.Potions.LONG_FIRE_RESISTANCE));
        if (mode == BotConfig.BrewMode.STRONG && !isStrong) return Items.GLOWSTONE_DUST;
        if (mode == BotConfig.BrewMode.EXTENDED && !isLong) return Items.REDSTONE;
        if (BotConfig.splash && b.is(Items.POTION)) return Items.GUNPOWDER;
        return null;
    }

    private boolean moveOne(Minecraft client, LocalPlayer p, BrewingStandMenu menu, Item item, int slot, boolean water) {
        for (int i = 5; i < menu.slots.size(); i++) {
            ItemStack st = menu.getSlot(i).getItem();
            if (water ? BotUtils.isWaterBottle(st) : st.is(item)) {
                client.gameMode.handleInventoryMouseClick(menu.containerId, i, 0, ClickType.PICKUP, p);
                client.gameMode.handleInventoryMouseClick(menu.containerId, slot, 1, ClickType.PICKUP, p);
                client.gameMode.handleInventoryMouseClick(menu.containerId, i, 0, ClickType.PICKUP, p);
                cooldown = 4; return true;
            }
        }
        return false;
    }

    private void doStoreStorage(Minecraft client, LocalPlayer p) {
        BotConfig.statusText = "Складываю в bocha/шалкер";
        if (client.screen instanceof ShulkerBoxScreen || client.screen instanceof ContainerScreen) {
            var menu = client.player.containerMenu;
            boolean hasFreeSpace = false;
            for (int i = 0; i < 27; i++) if (!menu.getSlot(i).hasItem()) { hasFreeSpace = true; break; }
            if (!hasFreeSpace && currentStoragePos != null) {
                fullStorages.add(currentStoragePos);
                activeStoragePos = null;
                p.closeContainer(); cooldown = 5; return;
            }
            for (int i = 27; i < menu.slots.size(); i++) {
                ItemStack st = menu.getSlot(i).getItem();
                if (st.is(Items.TURTLE_HELMET) || BotUtils.isAnyFinishedPotion(st)) {
                    int count = st.getCount();
                    client.gameMode.handleInventoryMouseClick(menu.containerId, i, 0, ClickType.QUICK_MOVE, p);
                    BotConfig.completedCount += count; cooldown = 4; return;
                }
            }
            p.closeContainer(); cooldown = 5; state = State.DECIDE; return;
        }
        if (activeStoragePos != null && !fullStorages.contains(activeStoragePos)) currentStoragePos = activeStoragePos;
        else {
            currentStoragePos = BotUtils.findAvailableStorage(client, p, chunkBox, fullStorages);
            activeStoragePos = currentStoragePos;
        }
        if (currentStoragePos == null) { BotConfig.statusText = "Все bocha/шалкеры заполнены!"; return; }
        openBlock(client, p, currentStoragePos);
    }

    private void openBlock(Minecraft client, LocalPlayer p, BlockPos pos) {
        Vec3 center = Vec3.atCenterOf(pos);
        if (p.getEyePosition().distanceTo(center) > REACH) BotUtils.moveTowards(client, p, center, REACH - 0.6);
        else {
            BotUtils.stopMove(client);
            if (BotUtils.smoothLookAt(p, center, 20.0F)) {
                client.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(center, Direction.getNearest(p.getX() - center.x, p.getEyeY() - center.y, p.getZ() - center.z), pos, false));
                p.swing(InteractionHand.MAIN_HAND); cooldown = 10;
            }
        }
    }
}
