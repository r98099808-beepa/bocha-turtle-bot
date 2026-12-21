package com.example.turtlefarmer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public class MinerController {
    private static BlockPos currentMineBlock = null;

    public static void reset() { currentMineBlock = null; }

    public static void tickMiner(Minecraft mc, LocalPlayer p, AABB chunkBox) {
        if (BotConfig.workMode == BotConfig.WorkMode.MINE_AREA) {
            tickMineArea(mc, p);
        } else if (BotConfig.workMode == BotConfig.WorkMode.MINE_ORES) {
            tickMineOres(mc, p);
        }
    }

    private static void tickMineArea(Minecraft mc, LocalPlayer p) {
        if (BotConfig.minePos1 == null || BotConfig.minePos2 == null) {
            BotConfig.statusText = "Задай Точку 1 и 2 в меню!";
            return;
        }
        int minX = Math.min(BotConfig.minePos1.getX(), BotConfig.minePos2.getX());
        int maxX = Math.max(BotConfig.minePos1.getX(), BotConfig.minePos2.getX());
        int minY = Math.min(BotConfig.minePos1.getY(), BotConfig.minePos2.getY());
        int maxY = Math.max(BotConfig.minePos1.getY(), BotConfig.minePos2.getY());
        int minZ = Math.min(BotConfig.minePos1.getZ(), BotConfig.minePos2.getZ());
        int maxZ = Math.max(BotConfig.minePos1.getZ(), BotConfig.minePos2.getZ());

        if (currentMineBlock == null || mc.level.getBlockState(currentMineBlock).isAir() || mc.level.getBlockState(currentMineBlock).liquid()) {
            currentMineBlock = null;
            // Копаем строго сверху вниз (от maxY к minY), чтобы не падать в ямы
            for (int y = maxY; y >= minY; y--) {
                double bestDist = Double.MAX_VALUE;
                for (int x = minX; x <= maxX; x++) {
                    for (int z = minZ; z <= maxZ; z++) {
                        BlockPos pos = new BlockPos(x, y, z);
                        BlockState st = mc.level.getBlockState(pos);
                        if (!st.isAir() && !st.liquid() && st.getDestroySpeed(mc.level, pos) >= 0) {
                            double d = p.distanceToSqr(Vec3.atCenterOf(pos));
                            if (d < bestDist) { bestDist = d; currentMineBlock = pos; }
                        }
                    }
                }
                if (currentMineBlock != null) break;
            }
        }

        if (currentMineBlock == null) {
            BotUtils.stopMove(mc);
            BotConfig.enabled = false;
            BotConfig.statusText = "Зона выкопана!";
            return;
        }
        BotConfig.statusText = "Копаю зону: " + currentMineBlock.toShortString();
        AABB workBox = new AABB(minX - 6, minY - 6, minZ - 6, maxX + 6, maxY + 6, maxZ + 6);
        mineSingleBlock(mc, p, currentMineBlock, workBox);
    }

    private static void tickMineOres(Minecraft mc, LocalPlayer p) {
        AABB scan = p.getBoundingBox().inflate(24, 14, 24);
        if (currentMineBlock == null || !BotUtils.isTargetOre(mc.level.getBlockState(currentMineBlock))) {
            currentMineBlock = BotUtils.findBlock(mc, p, scan, pos -> BotUtils.isTargetOre(mc.level.getBlockState(pos)) && !isNearLava(mc, pos));
        }
        if (currentMineBlock == null) {
            BotUtils.stopMove(mc);
            BotConfig.statusText = "Руды рядом не найдены";
            return;
        }
        BotConfig.statusText = "Добыча руды: " + currentMineBlock.toShortString();
        mineSingleBlock(mc, p, currentMineBlock, scan);
    }

    private static boolean isNearLava(Minecraft mc, BlockPos pos) {
        for (Direction dir : Direction.values()) {
            if (mc.level.getBlockState(pos.relative(dir)).is(Blocks.LAVA)) return true;
        }
        return false;
    }

    private static void mineSingleBlock(Minecraft mc, LocalPlayer p, BlockPos pos, AABB bounds) {
        Vec3 center = RotationUtils.getHumanBlockPoint(pos);
        if (p.getEyePosition().distanceTo(center) > 3.6 || !RotationUtils.canSeeBlock(mc, p, pos)) {
            Pathfinder3D.moveTo(mc, p, center, bounds, 2.8);
        } else {
            BotUtils.stopMove(mc);
            BlockState st = mc.level.getBlockState(pos);
            BotUtils.selectBestTool(p, st);
            if (RotationUtils.aimAt(p, center, 10.0F) && mc.gameMode != null) {
                mc.gameMode.continueDestroyBlock(pos, Direction.getNearest(p.getX() - center.x, p.getEyeY() - center.y, p.getZ() - center.z));
                p.swing(InteractionHand.MAIN_HAND);
            }
        }
    }
}
