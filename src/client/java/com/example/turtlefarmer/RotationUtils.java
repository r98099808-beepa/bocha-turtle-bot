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
        double dx = target.x - p.getX(), dy = target.y - p.getEyeY(), dz = target.z - p.getZ();
        double xz = Math.sqrt(dx * dx + dz * dz);
        float targetYaw = (float) (Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0F;
        float targetPitch = (float) (-(Mth.atan2(dy, xz) * (180.0 / Math.PI)));

        float yawDiff = Mth.wrapDegrees(targetYaw - p.getYRot());
        float pitchDiff = Mth.wrapDegrees(targetPitch - p.getXRot());

        // Кривая Безье (S-образное замедление в конце) + микро-дрожание руки
        float factor = Mth.clamp((Math.abs(yawDiff) + Math.abs(pitchDiff)) / 45.0F, 0.18F, 0.42F);
        float stepYaw = Mth.clamp(yawDiff * factor, -speedLimit, speedLimit);
        float stepPitch = Mth.clamp(pitchDiff * factor, -speedLimit, speedLimit);

        if (Math.abs(yawDiff) > 0.5F) stepYaw += (RNG.nextFloat() - 0.5F) * 0.18F;
        if (Math.abs(pitchDiff) > 0.5F) stepPitch += (RNG.nextFloat() - 0.5F) * 0.14F;

        // Округление под реальный шаг чувствительности мыши (GCD) для CheatMine/Grim
        double sens = Minecraft.getInstance().options.sensitivity().get() * 0.6 + 0.2;
        double gcd = sens * sens * sens * 1.2;
        if (gcd > 0.0001) {
            stepYaw = (float) (Math.round(stepYaw / gcd) * gcd);
            stepPitch = (float) (Math.round(stepPitch / gcd) * gcd);
        }

        p.setYRot(p.getYRot() + stepYaw);
        p.setXRot(Mth.clamp(p.getXRot() + stepPitch, -90.0F, 90.0F));
        return Math.abs(yawDiff) < 4.5F && Math.abs(pitchDiff) < 4.5F;
    }
}
