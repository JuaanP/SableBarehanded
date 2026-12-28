package dev.juaanp.barehanded.physics;

import dev.juaanp.barehanded.config.ServerConfig;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;

import org.joml.Vector3d;

public class GrabExhaustionSystem {

public static void applyExhaustion(Player player, GrabSession grab, double tension, double actualMaxForce, boolean suspendPhysics) {
if (player == null || grab == null || grab.subLevel == null || grab.localPivot == null
|| player.level() == null || ServerConfig.INSTANCE == null) {
return;
}
if (grab.subLevel.getMassTracker() == null || grab.subLevel.logicalPose() == null) {
return;
}
if (!ServerConfig.INSTANCE.enableExhaustion || player.isCreative() || player.isSpectator()
|| player.level().getDifficulty() == net.minecraft.world.Difficulty.PEACEFUL) {
return;
}



    if (!Double.isFinite(tension) || !Double.isFinite(actualMaxForce) || !Double.isFinite(grab.distance)) return;

 double mass = grab.subLevel.getMassTracker().getMass();
if (ServerConfig.INSTANCE.enableCooperativeLifting && grab.subLevel != null) {
int lifters = ServerGrabManager.getLifterCount(grab.subLevel.getUniqueId());
if (lifters > 1) {
mass /= lifters;
}
}
 if (!Double.isFinite(mass) || mass <= 0.0) return;

 double objectWeight = mass * ServerConfig.INSTANCE.physicsGravity;
 double freeWeightN = ServerConfig.INSTANCE.exhaustionPassiveThreshold;
 if (!Double.isFinite(objectWeight) || !Double.isFinite(freeWeightN)) return;
 double effectiveWeight = Math.max(0.0, objectWeight - freeWeightN);

 double weightDenom = Math.max(PhysicsConstants.MIN_EXHAUSTION_WEIGHT_DENOMINATOR, actualMaxForce - freeWeightN);
 double weightRatio = (Double.isFinite(weightDenom) && weightDenom > 0.0 && Double.isFinite(effectiveWeight))
         ? Mth.clamp(effectiveWeight / weightDenom, 0.0, 1.0)
         : 0.0;

 double supportFactor = suspendPhysics ? 0.0 : 1.0;
 Vector3d currentActualGrabBlockPos = grab.subLevel.logicalPose().transformPosition(new Vector3d(grab.localPivot));
 double playerY = player.getY();
 if (currentActualGrabBlockPos == null || !Double.isFinite(currentActualGrabBlockPos.y) || !Double.isFinite(playerY)) {
     return;
 }

 double relativeHeight = currentActualGrabBlockPos.y - playerY;
 if (Double.isFinite(relativeHeight)
         && relativeHeight < ServerConfig.INSTANCE.exhaustionSupportHeightThreshold
         && supportFactor > 0.0) {
     supportFactor *= ServerConfig.INSTANCE.exhaustionLowSupportMultiplier;
 }

 double baseEffort = weightRatio * supportFactor;
 double blockSpeed = grab.subLevel.latestLinearVelocity != null
         ? grab.subLevel.latestLinearVelocity.length()
         : 0.0;
 double refSpeed = ServerConfig.INSTANCE.exhaustionKineticReferenceSpeed;
 double kineticRatio = (Double.isFinite(blockSpeed) && Double.isFinite(refSpeed) && refSpeed > PhysicsConstants.VECTOR_EPSILON)
         ? Mth.clamp(blockSpeed / refSpeed, 0.0, 1.0)
         : 0.0;
 double kineticEffort = kineticRatio * weightRatio;

 double tensionEffort = 0.0;
 double maxAllowedDist = grab.distance + ServerConfig.INSTANCE.armStretchTolerance;
 double maxOverStretch = ServerConfig.INSTANCE.exhaustionMaxOverStretch;
 if (Double.isFinite(maxAllowedDist)
         && tension > maxAllowedDist
         && Double.isFinite(maxOverStretch)
         && maxOverStretch > PhysicsConstants.VECTOR_EPSILON) {
     double overStretch = Math.min(tension - maxAllowedDist, maxOverStretch);
     tensionEffort = (overStretch / maxOverStretch) * weightRatio;
 }

 double exertionRatio = Mth.clamp(baseEffort + kineticEffort + tensionEffort, 0.0, 1.0);

 if (Double.isFinite(exertionRatio) && exertionRatio > PhysicsConstants.MIN_EXERTION_THRESHOLD) {
     double dX = player.getX() - player.xo;
     double dY = playerY - player.yo;
     double dZ = player.getZ() - player.zo;
     if (!Double.isFinite(dX) || !Double.isFinite(dY) || !Double.isFinite(dZ)) return;

     double horizontalSpeed = Math.sqrt(dX * dX + dZ * dZ);
     double verticalSpeed = Math.max(0.0, dY);
     double weightedSpeed = horizontalSpeed + (verticalSpeed * ServerConfig.INSTANCE.exhaustionVerticalWeightFactor);
     if (!Double.isFinite(weightedSpeed)) return;

     double idleEffort = ServerConfig.INSTANCE.exhaustionIdleRate * baseEffort;
     double moveEffort = ServerConfig.INSTANCE.exhaustionMovementRate * exertionRatio * (weightedSpeed * PhysicsConstants.TICKS_PER_SECOND);
     double forceEffort = ServerConfig.INSTANCE.exhaustionForceRate * (kineticEffort + tensionEffort);
     float totalExhaustion = (float) (idleEffort + moveEffort + forceEffort);

     if (Float.isFinite(totalExhaustion) && totalExhaustion > 0.0f) {
         player.causeFoodExhaustion(totalExhaustion);
     }
 }

}

}