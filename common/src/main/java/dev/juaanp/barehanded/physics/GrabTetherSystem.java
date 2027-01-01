package dev.juaanp.barehanded.physics;

import dev.juaanp.barehanded.config.ServerConfig;
import dev.juaanp.barehanded.util.EncumbranceHelper;
import dev.ryanhcode.sable.Sable;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

public class GrabTetherSystem {

public static void applyPhysicalTether(Player player, GrabSession grab, double tension, double actualMaxForce) {
if (player == null || grab == null || grab.subLevel == null || grab.localPivot == null
|| player.level() == null || ServerConfig.INSTANCE == null) {
return;
}
if (grab.subLevel.getMassTracker() == null || grab.subLevel.logicalPose() == null) {
return;
}
if (!ServerConfig.INSTANCE.enablePhysicalTether || player.isCreative() || player.isSpectator()) return;
if (grab.isRotationProtectionActive()) return;



    if (!Double.isFinite(tension) || !Double.isFinite(grab.distance)) return;

 
 double armStretchTolerance = ServerConfig.INSTANCE.armStretchTolerance;
 if (!Double.isFinite(armStretchTolerance)) return;

 double mass = grab.subLevel.getMassTracker().getMass();
 if (!Double.isFinite(mass) || mass < 0.0) return;

 double encumbrance = EncumbranceHelper.getEncumbranceRatio(mass, player);
 if (!Double.isFinite(encumbrance) || encumbrance < 0.0) encumbrance = 0.0;

 Vector3d currentActualGrabBlockPos = grab.subLevel.logicalPose().transformPosition(new Vector3d(grab.localPivot));
 if (currentActualGrabBlockPos == null
         || !Double.isFinite(currentActualGrabBlockPos.x)
         || !Double.isFinite(currentActualGrabBlockPos.y)
         || !Double.isFinite(currentActualGrabBlockPos.z)) {
     return;
 }
 Vec3 eyePos = player.getEyePosition();
 if (eyePos == null || !Double.isFinite(eyePos.x) || !Double.isFinite(eyePos.y) || !Double.isFinite(eyePos.z)) {
     return;
 }

 Vec3 blockPos = new Vec3(currentActualGrabBlockPos.x, currentActualGrabBlockPos.y, currentActualGrabBlockPos.z);
 Vec3 pullDelta = blockPos.subtract(eyePos);
 double pullDistSq = pullDelta.lengthSqr();
 if (!Double.isFinite(pullDistSq) || pullDistSq < PhysicsConstants.MIN_PULL_DISTANCE_SQ) return;

 double pullDist = Math.sqrt(pullDistSq);
        double stretch = pullDist - grab.distance;
        if (!Double.isFinite(stretch)) return;
 if (!Double.isFinite(pullDist) || pullDist <= 0.0) return;
 Vec3 pullDirection = pullDelta.scale(1.0 / pullDist);
 Vec3 awayDirection = pullDirection.scale(-1.0);

 Vec3 currentVel = player.getDeltaMovement();
 if (currentVel == null || !Double.isFinite(currentVel.x) || !Double.isFinite(currentVel.y) || !Double.isFinite(currentVel.z)) {
     return;
 }
 Vec3 newVel = currentVel;

 double serverDeadband = 0.28;
if (stretch > armStretchTolerance + serverDeadband) {
double activeStretch = stretch - (armStretchTolerance + serverDeadband);
double tetherStiffness = ServerConfig.INSTANCE.tetherStiffnessBase + (ServerConfig.INSTANCE.tetherStiffnessMultiplier * encumbrance);
if (Double.isFinite(activeStretch) && Double.isFinite(tetherStiffness)) {
double desiredPull = Math.min(activeStretch * tetherStiffness, 0.35);
Vector3d serverVelPerTick = grab.getPlayerVelocityBlocksPerSec(player).mul(0.05);
double currentToward = serverVelPerTick.x * pullDirection.x + serverVelPerTick.y * pullDirection.y + serverVelPerTick.z * pullDirection.z;
double neededPull = desiredPull - Math.max(0.0, currentToward);
if (neededPull > 0.01) {
Vec3 correction = pullDirection.scale(neededPull);
double correctionY = correction.y < 0 ? correction.y : (correction.y * ServerConfig.INSTANCE.tetherVerticalSmoothing);
if (ServerConfig.INSTANCE.preventPropSurfing && Sable.HELPER != null) {
boolean isStandingOnGrab = Sable.HELPER.getTrackingSubLevel(player) == grab.subLevel;
if (isStandingOnGrab) {
correction = new Vec3(correction.x * PhysicsConstants.PROP_SURF_HORIZONTAL_CORRECTION_SCALE, Math.min(0.0, correctionY), correction.z * PhysicsConstants.PROP_SURF_HORIZONTAL_CORRECTION_SCALE);
}
}
if (Double.isFinite(correction.x) && Double.isFinite(correctionY) && Double.isFinite(correction.z)) {
newVel = new Vec3(newVel.x + correction.x, newVel.y + correctionY, newVel.z + correction.z);
}
}
}
}

double awaySpeed = currentVel.dot(awayDirection);
 if (Double.isFinite(awaySpeed)
         && awaySpeed > ServerConfig.INSTANCE.recoilVelocityThreshold
         && encumbrance > PhysicsConstants.MIN_RECOIL_ENCUMBRANCE_THRESHOLD) {
     double recoilBlock = awaySpeed * encumbrance * ServerConfig.INSTANCE.pullResistanceMultiplier;
     if (Double.isFinite(recoilBlock)) {
         newVel = newVel.add(awayDirection.scale(-recoilBlock));
     }
 }

 double maxAllowedDist = grab.distance + armStretchTolerance + ServerConfig.INSTANCE.tetherHardEscapeBuffer;
 if (Double.isFinite(maxAllowedDist) && pullDist > maxAllowedDist) {
     double escapeSpeed = currentVel.dot(awayDirection);
     if (Double.isFinite(escapeSpeed) && escapeSpeed > ServerConfig.INSTANCE.recoilVelocityThreshold) {
         newVel = newVel.subtract(awayDirection.scale(escapeSpeed));
     }
 }

 if (Double.isFinite(newVel.x) && Double.isFinite(newVel.y) && Double.isFinite(newVel.z)
         && newVel.distanceToSqr(currentVel) > PhysicsConstants.VELOCITY_EPSILON) {
     player.setDeltaMovement(newVel);
     player.hurtMarked = true;
 }

}

}