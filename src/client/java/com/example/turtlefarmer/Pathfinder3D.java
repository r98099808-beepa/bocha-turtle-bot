package com.example.turtlefarmer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import java.util.*;

public class Pathfinder3D {
    private static List<BlockPos> currentPath = new ArrayList<>();
    private static BlockPos lastGoal = null;
    private static int pathIndex = 0, recalcCooldown = 0;

    public static void clear() { currentPath.clear(); lastGoal = null; pathIndex = 0; }

    private static boolean isWalkable(Level lvl, BlockPos pos) {
        BlockState feet = lvl.getBlockState(pos);
        BlockState head = lvl.getBlockState(pos.above());
        BlockState floor = lvl.getBlockState(pos.below());
        if (feet.getBlock() instanceof LadderBlock || head.getBlock() instanceof LadderBlock) return true;
        boolean feetPass = feet.getCollisionShape(lvl, pos).isEmpty() || feet.getBlock() instanceof DoorBlock || feet.getBlock() instanceof TrapDoorBlock;
        boolean headPass = head.getCollisionShape(lvl, pos.above()).isEmpty() || head.getBlock() instanceof DoorBlock;
        boolean solidFloor = !floor.getCollisionShape(lvl, pos.below()).isEmpty() || floor.getBlock() instanceof LadderBlock || floor.is(Blocks.WATER);
        return feetPass && headPass && solidFloor;
    }

    public static List<BlockPos> findPath(Level lvl, BlockPos start, BlockPos goal, AABB bounds) {
        PriorityQueue<Node> open = new PriorityQueue<>(Comparator.comparingDouble(n -> n.f));
        Map<BlockPos, Double> gScore = new HashMap<>();
        Map<BlockPos, BlockPos> cameFrom = new HashMap<>();
        open.add(new Node(start, 0, start.distSqr(goal)));
        gScore.put(start, 0.0);

        int steps = 0;
        while (!open.isEmpty() && steps++ < 1800) {
            Node cur = open.poll();
            if (cur.pos.distSqr(goal) <= 4) {
                List<BlockPos> path = new ArrayList<>();
                BlockPos c = cur.pos;
                while (c != null) { path.add(c); c = cameFrom.get(c); }
                Collections.reverse(path);
                return path;
            }
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dz == 0) continue;
                    if (dx != 0 && dz != 0) continue; // Строго по осям, чтобы не срезать углы и не врезаться в стены
                    for (int dy = -1; dy <= 1; dy++) {
                        BlockPos next = cur.pos.offset(dx, dy, dz);
                        if (!bounds.contains(Vec3.atCenterOf(next))) continue;
                        if (!isWalkable(lvl, next)) continue;
                        double tentativeG = gScore.getOrDefault(cur.pos, 1e9) + (dy != 0 ? 1.4 : 1.0);
                        if (tentativeG < gScore.getOrDefault(next, 1e9)) {
                            cameFrom.put(next, cur.pos);
                            gScore.put(next, tentativeG);
                            open.add(new Node(next, tentativeG, tentativeG + Math.sqrt(next.distSqr(goal))));
                        }
                    }
                }
            }
        }
        return Collections.emptyList();
    }

    private record Node(BlockPos pos, double g, double f) {}
    public static void moveTo(Minecraft mc, LocalPlayer p, Vec3 targetVec, AABB bounds, double stopDist) {
        if (p.getEyePosition().distanceTo(targetVec) <= stopDist && Math.abs(p.getY() - targetVec.y) < 1.8) {
            BotUtils.stopMove(mc);
            return;
        }
        BlockPos goalBlock = BlockPos.containing(targetVec);
        if (recalcCooldown > 0) recalcCooldown--;
        if (lastGoal == null || lastGoal.distSqr(goalBlock) > 2 || currentPath.isEmpty() || recalcCooldown == 0) {
            currentPath = findPath(mc.level, p.blockPosition(), goalBlock, bounds);
            lastGoal = goalBlock;
            pathIndex = 0;
            recalcCooldown = 25;
        }

        Vec3 nextTarget = targetVec;
        if (!currentPath.isEmpty() && pathIndex < currentPath.size()) {
            BlockPos wp = currentPath.get(pathIndex);
            if (p.blockPosition().distSqr(wp) <= 1 && Math.abs(p.getY() - wp.getY()) <= 1.2) pathIndex++;
            if (pathIndex < currentPath.size()) {
                BlockPos activeWp = currentPath.get(pathIndex);
                // Авто-открытие дверей и люков в комнатах
                for (BlockPos check : new BlockPos[]{activeWp, activeWp.above(), p.blockPosition().relative(p.getDirection())}) {
                    BlockState st = mc.level.getBlockState(check);
                    if ((st.getBlock() instanceof DoorBlock && !st.getValue(DoorBlock.OPEN)) ||
                        (st.getBlock() instanceof TrapDoorBlock && !st.getValue(TrapDoorBlock.OPEN))) {
                        if (mc.gameMode != null) {
                            mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(check), Direction.UP, check, false));
                            p.swing(InteractionHand.MAIN_HAND);
                        }
                    }
                }
                nextTarget = Vec3.atBottomCenterOf(activeWp).add(0, 0.2, 0);
            }
        }

        RotationUtils.aimAt(p, new Vec3(nextTarget.x, p.getEyeY(), nextTarget.z), 7.5F);
        RotationUtils.applyMoveFix(mc, p, nextTarget);

        // Подъём по лестницам и прыжок на ступеньки/блоки
        BlockState atFeet = mc.level.getBlockState(p.blockPosition());
        BlockState atHead = mc.level.getBlockState(p.blockPosition().above());
        boolean onLadder = atFeet.getBlock() instanceof LadderBlock || atHead.getBlock() instanceof LadderBlock;
        if (onLadder) {
            mc.options.keyJump.setDown(nextTarget.y >= p.getY());
            mc.options.keyShift.setDown(nextTarget.y < p.getY() - 0.5);
        } else {
            mc.options.keyShift.setDown(false);
            mc.options.keyJump.setDown(p.horizontalCollision && p.onGround());
        }
    }
}
