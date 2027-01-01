package dev.juaanp.barehanded.physics;

import dev.juaanp.barehanded.compat.SimulatedCompatHelper;
import dev.juaanp.barehanded.config.ServerConfig;
import dev.juaanp.barehanded.platform.Services;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.physics.constraint.ConstraintJointAxis;
import dev.ryanhcode.sable.api.physics.constraint.FreeConstraintConfiguration;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.JOMLConversion;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class GrabPhysicsController {
private static final Map<UUID, Float> lastPitchMap = new HashMap<>();
private static final Map<UUID, Integer> graceTicksMap = new HashMap<>();

public static void setGraceTicks(Player player, int ticks) {
    graceTicksMap.put(player.getUUID(), ticks);
}

public static void cleanupPlayer(UUID playerId) {
    lastPitchMap.remove(playerId);
    graceTicksMap.remove(playerId);
}

public static void clearAll() {
    lastPitchMap.clear();
    graceTicksMap.clear();
}

public static void rebuildConstraint(GrabSession grab) {
    if (grab.subLevel.isRemoved()) return;
    if (grab.constraintHandle != null) {
        grab.constraintHandle.remove();
    }
    Vector3d anchorLocal = grab.usingComConstraint ? grab.localCenterOfMass : grab.localPivot;
    grab.constraintHandle = grab.pipeline.addConstraint(
            null, grab.subLevel,
            new FreeConstraintConfiguration(grab.anchorGlobalOrigin, anchorLocal, grab.baseOrientation)
    );
}

private static boolean isGrabPhysicsValid(Player player, GrabSession grab) {
    ServerSubLevelContainer container = (ServerSubLevelContainer) SubLevelContainer.getContainer(player.level());
    return container != null
            && !grab.subLevel.isRemoved()
            && container.getSubLevel(grab.subLevel.getUniqueId()) != null
            && grab.subLevel.getMassTracker().getMass() > ServerConfig.INSTANCE.minPhysicsMass;
}

private static boolean ensureActiveGrab(Player player, UUID playerId, GrabSession grab) {
    if (ServerGrabManager.getGrabSession(player) != grab) {
        cleanupPlayer(playerId);
        return false;
    }
    if (!isGrabPhysicsValid(player, grab)) {
        ServerGrabManager.stopGrabbing(playerId);
        return false;
    }
    return true;
}

private static void applyCameraLockedRotation(Player player, GrabSession grab) {
    if (grab.isRotating) return;

    UUID playerId = player.getUUID();
    float currentPitch = player.getXRot();
    float currentYaw = player.getYRot();

    if (!ServerConfig.INSTANCE.cameraLockedRotationX && !ServerConfig.INSTANCE.cameraLockedRotationY) {
        lastPitchMap.put(playerId, currentPitch);
        grab.syncRelativeOrientation(player, grab.targetGlobalOrientation);
        return;
    }

    if (ServerConfig.INSTANCE.cameraLockedRotationY) {
        if (!grab.hasSyncedRelativeOrientation) {
            grab.syncRelativeOrientation(player, grab.targetGlobalOrientation);
        }
        Quaterniond playerYaw = new Quaterniond().rotateY(Math.toRadians(-currentYaw));
        grab.targetGlobalOrientation.set(playerYaw).mul(grab.relativeOrientation).normalize();
    }

    if (ServerConfig.INSTANCE.cameraLockedRotationX) {
        Float lastPitch = lastPitchMap.get(playerId);
        if (lastPitch != null) {
            float deltaPitch = currentPitch - lastPitch;
            if (deltaPitch != 0.0f) {
                double pitchDelta = Math.toRadians(deltaPitch);
                Vec3 right = player.calculateViewVector(0.0f, currentYaw - 90.0f);
                Vector3d rightAxis = new Vector3d(right.x, right.y, right.z).normalize();
                Quaterniond pitchQuat = new Quaterniond().rotateAxis(pitchDelta, rightAxis);
                grab.targetGlobalOrientation.premul(pitchQuat).normalize();
                if (ServerConfig.INSTANCE.cameraLockedRotationY) {
                    grab.syncRelativeOrientation(player, grab.targetGlobalOrientation);
                }
            }
        }
    }

    lastPitchMap.put(playerId, currentPitch);
}

public static void tickPlayer(Player player) {
    UUID playerId = player.getUUID();
    if (player.level().isClientSide()) return;

    GrabSession grab = ServerGrabManager.getGrabSession(player);
    if (grab == null) {
        Integer grace = graceTicksMap.get(playerId);
        if (grace != null && grace > 0) {
            clampPlayerVelocity(player);
            if (grace <= 1) {
                graceTicksMap.remove(playerId);
            } else {
                graceTicksMap.put(playerId, grace - 1);
            }
        }
        lastPitchMap.remove(playerId);
        return;
    }

    clampPlayerVelocity(player);

    if (!ensureActiveGrab(player, playerId, grab)) {
        return;
    }

if (!player.isAlive() || player.isSleeping() || grab.subLevel.getLevel() != player.level()
|| SimulatedCompatHelper.isPlayerHoldingHandle(player)) {
ServerGrabManager.stopGrabbing(playerId);
return;
}
if (grab.hasLastPlayerEyePos) {
Vector3d curEyeCheck = JOMLConversion.toJOML(player.getEyePosition());
if (curEyeCheck.distanceSquared(grab.lastPlayerEyePos) > 100.0) {
ServerGrabManager.stopGrabbing(playerId);
return;
}
}

    grab.pipeline.wakeUp(grab.subLevel);

    if (player instanceof ServerPlayer serverPlayer) {
        if (ImpactDisassembleHandler.checkImpact(serverPlayer, grab.subLevel, grab)) {
            cleanupPlayer(playerId);
            return;
        }
    }

    int grace = graceTicksMap.getOrDefault(playerId, 0);
    if (grace > 0) {
        graceTicksMap.put(playerId, grace - 1);
    }

    player.yBodyRot = player.yHeadRot;
    player.yBodyRotO = player.yHeadRotO;

    boolean hasSuperStrength = GrabSession.hasSuperStrength(player);

    double strengthMultiplier = calculateStrengthMultiplier(player);
    double strengthBoostRatio = (!hasSuperStrength && strengthMultiplier > 1.0)
            ? Mth.clamp((strengthMultiplier - 1.0) / 14.0, 0.0, 1.5)
            : 0.0;
    double actualMaxForce = ServerConfig.INSTANCE.maxForce * strengthMultiplier;
if (ServerConfig.INSTANCE.enableCooperativeLifting && grab.subLevel != null) {
int lifters = ServerGrabManager.getLifterCount(grab.subLevel.getUniqueId());
if (lifters > 1) {
actualMaxForce *= (1.0 + (lifters - 1) * ServerConfig.INSTANCE.cooperativeForceBonusPerExtraPlayer);
}
}

    float prevDist = grab.distance;
    updateTargetDistance(player, grab, hasSuperStrength, strengthMultiplier);
    if (grab.usingComConstraint && Math.abs(grab.distance - prevDist) > 1.0e-5f) {
        grab.comDistance = (float) Mth.clamp(
                grab.comDistance + (grab.distance - prevDist),
                ServerConfig.INSTANCE.scrollMinDistance,
                getMaxScrollDistance(player)
        );
    }

Vector3d currentEyePos = JOMLConversion.toJOML(player.getEyePosition());
Vector3d playerEyeDelta = new Vector3d();
if (grab.hasLastPlayerEyePos) {
playerEyeDelta.set(currentEyePos).sub(grab.lastPlayerEyePos);
if (playerEyeDelta.lengthSquared() <= 25.0) {
if (grab.hasSmoothedTarget) {
grab.smoothedTargetAnchor.add(playerEyeDelta.x, 0.0, playerEyeDelta.z);
}
double velAlpha = playerEyeDelta.lengthSquared() > 1.0e-5 ? 0.35 : 0.65;
grab.smoothedPlayerEyeDelta.lerp(playerEyeDelta, velAlpha);
} else {
playerEyeDelta.set(0.0, 0.0, 0.0);
grab.smoothedPlayerEyeDelta.set(0.0, 0.0, 0.0);
}
}
grab.lastPlayerEyePos.set(currentEyePos);
grab.hasLastPlayerEyePos = true;
double curPosX = player.getX();
double curPosY = player.getY();
double curPosZ = player.getZ();
if (grab.hasLastPlayerPos) {
double pdx = curPosX - grab.lastPlayerPos.x;
double pdy = curPosY - grab.lastPlayerPos.y;
double pdz = curPosZ - grab.lastPlayerPos.z;
double pdSq = pdx * pdx + pdy * pdy + pdz * pdz;
if (Double.isFinite(pdSq) && pdSq <= 25.0) {
double posAlpha = pdSq > 1.0e-5 ? 0.45 : 0.70;
grab.smoothedPlayerDelta.lerp(new Vector3d(pdx, pdy, pdz), posAlpha);
} else {
grab.smoothedPlayerDelta.set(0.0, 0.0, 0.0);
}
}
grab.lastPlayerPos.set(curPosX, curPosY, curPosZ);
grab.hasLastPlayerPos = true;
Vector3d currentCameraTarget = JOMLConversion.toJOML(player.getEyePosition().add(player.getLookAngle().scale(Math.max(ServerConfig.INSTANCE.minDistance, grab.distance))));
double mass = grab.subLevel.getMassTracker().getMass();
boolean isPrecisionMode = player.isShiftKeyDown() || player.containerMenu != player.inventoryMenu;
double targetDelta = grab.hasSmoothedTarget ? grab.smoothedTargetAnchor.distance(currentCameraTarget) : 0.0;
    if (!grab.hasSmoothedTarget) {
        grab.smoothedTargetAnchor.set(currentCameraTarget);
        grab.hasSmoothedTarget = true;
    } else {
        double maxCap = ServerConfig.INSTANCE.maxForce * strengthMultiplier;
        double objWeight = mass * ServerConfig.INSTANCE.physicsGravity;
        double encRatio = (hasSuperStrength || maxCap <= 0.0) ? 0.0 : Mth.clamp(objWeight / maxCap, 0.0, 1.0);
        double alpha;
        if (isPrecisionMode) {
            alpha = hasSuperStrength ? 0.35 : Mth.clamp(0.35 - encRatio * 0.13, 0.22, 0.35);
        } else if (hasSuperStrength) {
            double swingBoost = Mth.clamp((targetDelta - 0.15) / 0.85, 0.0, 1.0);
            alpha = Mth.lerp(swingBoost, 0.75, 0.95);
        } else {
            double massSlowdown = 1.0 / (1.0 + Math.log1p(Math.max(0.0, mass)) * 0.35);
            double baseAlpha = Mth.clamp(0.65 * massSlowdown, 0.20, 0.65);
            double swingBoost = Mth.clamp((targetDelta - 0.15) / 0.85, 0.0, 1.0);
            double fastCap = Mth.lerp(encRatio, 0.95, 0.55);
            alpha = Mth.lerp(swingBoost, baseAlpha, Math.max(baseAlpha, fastCap));
        }
        grab.smoothedTargetAnchor.lerp(currentCameraTarget, alpha);
    }

boolean wasRotating = grab.isRotating;
grab.isRotating = grab.rotationTicksLeft > 0;
grab.rotationTicksLeft = Math.max(0, grab.rotationTicksLeft - 1);

if (grab.snapLockedToGrid && grab.hasDesiredGridOrientation && grab.subLevel.logicalPose() != null && grab.subLevel.logicalPose().orientation() != null) {
    org.joml.Quaterniondc curOrientForSlew = grab.subLevel.logicalPose().orientation();
    double slewDot = Mth.clamp(Math.abs(curOrientForSlew.dot(grab.targetGlobalOrientation)), 0.0, 1.0);
    double orientErrRad = 2.0 * Math.acos(slewDot);
    grab.isActivelyRotationSlewing = orientErrRad > 0.05;
} else {
    grab.isActivelyRotationSlewing = false;
}
if (grab.isRotating || grab.isActivelyRotationSlewing) {
    grab.rotationSettleTicks = 10;
    grab.rotationOverlapGraceTicks = 0;
} else if (grab.rotationSettleTicks > 0) {
    boolean overlapping = false;
    var subBox = grab.subLevel.boundingBox();
    if (subBox != null) {
        net.minecraft.world.phys.AABB playerBox = player.getBoundingBox().inflate(0.25);
        overlapping = playerBox.maxX >= subBox.minX() && playerBox.minX <= subBox.maxX()
                && playerBox.maxY >= subBox.minY() && playerBox.minY <= subBox.maxY()
                && playerBox.maxZ >= subBox.minZ() && playerBox.minZ <= subBox.maxZ();
    }
    if (overlapping && grab.rotationOverlapGraceTicks < 40) {
        grab.rotationOverlapGraceTicks++;
        grab.rotationSettleTicks = Math.max(grab.rotationSettleTicks, 3);
    } else {
        grab.rotationSettleTicks--;
        if (!overlapping) {
            grab.rotationOverlapGraceTicks = 0;
        }
    }
}



if (grab.rotationSwooshCooldownTicks > 0) {
    grab.rotationSwooshCooldownTicks--;
}
if (grab.subLevel.logicalPose() != null && grab.subLevel.logicalPose().orientation() != null) {
    org.joml.Quaterniondc curOrient = grab.subLevel.logicalPose().orientation();
if (grab.hasLastOrientationForSwoosh && (grab.isRotating || grab.hasDesiredGridOrientation)) {
double orientDot = Mth.clamp(Math.abs(grab.lastOrientationForSwoosh.dot(curOrient)), 0.0, 1.0);
double deltaRad = 2.0 * Math.acos(orientDot);
double angularSpeedRadPerSec = deltaRad * 20.0;
grab.smoothedAngularSpeed = Mth.lerp(0.35, grab.smoothedAngularSpeed, angularSpeedRadPerSec);
double speed = grab.smoothedAngularSpeed;
if (speed >= 2.2 && grab.rotationSwooshCooldownTicks <= 0
&& ServerConfig.INSTANCE.enableTactileAudioAndParticles && player.level() != null) {
float speedNorm = (float) Mth.clamp((speed - 2.2) / 8.8, 0.0, 1.0);
float volCurve = speedNorm * speedNorm;
float vol = Mth.lerp(volCurve, 0.025f, 0.20f);
float pitch = Mth.lerp(speedNorm, 0.42f, 0.92f);
int cooldown = Math.round(Mth.lerp(speedNorm, 16.0f, 6.0f));
player.level().playSound(null, player.blockPosition(),
net.minecraft.sounds.SoundEvents.PLAYER_ATTACK_SWEEP,
net.minecraft.sounds.SoundSource.PLAYERS, vol, pitch);
grab.rotationSwooshCooldownTicks = cooldown;
}
} else {
grab.smoothedAngularSpeed = 0.0;
}
    grab.lastOrientationForSwoosh.set(curOrient);
    grab.hasLastOrientationForSwoosh = true;
}


    boolean isGhostEverything = grab.isRotating ? ServerConfig.INSTANCE.ignoreCollisionsRotationEverything : ServerConfig.INSTANCE.ignoreCollisionsGrabEverything;
    boolean wasUsingComConstraint = grab.usingComConstraint;
    boolean wantComConstraint = grab.isRotating && grab.rotateAroundCenter && !isGhostEverything;
    if (wantComConstraint && !grab.usingComConstraint) {
        enterComTurntableMode(player, grab);
    } else if (!wantComConstraint && grab.usingComConstraint) {
        exitComTurntableMode(player, grab, isGhostEverything);
    } else if (grab.usingComConstraint) {
        if (grab.regripCooldownTicks > 0) {
            grab.regripCooldownTicks--;
        } else {
            tryDynamicFrontSurfaceRegrip(player, grab, false);
        }
    }
    double encumbranceForLock = hasSuperStrength ? 0.0 : dev.juaanp.barehanded.util.EncumbranceHelper.getEncumbranceRatio(mass, player);
double sizeLockStart = 1.35 + (strengthBoostRatio * 1.4);
double sizeLockFactor = 1.0 - Mth.clamp((grab.approxRadius - sizeLockStart) / 0.85, 0.0, 1.0);
double weightLockFactor = 1.0 - Mth.clamp((encumbranceForLock - 0.45) / 0.35, 0.0, 1.0);
double cameraLockAuthority = hasSuperStrength ? 1.0 : (sizeLockFactor * weightLockFactor);
boolean configCameraLocked = ServerConfig.INSTANCE.cameraLockedRotationX || ServerConfig.INSTANCE.cameraLockedRotationY;
boolean isCameraLocked = configCameraLocked && cameraLockAuthority > 0.05;

    if (grab.isRotating && !isGhostEverything) {
        grab.subLevel.latestLinearVelocity.set(0, 0, 0);
    }

    if (grab.hasDesiredGridOrientation && (grab.isRotating || grab.snapLockedToGrid)) {
        Quaterniond destOrient = new Quaterniond(grab.desiredGridOrientation).normalize();
        if (destOrient.dot(grab.targetGlobalOrientation) < 0.0) {
            destOrient.set(-destOrient.x, -destOrient.y, -destOrient.z, -destOrient.w);
        }
        double dot = Mth.clamp(grab.targetGlobalOrientation.dot(destOrient), -1.0, 1.0);
        double angleDiff = 2.0 * Math.acos(Math.abs(dot));
        if (angleDiff > 1.0E-4) {
            if (hasSuperStrength) {
                grab.targetGlobalOrientation.set(destOrient);
            } else {
                double weightRatio = actualMaxForce > 0.0 ? (mass * ServerConfig.INSTANCE.physicsGravity) / actualMaxForce : 1.0;
                double inertiaLoad = weightRatio * Math.max(0.75, grab.approxRadius * grab.approxRadius);
                double effectiveBaseSpeed = ServerConfig.INSTANCE.preventFastRotations
                        ? Math.min(ServerConfig.INSTANCE.snapSlewBaseSpeed, ServerConfig.INSTANCE.maxRotationSpeed * 20.0)
                        : ServerConfig.INSTANCE.snapSlewBaseSpeed;
                double heavyScale = 1.0 / (1.0 + Math.max(0.0, weightRatio - 0.5) * 1.4);
                double effectiveMinSpeed = Math.min(Math.max(0.25, ServerConfig.INSTANCE.heavyRotationMinSpeed * heavyScale), effectiveBaseSpeed);
                double speedFactor = 1.0 / (1.0 + inertiaLoad * 1.25);
                double slewRadPerSec = Mth.lerp(speedFactor, effectiveMinSpeed, effectiveBaseSpeed);
                double maxStep = Math.max(0.008, slewRadPerSec * 0.05);
                if (grab.subLevel.logicalPose() != null && grab.subLevel.logicalPose().orientation() != null) {
                    double lagDot = Mth.clamp(Math.abs(grab.subLevel.logicalPose().orientation().dot(grab.targetGlobalOrientation)), 0.0, 1.0);
                    double actualErr = 2.0 * Math.acos(lagDot);
                    if (actualErr > 0.45) {
                        maxStep *= Mth.clamp(1.0 - (actualErr - 0.45) / 0.55, 0.08, 1.0);
                    }
                }
                double t = Math.min(1.0, maxStep / angleDiff);
                grab.targetGlobalOrientation.slerp(destOrient, t).normalize();
            }
            grab.syncRelativeOrientation(player, grab.targetGlobalOrientation);
        } else {
            grab.targetGlobalOrientation.set(destOrient);
        }
    }

    if (!grab.isRotating && wasRotating) {
        if (grab.rotateAroundCenter && !wasUsingComConstraint) {
            Vector3d vectorToCOM = new Vector3d(grab.localCenterOfMass).sub(grab.localPivot);
            Vector3d originalCOM = new Vector3d(vectorToCOM).rotate(grab.baseOrientation);
            Vector3d targetCOM = new Vector3d(vectorToCOM).rotate(grab.targetGlobalOrientation);
            grab.accumulatedPivotOffset.add(new Vector3d(originalCOM).sub(targetCOM));
        }

        grab.rotateAroundCenter = false;
        grab.snapYawAccum = 0.0;
        grab.snapPitchAccum = 0.0;
        grab.wasSnapRotating = false;

        if (!wasUsingComConstraint) {
            Vector3d currentActualPivotPos = grab.subLevel.logicalPose().transformPosition(new Vector3d(grab.localPivot));
            grab.anchorGlobalOrigin.set(currentActualPivotPos);
        }
        if (grab.snapLockedToGrid && (hasSuperStrength || cameraLockAuthority > 0.05)) {
            grab.baseOrientation.set(grab.targetGlobalOrientation);
            grab.syncRelativeOrientation(player, grab.targetGlobalOrientation);
        } else {
            grab.snapLockedToGrid = false;
            grab.baseOrientation.set(grab.subLevel.logicalPose().orientation());
            grab.targetGlobalOrientation.set(grab.baseOrientation);
            grab.desiredGridOrientation.set(grab.baseOrientation);
            grab.hasDesiredGridOrientation = false;
            grab.syncRelativeOrientation(player, grab.baseOrientation);
        }
        lastPitchMap.put(playerId, player.getXRot());
        if (!wasUsingComConstraint && grab.constraintHandle != null && !isGhostEverything) {
            rebuildConstraint(grab);
        }
    }

    if (!grab.isRotating && !grab.snapLockedToGrid) {
        if (isCameraLocked) {
applyCameraLockedRotation(player, grab);
} else {
lastPitchMap.put(playerId, player.getXRot());
grab.targetGlobalOrientation.set(grab.subLevel.logicalPose().orientation());
grab.syncRelativeOrientation(player, grab.targetGlobalOrientation);
}
    }

    Quaterniond relativeRot = new Quaterniond(grab.baseOrientation).invert().mul(grab.targetGlobalOrientation);

    if (isGhostEverything) {
        if (grab.constraintHandle != null) {
            grab.constraintHandle.remove();
            grab.constraintHandle = null;
        }

        if (grab.isRotating && grab.rotateAroundCenter) {
            Vector3d vectorToCOM = new Vector3d(grab.localCenterOfMass).sub(grab.localPivot);
            Vector3d originalCOM = new Vector3d(vectorToCOM).rotate(grab.baseOrientation);
            Vector3d targetCOM = new Vector3d(vectorToCOM).rotate(grab.targetGlobalOrientation);
            grab.accumulatedPivotOffset.add(new Vector3d(originalCOM).sub(targetCOM));
        }
        grab.baseOrientation.set(grab.targetGlobalOrientation);
        relativeRot.identity();

        if (!ensureActiveGrab(player, playerId, grab)) {
            return;
        }

        Vector3d pivotReference = grab.rotateAroundCenter ? grab.localCenterOfMass : grab.subLevel.logicalPose().rotationPoint();
        Vector3d localOffsetToGrab = new Vector3d(grab.localPivot).sub(pivotReference);
        Vector3d rotatedOffset = new Vector3d(localOffsetToGrab).rotate(grab.targetGlobalOrientation);

        Vector3d targetPos = new Vector3d(grab.smoothedTargetAnchor).add(grab.accumulatedPivotOffset).sub(rotatedOffset);

        grab.pipeline.teleport(grab.subLevel, targetPos, grab.targetGlobalOrientation);
        grab.subLevel.latestLinearVelocity.set(0, 0, 0);
        grab.subLevel.latestAngularVelocity.set(0, 0, 0);
    } else {
        if (grab.constraintHandle == null) {
            Vector3d currentActualPivotPos = grab.subLevel.logicalPose().transformPosition(new Vector3d(grab.localPivot));
            grab.anchorGlobalOrigin.set(currentActualPivotPos);
            grab.baseOrientation.set(grab.isRotating || isCameraLocked || grab.snapLockedToGrid ? grab.targetGlobalOrientation : grab.subLevel.logicalPose().orientation());
            rebuildConstraint(grab);
            relativeRot.set(grab.baseOrientation).invert().mul(grab.targetGlobalOrientation);
        } else if (grab.isRotating || isCameraLocked || grab.snapLockedToGrid) {
            if (relativeRot.angle() > 1.0E-3) {
                if (!grab.usingComConstraint && grab.isRotating && grab.rotateAroundCenter) {
                    Vector3d vectorToCOM = new Vector3d(grab.localCenterOfMass).sub(grab.localPivot);
                    Vector3d originalCOM = new Vector3d(vectorToCOM).rotate(grab.baseOrientation);
                    Vector3d targetCOM = new Vector3d(vectorToCOM).rotate(grab.targetGlobalOrientation);
                    grab.accumulatedPivotOffset.add(new Vector3d(originalCOM).sub(targetCOM));
                }
                grab.baseOrientation.set(grab.targetGlobalOrientation);
                rebuildConstraint(grab);
                relativeRot.identity();
            }
        } else if (relativeRot.angle() > ServerConfig.INSTANCE.rotationRebuildThreshold) {
            if (!grab.usingComConstraint && grab.rotateAroundCenter) {
                Vector3d vectorToCOM = new Vector3d(grab.localCenterOfMass).sub(grab.localPivot);
                Vector3d originalCOM = new Vector3d(vectorToCOM).rotate(grab.baseOrientation);
                Vector3d targetCOM = new Vector3d(vectorToCOM).rotate(grab.targetGlobalOrientation);
                grab.accumulatedPivotOffset.add(new Vector3d(originalCOM).sub(targetCOM));
            }
            grab.baseOrientation.set(grab.subLevel.logicalPose().orientation());
            rebuildConstraint(grab);
            relativeRot.set(grab.baseOrientation).invert().mul(grab.targetGlobalOrientation);
        }
    }

    if (!grab.isRotating && !grab.usingComConstraint && grab.accumulatedPivotOffset.lengthSquared() > 1.0e-6) {
        grab.accumulatedPivotOffset.mul(0.90);
        if (grab.accumulatedPivotOffset.lengthSquared() <= 1.0e-6) {
            grab.accumulatedPivotOffset.zero();
        }
    }

    Vector3d targetAnchor;
    Vector3d currentActualGrabBlockPos;
    Vector3d desiredTensionTarget;
    if (grab.usingComConstraint) {
        Vector3d comCamTarget = JOMLConversion.toJOML(player.getEyePosition().add(player.getLookAngle().scale(Math.max(ServerConfig.INSTANCE.minDistance, grab.comDistance))));
        targetAnchor = new Vector3d(comCamTarget).add(grab.comAnchorOffset);
        currentActualGrabBlockPos = grab.subLevel.logicalPose().transformPosition(new Vector3d(grab.localCenterOfMass));
        desiredTensionTarget = targetAnchor;
    } else {
        targetAnchor = new Vector3d(grab.smoothedTargetAnchor).add(grab.accumulatedPivotOffset);

        if (grab.rotateAroundCenter) {
            Vector3d vectorToCOM = new Vector3d(grab.localCenterOfMass).sub(grab.localPivot);
            Vector3d originalCOM = new Vector3d(vectorToCOM).rotate(grab.baseOrientation);
            Vector3d targetCOM = new Vector3d(vectorToCOM).rotate(grab.targetGlobalOrientation);
            targetAnchor.add(new Vector3d(originalCOM).sub(targetCOM));
        }

        currentActualGrabBlockPos = grab.subLevel.logicalPose().transformPosition(new Vector3d(grab.localPivot));
        desiredTensionTarget = new Vector3d(currentCameraTarget).add(grab.accumulatedPivotOffset);
    }

    if (ServerConfig.INSTANCE.preventPropSurfing) {
        Vector3dc com = grab.subLevel.getMassTracker().getCenterOfMass();
        if (com != null) {
            Vector3d globalCom = grab.subLevel.logicalPose().transformPosition(new Vector3d(com));
            double dx = globalCom.x - player.getX();
            double dz = globalCom.z - player.getZ();
            double horizontalDistSqr = dx * dx + dz * dz;

            if (horizontalDistSqr > 0.04) {
                Vec3 look = player.getLookAngle();
                double lookLen = Math.sqrt(look.x * look.x + look.z * look.z);
                double grabLen = Math.sqrt(horizontalDistSqr);

                if (lookLen > 0.01 && grabLen > 0.01) {
                    double dotXZ = ((dx / grabLen) * (look.x / lookLen)) + ((dz / grabLen) * (look.z / lookLen));

                    if (dotXZ < 0.0) {
                        ServerGrabManager.stopGrabbing(playerId);
                        return;
                    }
                }
            }
        }
    }

    boolean suspendPhysics = false;

    if (ServerConfig.INSTANCE.preventPropSurfing) {
        ServerSubLevel standingSubLevel = (ServerSubLevel) Sable.HELPER.getTrackingSubLevel(player);

        if (standingSubLevel != null) {
            if (standingSubLevel.equals(grab.subLevel)) {
                grab.suspendTicksLeft = ServerConfig.INSTANCE.standingOnGrabSuspendTicks;
                suspendPhysics = true;
            } else if (grab.containsSurfMechanicalBlocks) {
                grab.suspendTicksLeft = ServerConfig.INSTANCE.standingOnGrabSuspendTicks;
                suspendPhysics = true;
            }
        } else if (grab.suspendTicksLeft > 0) {
            grab.suspendTicksLeft--;
            suspendPhysics = true;
        }
    }

    double eyeDistSq = player.getEyePosition().distanceToSqr(new Vec3(currentActualGrabBlockPos.x, currentActualGrabBlockPos.y, currentActualGrabBlockPos.z));
    double bodyDistSq = player.position().distanceToSqr(currentActualGrabBlockPos.x, currentActualGrabBlockPos.y, currentActualGrabBlockPos.z);
double eyeSusDistSq = ServerConfig.INSTANCE.grabProximityEyeSuspendDistance * ServerConfig.INSTANCE.grabProximityEyeSuspendDistance;
double bodySusDistSq = ServerConfig.INSTANCE.grabProximityBodySuspendDistance * ServerConfig.INSTANCE.grabProximityBodySuspendDistance;

    if (!(grab.isRotationProtectionActive() && ServerConfig.INSTANCE.ignoreCollisionsRotationSelf)
            && (eyeDistSq < eyeSusDistSq || bodyDistSq < bodySusDistSq)) {
        suspendPhysics = true;
    }

    double tension = currentActualGrabBlockPos.distance(desiredTensionTarget);
    double suspendThresh = hasSuperStrength ? ServerConfig.INSTANCE.creativeTensionSuspendThreshold : ServerConfig.INSTANCE.tensionSuspendThreshold;
    double breakThresh = hasSuperStrength ? ServerConfig.INSTANCE.creativeTensionBreakThreshold : ServerConfig.INSTANCE.tensionBreakThreshold;
    if (!hasSuperStrength && strengthBoostRatio > 0.0) {
        suspendThresh += strengthBoostRatio * 3.5;
        breakThresh = Math.max(breakThresh + strengthBoostRatio * 4.0, suspendThresh + 1.5);
    }

    GrabTetherSystem.applyPhysicalTether(player, grab, tension, actualMaxForce);

    if (grab.suspendTicksLeft > 0) {
        suspendPhysics = true;
    }
    if (grace == 0) {
        if (tension > breakThresh) {
            ServerGrabManager.stopGrabbing(playerId);
            return;
        } else if (tension > suspendThresh) {
            suspendPhysics = true;
        }
    }

    syncGhostState(playerId, grab, isGhostEverything);

Vec3 pVel = player.getDeltaMovement();
double playerSpeed = pVel.length();
    if (!isPrecisionMode && playerSpeed > ServerConfig.INSTANCE.leadVelocityThreshold) {
        double leadX = pVel.x * ServerConfig.INSTANCE.leadPredictionFactor;
        double leadY = pVel.y > 0 ? pVel.y * ServerConfig.INSTANCE.leadPredictionFactor : Math.max(pVel.y * ServerConfig.INSTANCE.leadPredictionFactor, ServerConfig.INSTANCE.leadDownwardClamp);
        double leadZ = pVel.z * ServerConfig.INSTANCE.leadPredictionFactor;
        Vector3d leadOffset = new Vector3d(leadX, leadY, leadZ);
        double leadLenSq = leadOffset.lengthSquared();
        if (leadLenSq > 0.75 * 0.75) {
            leadOffset.mul(0.75 / Math.sqrt(leadLenSq));
        }
        targetAnchor.add(leadOffset);
    }

    if (grab.constraintHandle != null && !isGhostEverything) {
        double exponent = ServerConfig.INSTANCE.stabilizationExponent;
        double grabStable = hasSuperStrength ? 1.0 : Math.pow(ServerConfig.INSTANCE.grabStabilization, exponent);
        double rotStable = hasSuperStrength ? 1.0 : Math.pow(ServerConfig.INSTANCE.rotationStabilization, exponent);

        double horizontalSpeed = Math.sqrt(pVel.x * pVel.x + pVel.z * pVel.z);
        double effectiveSpeed = horizontalSpeed + (pVel.y > 0 ? pVel.y : 0.0);

        double speedMultiplier = 1.0 + (effectiveSpeed * ServerConfig.INSTANCE.speedStiffnessMultiplierFactor);
        speedMultiplier = Math.min(speedMultiplier, ServerConfig.INSTANCE.maxSpeedStiffnessMultiplier);

        double strengthSpringScale = (!hasSuperStrength && strengthMultiplier > 1.0)
                ? Mth.clamp(1.0 + (strengthMultiplier - 1.0) * 0.45, 1.0, ServerConfig.INSTANCE.creativeStrengthMultiplier)
                : 1.0;
        double baseStiffness = hasSuperStrength ? ServerConfig.INSTANCE.stiffness * ServerConfig.INSTANCE.creativeStrengthMultiplier : ServerConfig.INSTANCE.stiffness * strengthSpringScale;
        double linearDamping = hasSuperStrength ? ServerConfig.INSTANCE.damping * ServerConfig.INSTANCE.creativeStrengthMultiplier : ServerConfig.INSTANCE.damping * strengthSpringScale;
        double angularDamping = hasSuperStrength ? ServerConfig.INSTANCE.angularDamping * ServerConfig.INSTANCE.creativeStrengthMultiplier : ServerConfig.INSTANCE.angularDamping * strengthSpringScale;

        double minCarryDist = Math.max(ServerConfig.INSTANCE.scrollMinDistance, ServerConfig.INSTANCE.minDistance);
        double maxCarryDist = Math.max(minCarryDist + 0.5, getGrabReach(player));
        double carryCloseness = 1.0 - Mth.clamp((grab.distance - minCarryDist) / (maxCarryDist - minCarryDist), 0.0, 1.0);
        double leverageMultiplier = hasSuperStrength ? 1.0 : (1.0 + carryCloseness * ServerConfig.INSTANCE.closeCarryLeverageBonus);
        double leveragedMaxForce = actualMaxForce * leverageMultiplier;

        double massCurve = Math.log1p(mass) * ServerConfig.INSTANCE.heavyObjectMassCurveMultiplier;
        double radiusLever = Mth.clamp(grab.approxRadius, 0.5, 2.5);
        double honestTorqueCap = Math.max(ServerConfig.INSTANCE.minAngularForceForSmallObjects, leveragedMaxForce * radiusLever * (1.0 + massCurve * ServerConfig.INSTANCE.heavyObjectMaxForceFactor));
        double baseAngularForce = leveragedMaxForce * ServerConfig.INSTANCE.baseAngularForceFactor;
        double stableAngularForce = leveragedMaxForce * (ServerConfig.INSTANCE.stableAngularForceMassBase + massCurve * ServerConfig.INSTANCE.stableAngularForceMassFactor);
        double effectiveAngularForce = hasSuperStrength ? Math.max(stableAngularForce, ServerConfig.INSTANCE.minAngularForceForSmallObjects) : Math.min(Math.max(stableAngularForce, ServerConfig.INSTANCE.minAngularForceForSmallObjects), honestTorqueCap);

        boolean disableMotors = suspendPhysics;

        double verticalMaxForce = disableMotors ? 0.0 : (hasSuperStrength ? ServerConfig.INSTANCE.creativeMaxMotorForce : leveragedMaxForce * (1.0 + massCurve * ServerConfig.INSTANCE.heavyObjectMaxForceFactor));
        double horizontalMaxForce = disableMotors ? 0.0 : (hasSuperStrength ? ServerConfig.INSTANCE.creativeMaxMotorForce : verticalMaxForce * ServerConfig.INSTANCE.heavyDragHorizontalFactor);
Vector3d effectiveTargetAnchor = new Vector3d(targetAnchor);
if (!hasSuperStrength) {
Vector3d pullError = new Vector3d(effectiveTargetAnchor).sub(currentActualGrabBlockPos);
double pullErrorLen = pullError.length();
double maxPullError = isPrecisionMode ? 1.15 : 3.25;
if (pullErrorLen > maxPullError && pullErrorLen > 1.0e-5) {
effectiveTargetAnchor.set(currentActualGrabBlockPos).add(pullError.mul(maxPullError / pullErrorLen));
}
}
double massDampingScale = Mth.clamp(1.0 + Math.log1p(Math.max(0.0, mass)) * 0.22, 1.0, 2.5);
double swingStiffnessBoost = 1.0;
double swingDampingScale = 1.0;
if (!isPrecisionMode && targetDelta > 0.35) {
double swingT = Mth.clamp((targetDelta - 0.35) / 0.65, 0.0, 1.0);
swingStiffnessBoost = Mth.lerp(swingT, 1.0, 1.25);
swingDampingScale = Mth.lerp(swingT, 1.0, 0.85);
}
double currentLinearStiffness = disableMotors ? 0.0 : (baseStiffness * speedMultiplier) * (hasSuperStrength ? 1.0 : ServerConfig.INSTANCE.grabElasticityStiffnessFactor) * (isPrecisionMode ? 0.85 : 1.0) * swingStiffnessBoost;
double currentLinearDamping = disableMotors ? 0.0 : (linearDamping * Math.sqrt(speedMultiplier) * massDampingScale) * (hasSuperStrength ? 1.0 : ServerConfig.INSTANCE.grabElasticityDampingFactor) * (isPrecisionMode ? 1.25 : 1.0) * swingDampingScale;
boolean nearRestSurface = false;
if (!disableMotors && !hasSuperStrength && (isPrecisionMode || playerSpeed < 0.08) && grab.subLevel.boundingBox() != null && player.level() != null) {
var bb = grab.subLevel.boundingBox();
double cx = (bb.minX() + bb.maxX()) * 0.5;
double cz = (bb.minZ() + bb.maxZ()) * 0.5;
net.minecraft.core.BlockPos belowPos = net.minecraft.core.BlockPos.containing(cx, bb.minY() - 0.18, cz);
if (!player.level().getBlockState(belowPos).getCollisionShape(player.level(), belowPos).isEmpty()) {
nearRestSurface = true;
currentLinearDamping *= 1.35;
angularDamping *= 1.45;
}
}
if (!hasSuperStrength && player.onClimbable()) {
double ladderEnc = dev.juaanp.barehanded.util.EncumbranceHelper.getEncumbranceRatio(mass, player);
if (ladderEnc >= 0.65) {
ServerGrabManager.stopGrabbing(playerId);
return;
} else if (ladderEnc >= 0.25 && pVel.y > 0.08) {
player.setDeltaMovement(pVel.x, 0.08, pVel.z);
player.hurtMarked = true;
}
}
if (grab.fluidSplashCooldownTicks > 0) grab.fluidSplashCooldownTicks--;
int curFluid = dev.juaanp.barehanded.util.SubLevelMaterialHelper.getFluidState(grab.subLevel);
if (curFluid != 0 && grab.lastFluidState == 0 && grab.fluidSplashCooldownTicks <= 0) {
dev.juaanp.barehanded.util.SubLevelMaterialHelper.playFluidEntryFeedback(
grab.subLevel,
new Vec3(currentActualGrabBlockPos.x, currentActualGrabBlockPos.y, currentActualGrabBlockPos.z),
curFluid, Math.max(grab.lastLinearSpeed, playerSpeed * 20.0));
grab.fluidSplashCooldownTicks = 12;
}
grab.lastFluidState = curFluid;
if (curFluid == 1 && !disableMotors && !hasSuperStrength) {
currentLinearDamping *= 1.30;
angularDamping *= 1.25;
}
if (grab.slamSoundCooldownTicks > 0) {
grab.slamSoundCooldownTicks--;
}
if (grab.containerRattleCooldownTicks > 0) {
grab.containerRattleCooldownTicks--;
}
double curLinSpeed = grab.subLevel.latestLinearVelocity != null && grab.subLevel.latestLinearVelocity.isFinite()
? grab.subLevel.latestLinearVelocity.length() : 0.0;
if (grab.lastLinearSpeed >= 4.8 && (grab.lastLinearSpeed - curLinSpeed) >= 3.8 && grab.slamSoundCooldownTicks <= 0) {
dev.juaanp.barehanded.util.SubLevelMaterialHelper.playMaterialImpactSound(
grab.subLevel,
new Vec3(currentActualGrabBlockPos.x, currentActualGrabBlockPos.y, currentActualGrabBlockPos.z),
grab.lastLinearSpeed, grab.localPivot, true);
grab.slamSoundCooldownTicks = 18 + (player.level() != null ? player.level().random.nextInt(10) : 4);
}
if (grab.containerKind != 0 && grab.containerRattleCooldownTicks <= 0
&& ServerConfig.INSTANCE.enableTactileAudioAndParticles && player.level() != null
&& (Math.abs(grab.lastLinearSpeed - curLinSpeed) >= 3.6 || grab.smoothedAngularSpeed >= 7.5)) {
var rng = player.level().random;
float rattleVol = (float) Mth.clamp(0.06 + Math.abs(grab.lastLinearSpeed - curLinSpeed) * 0.014, 0.06, 0.12);
float rattlePitch = 0.72f + rng.nextFloat() * 0.42f;
net.minecraft.sounds.SoundEvent rattleSound = grab.containerKind == 2
? net.minecraft.sounds.SoundEvents.SHULKER_BOX_CLOSE
: (rng.nextBoolean() ? net.minecraft.sounds.SoundEvents.WOOD_STEP : net.minecraft.sounds.SoundEvents.BARREL_CLOSE);
player.level().playSound(null, player.blockPosition(), rattleSound,
net.minecraft.sounds.SoundSource.BLOCKS, rattleVol, rattlePitch);
grab.containerRattleCooldownTicks = 34 + rng.nextInt(26);
}
grab.lastLinearSpeed = curLinSpeed;
if (ServerConfig.INSTANCE.enableTactileAudioAndParticles && grab.ambientEmitters.length > 0
&& player.level() instanceof net.minecraft.server.level.ServerLevel sl) {
if (grab.ambientParticleTicker > 0) {
grab.ambientParticleTicker--;
} else {
var rng = sl.random;
grab.ambientParticleTicker = 14 + rng.nextInt(14);
for (GrabSession.AmbientEmitter em : grab.ambientEmitters) {
if (rng.nextFloat() > 0.60f) continue;
Vector3d wp = grab.subLevel.logicalPose().transformPosition(new Vector3d(em.localX(), em.localY(), em.localZ()));
double ox = (rng.nextDouble() - 0.5) * 0.14;
double oz = (rng.nextDouble() - 0.5) * 0.14;
if (em.kind() == 1) {
sl.sendParticles(net.minecraft.core.particles.ParticleTypes.CAMPFIRE_COSY_SMOKE, wp.x + ox, wp.y, wp.z + oz, 1, 0.04, 0.03, 0.04, 0.008);
if (rng.nextFloat() < 0.30f) {
sl.sendParticles(net.minecraft.core.particles.ParticleTypes.FLAME, wp.x + ox, wp.y - 0.14, wp.z + oz, 1, 0.05, 0.03, 0.05, 0.004);
}
} else if (em.kind() == 2) {
sl.sendParticles(rng.nextBoolean() ? net.minecraft.core.particles.ParticleTypes.FLAME : net.minecraft.core.particles.ParticleTypes.SMOKE,
wp.x + ox * 0.5, wp.y, wp.z + oz * 0.5, 1, 0.02, 0.02, 0.02, 0.004);
} else if (em.kind() == 3) {
sl.sendParticles(net.minecraft.core.particles.ParticleTypes.SOUL_FIRE_FLAME, wp.x + ox * 0.5, wp.y, wp.z + oz * 0.5, 1, 0.02, 0.02, 0.02, 0.004);
} else if (em.kind() == 4 && rng.nextFloat() < 0.45f) {
sl.sendParticles(net.minecraft.core.particles.ParticleTypes.DRIPPING_OBSIDIAN_TEAR, wp.x + ox, wp.y - 0.28, wp.z + oz, 1, 0.14, 0.10, 0.14, 0.0);
}
}
}
}
if (!disableMotors && !isPrecisionMode && currentLinearStiffness > 1.0e-4) {
double horizStepSpeed = Math.hypot(grab.smoothedPlayerEyeDelta.x, grab.smoothedPlayerEyeDelta.z);
double walkRamp = Mth.clamp((horizStepSpeed - 0.08) / 0.12, 0.0, 1.0);
if (walkRamp > 1.0e-4) {
double dampingLagTicks = (currentLinearDamping / currentLinearStiffness) * 20.0;
double compTicks = dampingLagTicks * 0.75 * walkRamp;
double ffX = grab.smoothedPlayerEyeDelta.x * compTicks;
double ffZ = grab.smoothedPlayerEyeDelta.z * compTicks;
double ffLenSq = ffX * ffX + ffZ * ffZ;
if (ffLenSq > 0.65 * 0.65) {
double scale = 0.65 / Math.sqrt(ffLenSq);
ffX *= scale;
ffZ *= scale;
}
effectiveTargetAnchor.add(ffX, 0.0, ffZ);
}
}
Vector3d globalOffset = new Vector3d(effectiveTargetAnchor).sub(grab.anchorGlobalOrigin);
Vector3d localOffset = new Vector3d(globalOffset).rotate(new Quaterniond(grab.baseOrientation).invert());
Vector3d worldAxisX = new Vector3d(1.0, 0.0, 0.0).rotate(grab.baseOrientation);
Vector3d worldAxisY = new Vector3d(0.0, 1.0, 0.0).rotate(grab.baseOrientation);
Vector3d worldAxisZ = new Vector3d(0.0, 0.0, 1.0).rotate(grab.baseOrientation);
double maxForceX = Mth.lerp(Math.abs(worldAxisX.y), horizontalMaxForce, verticalMaxForce);
double maxForceY = Mth.lerp(Math.abs(worldAxisY.y), horizontalMaxForce, verticalMaxForce);
double maxForceZ = Mth.lerp(Math.abs(worldAxisZ.y), horizontalMaxForce, verticalMaxForce);
grab.constraintHandle.setMotor(ConstraintJointAxis.LINEAR_X, localOffset.x, currentLinearStiffness, currentLinearDamping, true, maxForceX);
grab.constraintHandle.setMotor(ConstraintJointAxis.LINEAR_Y, localOffset.y, currentLinearStiffness, currentLinearDamping, true, maxForceY);
grab.constraintHandle.setMotor(ConstraintJointAxis.LINEAR_Z, localOffset.z, currentLinearStiffness, currentLinearDamping, true, maxForceZ);
if (grab.isRotating || grab.snapLockedToGrid || isCameraLocked) {
            boolean isActivelyRotating = grab.isRotating || (hasSuperStrength && grab.snapLockedToGrid);
            double activeRadiusLever = Mth.clamp(grab.approxRadius, 0.5, 4.0);
            double activeTorqueCap = Math.max(ServerConfig.INSTANCE.minAngularForceForSmallObjects, leveragedMaxForce * activeRadiusLever * (1.0 + massCurve * ServerConfig.INSTANCE.heavyObjectMaxForceFactor));
            double activeEffectiveAngular = hasSuperStrength ? Math.max(stableAngularForce, ServerConfig.INSTANCE.minAngularForceForSmallObjects) : Math.min(Math.max(stableAngularForce, ServerConfig.INSTANCE.minAngularForceForSmallObjects), activeTorqueCap);
            double activeRotAuthority = hasSuperStrength ? 1.0 : Mth.lerp(rotStable, 0.72, 1.0);
            double chosenRotAuthority = isActivelyRotating ? activeRotAuthority : rotStable;
            double chosenEffectiveAngular = isActivelyRotating ? activeEffectiveAngular : effectiveAngularForce;
            double chosenTorqueCap = isActivelyRotating ? activeTorqueCap : honestTorqueCap;
            double angularStiffness = disableMotors ? 0.0 : baseStiffness * (ServerConfig.INSTANCE.rotatingAngularStiffnessBase + (ServerConfig.INSTANCE.rotatingAngularStiffnessRange * chosenRotAuthority));
            double angularMaxForce = disableMotors ? 0.0 : (hasSuperStrength ? ServerConfig.INSTANCE.creativeMaxMotorForce : (baseAngularForce + ((chosenEffectiveAngular - baseAngularForce) * chosenRotAuthority)));
            double currentAngularDamping = disableMotors ? 0.0 : angularDamping;
            if (isActivelyRotating && !disableMotors) {
                double inertiaProxy = Math.max(1.0, (mass * grab.approxRadius * grab.approxRadius) / Math.max(1.0, leveragedMaxForce / ServerConfig.INSTANCE.physicsGravity));
                double inertiaSqrt = Math.sqrt(inertiaProxy);
                double logMass = Math.log1p(Math.max(0.0, mass));
                currentAngularDamping *= Mth.clamp((0.35 + logMass * 0.25) * Mth.clamp(inertiaSqrt, 1.0, 2.2), 0.35, 1.8);
                angularStiffness *= Mth.clamp((1.4 - logMass * 0.12) / Mth.clamp(inertiaSqrt, 1.0, 2.5), 0.65, 1.4);
            }

            if ((isCameraLocked || grab.snapLockedToGrid) && !disableMotors) {
                if (hasSuperStrength) {
                    angularStiffness *= 3.0;
                    angularMaxForce *= 3.0;
                } else if (!grab.isRotating) {
                    double lockBoost = Mth.lerp(cameraLockAuthority, 0.25, 1.2);
                    angularStiffness *= lockBoost;
                    angularMaxForce = Math.min(angularMaxForce * lockBoost, chosenTorqueCap);
                }
            }

            for (ConstraintJointAxis angularAxis : ConstraintJointAxis.ANGULAR) {
                grab.constraintHandle.setMotor(angularAxis, 0.0, angularStiffness, currentAngularDamping, false, angularMaxForce);
            }

        } else {
            Vector3d eulers = new Vector3d();
            relativeRot.getEulerAnglesXYZ(eulers);

            double freeDamping = disableMotors ? 0.0 : angularDamping * ServerConfig.INSTANCE.freePivotDampingMultiplier;
            double swayStiffness = disableMotors ? 0.0 : baseStiffness * (ServerConfig.INSTANCE.swayAngularStiffnessBase * ServerConfig.INSTANCE.swayStiffnessEdgeFactor + (ServerConfig.INSTANCE.swayAngularStiffnessRange * grabStable * ServerConfig.INSTANCE.swayStiffnessEdgeRangeFactor));
if (!hasSuperStrength && cameraLockAuthority < 0.99) {
swayStiffness *= Mth.lerp(cameraLockAuthority, 0.05, 1.0);
freeDamping *= Mth.lerp(cameraLockAuthority, 0.35, 1.0);
}
            double angularMaxForce = disableMotors ? 0.0 : (hasSuperStrength ? ServerConfig.INSTANCE.creativeMaxMotorForce : (baseAngularForce + ((effectiveAngularForce - baseAngularForce) * rotStable)));
            double errorMagnitude = Math.sqrt(eulers.x * eulers.x + eulers.y * eulers.y + eulers.z * eulers.z);
            if (errorMagnitude < ServerConfig.INSTANCE.angularBrakeThreshold) {
                freeDamping *= ServerConfig.INSTANCE.angularBrakeMultiplier;
            }

            grab.constraintHandle.setMotor(ConstraintJointAxis.ANGULAR_X, eulers.x, swayStiffness, freeDamping, true, angularMaxForce);
            grab.constraintHandle.setMotor(ConstraintJointAxis.ANGULAR_Y, eulers.y, swayStiffness, freeDamping, true, angularMaxForce);
            grab.constraintHandle.setMotor(ConstraintJointAxis.ANGULAR_Z, eulers.z, swayStiffness, freeDamping, true, angularMaxForce);
        }

        GrabEncumbranceSystem.applyMovementPenalty(player, grab, tension, actualMaxForce);
        GrabExhaustionSystem.applyExhaustion(player, grab, tension, actualMaxForce, suspendPhysics);
    } else {
        ServerGrabManager.clearPlayerMovementPenalty(player);
    }
}

public static final double CREATIVE_REACH = 128.0;

public static double getGrabReach(Player player) {
    AttributeInstance reachAttr = player.getAttribute(Attributes.BLOCK_INTERACTION_RANGE);
    double baseReach = reachAttr != null ? reachAttr.getValue() : 4.5;
    double normalReach = baseReach + ServerConfig.INSTANCE.grabReachBonus + dev.juaanp.barehanded.registry.BarehandedAttributes.getGrabReachBonus(player);
    if (GrabSession.hasSuperStrength(player)) {
        return Math.max(CREATIVE_REACH, normalReach);
    }
    return normalReach;
}

public static double getMaxScrollDistance(Player player) {
    if (ServerConfig.INSTANCE.dynamicScrollMaxDistance) {
        return getGrabReach(player);
    }
    return ServerConfig.INSTANCE.scrollMaxDistance;
}

private static void clampPlayerVelocity(Player player) {
    Vec3 vel = player.getDeltaMovement();
    if (Math.abs(vel.x) > ServerConfig.INSTANCE.maxPlayerVelocityXZ || vel.y > ServerConfig.INSTANCE.maxPlayerVelocityYUp || vel.y < ServerConfig.INSTANCE.maxPlayerVelocityYDown || Math.abs(vel.z) > ServerConfig.INSTANCE.maxPlayerVelocityXZ) {
        player.setDeltaMovement(
                Mth.clamp(vel.x, -ServerConfig.INSTANCE.maxPlayerVelocityXZ, ServerConfig.INSTANCE.maxPlayerVelocityXZ),
                Mth.clamp(vel.y, ServerConfig.INSTANCE.maxPlayerVelocityYDown, ServerConfig.INSTANCE.maxPlayerVelocityYUp),
                Mth.clamp(vel.z, -ServerConfig.INSTANCE.maxPlayerVelocityXZ, ServerConfig.INSTANCE.maxPlayerVelocityXZ)
        );
        player.hurtMarked = true;
    }
}

private static double calculateStrengthMultiplier(Player player) {
    return dev.juaanp.barehanded.util.EncumbranceHelper.getStrengthMultiplier(player);
}

private static void updateTargetDistance(Player player, GrabSession grab, boolean hasSuperStrength, double strengthMultiplier) {
    double maxScroll = getMaxScrollDistance(player);
    if (grab.targetDistance > maxScroll) {
        grab.targetDistance = (float) maxScroll;
    }
    if (grab.targetDistance < ServerConfig.INSTANCE.scrollMinDistance) {
        grab.targetDistance = (float) ServerConfig.INSTANCE.scrollMinDistance;
    }

    if (grab.distance != grab.targetDistance) {
        double baseLerpSpeed = 0.15F;
        double lerpSpeed = baseLerpSpeed;

        if (!hasSuperStrength && ServerConfig.INSTANCE.enableEncumbrance && ServerConfig.INSTANCE.scrollSpeedReduction > 0.0) {
            double mass = grab.subLevel.getMassTracker().getMass();
            double maxCapacity = ServerConfig.INSTANCE.maxForce * strengthMultiplier;
            double objectWeight = mass * ServerConfig.INSTANCE.physicsGravity;
            double rawRatio = maxCapacity > 0 ? objectWeight / maxCapacity : 0.0;
            double encumbrance = Math.min(Math.pow(rawRatio, 2.0), 1.0);

            double speedReduction = 1.0 - (encumbrance * ServerConfig.INSTANCE.scrollSpeedReduction);
            lerpSpeed = baseLerpSpeed * speedReduction;
            lerpSpeed = Math.max(0.02, lerpSpeed);
        }

        grab.distance = net.minecraft.util.Mth.lerp((float) lerpSpeed, grab.distance, grab.targetDistance);
        if (Math.abs(grab.distance - grab.targetDistance) < 0.01F) {
            grab.distance = grab.targetDistance;
        }
    }
}

private static void enterComTurntableMode(Player player, GrabSession grab) {
    if (player == null || grab == null || grab.subLevel == null || grab.subLevel.isRemoved() || grab.subLevel.logicalPose() == null) {
        return;
    }
    Vector3d currentComWorld = grab.subLevel.logicalPose().transformPosition(new Vector3d(grab.localCenterOfMass));
    if (!currentComWorld.isFinite()) {
        return;
    }
    Vec3 eyePos = player.getEyePosition();
    double comDist = Mth.clamp(
            eyePos.distanceTo(new Vec3(currentComWorld.x, currentComWorld.y, currentComWorld.z)),
            ServerConfig.INSTANCE.scrollMinDistance,
            getMaxScrollDistance(player)
    );
    Vector3d comCamTarget = JOMLConversion.toJOML(eyePos.add(player.getLookAngle().scale(Math.max(ServerConfig.INSTANCE.minDistance, comDist))));
    grab.comDistance = (float) comDist;
    grab.comAnchorOffset.set(currentComWorld).sub(comCamTarget);
    grab.anchorGlobalOrigin.set(currentComWorld);
    grab.baseOrientation.set(grab.targetGlobalOrientation);
    grab.usingComConstraint = true;
    grab.regripCooldownTicks = 2;
    rebuildConstraint(grab);
}

private static void exitComTurntableMode(Player player, GrabSession grab, boolean isGhostEverything) {
    if (grab == null) {
        return;
    }
    if (player != null && grab.subLevel != null && !grab.subLevel.isRemoved()) {
        tryDynamicFrontSurfaceRegrip(player, grab, true);
        if (grab.subLevel.logicalPose() != null) {
            Vector3d newPivotWorld = grab.subLevel.logicalPose().transformPosition(new Vector3d(grab.localPivot));
            if (newPivotWorld.isFinite()) {
                Vec3 eyePos = player.getEyePosition();
                double newDist = Mth.clamp(
                        eyePos.distanceTo(new Vec3(newPivotWorld.x, newPivotWorld.y, newPivotWorld.z)),
                        ServerConfig.INSTANCE.scrollMinDistance,
                        getMaxScrollDistance(player)
                );
                Vector3d newCamTarget = JOMLConversion.toJOML(eyePos.add(player.getLookAngle().scale(Math.max(ServerConfig.INSTANCE.minDistance, newDist))));
                grab.distance = (float) newDist;
                grab.targetDistance = (float) newDist;
                grab.smoothedTargetAnchor.set(newCamTarget);
                grab.accumulatedPivotOffset.set(newPivotWorld).sub(newCamTarget);
                grab.anchorGlobalOrigin.set(newPivotWorld);
            }
        }
    }
    grab.usingComConstraint = false;
    if (!isGhostEverything && grab.subLevel != null && !grab.subLevel.isRemoved() && grab.subLevel.logicalPose() != null) {
        grab.baseOrientation.set((grab.snapLockedToGrid || grab.isRotating)
                ? grab.targetGlobalOrientation
                : grab.subLevel.logicalPose().orientation());
        rebuildConstraint(grab);
    }
    if (player != null && grab.subLevel != null && !grab.subLevel.isRemoved()) {
        syncGrabPivotToClient(player, grab);
    }
}

private static double scoreFrontSurfaceCandidate(Vector3d point, Vector3d localEye, Vector3d localLook, Vector3d localCom) {
    double dx = point.x - localEye.x;
    double dy = point.y - localEye.y;
    double dz = point.z - localEye.z;
    double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
    double along = dx * localLook.x + dy * localLook.y + dz * localLook.z;
    double px = dx - localLook.x * along;
    double py = dy - localLook.y * along;
    double pz = dz - localLook.z * along;
    double perp = Math.sqrt(px * px + py * py + pz * pz);
    double depthBehindCom = (point.x - localCom.x) * localLook.x
            + (point.y - localCom.y) * localLook.y
            + (point.z - localCom.z) * localLook.z;
    double score = dist + 0.55 * perp + Math.max(0.0, depthBehindCom) * 0.85;
    if (along < 0.25) {
        score += (0.25 - along) * 4.0;
    }
    return score;
}

private static boolean hasExposedFace(net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos pos, net.minecraft.world.level.block.state.BlockState state) {
    if (!state.isCollisionShapeFullBlock(level, pos)) {
        return true;
    }
    net.minecraft.core.BlockPos.MutableBlockPos neighbor = new net.minecraft.core.BlockPos.MutableBlockPos();
    for (net.minecraft.core.Direction dir : net.minecraft.core.Direction.values()) {
        neighbor.setWithOffset(pos, dir);
        net.minecraft.world.level.block.state.BlockState ns = level.getBlockState(neighbor);
        if (ns.isAir() || !ns.isCollisionShapeFullBlock(level, neighbor)) {
            return true;
        }
    }
    return false;
}

private static void tryDynamicFrontSurfaceRegrip(Player player, GrabSession grab, boolean forceFinal) {
    if (player == null || grab == null || grab.subLevel == null || grab.subLevel.isRemoved()) {
        return;
    }
    var pose = grab.subLevel.logicalPose();
    var plot = grab.subLevel.getPlot();
    net.minecraft.server.level.ServerLevel subWorld = grab.subLevel.getLevel();
    if (pose == null || pose.orientation() == null || plot == null || subWorld == null) {
        return;
    }
    Vec3 invEye = pose.transformPositionInverse(player.getEyePosition());
    if (invEye == null || !Double.isFinite(invEye.x) || !Double.isFinite(invEye.y) || !Double.isFinite(invEye.z)) {
        return;
    }
    Vector3d localEye = new Vector3d(invEye.x, invEye.y, invEye.z);
    Vec3 lookVec = player.getLookAngle();
    Vector3d localLook = new Vector3d(lookVec.x, lookVec.y, lookVec.z);
    new Quaterniond(pose.orientation()).invert().transform(localLook);
    double lookLenSq = localLook.lengthSquared();
    if (!Double.isFinite(lookLenSq) || lookLenSq < 1.0e-8) {
        return;
    }
    localLook.div(Math.sqrt(lookLenSq));
    Vector3d localCom = grab.localCenterOfMass;

    net.minecraft.core.BlockPos currentBlockPos = net.minecraft.core.BlockPos.containing(grab.localPivot.x, grab.localPivot.y, grab.localPivot.z);
    boolean currentAir = subWorld.getBlockState(currentBlockPos).isAir();
    double currentScore = currentAir ? Double.POSITIVE_INFINITY : scoreFrontSurfaceCandidate(grab.localPivot, localEye, localLook, localCom);
    double currentDepthBehindCom = (grab.localPivot.x - localCom.x) * localLook.x
            + (grab.localPivot.y - localCom.y) * localLook.y
            + (grab.localPivot.z - localCom.z) * localLook.z;
    boolean currentBehindCom = currentDepthBehindCom > 0.20;

    java.util.List<dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder> sortedChunks = new java.util.ArrayList<>();
    for (dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder chunk : plot.getLoadedChunks()) {
        if (chunk != null && chunk.getBoundingBox() != null) {
            sortedChunks.add(chunk);
        }
    }
    if (sortedChunks.isEmpty()) {
        return;
    }
    sortedChunks.sort(java.util.Comparator.comparingDouble(chunk -> {
        var b = chunk.getBoundingBox();
        int bx = chunk.getPos().getMinBlockX();
        int bz = chunk.getPos().getMinBlockZ();
        double cx = Mth.clamp(localEye.x, bx + b.minX(), bx + b.maxX() + 1.0);
        double cy = Mth.clamp(localEye.y, b.minY(), b.maxY() + 1.0);
        double cz = Mth.clamp(localEye.z, bz + b.minZ(), bz + b.maxZ() + 1.0);
        double dx = cx - localEye.x;
        double dy = cy - localEye.y;
        double dz = cz - localEye.z;
        return dx * dx + dy * dy + dz * dz;
    }));

    net.minecraft.core.BlockPos bestBlockPos = null;
    double bestScore = Double.POSITIVE_INFINITY;
    net.minecraft.core.BlockPos.MutableBlockPos cursor = new net.minecraft.core.BlockPos.MutableBlockPos();
    Vector3d candPoint = new Vector3d();
    int visited = 0;

    outerLoop:
    for (dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder chunk : sortedChunks) {
        var b = chunk.getBoundingBox();
        if (b == null || b.minX() > b.maxX() || b.minY() > b.maxY() || b.minZ() > b.maxZ()) {
            continue;
        }
        int bx = chunk.getPos().getMinBlockX();
        int bz = chunk.getPos().getMinBlockZ();
        double cx = Mth.clamp(localEye.x, bx + b.minX(), bx + b.maxX() + 1.0);
        double cy = Mth.clamp(localEye.y, b.minY(), b.maxY() + 1.0);
        double cz = Mth.clamp(localEye.z, bz + b.minZ(), bz + b.maxZ() + 1.0);
        double chunkMinDist = Math.sqrt((cx - localEye.x) * (cx - localEye.x) + (cy - localEye.y) * (cy - localEye.y) + (cz - localEye.z) * (cz - localEye.z));
        if (chunkMinDist >= bestScore) {
            continue;
        }
        for (int x = b.minX(); x <= b.maxX(); x++) {
            for (int y = b.minY(); y <= b.maxY(); y++) {
                for (int z = b.minZ(); z <= b.maxZ(); z++) {
                    if (++visited > 2048) {
                        break outerLoop;
                    }
                    cursor.set(bx + x, y, bz + z);
                    net.minecraft.world.level.block.state.BlockState state = subWorld.getBlockState(cursor);
                    if (state.isAir() || !hasExposedFace(subWorld, cursor, state)) {
                        continue;
                    }
                    candPoint.set(cursor.getX() + 0.5, cursor.getY() + 0.5, cursor.getZ() + 0.5);
                    double score = scoreFrontSurfaceCandidate(candPoint, localEye, localLook, localCom);
                    if (score < bestScore) {
                        bestScore = score;
                        bestBlockPos = cursor.immutable();
                    }
                }
            }
        }
    }

    if (bestBlockPos == null) {
        return;
    }
    if (bestBlockPos.equals(currentBlockPos)) {
        grab.regripCooldownTicks = 5;
        return;
    }
    boolean shouldSwitch = forceFinal
            ? (currentScore - bestScore > 0.25 || currentBehindCom)
            : (currentScore - bestScore > 0.40 || (currentBehindCom && currentScore - bestScore > 0.15));
    if (shouldSwitch) {
        Vector3d newPivot = GrabActionHandler.computeBlockShapeCenter(subWorld, bestBlockPos);
        if (newPivot.isFinite()) {
            grab.localPivot.set(newPivot);
            grab.regripCooldownTicks = 5;
            syncGrabPivotToClient(player, grab);
        }
    } else {
        grab.regripCooldownTicks = 5;
    }
}

private static void syncGrabPivotToClient(Player player, GrabSession grab) {
    if (player == null || grab == null || grab.subLevel == null || grab.subLevel.isRemoved() || grab.subLevel.logicalPose() == null) {
        return;
    }
    double rawMass = grab.subLevel.getMassTracker() != null ? grab.subLevel.getMassTracker().getMass() : 0.0;
    double syncedMass = rawMass;
    if (ServerConfig.INSTANCE.enableCooperativeLifting) {
        int lifters = ServerGrabManager.getLifterCount(grab.subLevel.getUniqueId());
        if (lifters > 1) {
            double coopDivisor = 1.0 + (lifters - 1) * (1.0 + ServerConfig.INSTANCE.cooperativeForceBonusPerExtraPlayer);
            syncedMass = rawMass / Math.max(1.0, coopDivisor);
        }
    }
    Vector3d pivotWorld = grab.subLevel.logicalPose().transformPosition(new Vector3d(grab.localPivot));
    double syncDist = Math.max(
            ServerConfig.INSTANCE.scrollMinDistance,
            player.getEyePosition().distanceTo(new Vec3(pivotWorld.x, pivotWorld.y, pivotWorld.z))
    );
    Services.NETWORK.sendSyncGrabState(player, syncedMass, grab.subLevel.getUniqueId(), grab.localPivot, syncDist);
}

private static void syncGhostState(UUID playerId, GrabSession grab, boolean isGhostEverything) {
    boolean rotationMode = grab.isRotationProtectionActive();
    byte currentMask = 0;
    if (isGhostEverything) currentMask |= ClientGhostState.MASK_EVERYTHING;
    if (rotationMode ? ServerConfig.INSTANCE.ignoreCollisionsRotationSelf : ServerConfig.INSTANCE.ignoreCollisionsGrabSelf) currentMask |= ClientGhostState.MASK_SELF;
    if (rotationMode ? ServerConfig.INSTANCE.ignoreCollisionsRotationOtherPlayers : ServerConfig.INSTANCE.ignoreCollisionsGrabOtherPlayers) currentMask |= ClientGhostState.MASK_OTHERS;
    if (rotationMode ? ServerConfig.INSTANCE.ignoreCollisionsRotationEntities : ServerConfig.INSTANCE.ignoreCollisionsGrabEntities) currentMask |= ClientGhostState.MASK_ENTITIES;
    if (rotationMode) currentMask |= ClientGhostState.MASK_ROTATING;

    if (!grab.hasSyncedGhostState || grab.lastCollisionMask != currentMask) {
        grab.lastCollisionMask = currentMask;
        grab.hasSyncedGhostState = true;
        Services.NETWORK.sendGhostStateSync(grab.subLevel, playerId, currentMask);
    }
}

}