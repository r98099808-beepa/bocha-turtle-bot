package com.example.turtlefarmer;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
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
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.inventory.BrewingStandMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.*;
import org.lwjgl.glfw.GLFW;
import java.util.*;

public class TurtleFarmerClient implements ClientModInitializer {
    private enum State { DECIDE, CLEAN_STAND, DUMP_MUSOR, FARM_BLAZE, CRAFT_POWDER, COLLECT_SCUTES, MILK_COW, FEED_TURTLES, WAIT_GROWTH, CRAFT_HELMET, RESTOCK_CHEST, HARVEST_WART, PLANT_WART, HARVEST_CANE, CRAFT_SUGAR, CRAFT_MAGMA, FILL_WATER, BREW_POTIONS, STORE_STORAGE }
    private State state = State.DECIDE;
    private final Set<UUID> fedTurtles = new HashSet<>();
    private final Set<BlockPos> fullStorages = new HashSet<>(), checkedChests = new HashSet<>(), cleanedStands = new HashSet<>();
    private final Map<BlockPos, Integer> standReadyTick = new HashMap<>();
    private BlockPos currentStoragePos = null, activeStoragePos = null, currentChestPos = null, targetStandPos = null;
    private int cooldown = 0, waitTimer = 0, tickCounter = 0, totalWaterFilled = 0, bindHoldTicks = 0;
    private boolean bindHandled = false;
    private AABB chunkBox = null;
    private static final Random RNG = new Random();

    @Override
    public void onInitializeClient() {
        ConfigManager.init();
        ClientTickEvents.END_CLIENT_TICK.register(this::onTick);

        HudRenderCallback.EVENT.register((g, delta) -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null) return;
            // Индикатор удержания клавиши 3 секунды (60 тиков) для открытия меню
            if (bindHoldTicks > 0 && !bindHandled) {
                int barW = Math.min(120, bindHoldTicks * 2);
                g.fill(mc.getWindow().getGuiScaledWidth() / 2 - 60, mc.getWindow().getGuiScaledHeight() / 2 + 16, mc.getWindow().getGuiScaledWidth() / 2 + 60, mc.getWindow().getGuiScaledHeight() / 2 + 22, 0xAA000000);
                g.fill(mc.getWindow().getGuiScaledWidth() / 2 - 60, mc.getWindow().getGuiScaledHeight() / 2 + 16, mc.getWindow().getGuiScaledWidth() / 2 - 60 + barW, mc.getWindow().getGuiScaledHeight() / 2 + 22, 0xFF00FF66);
            }
            if (!BotConfig.showHud || (!BotConfig.enabled && BotConfig.completedCount == 0)) return;
            g.fill(6, 6, 195, 50, 0x88000000);
            g.drawString(mc.font, "§6§lby_roma_brew 5.0 §7(" + BotConfig.workMode.label + ")", 12, 11, 0xFFFFFF);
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
    private boolean isBindPressed(Minecraft mc) {
        long win = mc.getWindow().getWindow();
        if (!InputConstants.isKeyDown(win, BotConfig.bindKey)) return false;
        if (BotConfig.bindModifier == GLFW.GLFW_MOD_CONTROL) return InputConstants.isKeyDown(win, GLFW.GLFW_KEY_LEFT_CONTROL) || InputConstants.isKeyDown(win, GLFW.GLFW_KEY_RIGHT_CONTROL);
        if (BotConfig.bindModifier == GLFW.GLFW_MOD_ALT) return InputConstants.isKeyDown(win, GLFW.GLFW_KEY_LEFT_ALT) || InputConstants.isKeyDown(win, GLFW.GLFW_KEY_RIGHT_ALT);
        if (BotConfig.bindModifier == GLFW.GLFW_MOD_SHIFT) return InputConstants.isKeyDown(win, GLFW.GLFW_KEY_LEFT_SHIFT) || InputConstants.isKeyDown(win, GLFW.GLFW_KEY_RIGHT_SHIFT);
        return true;
    }

    private void toggleBot(Minecraft client) {
        if (client.player == null) return;
        BotConfig.enabled = !BotConfig.enabled;
        fedTurtles.clear(); fullStorages.clear(); checkedChests.clear(); cleanedStands.clear(); standReadyTick.clear();
        currentStoragePos = null; activeStoragePos = null; currentChestPos = null; targetStandPos = null;
        totalWaterFilled = 0; state = State.DECIDE; BotUtils.stopMove(client); Pathfinder3D.clear(); SecurityManager.reset(); MinerController.reset();
        if (BotConfig.enabled) {
            ChunkPos cp = client.player.chunkPosition();
            // Расширяем рабочую зону на ±20 блоков по высоте для 2-этажных баз
            chunkBox = new AABB(cp.getMinBlockX(), client.player.getY() - 20, cp.getMinBlockZ(), cp.getMaxBlockX() + 1, client.player.getY() + 20, cp.getMaxBlockZ() + 1);
            List<BlockPos> stands = BotUtils.findAllBrewingStands(client, client.player, chunkBox);
            BotConfig.assignStands(stands);
            client.player.displayClientMessage(Component.literal("§6[by_roma_brew 5.0] §aЗАПУЩЕН (" + BotConfig.workMode.label + ")"), true);
        } else {
            BotConfig.statusText = "Остановлен";
            client.player.displayClientMessage(Component.literal("§6[by_roma_brew 5.0] §cОСТАНОВЛЕН"), true);
        }
    }

    private void onTick(Minecraft client) {
        if (client.player == null || client.level == null) return;
        tickCounter++;

        // Умный бинд: короткое нажатие = Старт/Стоп, удержание 3 сек (60 тиков) = Меню
        if (client.screen == null) {
            if (isBindPressed(client)) {
                bindHoldTicks++;
                if (bindHoldTicks >= 60 && !bindHandled) {
                    bindHandled = true;
                    client.setScreen(new BotMenuScreen(() -> toggleBot(client)));
                }
            } else {
                if (bindHoldTicks > 0 && !bindHandled) toggleBot(client);
                bindHoldTicks = 0;
                bindHandled = false;
            }
        }

        if (!BotConfig.enabled || chunkBox == null) return;
        if (SecurityManager.tickSecurity(client, client.player, chunkBox)) return;

        if (BotConfig.workMode != BotConfig.WorkMode.BREWER) {
            MinerController.tickMiner(client, client.player, chunkBox);
            return;
        }

        if (BotConfig.completedCount >= BotConfig.getTotalTarget() && BotUtils.countFinishedPotions(client.player) == 0 && BotUtils.countItem(client.player, Items.TURTLE_HELMET) == 0) {
            BotConfig.enabled = false; BotConfig.statusText = "Заказ выполнен!"; BotUtils.stopMove(client);
            client.player.displayClientMessage(Component.literal("§6[by_roma_brew 5.0] §aЗаказ выполнен (" + BotConfig.completedCount + " шт.)!"), false);
            return;
        }
        if (cooldown > 0) { cooldown--; return; }

        LocalPlayer p = client.player;
        switch (state) {
            case DECIDE -> decideNext(client, p);
            case CLEAN_STAND -> doCleanStand(client, p);
            case DUMP_MUSOR -> doDumpMusor(client, p);
            case FARM_BLAZE -> doFarmBlaze(client, p);
            case CRAFT_POWDER -> doCraftPowder(client, p);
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
    private int humanDelay(int base) { return Math.max(base, BotConfig.clickDelayTicks) + RNG.nextInt(3) + (RNG.nextInt(10) == 0 ? 3 : 0); }

    private void decideNext(Minecraft client, LocalPlayer p) {
        if (BotUtils.countFinishedPotions(p) >= 3 || (BotConfig.completedCount + BotUtils.countFinishedPotions(p) >= BotConfig.getTotalTarget() && BotUtils.countFinishedPotions(p) > 0)) {
            state = State.STORE_STORAGE; return;
        }
        if (BotConfig.standRoles.isEmpty()) BotConfig.assignStands(BotUtils.findAllBrewingStands(client, p, chunkBox));

        if (BotConfig.autoCleanStands) {
            for (BlockPos pos : BotConfig.standRoles.keySet()) {
                if (!cleanedStands.contains(pos)) {
                    targetStandPos = pos;
                    state = State.CLEAN_STAND;
                    return;
                }
            }
        }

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
        if (active == BotConfig.PotionType.SPEED && BotUtils.countItem(p, Items.SUGAR) < 1 && BotUtils.countItem(p, Items.SUGAR_CANE) > 0) { state = State.CRAFT_SUGAR; return; }
        if (active == BotConfig.PotionType.FIRE_RESISTANCE && BotUtils.countItem(p, Items.MAGMA_CREAM) < 1 && BotUtils.countItem(p, Items.SLIME_BALL) > 0 && BotUtils.countItem(p, Items.BLAZE_POWDER) >= 2) { state = State.CRAFT_MAGMA; return; }
        if (BotUtils.countItem(p, Items.BLAZE_POWDER) < 2 && BotUtils.countItem(p, Items.BLAZE_ROD) > 0) { state = State.CRAFT_POWDER; return; }

        if (!hasAllBrewIngredients(p, active, activeMode)) { state = State.RESTOCK_CHEST; return; }
        int remW = Math.max(0, BotConfig.getTotalTarget() - totalWaterFilled);
        int reqW = Math.min(3, remW);
        if (BotUtils.countWaterBottles(p) < Math.max(1, reqW) && BotUtils.countItem(p, Items.GLASS_BOTTLE) > 0) { state = State.FILL_WATER; return; }
        state = State.BREW_POTIONS;
    }

    private void doCleanStand(Minecraft client, LocalPlayer p) {
        BotConfig.statusText = "Чистка зельеварки";
        if (targetStandPos == null) { state = State.DECIDE; return; }
        if (client.screen instanceof BrewingStandScreen screen) {
            BrewingStandMenu menu = screen.getMenu();
            for (int s = 0; s < 4; s++) {
                if (menu.getSlot(s).hasItem()) {
                    client.gameMode.handleInventoryMouseClick(menu.containerId, s, 0, ClickType.QUICK_MOVE, p);
                    cooldown = humanDelay(3); return;
                }
            }
            cleanedStands.add(targetStandPos);
            p.closeContainer();
            cooldown = humanDelay(4);
            state = State.DUMP_MUSOR;
            return;
        }
        openBlock(client, p, targetStandPos);
    }

    private void doDumpMusor(Minecraft client, LocalPlayer p) {
        BotConfig.statusText = "Сброс в musor";
        BlockPos musor = BotUtils.findNamedBarrel(client, p, chunkBox, "musor", null);
        if (musor == null) { state = State.DECIDE; return; }
        if (client.screen instanceof ContainerScreen screen) {
            var menu = screen.getMenu();
            for (int i = 27; i < menu.slots.size(); i++) {
                ItemStack st = screen.getMenu().getSlot(i).getItem();
                if (st.is(Items.GLASS_BOTTLE) || st.is(Items.POTION) || st.is(Items.SPLASH_POTION)) {
                    if (!BotUtils.isWaterBottle(st) && !BotUtils.isAnyFinishedPotion(st)) {
                        client.gameMode.handleInventoryMouseClick(menu.containerId, i, 0, ClickType.QUICK_MOVE, p);
                        cooldown = humanDelay(3); return;
                    }
                }
            }
            p.closeContainer(); cooldown = humanDelay(4); state = State.DECIDE; return;
        }
        openBlock(client, p, musor);
    }

    private void doFarmBlaze(Minecraft client, LocalPlayer p) {
        BotConfig.statusText = "Фарм ифритов";
        if (BotUtils.countItem(p, Items.BLAZE_ROD) >= 4) { BotUtils.stopMove(client); state = State.CRAFT_POWDER; return; }
        List<ItemEntity> rods = client.level.getEntitiesOfClass(ItemEntity.class, chunkBox, i -> i.getItem().is(Items.BLAZE_ROD) && i.isAlive());
        if (!rods.isEmpty()) {
            ItemEntity nearest = rods.stream().min(Comparator.comparingDouble(p::distanceToSqr)).orElse(null);
            if (nearest != null) { Pathfinder3D.moveTo(client, p, nearest.position(), chunkBox, 0.6); return; }
        }
        Blaze blaze = client.level.getEntitiesOfClass(Blaze.class, chunkBox, Entity::isAlive).stream().min(Comparator.comparingDouble(p::distanceToSqr)).orElse(null);
        if (blaze != null) {
            if (p.distanceTo(blaze) > 3.2) Pathfinder3D.moveTo(client, p, blaze.position(), chunkBox, 2.5);
            else {
                BotUtils.stopMove(client);
                BotUtils.selectBestSword(p);
                if (RotationUtils.aimAt(p, blaze.getEyePosition(), 12.0F) && p.getAttackStrengthScale(0.5F) >= 0.9F) {
                    client.gameMode.attack(p, blaze);
                    p.swing(InteractionHand.MAIN_HAND);
                    cooldown = humanDelay(6);
                }
            }
            return;
        }
        BlockPos spawner = BotUtils.findSpawner(client, p, chunkBox);
        if (spawner != null && p.getEyePosition().distanceTo(Vec3.atCenterOf(spawner)) > 5.0) {
            Pathfinder3D.moveTo(client, p, Vec3.atCenterOf(spawner), chunkBox, 4.0);
        } else {
            BotUtils.stopMove(client);
            BotConfig.statusText = "Жду спавн ифритов...";
        }
    }

    private void doCraftPowder(Minecraft client, LocalPlayer p) {
        BotConfig.statusText = "Крафт огн. порошка";
        if (BotUtils.countItem(p, Items.BLAZE_ROD) == 0 || BotUtils.countItem(p, Items.BLAZE_POWDER) >= 16) {
            if (client.screen instanceof InventoryScreen) p.closeContainer();
            cooldown = humanDelay(3); state = State.DECIDE; return;
        }
        if (!(client.screen instanceof InventoryScreen)) { client.setScreen(new InventoryScreen(p)); cooldown = humanDelay(3); return; }
        var menu = p.inventoryMenu;
        if (menu.getSlot(0).hasItem()) {
            client.gameMode.handleInventoryMouseClick(menu.containerId, 0, 0, ClickType.QUICK_MOVE, p);
            cooldown = humanDelay(2); return;
        }
        for (int i = 9; i < 45; i++) {
            if (menu.getSlot(i).getItem().is(Items.BLAZE_ROD)) {
                client.gameMode.handleInventoryMouseClick(menu.containerId, i, 0, ClickType.QUICK_MOVE, p);
                cooldown = humanDelay(2); return;
            }
        }
    }
    private boolean hasAllBrewIngredients(LocalPlayer p, BotConfig.PotionType type, BotConfig.BrewMode mode) {
        int rem = Math.max(0, BotConfig.getTotalTarget() - totalWaterFilled);
        int reqB = Math.min(3, rem);
        if (BotUtils.countItem(p, Items.GLASS_BOTTLE) + BotUtils.countWaterBottles(p) < Math.max(1, reqB) && p.getInventory().getFreeSlot() != -1) return false;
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

    private Item getNextNeededItem(LocalPlayer p, BotConfig.PotionType type, BotConfig.BrewMode mode) {
        int rem = Math.max(0, BotConfig.getTotalTarget() - totalWaterFilled);
        int reqB = Math.min(3, rem);
        if (BotUtils.countItem(p, Items.GLASS_BOTTLE) + BotUtils.countWaterBottles(p) < Math.max(1, reqB)) return Items.GLASS_BOTTLE;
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

    private void doCollect(Minecraft client, LocalPlayer p) {
        BotConfig.statusText = "Сбор щитков";
        if (BotUtils.countItem(p, Items.TURTLE_SCUTE) >= 5 && BotUtils.countItem(p, Items.TURTLE_HELMET) == 0) { BotUtils.stopMove(client); state = State.CRAFT_HELMET; return; }
        List<ItemEntity> scutes = client.level.getEntitiesOfClass(ItemEntity.class, chunkBox, i -> i.getItem().is(Items.TURTLE_SCUTE) && i.isAlive());
        if (!scutes.isEmpty()) {
            ItemEntity nearest = scutes.stream().min(Comparator.comparingDouble(p::distanceToSqr)).orElse(null);
            if (nearest != null) { Pathfinder3D.moveTo(client, p, nearest.position(), chunkBox, 0.6); return; }
        }
        BotUtils.stopMove(client); state = State.MILK_COW;
    }

    private void doMilk(Minecraft client, LocalPlayer p) {
        BotConfig.statusText = "Дойка коровы";
        if (BotUtils.selectHotbar(p, Items.MILK_BUCKET)) { BotUtils.stopMove(client); state = State.FEED_TURTLES; return; }
        if (!BotUtils.selectHotbar(p, Items.BUCKET)) { BotConfig.statusText = "Нет ведра!"; return; }
        Cow cow = client.level.getEntitiesOfClass(Cow.class, chunkBox, Entity::isAlive).stream().min(Comparator.comparingDouble(p::distanceToSqr)).orElse(null);
        if (cow == null) { BotConfig.statusText = "Нет коровы!"; return; }
        if (p.distanceTo(cow) > 3.0) Pathfinder3D.moveTo(client, p, cow.position(), chunkBox, 2.5);
        else {
            BotUtils.stopMove(client);
            if (RotationUtils.aimAt(p, cow.getEyePosition(), 10.0F)) {
                client.gameMode.interact(p, cow, InteractionHand.MAIN_HAND); p.swing(InteractionHand.MAIN_HAND); cooldown = humanDelay(6);
            }
        }
    }

    private void doFeed(Minecraft client, LocalPlayer p) {
        BotConfig.statusText = "Кормление черепах";
        List<Turtle> adults = client.level.getEntitiesOfClass(Turtle.class, chunkBox, t -> t.isAlive() && !t.isBaby() && !fedTurtles.contains(t.getUUID()));
        if (adults.isEmpty()) { BotUtils.stopMove(client); fedTurtles.clear(); waitTimer = 200; state = State.WAIT_GROWTH; return; }
        if (!BotUtils.selectHotbar(p, Items.MILK_BUCKET)) { BotUtils.stopMove(client); state = State.MILK_COW; return; }
        Turtle target = adults.stream().min(Comparator.comparingDouble(p::distanceToSqr)).orElse(null);
        if (target != null) {
            if (p.distanceTo(target) > 3.0) Pathfinder3D.moveTo(client, p, target.position(), chunkBox, 2.5);
            else {
                BotUtils.stopMove(client);
                if (RotationUtils.aimAt(p, target.getEyePosition(), 10.0F)) {
                    client.gameMode.attack(p, target); p.swing(InteractionHand.MAIN_HAND); fedTurtles.add(target.getUUID()); cooldown = humanDelay(8);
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
                            cooldown = humanDelay(3); return;
                        }
                    }
                }
            }
            if (screen.getMenu().getSlot(0).getItem().is(Items.TURTLE_HELMET)) {
                client.gameMode.handleInventoryMouseClick(screen.getMenu().containerId, 0, 0, ClickType.QUICK_MOVE, p);
                p.closeContainer(); cooldown = humanDelay(4); state = State.DECIDE;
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
            if (p.getInventory().getFreeSlot() == -1) {
                p.closeContainer(); cooldown = humanDelay(4); state = State.DUMP_MUSOR; return;
            }
            int chestSlots = screen.getMenu().getRowCount() * 9;
            Item needed = getNextNeededItem(p, BotConfig.currentStandType, BotConfig.getModeFor(BotConfig.currentStandType));
            if (needed == null) { checkedChests.clear(); p.closeContainer(); cooldown = humanDelay(4); state = State.DECIDE; return; }
            for (int i = 0; i < chestSlots; i++) {
                ItemStack st = screen.getMenu().getSlot(i).getItem();
                if (st.is(needed) || (needed == Items.GLASS_BOTTLE && BotUtils.isWaterBottle(st))) {
                    client.gameMode.handleInventoryMouseClick(screen.getMenu().containerId, i, 0, ClickType.QUICK_MOVE, p);
                    cooldown = humanDelay(3); return;
                }
            }
            if (needed == Items.SUGAR) {
                if (BotUtils.countItem(p, Items.SUGAR_CANE) > 0) { p.closeContainer(); cooldown = humanDelay(3); state = State.CRAFT_SUGAR; return; }
                for (int i = 0; i < chestSlots; i++) if (screen.getMenu().getSlot(i).getItem().is(Items.SUGAR_CANE)) {
                    client.gameMode.handleInventoryMouseClick(screen.getMenu().containerId, i, 0, ClickType.QUICK_MOVE, p); cooldown = humanDelay(3); return;
                }
            }
            if (needed == Items.MAGMA_CREAM) {
                if (BotUtils.countItem(p, Items.SLIME_BALL) > 0 && BotUtils.countItem(p, Items.BLAZE_POWDER) >= 2) { p.closeContainer(); cooldown = humanDelay(3); state = State.CRAFT_MAGMA; return; }
                for (int i = 0; i < chestSlots; i++) {
                    ItemStack st = screen.getMenu().getSlot(i).getItem();
                    if ((st.is(Items.SLIME_BALL) && BotUtils.countItem(p, Items.SLIME_BALL) < 1) || (st.is(Items.BLAZE_POWDER) && BotUtils.countItem(p, Items.BLAZE_POWDER) < 2)) {
                        client.gameMode.handleInventoryMouseClick(screen.getMenu().containerId, i, 0, ClickType.QUICK_MOVE, p); cooldown = humanDelay(3); return;
                    }
                }
            }
            if (needed == Items.BLAZE_POWDER) {
                if (BotUtils.countItem(p, Items.BLAZE_ROD) > 0) { p.closeContainer(); cooldown = humanDelay(3); state = State.CRAFT_POWDER; return; }
                for (int i = 0; i < chestSlots; i++) if (screen.getMenu().getSlot(i).getItem().is(Items.BLAZE_ROD)) {
                    client.gameMode.handleInventoryMouseClick(screen.getMenu().containerId, i, 0, ClickType.QUICK_MOVE, p); cooldown = humanDelay(3); return;
                }
            }
            if (currentChestPos != null) { checkedChests.add(currentChestPos); p.closeContainer(); cooldown = humanDelay(3); return; }
            return;
        }
        currentChestPos = BotUtils.findChest(client, p, chunkBox, checkedChests);
        if (currentChestPos == null) {
            checkedChests.clear();
            Item needed = getNextNeededItem(p, BotConfig.currentStandType, BotConfig.getModeFor(BotConfig.currentStandType));
            if (needed == Items.NETHER_WART) { state = State.HARVEST_WART; return; }
            if (needed == Items.SUGAR) { state = BotUtils.countItem(p, Items.SUGAR_CANE) > 0 ? State.CRAFT_SUGAR : State.HARVEST_CANE; return; }
            if (needed == Items.BLAZE_POWDER && BotUtils.findSpawner(client, p, chunkBox) != null) { state = State.FARM_BLAZE; return; }
            BotConfig.statusText = "Нет ресурсов в сундуках!"; cooldown = 80; state = State.DECIDE; return;
        }
        openBlock(client, p, currentChestPos);
    }
    private void doHarvestWart(Minecraft client, LocalPlayer p) {
        BotConfig.statusText = "Сбор нароста";
        List<ItemEntity> drops = client.level.getEntitiesOfClass(ItemEntity.class, chunkBox, i -> i.getItem().is(Items.NETHER_WART) && i.isAlive());
        if (!drops.isEmpty()) { Pathfinder3D.moveTo(client, p, drops.get(0).position(), chunkBox, 0.6); return; }
        BlockPos wart = BotUtils.findMatureWart(client, p, chunkBox);
        if (wart == null) { BotUtils.stopMove(client); state = BotUtils.countItem(p, Items.NETHER_WART) >= 2 ? State.PLANT_WART : State.DECIDE; return; }
        Vec3 center = RotationUtils.getHumanBlockPoint(wart);
        if (p.getEyePosition().distanceTo(center) > 3.2) Pathfinder3D.moveTo(client, p, center, chunkBox, 2.5);
        else { BotUtils.stopMove(client); if (RotationUtils.aimAt(p, center, 10.0F)) { client.gameMode.startDestroyBlock(wart, Direction.UP); p.swing(InteractionHand.MAIN_HAND); cooldown = humanDelay(3); } }
    }

    private void doPlantWart(Minecraft client, LocalPlayer p) {
        BotConfig.statusText = "Посадка нароста";
        if (BotUtils.countItem(p, Items.NETHER_WART) <= 1) { BotUtils.stopMove(client); state = State.DECIDE; return; }
        BlockPos sand = BotUtils.findEmptySoulSand(client, p, chunkBox);
        if (sand == null) { BotUtils.stopMove(client); state = State.DECIDE; return; }
        Vec3 top = Vec3.atCenterOf(sand).add(0, 0.5, 0);
        if (p.getEyePosition().distanceTo(top) > 3.2) Pathfinder3D.moveTo(client, p, top, chunkBox, 2.5);
        else { BotUtils.stopMove(client); if (BotUtils.selectHotbar(p, Items.NETHER_WART) && RotationUtils.aimAt(p, top, 10.0F)) { client.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(top, Direction.UP, sand, false)); p.swing(InteractionHand.MAIN_HAND); cooldown = humanDelay(3); } }
    }

    private void doHarvestCane(Minecraft client, LocalPlayer p) {
        BotConfig.statusText = "Добыча тростника";
        if (BotUtils.countItem(p, Items.SUGAR_CANE) >= 3) { BotUtils.stopMove(client); state = State.CRAFT_SUGAR; return; }
        List<ItemEntity> drops = client.level.getEntitiesOfClass(ItemEntity.class, chunkBox, i -> i.getItem().is(Items.SUGAR_CANE) && i.isAlive());
        if (!drops.isEmpty()) { Pathfinder3D.moveTo(client, p, drops.get(0).position(), chunkBox, 0.6); return; }
        BlockPos cane = BotUtils.findSugarCane(client, p, chunkBox);
        if (cane == null) { BotUtils.stopMove(client); state = BotUtils.countItem(p, Items.SUGAR_CANE) > 0 ? State.CRAFT_SUGAR : State.DECIDE; return; }
        Vec3 center = RotationUtils.getHumanBlockPoint(cane);
        if (p.getEyePosition().distanceTo(center) > 3.2) Pathfinder3D.moveTo(client, p, center, chunkBox, 2.5);
        else { BotUtils.stopMove(client); if (RotationUtils.aimAt(p, center, 10.0F)) { client.gameMode.startDestroyBlock(cane, Direction.UP); p.swing(InteractionHand.MAIN_HAND); cooldown = humanDelay(3); } }
    }

    private void doCraftSugar(Minecraft client, LocalPlayer p) {
        BotConfig.statusText = "Крафт сахара";
        if (BotUtils.countItem(p, Items.SUGAR_CANE) == 0 || BotUtils.countItem(p, Items.SUGAR) >= 8) { if (client.screen instanceof InventoryScreen) p.closeContainer(); cooldown = humanDelay(3); state = State.DECIDE; return; }
        if (!(client.screen instanceof InventoryScreen)) { client.setScreen(new InventoryScreen(p)); cooldown = humanDelay(3); return; }
        for (int i = 9; i < 45; i++) if (p.inventoryMenu.getSlot(i).getItem().is(Items.SUGAR_CANE)) {
            client.gameMode.handleInventoryMouseClick(p.inventoryMenu.containerId, i, 0, ClickType.PICKUP, p);
            client.gameMode.handleInventoryMouseClick(p.inventoryMenu.containerId, 1, 0, ClickType.PICKUP, p);
            client.gameMode.handleInventoryMouseClick(p.inventoryMenu.containerId, 0, 0, ClickType.QUICK_MOVE, p); cooldown = humanDelay(3); return;
        }
    }

    private void doCraftMagma(Minecraft client, LocalPlayer p) {
        BotConfig.statusText = "Крафт сгустка магмы";
        if (BotUtils.countItem(p, Items.MAGMA_CREAM) >= 1 || BotUtils.countItem(p, Items.SLIME_BALL) == 0 || BotUtils.countItem(p, Items.BLAZE_POWDER) < 2) { if (client.screen instanceof InventoryScreen) p.closeContainer(); cooldown = humanDelay(3); state = State.DECIDE; return; }
        if (!(client.screen instanceof InventoryScreen)) { client.setScreen(new InventoryScreen(p)); cooldown = humanDelay(3); return; }
        var menu = p.inventoryMenu;
        if (!menu.getSlot(1).hasItem()) for (int i = 9; i < 45; i++) if (menu.getSlot(i).getItem().is(Items.SLIME_BALL)) { client.gameMode.handleInventoryMouseClick(menu.containerId, i, 0, ClickType.PICKUP, p); client.gameMode.handleInventoryMouseClick(menu.containerId, 1, 1, ClickType.PICKUP, p); client.gameMode.handleInventoryMouseClick(menu.containerId, i, 0, ClickType.PICKUP, p); cooldown = humanDelay(3); return; }
        if (!menu.getSlot(2).hasItem()) for (int i = 9; i < 45; i++) if (menu.getSlot(i).getItem().is(Items.BLAZE_POWDER)) { client.gameMode.handleInventoryMouseClick(menu.containerId, i, 0, ClickType.PICKUP, p); client.gameMode.handleInventoryMouseClick(menu.containerId, 2, 1, ClickType.PICKUP, p); client.gameMode.handleInventoryMouseClick(menu.containerId, i, 0, ClickType.PICKUP, p); cooldown = humanDelay(3); return; }
        if (menu.getSlot(0).getItem().is(Items.MAGMA_CREAM)) { client.gameMode.handleInventoryMouseClick(menu.containerId, 0, 0, ClickType.QUICK_MOVE, p); cooldown = humanDelay(3); }
    }
    private void doFillWater(Minecraft client, LocalPlayer p) {
        BotConfig.statusText = "Набираю воду";
        int remW = Math.max(0, BotConfig.getTotalTarget() - totalWaterFilled);
        int reqW = Math.min(3, remW);
        if (BotUtils.countWaterBottles(p) >= Math.max(1, reqW) || BotUtils.countItem(p, Items.GLASS_BOTTLE) == 0 || reqW == 0) {
            BotUtils.stopMove(client);
            state = (BotUtils.countWaterBottles(p) > 0) ? State.BREW_POTIONS : State.DECIDE;
            return;
        }
        BlockPos water = BotUtils.findWater(client, p, chunkBox);
        if (water == null) { BotUtils.stopMove(client); BotConfig.statusText = "Нет воды/котла!"; return; }
        Vec3 target = Vec3.atBottomCenterOf(water).add(0, 0.75, 0);
        if (p.getEyePosition().distanceTo(target) > 3.0) Pathfinder3D.moveTo(client, p, target, chunkBox, 2.0);
        else {
            BotUtils.stopMove(client);
            if (RotationUtils.aimAt(p, target, 8.0F) && BotUtils.selectHotbar(p, Items.GLASS_BOTTLE)) {
                if (client.level.getBlockState(water).is(net.minecraft.world.level.block.Blocks.WATER_CAULDRON)) client.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(target, Direction.UP, water, false));
                else client.gameMode.useItem(p, InteractionHand.MAIN_HAND);
                p.swing(InteractionHand.MAIN_HAND); cooldown = humanDelay(5);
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
                p.closeContainer(); cooldown = humanDelay(4); state = State.RESTOCK_CHEST; return;
            }
            if (menu.getBrewingTicks() > 0) {
                if (targetStandPos != null) standReadyTick.put(targetStandPos, tickCounter + menu.getBrewingTicks() + 10);
                p.closeContainer(); cooldown = humanDelay(4); state = State.DECIDE; return;
            }
            int bottleCount = 0; boolean allDone = true;
            for (int s = 0; s < 3; s++) {
                ItemStack st = menu.getSlot(s).getItem();
                if (!st.isEmpty()) { bottleCount++; if (!BotUtils.isBrewCompleteFor(st, type)) allDone = false; }
            }
            if (bottleCount > 0 && allDone) {
                for (int s = 0; s < 3; s++) if (menu.getSlot(s).hasItem()) {
                    client.gameMode.handleInventoryMouseClick(menu.containerId, s, 0, ClickType.QUICK_MOVE, p); cooldown = humanDelay(3); return;
                }
            }
            if (bottleCount < 3 && BotUtils.countWaterBottles(p) > 0) {
                for (int s = 0; s < 3; s++) if (!menu.getSlot(s).hasItem() && moveOne(client, p, menu, null, s, true)) { totalWaterFilled++; return; }
            }
            if (!menu.getSlot(3).hasItem() && bottleCount > 0) {
                Item nextIng = null;
                for (int s = 0; s < 3; s++) if (menu.getSlot(s).hasItem()) { nextIng = getNextBrewIng(menu.getSlot(s).getItem(), type, mode); break; }
                if (nextIng != null && !moveOne(client, p, menu, nextIng, 3, false)) { p.closeContainer(); cooldown = humanDelay(4); state = State.RESTOCK_CHEST; return; }
            }
            cooldown = humanDelay(4); return;
        }
        if (targetStandPos == null) { state = State.DECIDE; return; }
        openBlock(client, p, targetStandPos);
    }
    private Item getNextBrewIng(ItemStack b, BotConfig.PotionType type, BotConfig.BrewMode mode) {
        if (BotUtils.isWaterBottle(b)) return Items.NETHER_WART;
        if (!BotUtils.isPotionOfType(b, type)) return switch (type) { case TURTLE -> Items.TURTLE_HELMET; case SPEED -> Items.SUGAR; case STRENGTH -> Items.BLAZE_POWDER; case FIRE_RESISTANCE -> Items.MAGMA_CREAM; };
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
                cooldown = humanDelay(3); return true;
            }
        }
        return false;
    }

    private void doStoreStorage(Minecraft client, LocalPlayer p) {
        BotConfig.statusText = "Складываю в bocha/шалкер";
        if (client.screen instanceof ShulkerBoxScreen || client.screen instanceof ContainerScreen) {
            var menu = client.player.containerMenu;
            int maxStack = BotConfig.getMaxStorageStack();
            boolean hasFreeSpace = false;
            for (int i = 0; i < 27; i++) {
                ItemStack slotSt = menu.getSlot(i).getItem();
                if (slotSt.isEmpty() || slotSt.getCount() < maxStack) { hasFreeSpace = true; break; }
            }
            if (!hasFreeSpace && currentStoragePos != null) {
                fullStorages.add(currentStoragePos); activeStoragePos = null; p.closeContainer(); cooldown = humanDelay(4); return;
            }
            for (int i = 27; i < menu.slots.size(); i++) {
                ItemStack st = menu.getSlot(i).getItem();
                if (st.is(Items.TURTLE_HELMET) || BotUtils.isAnyFinishedPotion(st)) {
                    for (int s = 0; s < 27; s++) {
                        ItemStack targetSt = menu.getSlot(s).getItem();
                        if (targetSt.isEmpty() || (ItemStack.isSameItemSameComponents(st, targetSt) && targetSt.getCount() < maxStack)) {
                            int canMove = Math.min(st.getCount(), maxStack - targetSt.getCount());
                            client.gameMode.handleInventoryMouseClick(menu.containerId, i, 0, ClickType.PICKUP, p);
                            for (int k = 0; k < canMove; k++) client.gameMode.handleInventoryMouseClick(menu.containerId, s, 1, ClickType.PICKUP, p);
                            client.gameMode.handleInventoryMouseClick(menu.containerId, i, 0, ClickType.PICKUP, p);
                            BotConfig.completedCount += canMove; cooldown = humanDelay(3); return;
                        }
                    }
                }
            }
            p.closeContainer(); cooldown = humanDelay(4); state = State.DECIDE; return;
        }
        if (activeStoragePos != null && !fullStorages.contains(activeStoragePos)) currentStoragePos = activeStoragePos;
        else { currentStoragePos = BotUtils.findAvailableStorage(client, p, chunkBox, fullStorages); activeStoragePos = currentStoragePos; }
        if (currentStoragePos == null) { BotConfig.statusText = "Все bocha/шалкеры заполнены!"; return; }
        openBlock(client, p, currentStoragePos);
    }

    private void openBlock(Minecraft client, LocalPlayer p, BlockPos pos) {
        Vec3 center = RotationUtils.getHumanBlockPoint(pos);
        if (p.getEyePosition().distanceTo(center) > 3.2) Pathfinder3D.moveTo(client, p, center, chunkBox, 2.5);
        else {
            BotUtils.stopMove(client);
            if (RotationUtils.aimAt(p, center, 10.0F)) {
                client.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(center, Direction.getNearest(p.getX() - center.x, p.getEyeY() - center.y, p.getZ() - center.z), pos, false));
                p.swing(InteractionHand.MAIN_HAND); cooldown = humanDelay(7);
            }
        }
    }
}
    private void doHarvestWart(Minecraft client, LocalPlayer p) {
        BotConfig.statusText = "Сбор нароста";
        List<ItemEntity> drops = client.level.getEntitiesOfClass(ItemEntity.class, chunkBox, i -> i.getItem().is(Items.NETHER_WART) && i.isAlive());
        if (!drops.isEmpty()) { Pathfinder3D.moveTo(client, p, drops.get(0).position(), chunkBox, 0.6); return; }
        BlockPos wart = BotUtils.findMatureWart(client, p, chunkBox);
        if (wart == null) { BotUtils.stopMove(client); state = BotUtils.countItem(p, Items.NETHER_WART) >= 2 ? State.PLANT_WART : State.DECIDE; return; }
        Vec3 center = RotationUtils.getHumanBlockPoint(wart);
        if (p.getEyePosition().distanceTo(center) > 3.2) Pathfinder3D.moveTo(client, p, center, chunkBox, 2.5);
        else { BotUtils.stopMove(client); if (RotationUtils.aimAt(p, center, 10.0F)) { client.gameMode.startDestroyBlock(wart, Direction.UP); p.swing(InteractionHand.MAIN_HAND); cooldown = humanDelay(3); } }
    }

    private void doPlantWart(Minecraft client, LocalPlayer p) {
        BotConfig.statusText = "Посадка нароста";
        if (BotUtils.countItem(p, Items.NETHER_WART) <= 1) { BotUtils.stopMove(client); state = State.DECIDE; return; }
        BlockPos sand = BotUtils.findEmptySoulSand(client, p, chunkBox);
        if (sand == null) { BotUtils.stopMove(client); state = State.DECIDE; return; }
        Vec3 top = Vec3.atCenterOf(sand).add(0, 0.5, 0);
        if (p.getEyePosition().distanceTo(top) > 3.2) Pathfinder3D.moveTo(client, p, top, chunkBox, 2.5);
        else { BotUtils.stopMove(client); if (BotUtils.selectHotbar(p, Items.NETHER_WART) && RotationUtils.aimAt(p, top, 10.0F)) { client.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(top, Direction.UP, sand, false)); p.swing(InteractionHand.MAIN_HAND); cooldown = humanDelay(3); } }
    }

    private void doHarvestCane(Minecraft client, LocalPlayer p) {
        BotConfig.statusText = "Добыча тростника";
        if (BotUtils.countItem(p, Items.SUGAR_CANE) >= 3) { BotUtils.stopMove(client); state = State.CRAFT_SUGAR; return; }
        List<ItemEntity> drops = client.level.getEntitiesOfClass(ItemEntity.class, chunkBox, i -> i.getItem().is(Items.SUGAR_CANE) && i.isAlive());
        if (!drops.isEmpty()) { Pathfinder3D.moveTo(client, p, drops.get(0).position(), chunkBox, 0.6); return; }
        BlockPos cane = BotUtils.findSugarCane(client, p, chunkBox);
        if (cane == null) { BotUtils.stopMove(client); state = BotUtils.countItem(p, Items.SUGAR_CANE) > 0 ? State.CRAFT_SUGAR : State.DECIDE; return; }
        Vec3 center = RotationUtils.getHumanBlockPoint(cane);
        if (p.getEyePosition().distanceTo(center) > 3.2) Pathfinder3D.moveTo(client, p, center, chunkBox, 2.5);
        else { BotUtils.stopMove(client); if (RotationUtils.aimAt(p, center, 10.0F)) { client.gameMode.startDestroyBlock(cane, Direction.UP); p.swing(InteractionHand.MAIN_HAND); cooldown = humanDelay(3); } }
    }

    private void doCraftSugar(Minecraft client, LocalPlayer p) {
        BotConfig.statusText = "Крафт сахара";
        if (BotUtils.countItem(p, Items.SUGAR_CANE) == 0 || BotUtils.countItem(p, Items.SUGAR) >= 8) { if (client.screen instanceof InventoryScreen) p.closeContainer(); cooldown = humanDelay(3); state = State.DECIDE; return; }
        if (!(client.screen instanceof InventoryScreen)) { client.setScreen(new InventoryScreen(p)); cooldown = humanDelay(3); return; }
        for (int i = 9; i < 45; i++) if (p.inventoryMenu.getSlot(i).getItem().is(Items.SUGAR_CANE)) {
            client.gameMode.handleInventoryMouseClick(p.inventoryMenu.containerId, i, 0, ClickType.PICKUP, p);
            client.gameMode.handleInventoryMouseClick(p.inventoryMenu.containerId, 1, 0, ClickType.PICKUP, p);
            client.gameMode.handleInventoryMouseClick(p.inventoryMenu.containerId, 0, 0, ClickType.QUICK_MOVE, p); cooldown = humanDelay(3); return;
        }
    }

    private void doCraftMagma(Minecraft client, LocalPlayer p) {
        BotConfig.statusText = "Крафт сгустка магмы";
        if (BotUtils.countItem(p, Items.MAGMA_CREAM) >= 1 || BotUtils.countItem(p, Items.SLIME_BALL) == 0 || BotUtils.countItem(p, Items.BLAZE_POWDER) < 2) { if (client.screen instanceof InventoryScreen) p.closeContainer(); cooldown = humanDelay(3); state = State.DECIDE; return; }
        if (!(client.screen instanceof InventoryScreen)) { client.setScreen(new InventoryScreen(p)); cooldown = humanDelay(3); return; }
        var menu = p.inventoryMenu;
        if (!menu.getSlot(1).hasItem()) for (int i = 9; i < 45; i++) if (menu.getSlot(i).getItem().is(Items.SLIME_BALL)) { client.gameMode.handleInventoryMouseClick(menu.containerId, i, 0, ClickType.PICKUP, p); client.gameMode.handleInventoryMouseClick(menu.containerId, 1, 1, ClickType.PICKUP, p); client.gameMode.handleInventoryMouseClick(menu.containerId, i, 0, ClickType.PICKUP, p); cooldown = humanDelay(3); return; }
        if (!menu.getSlot(2).hasItem()) for (int i = 9; i < 45; i++) if (menu.getSlot(i).getItem().is(Items.BLAZE_POWDER)) { client.gameMode.handleInventoryMouseClick(menu.containerId, i, 0, ClickType.PICKUP, p); client.gameMode.handleInventoryMouseClick(menu.containerId, 2, 1, ClickType.PICKUP, p); client.gameMode.handleInventoryMouseClick(menu.containerId, i, 0, ClickType.PICKUP, p); cooldown = humanDelay(3); return; }
        if (menu.getSlot(0).getItem().is(Items.MAGMA_CREAM)) { client.gameMode.handleInventoryMouseClick(menu.containerId, 0, 0, ClickType.QUICK_MOVE, p); cooldown = humanDelay(3); }
    }
    private void doFillWater(Minecraft client, LocalPlayer p) {
        BotConfig.statusText = "Набираю воду";
        int remW = Math.max(0, BotConfig.getTotalTarget() - totalWaterFilled);
        int reqW = Math.min(3, remW);
        if (BotUtils.countWaterBottles(p) >= Math.max(1, reqW) || BotUtils.countItem(p, Items.GLASS_BOTTLE) == 0 || reqW == 0) {
            BotUtils.stopMove(client);
            state = (BotUtils.countWaterBottles(p) > 0) ? State.BREW_POTIONS : State.DECIDE;
            return;
        }
        BlockPos water = BotUtils.findWater(client, p, chunkBox);
        if (water == null) { BotUtils.stopMove(client); BotConfig.statusText = "Нет воды/котла!"; return; }
        Vec3 target = Vec3.atBottomCenterOf(water).add(0, 0.75, 0);
        if (p.getEyePosition().distanceTo(target) > 3.0) Pathfinder3D.moveTo(client, p, target, chunkBox, 2.0);
        else {
            BotUtils.stopMove(client);
            if (RotationUtils.aimAt(p, target, 8.0F) && BotUtils.selectHotbar(p, Items.GLASS_BOTTLE)) {
                if (client.level.getBlockState(water).is(net.minecraft.world.level.block.Blocks.WATER_CAULDRON)) client.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(target, Direction.UP, water, false));
                else client.gameMode.useItem(p, InteractionHand.MAIN_HAND);
                p.swing(InteractionHand.MAIN_HAND); cooldown = humanDelay(5);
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
                p.closeContainer(); cooldown = humanDelay(4); state = State.RESTOCK_CHEST; return;
            }
            if (menu.getBrewingTicks() > 0) {
                if (targetStandPos != null) standReadyTick.put(targetStandPos, tickCounter + menu.getBrewingTicks() + 10);
                p.closeContainer(); cooldown = humanDelay(4); state = State.DECIDE; return;
            }
            int bottleCount = 0; boolean allDone = true;
            for (int s = 0; s < 3; s++) {
                ItemStack st = menu.getSlot(s).getItem();
                if (!st.isEmpty()) { bottleCount++; if (!BotUtils.isBrewCompleteFor(st, type)) allDone = false; }
            }
            if (bottleCount > 0 && allDone) {
                for (int s = 0; s < 3; s++) if (menu.getSlot(s).hasItem()) {
                    client.gameMode.handleInventoryMouseClick(menu.containerId, s, 0, ClickType.QUICK_MOVE, p); cooldown = humanDelay(3); return;
                }
            }
            if (bottleCount < 3 && BotUtils.countWaterBottles(p) > 0) {
                for (int s = 0; s < 3; s++) if (!menu.getSlot(s).hasItem() && moveOne(client, p, menu, null, s, true)) { totalWaterFilled++; return; }
            }
            if (!menu.getSlot(3).hasItem() && bottleCount > 0) {
                Item nextIng = null;
                for (int s = 0; s < 3; s++) if (menu.getSlot(s).hasItem()) { nextIng = getNextBrewIng(menu.getSlot(s).getItem(), type, mode); break; }
                if (nextIng != null && !moveOne(client, p, menu, nextIng, 3, false)) { p.closeContainer(); cooldown = humanDelay(4); state = State.RESTOCK_CHEST; return; }
            }
            cooldown = humanDelay(4); return;
        }
        if (targetStandPos == null) { state = State.DECIDE; return; }
        openBlock(client, p, targetStandPos);
    }
    private Item getNextBrewIng(ItemStack b, BotConfig.PotionType type, BotConfig.BrewMode mode) {
        if (BotUtils.isWaterBottle(b)) return Items.NETHER_WART;
        if (!BotUtils.isPotionOfType(b, type)) return switch (type) { case TURTLE -> Items.TURTLE_HELMET; case SPEED -> Items.SUGAR; case STRENGTH -> Items.BLAZE_POWDER; case FIRE_RESISTANCE -> Items.MAGMA_CREAM; };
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
                cooldown = humanDelay(3); return true;
            }
        }
        return false;
    }

    private void doStoreStorage(Minecraft client, LocalPlayer p) {
        BotConfig.statusText = "Складываю в bocha/шалкер";
        if (client.screen instanceof ShulkerBoxScreen || client.screen instanceof ContainerScreen) {
            var menu = client.player.containerMenu;
            int maxStack = BotConfig.getMaxStorageStack();
            boolean hasFreeSpace = false;
            for (int i = 0; i < 27; i++) {
                ItemStack slotSt = menu.getSlot(i).getItem();
                if (slotSt.isEmpty() || slotSt.getCount() < maxStack) { hasFreeSpace = true; break; }
            }
            if (!hasFreeSpace && currentStoragePos != null) {
                fullStorages.add(currentStoragePos); activeStoragePos = null; p.closeContainer(); cooldown = humanDelay(4); return;
            }
            for (int i = 27; i < menu.slots.size(); i++) {
                ItemStack st = menu.getSlot(i).getItem();
                if (st.is(Items.TURTLE_HELMET) || BotUtils.isAnyFinishedPotion(st)) {
                    for (int s = 0; s < 27; s++) {
                        ItemStack targetSt = menu.getSlot(s).getItem();
                        if (targetSt.isEmpty() || (ItemStack.isSameItemSameComponents(st, targetSt) && targetSt.getCount() < maxStack)) {
                            int canMove = Math.min(st.getCount(), maxStack - targetSt.getCount());
                            client.gameMode.handleInventoryMouseClick(menu.containerId, i, 0, ClickType.PICKUP, p);
                            for (int k = 0; k < canMove; k++) client.gameMode.handleInventoryMouseClick(menu.containerId, s, 1, ClickType.PICKUP, p);
                            client.gameMode.handleInventoryMouseClick(menu.containerId, i, 0, ClickType.PICKUP, p);
                            BotConfig.completedCount += canMove; cooldown = humanDelay(3); return;
                        }
                    }
                }
            }
            p.closeContainer(); cooldown = humanDelay(4); state = State.DECIDE; return;
        }
        if (activeStoragePos != null && !fullStorages.contains(activeStoragePos)) currentStoragePos = activeStoragePos;
        else { currentStoragePos = BotUtils.findAvailableStorage(client, p, chunkBox, fullStorages); activeStoragePos = currentStoragePos; }
        if (currentStoragePos == null) { BotConfig.statusText = "Все bocha/шалкеры заполнены!"; return; }
        openBlock(client, p, currentStoragePos);
    }

    private void openBlock(Minecraft client, LocalPlayer p, BlockPos pos) {
        Vec3 center = RotationUtils.getHumanBlockPoint(pos);
        if (p.getEyePosition().distanceTo(center) > 3.2) Pathfinder3D.moveTo(client, p, center, chunkBox, 2.5);
        else {
            BotUtils.stopMove(client);
            if (RotationUtils.aimAt(p, center, 10.0F)) {
                client.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(center, Direction.getNearest(p.getX() - center.x, p.getEyeY() - center.y, p.getZ() - center.z), pos, false));
                p.swing(InteractionHand.MAIN_HAND); cooldown = humanDelay(7);
            }
        }
    }
}
