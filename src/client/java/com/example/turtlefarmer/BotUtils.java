package com.example.turtlefarmer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.*;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.*;
import java.util.function.Predicate;

public class BotUtils {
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
        for (BotConfig.PotionType t : BotConfig.PotionType.values()) if (isBrewCompleteFor(s, t)) return true;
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

    public static BlockPos findNamedBarrel(Minecraft c, LocalPlayer p, AABB b, String name, Set<BlockPos> exclude) {
        return findBlock(c, p, b, pos -> {
            if (exclude != null && exclude.contains(pos)) return false;
            if (c.level.getBlockState(pos).getBlock() instanceof BarrelBlock) {
                BlockEntity be = c.level.getBlockEntity(pos);
                return be instanceof BarrelBlockEntity barrel && barrel.hasCustomName() && name.equals(barrel.getCustomName().getString());
            }
            return false;
        });
    }

    public static BlockPos findAvailableStorage(Minecraft c, LocalPlayer p, AABB b, Set<BlockPos> fullStorages) {
        BlockPos bocha = findNamedBarrel(c, p, b, "bocha", fullStorages);
        if (bocha != null) return bocha;
        return findBlock(c, p, b, pos -> !fullStorages.contains(pos) && c.level.getBlockState(pos).getBlock() instanceof ShulkerBoxBlock);
    }

    public static BlockPos findMatureWart(Minecraft c, LocalPlayer p, AABB b) { return findBlock(c, p, b, pos -> c.level.getBlockState(pos).is(Blocks.NETHER_WART) && c.level.getBlockState(pos).getValue(NetherWartBlock.AGE) >= 3); }
    public static BlockPos findEmptySoulSand(Minecraft c, LocalPlayer p, AABB b) { return findBlock(c, p, b, pos -> c.level.getBlockState(pos).is(Blocks.SOUL_SAND) && c.level.getBlockState(pos.above()).isAir()); }
    public static BlockPos findSugarCane(Minecraft c, LocalPlayer p, AABB b) { return findBlock(c, p, b, pos -> c.level.getBlockState(pos).is(Blocks.SUGAR_CANE) && c.level.getBlockState(pos.below()).is(Blocks.SUGAR_CANE)); }
    public static BlockPos findChest(Minecraft c, LocalPlayer p, AABB b, Set<BlockPos> checked) { return findBlock(c, p, b, pos -> !checked.contains(pos) && c.level.getBlockState(pos).getBlock() instanceof ChestBlock); }
    public static BlockPos findCraftingTable(Minecraft c, LocalPlayer p, AABB b) { return findBlock(c, p, b, pos -> c.level.getBlockState(pos).is(Blocks.CRAFTING_TABLE)); }
    public static BlockPos findWater(Minecraft c, LocalPlayer p, AABB b) { return findBlock(c, p, b, pos -> c.level.getBlockState(pos).is(Blocks.WATER) || c.level.getBlockState(pos).is(Blocks.WATER_CAULDRON)); }
    public static BlockPos findSpawner(Minecraft c, LocalPlayer p, AABB b) { return findBlock(c, p, b, pos -> c.level.getBlockState(pos).is(Blocks.SPAWNER)); }

    public static boolean isTargetOre(BlockState st) {
        Block bl = st.getBlock();
        if (BotConfig.mineDiamond && (bl == Blocks.DIAMOND_ORE || bl == Blocks.DEEPSLATE_DIAMOND_ORE)) return true;
        if (BotConfig.mineDebris && bl == Blocks.ANCIENT_DEBRIS) return true;
        if (BotConfig.mineGold && (bl == Blocks.GOLD_ORE || bl == Blocks.DEEPSLATE_GOLD_ORE || bl == Blocks.NETHER_GOLD_ORE)) return true;
        if (BotConfig.mineIron && (bl == Blocks.IRON_ORE || bl == Blocks.DEEPSLATE_IRON_ORE)) return true;
        if (BotConfig.mineRedstone && (bl == Blocks.REDSTONE_ORE || bl == Blocks.DEEPSLATE_REDSTONE_ORE)) return true;
        return BotConfig.mineQuartz && bl == Blocks.NETHER_QUARTZ_ORE;
    }

    public static void selectBestTool(LocalPlayer p, BlockState state) {
        float bestSpeed = 1.0F;
        int bestSlot = p.getInventory().selected;
        for (int i = 0; i < 9; i++) {
            ItemStack st = p.getInventory().getItem(i);
            if (st.isDamageableItem() && st.getMaxDamage() - st.getDamageValue() <= 12) continue;
            float sp = st.getDestroySpeed(state);
            if (sp > bestSpeed) { bestSpeed = sp; bestSlot = i; }
        }
        p.getInventory().selected = bestSlot;
    }

    public static void selectBestSword(LocalPlayer p) {
        int bestSlot = p.getInventory().selected;
        int bestScore = 0;
        for (int i = 0; i < 9; i++) {
            Item it = p.getInventory().getItem(i).getItem();
            int score = (it == Items.NETHERITE_SWORD) ? 5 : (it == Items.DIAMOND_SWORD) ? 4 : (it == Items.IRON_SWORD) ? 3 : (it == Items.STONE_SWORD) ? 2 : 0;
            if (score > bestScore) { bestScore = score; bestSlot = i; }
        }
        p.getInventory().selected = bestSlot;
    }

    public static void stopMove(Minecraft c) {
        c.options.keyUp.setDown(false);
        c.options.keyJump.setDown(false);
        c.options.keyRight.setDown(false);
        c.options.keyShift.setDown(false);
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
