package dev.juaanp.barehanded.physics;

import dev.juaanp.barehanded.config.ServerConfig;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

public class GrabExhaustionSystem {

public static void applyExhaustion(Player player, GrabSession grab, double tension, double actualMaxForce, boolean suspendPhysics) {
    if (!ServerConfig.INSTANCE.enableExhaustion || player.isCreative() || player.isSpectator() || player.level().getDifficulty() == net.minecraft.world.Difficulty.PEACEFUL) return;

    if (!Double.isFinite(tension) || !Double.isFinite(actualMaxForce)) return;

    double mass = grab.subLevel.getMassTracker().getMass();
    if (!Double.isFinite(mass) || mass <= 0.0) return;

    double objectWeight = mass * ServerConfig.INSTANCE.physicsGravity;
    double freeWeightN = ServerConfig.INSTANCE.exhaustionPassiveThreshold;
    double effectiveWeight = Math.max(0.0, objectWeight - freeWeightN);

    double weightDenom = Math.max(1.0, actualMaxForce - freeWeightN);
    double weightRatio = Double.isFinite(weightDenom) ? Mth.clamp(effectiveWeight / weightDenom, 0.0, 1.0) : 0.0;

    double supportFactor = suspendPhysics ? 0.0 : 1.0;
    Vector3d currentActualGrabBlockPos = grab.subLevel.logicalPose().transformPosition(new Vector3d(grab.localPivot));
    if (!Double.isFinite(currentActualGrabBlockPos.y)) return;
    Vec3 blockPos = new Vec3(currentActualGrabBlockPos.x, currentActualGrabBlockPos.y, currentActualGrabBlockPos.z);

    double relativeHeight = blockPos.y - player.getY();
    if (relativeHeight < ServerConfig.INSTANCE.exhaustionSupportHeightThreshold && supportFactor > 0) {
        supportFactor *= ServerConfig.INSTANCE.exhaustionLowSupportMultiplier;
    }

    double baseEffort = weightRatio * supportFactor;
    double blockSpeed = grab.subLevel.latestLinearVelocity.length();
    double refSpeed = ServerConfig.INSTANCE.exhaustionKineticReferenceSpeed;
    double kineticRatio = (Double.isFinite(blockSpeed) && Double.isFinite(refSpeed) && refSpeed > 1.0E-6)
            ? Mth.clamp(blockSpeed / refSpeed, 0.0, 1.0)
            : 0.0;
    double kineticEffort = kineticRatio * weightRatio;

    double tensionEffort = 0.0;
    double maxAllowedDist = grab.distance + ServerConfig.INSTANCE.armStretchTolerance;
    double maxOverStretch = ServerConfig.INSTANCE.exhaustionMaxOverStretch;
    if (tension > maxAllowedDist && Double.isFinite(maxOverStretch) && maxOverStretch > 1.0E-6) {
        double overStretch = Math.min(tension - maxAllowedDist, maxOverStretch);
        tensionEffort = (overStretch / maxOverStretch) * weightRatio;
    }

    double exertionRatio = Mth.clamp(baseEffort + kineticEffort + tensionEffort, 0.0, 1.0);

    if (Double.isFinite(exertionRatio) && exertionRatio > 0.001) {
        double dX = player.getX() - player.xo;
        double dY = player.getY() - player.yo;
        double dZ = player.getZ() - player.zo;
        double horizontalSpeed = Math.sqrt(dX * dX + dZ * dZ);
        double verticalSpeed = Math.max(0.0, dY);
        double weightedSpeed = horizontalSpeed + (verticalSpeed * ServerConfig.INSTANCE.exhaustionVerticalWeightFactor);

        double idleEffort = ServerConfig.INSTANCE.exhaustionIdleRate * baseEffort;
        double moveEffort = ServerConfig.INSTANCE.exhaustionMovementRate * exertionRatio * (weightedSpeed * 20.0);
        double forceEffort = ServerConfig.INSTANCE.exhaustionForceRate * (kineticEffort + tensionEffort);
        float totalExhaustion = (float) (idleEffort + moveEffort + forceEffort);

        if (Float.isFinite(totalExhaustion) && totalExhaustion > 0.0f) {
            player.causeFoodExhaustion(totalExhaustion);
        }
    }
}

}