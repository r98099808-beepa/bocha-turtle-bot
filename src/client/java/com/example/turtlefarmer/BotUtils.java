package com.example.turtlefarmer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.*;
import java.util.function.Predicate;

public class BotUtils {
    private static int stuckTicks = 0;
    private static Vec3 lastPos = Vec3.ZERO;

    public static int countItem(LocalPlayer p, Item item) {
        int t = 0;
        for (int i = 0; i < 36; i++) if (p.getInventory().getItem(i).is(item)) t += p.getInventory().getItem(i).getCount();
        return t;
    }

    public static int countWaterBottles(LocalPlayer p) {
        int t = 0;
        for (int i = 0; i < 36; i++) if (isWaterBottle(p.getInventory().getItem(i))) t += p.getInventory().getItem(i).getCount();
        return t;
    }

    public static boolean isWaterBottle(ItemStack s) {
        if (!s.is(Items.POTION)) return false;
        PotionContents c = s.get(DataComponents.POTION_CONTENTS);
        return c != null && c.is(Potions.WATER);
    }

    public static boolean isPotionOfType(ItemStack s, BotConfig.PotionType type) {
        if (!s.is(Items.POTION) && !s.is(Items.SPLASH_POTION)) return false;
        PotionContents c = s.get(DataComponents.POTION_CONTENTS);
        if (c == null) return false;
        return switch (type) {
            case TURTLE -> c.is(Potions.TURTLE_MASTER) || c.is(Potions.LONG_TURTLE_MASTER) || c.is(Potions.STRONG_TURTLE_MASTER);
            case SPEED -> c.is(Potions.SWIFTNESS) || c.is(Potions.LONG_SWIFTNESS) || c.is(Potions.STRONG_SWIFTNESS);
            case STRENGTH -> c.is(Potions.STRENGTH) || c.is(Potions.LONG_STRENGTH) || c.is(Potions.STRONG_STRENGTH);
            case FIRE_RESISTANCE -> c.is(Potions.FIRE_RESISTANCE) || c.is(Potions.LONG_FIRE_RESISTANCE);
        };
    }

    public static boolean isBrewCompleteFor(ItemStack s, BotConfig.PotionType type) {
        if (!isPotionOfType(s, type)) return false;
        if (BotConfig.splash && !s.is(Items.SPLASH_POTION)) return false;
        PotionContents c = s.get(DataComponents.POTION_CONTENTS);
        if (c == null) return false;
        BotConfig.BrewMode m = BotConfig.getModeFor(type);
        if (m == BotConfig.BrewMode.STRONG) return c.is(Potions.STRONG_TURTLE_MASTER) || c.is(Potions.STRONG_SWIFTNESS) || c.is(Potions.STRONG_STRENGTH);
        if (m == BotConfig.BrewMode.EXTENDED) return c.is(Potions.LONG_TURTLE_MASTER) || c.is(Potions.LONG_SWIFTNESS) || c.is(Potions.LONG_STRENGTH) || c.is(Potions.LONG_FIRE_RESISTANCE);
        return true;
    }

    public static boolean isAnyFinishedPotion(ItemStack s) {
        for (BotConfig.PotionType t : BotConfig.PotionType.values()) {
            if (isBrewCompleteFor(s, t)) return true;
        }
        return false;
    }

    public static int countFinishedPotions(LocalPlayer p) {
        int t = 0;
        for (int i = 0; i < 36; i++) if (isAnyFinishedPotion(p.getInventory().getItem(i))) t += p.getInventory().getItem(i).getCount();
        return t;
    }

    public static BlockPos findBlock(Minecraft c, LocalPlayer p, AABB b, Predicate<BlockPos> f) {
        BlockPos best = null;
        double dist = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed((int)Math.floor(b.minX), (int)Math.floor(b.minY), (int)Math.floor(b.minZ), (int)Math.floor(b.maxX)-1, (int)Math.floor(b.maxY), (int)Math.floor(b.maxZ)-1)) {
            if (f.test(pos)) {
                double d = p.distanceToSqr(Vec3.atCenterOf(pos));
                if (d < dist) { dist = d; best = pos.immutable(); }
            }
        }
        return best;
    }

    public static List<BlockPos> findAllBrewingStands(Minecraft c, LocalPlayer p, AABB b) {
        List<BlockPos> list = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed((int)Math.floor(b.minX), (int)Math.floor(b.minY), (int)Math.floor(b.minZ), (int)Math.floor(b.maxX)-1, (int)Math.floor(b.maxY), (int)Math.floor(b.maxZ)-1)) {
            if (c.level.getBlockState(pos).is(Blocks.BREWING_STAND)) list.add(pos.immutable());
        }
        list.sort(Comparator.comparingDouble(pos -> p.distanceToSqr(Vec3.atCenterOf(pos))));
        return list;
    }

    public static BlockPos findMatureWart(Minecraft c, LocalPlayer p, AABB b) {
        return findBlock(c, p, b, pos -> {
            var st = c.level.getBlockState(pos);
            return st.is(Blocks.NETHER_WART) && st.getValue(NetherWartBlock.AGE) >= 3;
        });
    }

    public static BlockPos findEmptySoulSand(Minecraft c, LocalPlayer p, AABB b) {
        return findBlock(c, p, b, pos -> c.level.getBlockState(pos).is(Blocks.SOUL_SAND) && c.level.getBlockState(pos.above()).isAir());
    }

    public static BlockPos findSugarCane(Minecraft c, LocalPlayer p, AABB b) {
        return findBlock(c, p, b, pos -> c.level.getBlockState(pos).is(Blocks.SUGAR_CANE) && c.level.getBlockState(pos.below()).is(Blocks.SUGAR_CANE));
    }

    public static BlockPos findAvailableStorage(Minecraft c, LocalPlayer p, AABB b, Set<BlockPos> fullStorages) {
        BlockPos bocha = findBlock(c, p, b, pos -> {
            if (fullStorages.contains(pos)) return false;
            if (c.level.getBlockState(pos).getBlock() instanceof BarrelBlock) {
                BlockEntity be = c.level.getBlockEntity(pos);
                return be instanceof BarrelBlockEntity barrel && barrel.hasCustomName() && "bocha".equals(barrel.getCustomName().getString());
            }
            return false;
        });
        if (bocha != null) return bocha;
        return findBlock(c, p, b, pos -> !fullStorages.contains(pos) && c.level.getBlockState(pos).getBlock() instanceof ShulkerBoxBlock);
    }

    public static BlockPos findChest(Minecraft c, LocalPlayer p, AABB b, Set<BlockPos> checked) { return findBlock(c, p, b, pos -> !checked.contains(pos) && c.level.getBlockState(pos).getBlock() instanceof ChestBlock); }
    public static BlockPos findCraftingTable(Minecraft c, LocalPlayer p, AABB b) { return findBlock(c, p, b, pos -> c.level.getBlockState(pos).is(Blocks.CRAFTING_TABLE)); }
    public static BlockPos findWater(Minecraft c, LocalPlayer p, AABB b) { return findBlock(c, p, b, pos -> c.level.getBlockState(pos).is(Blocks.WATER) || c.level.getBlockState(pos).is(Blocks.WATER_CAULDRON)); }

    public static void moveTowards(Minecraft c, LocalPlayer p, Vec3 t, double stop) {
        smoothLookAt(p, new Vec3(t.x, p.getEyeY(), t.z), 16.0F);
        if (p.distanceToSqr(t.x, p.getY(), t.z) > stop * stop) {
            c.options.keyUp.setDown(true);
            if (p.position().distanceToSqr(lastPos) < 0.002) stuckTicks++;
            else stuckTicks = 0;
            lastPos = p.position();
            c.options.keyJump.setDown((p.horizontalCollision || stuckTicks > 25) && p.onGround());
            c.options.keyRight.setDown(stuckTicks > 40 && stuckTicks < 55);
            if (stuckTicks >= 55) stuckTicks = 0;
        } else stopMove(c);
    }

    public static void stopMove(Minecraft c) {
        c.options.keyUp.setDown(false);
        c.options.keyJump.setDown(false);
        c.options.keyRight.setDown(false);
        stuckTicks = 0;
    }

    public static boolean smoothLookAt(LocalPlayer p, Vec3 t, float maxTurn) {
        double dx = t.x - p.getX(), dy = t.y - p.getEyeY(), dz = t.z - p.getZ(), xz = Math.sqrt(dx * dx + dz * dz);
        float targetYaw = (float)(Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0F;
        float targetPitch = (float)(-(Mth.atan2(dy, xz) * (180.0 / Math.PI)));
        float yawDiff = Mth.wrapDegrees(targetYaw - p.getYRot());
        float pitchDiff = Mth.wrapDegrees(targetPitch - p.getXRot());
        float limit = Math.min(maxTurn, 6.0F);
        float stepYaw = Mth.clamp(yawDiff * 0.28F, -limit, limit);
        float stepPitch = Mth.clamp(pitchDiff * 0.28F, -limit, limit);
        if (Math.abs(stepYaw) < 0.4F && Math.abs(yawDiff) >= 0.4F) stepYaw = Math.copySign(0.4F, yawDiff);
        if (Math.abs(stepPitch) < 0.4F && Math.abs(pitchDiff) >= 0.4F) stepPitch = Math.copySign(0.4F, pitchDiff);
        p.setYRot(p.getYRot() + stepYaw);
        p.setXRot(Mth.clamp(p.getXRot() + stepPitch, -90.0F, 90.0F));
        return Math.abs(yawDiff) < 10.0F && Math.abs(pitchDiff) < 10.0F;
    }

    public static boolean selectHotbar(LocalPlayer p, Item item) {
        Minecraft mc = Minecraft.getInstance();
        for (int i = 0; i < 9; i++) if (p.getInventory().getItem(i).is(item)) { p.getInventory().selected = i; return true; }
        if (mc.gameMode != null) {
            for (int i = 9; i < 36; i++) {
                if (p.getInventory().getItem(i).is(item)) {
                    mc.gameMode.handleInventoryMouseClick(p.inventoryMenu.containerId, i, p.getInventory().selected, ClickType.SWAP, p);
                    return true;
                }
            }
        }
        return false;
    }
}
