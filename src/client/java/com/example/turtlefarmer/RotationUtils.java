package com.example.turtlefarmer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import java.util.Random;

public class RotationUtils {
    private static final Random RNG = new Random();
    private static BlockPos lastTargetBlock = null;
    private static Vec3 aimOffset = Vec3.ZERO;

    public static Vec3 getHumanBlockPoint(BlockPos pos) {
        if (!pos.equals(lastTargetBlock)) {
            lastTargetBlock = pos.immutable();
            aimOffset = new Vec3((RNG.nextDouble() - 0.5) * 0.28, (RNG.nextDouble() - 0.5) * 0.28, (RNG.nextDouble() - 0.5) * 0.28);
        }
        return Vec3.atCenterOf(pos).add(aimOffset);
    }

    public static boolean aimAt(LocalPlayer p, Vec3 target, float speedLimit) {
        float limit = Math.min(speedLimit, BotConfig.rotationSpeed + 2.0F);
        double dx = target.x - p.getX(), dy = target.y - p.getEyeY(), dz = target.z - p.getZ();
        float targetYaw = (float) (Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0F;
        float targetPitch = (float) (-(Mth.atan2(dy, Math.sqrt(dx * dx + dz * dz)) * (180.0 / Math.PI)));
        float yawDiff = Mth.wrapDegrees(targetYaw - p.getYRot());
        float pitchDiff = Mth.wrapDegrees(targetPitch - p.getXRot());
        if (BotConfig.sprintFix && Math.abs(yawDiff) > 35.0F) p.setSprinting(false);
        float factor = Mth.clamp((Math.abs(yawDiff) + Math.abs(pitchDiff)) / 45.0F, 0.22F, 0.48F);
        float stepYaw = Mth.clamp(yawDiff * factor, -limit, limit);
        float stepPitch = Mth.clamp(pitchDiff * factor, -limit, limit);
        if (BotConfig.cameraJitter) {
            if (Math.abs(yawDiff) > 0.5F) stepYaw += (RNG.nextFloat() - 0.5F) * 0.22F;
            if (Math.abs(pitchDiff) > 0.5F) stepPitch += (RNG.nextFloat() - 0.5F) * 0.16F;
        }
        double sens = Minecraft.getInstance().options.sensitivity().get() * 0.6 + 0.2;
        double gcd = Math.min(0.6, sens * sens * sens * 1.2);
        if (gcd > 0.0001) { stepYaw = (float) (Math.round(stepYaw / gcd) * gcd); stepPitch = (float) (Math.round(stepPitch / gcd) * gcd); }
        p.setYRot(p.getYRot() + stepYaw);
        p.setXRot(Mth.clamp(p.getXRot() + stepPitch, -89.5F, 89.5F));
        p.yHeadRot = p.getYRot();
        return Math.abs(yawDiff) < 4.5F && Math.abs(pitchDiff) < 4.5F;
    }

    public static void applyMoveFix(Minecraft mc, LocalPlayer p, Vec3 target) {
        if (!BotConfig.moveFix) { mc.options.keyUp.setDown(true); return; }
        float moveYaw = (float) (Mth.atan2(target.z - p.getZ(), target.x - p.getX()) * (180.0 / Math.PI)) - 90.0F;
        float diff = Mth.wrapDegrees(moveYaw - p.getYRot());
        double rad = Math.toRadians(diff);
        double forward = Math.cos(rad), strafe = -Math.sin(rad);
        mc.options.keyUp.setDown(forward > 0.35);
        mc.options.keyDown.setDown(forward < -0.35);
        mc.options.keyLeft.setDown(strafe > 0.35);
        mc.options.keyRight.setDown(strafe < -0.35);
        if (BotConfig.sprintFix && (forward <= 0.35 || Math.abs(diff) > 35.0F)) p.setSprinting(false);
    }


    public static boolean canSeeBlock(Minecraft mc, LocalPlayer p, BlockPos pos) {
        if (mc.level == null) return false;
        Vec3 eye = p.getEyePosition();
        Vec3 target = Vec3.atCenterOf(pos);
        var hit = mc.level.clip(new net.minecraft.world.level.ClipContext(
            eye, target,
            net.minecraft.world.level.ClipContext.Block.OUTLINE,
            net.minecraft.world.level.ClipContext.Fluid.NONE,
            p
        ));
        return hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS || hit.getBlockPos().equals(pos);
    }

    public static void resetMove(Minecraft mc) {
        mc.options.keyUp.setDown(false); mc.options.keyDown.setDown(false);
        mc.options.keyLeft.setDown(false); mc.options.keyRight.setDown(false);
    }
}