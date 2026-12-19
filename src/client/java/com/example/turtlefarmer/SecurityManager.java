package com.example.turtlefarmer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.Comparator;
import java.util.List;

public class SecurityManager {
    public static boolean panicActive = false;
    public static boolean raidMode = false;
    private static boolean alertSent = false;
    private static int panicTicks = 0;

    public static void reset() { panicActive = false; raidMode = false; alertSent = false; panicTicks = 0; }

    public static void onExplosionSound(Minecraft mc) {
        if (!BotConfig.enabled || !BotConfig.antiTntEnabled || mc.player == null) return;
        triggerPanic(mc, mc.player, true, "РЕЙД!!! Взрывы ТНТ на базе!");
    }

    public static boolean tickSecurity(Minecraft mc, LocalPlayer p, AABB chunkBox) {
        if (panicActive) {
            handleEvacuation(mc, p, chunkBox);
            return true;
        }
        if (BotConfig.antiTntEnabled) {
            for (Entity e : mc.level.entitiesForRendering()) {
                if ((e instanceof PrimedTnt || e instanceof EndCrystal) && e.distanceTo(p) <= 45.0F) {
                    triggerPanic(mc, p, true, "РЕЙД!!! Обнаружен ТНТ/кристалл на базе!");
                    return true;
                }
            }
        }
        if (BotConfig.autoLeaveEnabled) {
            for (Player other : mc.level.players()) {
                if (other == p || !other.isAlive()) continue;
                String name = other.getName().getString();
                if (BotConfig.isFriend(name)) continue;

                int gearLevel = evaluateGear(other); // 2 = Топер, 1 = Средний, 0 = Голяк
                int triggerDist = (gearLevel == 2) ? BotConfig.distTopGear : (gearLevel == 1) ? BotConfig.distMidGear : BotConfig.distNaked;
                double dist = p.distanceTo(other);
                if (triggerDist > 0 && dist <= triggerDist) {
                    String msg = (gearLevel == 2)
                        ? "Топер " + name + " рядом с базой! (" + (int) dist + "м)"
                        : "Игрок " + name + " рядом с базой! (" + (int) dist + "м)";
                    triggerPanic(mc, p, false, msg);
                    return true;
                }
            }
        }
        return false;
    }

    private static int evaluateGear(Player target) {
        int level = 0;
        for (ItemStack armor : target.getArmorSlots()) {
            Item it = armor.getItem();
            if (it == Items.ELYTRA || it == Items.NETHERITE_HELMET || it == Items.NETHERITE_CHESTPLATE || it == Items.NETHERITE_LEGGINGS || it == Items.NETHERITE_BOOTS ||
                it == Items.DIAMOND_HELMET || it == Items.DIAMOND_CHESTPLATE || it == Items.DIAMOND_LEGGINGS || it == Items.DIAMOND_BOOTS) {
                return 2;
            }
            if (!armor.isEmpty()) level = Math.max(level, 1);
        }
        return level;
    }
    private static void triggerPanic(Minecraft mc, LocalPlayer p, boolean isRaid, String alertText) {
        panicActive = true;
        raidMode = isRaid;
        panicTicks = 0;
        if (mc.screen != null) p.closeContainer();
        BotUtils.stopMove(mc);
        BotConfig.statusText = isRaid ? "РЕЙД ТНТ! ЭВАКУАЦИЯ!" : "ТРЕВОГА! УХОЖУ!";
        if (!alertSent && BotConfig.defenderNick != null && !BotConfig.defenderNick.isBlank()) {
            alertSent = true;
            p.connection.sendCommand("msg " + BotConfig.defenderNick.trim() + " " + alertText);
        }
    }

    private static void handleEvacuation(Minecraft mc, LocalPlayer p, AABB chunkBox) {
        panicTicks++;
        if (panicTicks > 160) { executeLeave(mc, p); return; } // Страховка: макс 8 сек на сборы

        if (!raidMode && BotConfig.leaveAction == BotConfig.LeaveAction.INSTANT) {
            executeLeave(mc, p);
            return;
        }

        // Подбираем выпавшие шалкер-боксы в радиусе 6 блоков
        List<ItemEntity> shulkerDrops = mc.level.getEntitiesOfClass(ItemEntity.class, chunkBox,
            i -> i.isAlive() && i.getItem().getItem() instanceof BlockItem bi && bi.getBlock() instanceof ShulkerBoxBlock);
        if (!shulkerDrops.isEmpty()) {
            ItemEntity nearest = shulkerDrops.stream().min(Comparator.comparingDouble(p::distanceToSqr)).orElse(null);
            if (nearest != null) {
                Pathfinder3D.moveTo(mc, p, nearest.position(), chunkBox, 0.6);
                return;
            }
        }

        // При ТНТ или режиме SHULKERS/VALUABLES сбиваем все шалкеры в рабочем чанке
        if (raidMode || BotConfig.leaveAction == BotConfig.LeaveAction.SHULKERS || BotConfig.leaveAction == BotConfig.LeaveAction.VALUABLES) {
            BlockPos shulkerPos = BotUtils.findBlock(mc, p, chunkBox, pos -> mc.level.getBlockState(pos).getBlock() instanceof ShulkerBoxBlock);
            if (shulkerPos != null) {
                Vec3 center = Vec3.atCenterOf(shulkerPos);
                if (p.getEyePosition().distanceTo(center) > 3.2) {
                    Pathfinder3D.moveTo(mc, p, center, chunkBox, 2.5);
                } else {
                    BotUtils.stopMove(mc);
                    BotUtils.selectBestTool(p, mc.level.getBlockState(shulkerPos));
                    RotationUtils.aimAt(p, center, 18.0F);
                    mc.gameMode.continueDestroyBlock(shulkerPos, Direction.UP);
                    p.swing(InteractionHand.MAIN_HAND);
                }
                return;
            }
        }

        executeLeave(mc, p);
    }

    public static void executeLeave(Minecraft mc, LocalPlayer p) {
        BotUtils.stopMove(mc);
        BotConfig.enabled = false;
        panicActive = false;
        BotConfig.statusText = "Лив выполнен!";
        if (BotConfig.leaveMethod == BotConfig.LeaveMethod.SPAWN) {
            p.connection.sendCommand("spawn");
        } else if (BotConfig.leaveMethod == BotConfig.LeaveMethod.HOME) {
            String cmd = BotConfig.customLeaveCmd.startsWith("/") ? BotConfig.customLeaveCmd.substring(1) : BotConfig.customLeaveCmd;
            p.connection.sendCommand(cmd);
        } else if (mc.getConnection() != null) {
            mc.getConnection().getConnection().disconnect(Component.literal("§c[by_roma_brew] Автолив сработал!"));
        }
    }
}
