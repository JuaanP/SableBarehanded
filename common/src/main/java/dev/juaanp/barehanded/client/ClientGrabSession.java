package dev.juaanp.barehanded.client;

import dev.juaanp.barehanded.config.ServerConfig;
import dev.juaanp.barehanded.platform.Services;
import dev.juaanp.barehanded.util.EncumbranceHelper;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

import java.util.UUID;

public class ClientGrabSession {
public static boolean isHoldingGrab = false;
public static boolean isWaitingForGrabSync = false;
public static boolean pendingStopGrab = false;
public static int waitingTicks = 0;


public static double grabbedMass = 0.0;
public static UUID grabbedSubLevelId = null;
public static Vector3d localGrabPivot = null;
public static double grabRestDistance = 0.0;
public static double currentTetherStrain = 0.0;
public static double smoothManipulationEffort = 0.0;
public static double smoothAppliedLoad = 0.0;
public static boolean isChargingThrow = false;
public static float throwChargeProgress = 0.0f;
public static int fatigueCueCooldownTicks = 0;

private static double pendingTurnInput = 0.0;
private static double pendingRotateInput = 0.0;
private static double pendingDistanceInput = 0.0;
private static Vec3 lastPivotPos = null;
private static double restAimLag = 0.0;
private static boolean restAimLagInitialized = false;
private static double smoothFovZoom = 0.0;
private static double fovZoomVelocity = 0.0;

public static void recordTurnInput(double magnitude) {
    if (!isHoldingGrab || !Double.isFinite(magnitude) || magnitude <= 0.0) return;
    pendingTurnInput = Math.min(200.0, pendingTurnInput + magnitude);
}

public static void recordRotateInput(double magnitude) {
    if (!isHoldingGrab || !Double.isFinite(magnitude) || magnitude <= 0.0) return;
    pendingRotateInput = Math.min(200.0, pendingRotateInput + magnitude);
}

public static void recordDistanceInput(double magnitude) {
    if (!isHoldingGrab || !Double.isFinite(magnitude) || magnitude <= 0.0) return;
    pendingDistanceInput = Math.min(20.0, pendingDistanceInput + magnitude);
}

public static double getSmoothFovEffort() {
    if (!isHoldingGrab) return 0.0;
    return Mth.clamp(smoothManipulationEffort, 0.0, 1.0);
}

public static double getSmoothFovZoom() {
    return Double.isFinite(smoothFovZoom) ? Mth.clamp(smoothFovZoom, 0.0, 0.50) : 0.0;
}

public static void resetFovSmoothing() {
    smoothFovZoom = 0.0;
    fovZoomVelocity = 0.0;
}

public static void tickDynamicFov(Player player) {
    double strengthScale = Mth.clamp(dev.juaanp.barehanded.config.ClientConfig.INSTANCE.dynamicFovStrength / 100.0, 0.0, 2.0);
    double targetZoom = 0.0;
    if (strengthScale > 1.0E-4 && isHoldingGrab && !isWaitingForGrabSync && player != null && !player.isCreative() && !player.isSpectator()) {
        net.minecraft.world.entity.ai.attributes.AttributeInstance moveSpeed = player.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
        net.minecraft.world.entity.ai.attributes.AttributeModifier grabMod = moveSpeed != null
                ? moveSpeed.getModifier(dev.juaanp.barehanded.physics.ServerGrabManager.getMovementPenaltyId())
                : null;
        if (grabMod != null && grabMod.amount() < 0.0) {
            double penalty = Mth.clamp(-grabMod.amount(), 0.0, 0.95);
            targetZoom = Mth.clamp(0.5 * penalty * getSmoothFovEffort() * strengthScale, 0.0, 0.48);
        }
    }
    if (!Double.isFinite(smoothFovZoom) || !Double.isFinite(fovZoomVelocity)) {
        smoothFovZoom = 0.0;
        fovZoomVelocity = 0.0;
        return;
    }
    if (Math.abs(smoothFovZoom - targetZoom) < 1.0E-4 && Math.abs(fovZoomVelocity) < 1.0E-4) {
        smoothFovZoom = targetZoom;
        fovZoomVelocity = 0.0;
        return;
    }
    double dt = 0.05;
    double omega = targetZoom > smoothFovZoom ? 6.0 : 5.0;
    double x = smoothFovZoom - targetZoom;
    double exp = Math.exp(-omega * dt);
    double nextX = (x + (fovZoomVelocity + omega * x) * dt) * exp;
    double nextVel = (fovZoomVelocity - omega * (fovZoomVelocity + omega * x) * dt) * exp;
    smoothFovZoom = Mth.clamp(targetZoom + nextX, 0.0, 0.50);
    fovZoomVelocity = nextVel;
}

private static void resetEffortTracking() {
    smoothManipulationEffort = 0.0;
    smoothAppliedLoad = 0.0;
    pendingTurnInput = 0.0;
    pendingRotateInput = 0.0;
    pendingDistanceInput = 0.0;
    lastPivotPos = null;
    restAimLag = 0.0;
    restAimLagInitialized = false;
}

public static void startWaiting() {
    isWaitingForGrabSync = true;
    ClientInputTracker.awaitingInitialUseRelease = true;
    currentTetherStrain = 0.0;
    resetEffortTracking();
    waitingTicks = 0;
}

public static void syncFromServer(int entityId, double mass, UUID subLevelId, Vector3d localPivot, double distance) {
    Minecraft mc = Minecraft.getInstance();
    if (mc == null || mc.player == null || mc.level == null) return;

    boolean sameActiveGrab = isHoldingGrab
            && !isWaitingForGrabSync
            && grabbedSubLevelId != null
            && grabbedSubLevelId.equals(subLevelId);
    boolean pivotChanged = localPivot != null && ClientGrabSession.localGrabPivot != null
            && localPivot.distanceSquared(ClientGrabSession.localGrabPivot) > 1.0e-4;
    isHoldingGrab = true;
    isWaitingForGrabSync = false;
    waitingTicks = 0;
    grabbedMass = Double.isFinite(mass) ? Math.max(0.0, mass) : 0.0;
    grabbedSubLevelId = subLevelId;
    ClientGrabSession.localGrabPivot = (localPivot != null && Double.isFinite(localPivot.x) && Double.isFinite(localPivot.y) && Double.isFinite(localPivot.z)) ? new Vector3d(localPivot) : null;
    grabRestDistance = Double.isFinite(distance) ? Math.max(0.0, distance) : 0.0;
    if (!sameActiveGrab) {
        ClientInputTracker.awaitingInitialUseRelease = true;
        currentTetherStrain = 0.0;
        resetEffortTracking();
    } else if (pivotChanged) {
        lastPivotPos = null;
    }
}

public static boolean isEffectiveCenterPivot(boolean isAltDown) {
    boolean invert = dev.juaanp.barehanded.config.ClientConfig.INSTANCE.toggleRotationPivot
            ? ClientInputTracker.isPivotToggleActive()
            : isAltDown;
    return dev.juaanp.barehanded.config.ClientConfig.INSTANCE.rotateAroundCenter ^ invert;
}

public static void reset() {
    grabbedMass = 0.0;
    grabbedSubLevelId = null;
    localGrabPivot = null;
    grabRestDistance = 0.0;
    currentTetherStrain = 0.0;
    resetEffortTracking();
    isChargingThrow = false;
    throwChargeProgress = 0.0f;
    fatigueCueCooldownTicks = 0;
    isHoldingGrab = false;
    isWaitingForGrabSync = false;
    pendingStopGrab = false;
    waitingTicks = 0;
}

public static void forceResetAndNotify() {
    boolean shouldNotify = isHoldingGrab || isWaitingForGrabSync;
    reset();
    if (shouldNotify) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.getConnection() != null) {
            Services.NETWORK.sendStopGrabbingRequest();
        }
    }
}

public static net.minecraft.world.phys.Vec3 constrainGrabTetherInput(LocalPlayer player, net.minecraft.world.phys.Vec3 movementInput) {
if (!isHoldingGrab || grabbedSubLevelId == null || player == null || movementInput == null) return movementInput;
if (!ServerConfig.INSTANCE.enablePhysicalTether || player.isCreative() || player.isSpectator()) return movementInput;
if (ClientInputTracker.isRotationModeActive()) return movementInput;
Minecraft mc = Minecraft.getInstance();
if (mc == null || mc.level == null) return movementInput;
SubLevelContainer container = SubLevelContainer.getContainer(mc.level);
if (container == null) return movementInput;
SubLevel subLevel = container.getSubLevel(grabbedSubLevelId);
if (subLevel == null || subLevel.isRemoved() || subLevel.logicalPose() == null) return movementInput;
Vector3d actualJoml = subLevel.logicalPose().transformPosition(new Vector3d(localGrabPivot));
if (!Double.isFinite(actualJoml.x) || !Double.isFinite(actualJoml.y) || !Double.isFinite(actualJoml.z)) return movementInput;
Vec3 eyePos = player.getEyePosition();
double dx = eyePos.x - actualJoml.x;
double dy = eyePos.y - actualJoml.y;
double dz = eyePos.z - actualJoml.z;
double currentDist = Math.sqrt(dx * dx + dy * dy + dz * dz);
double encumbrance = getEncumbranceRatio(player);
double extraLightSlack = (1.0 - Mth.clamp(encumbrance / 0.45, 0.0, 1.0)) * 0.65;
double tautDist = grabRestDistance + ServerConfig.INSTANCE.armStretchTolerance + extraLightSlack;
if (!Double.isFinite(currentDist) || !Double.isFinite(tautDist)) return movementInput;
double horizLenSq = dx * dx + dz * dz;
if (horizLenSq <= 1.0e-6) return movementInput;
double invHoriz = 1.0 / Math.sqrt(horizLenSq);
double awayDirX = dx * invHoriz;
double awayDirZ = dz * invHoriz;
float yawRad = player.getYRot() * ((float) Math.PI / 180.0F);
double sin = Mth.sin(yawRad);
double cos = Mth.cos(yawRad);
double worldX = movementInput.x * cos - movementInput.z * sin;
double worldZ = movementInput.z * cos + movementInput.x * sin;
double outwardIntent = worldX * awayDirX + worldZ * awayDirZ;
if (outwardIntent > 0.0) {
double remainingSlack = tautDist - currentDist;
double rampZone = Math.min(0.22, ServerConfig.INSTANCE.armStretchTolerance * 0.65);
if (remainingSlack <= 0.02) {
worldX -= awayDirX * outwardIntent;
worldZ -= awayDirZ * outwardIntent;
} else if (remainingSlack < rampZone) {
double scale = Mth.clamp(remainingSlack / rampZone, 0.0, 1.0);
double trim = outwardIntent * (1.0 - scale);
worldX -= awayDirX * trim;
worldZ -= awayDirZ * trim;
} else {
return movementInput;
}
double localX = worldX * cos + worldZ * sin;
double localZ = worldZ * cos - worldX * sin;
if (Double.isFinite(localX) && Double.isFinite(localZ)) {
return new Vec3(localX, movementInput.y, localZ);
}
}
return movementInput;
}

public static void tickTetherStrain(Player player) {
    if (player == null || !isHoldingGrab || grabbedSubLevelId == null || localGrabPivot == null) {
        currentTetherStrain = 0.0;
        resetEffortTracking();
        return;
    }
    if (player.isCreative() || player.isSpectator()) {
        currentTetherStrain = 0.0;
        resetEffortTracking();
        return;
    }

    Minecraft mc = Minecraft.getInstance();
    if (mc == null || mc.level == null) return;

    SubLevelContainer container = SubLevelContainer.getContainer(mc.level);
    if (container == null) {
        forceResetAndNotify();
        return;
    }

    SubLevel subLevel = container.getSubLevel(grabbedSubLevelId);
    if (subLevel != null && !subLevel.isRemoved()) {
        Vector3d actualGlobalPosJoml = subLevel.logicalPose().transformPosition(new Vector3d(localGrabPivot));
        if (!Double.isFinite(actualGlobalPosJoml.x) || !Double.isFinite(actualGlobalPosJoml.y) || !Double.isFinite(actualGlobalPosJoml.z)) {
            currentTetherStrain = 0.0;
            return;
        }
        Vec3 actualPos = new Vec3(actualGlobalPosJoml.x, actualGlobalPosJoml.y, actualGlobalPosJoml.z);
        Vec3 eyePos = player.getEyePosition();
        Vec3 toPivot = actualPos.subtract(eyePos);
        double currentDist = toPivot.length();

        if (ServerConfig.INSTANCE.enablePhysicalTether) {
            if (ClientInputTracker.isRotationModeActive()) {
                currentTetherStrain *= 0.85;
            } else {
                double stretchBeyondRest = currentDist - grabRestDistance;
                if (!Double.isFinite(stretchBeyondRest)) {
                    currentTetherStrain = 0.0;
                } else if (stretchBeyondRest > ServerConfig.INSTANCE.armStretchTolerance) {
                    double activeStretch = stretchBeyondRest - ServerConfig.INSTANCE.armStretchTolerance;
                    currentTetherStrain = Mth.clamp(activeStretch / 2.0, 0.0, 1.0);
                } else {
                    currentTetherStrain *= 0.85;
                }
            }
        } else {
            currentTetherStrain = 0.0;
        }

        double moveInput = 0.0;
        if (player instanceof LocalPlayer localPlayer && localPlayer.input != null) {
            moveInput = Math.hypot(localPlayer.input.forwardImpulse, localPlayer.input.leftImpulse);
            if (localPlayer.input.jumping) {
                moveInput = Math.max(moveInput, 0.75);
            }
        }
        double horizSpeed = player.getDeltaMovement().horizontalDistance() / 0.14;
        double moveEffort = Mth.clamp(Math.max(moveInput, horizSpeed), 0.0, 1.0);

        double turnEffort = Mth.clamp(pendingTurnInput / 14.0, 0.0, 1.0);
        double rotateEffort = Mth.clamp(pendingRotateInput / 12.0, 0.0, 1.0);
        double distanceEffort = Mth.clamp(pendingDistanceInput / 0.6, 0.0, 1.0);
        pendingTurnInput = 0.0;
        pendingRotateInput = 0.0;
        pendingDistanceInput = 0.0;

        double lateralLag = player.getLookAngle().cross(toPivot).length();
        if (!Double.isFinite(lateralLag)) lateralLag = 0.0;
        if (!restAimLagInitialized) {
            restAimLag = Math.min(lateralLag, 0.5);
            restAimLagInitialized = true;
        }
        double excessAimLag = Math.max(0.0, lateralLag - Math.max(0.22, restAimLag + 0.12));
        double aimLagEffort = Mth.clamp(excessAimLag / 0.95, 0.0, 1.0);

        double kineticEffort = 0.0;
        if (lastPivotPos != null) {
            double pivotSpeed = actualPos.distanceTo(lastPivotPos);
            if (Double.isFinite(pivotSpeed)) {
                kineticEffort = Mth.clamp((pivotSpeed - 0.015) / 0.22, 0.0, 1.0);
            }
        }
        lastPivotPos = actualPos;

        double throwEffort = isChargingThrow ? Mth.clamp(throwChargeProgress, 0.0, 1.0) : 0.0;

        double rawEffort = Math.max(
                Math.max(moveEffort, Math.max(turnEffort, Math.max(rotateEffort, distanceEffort))),
                Math.max(aimLagEffort, Math.max(kineticEffort, Math.max(currentTetherStrain, throwEffort)))
        );

        double effortAlpha = rawEffort > smoothManipulationEffort ? 0.12 : 0.08;
        smoothManipulationEffort = Mth.lerp(effortAlpha, smoothManipulationEffort, rawEffort);
        if (!Double.isFinite(smoothManipulationEffort) || smoothManipulationEffort < 0.002) {
            smoothManipulationEffort = 0.0;
        }

        double encumbrance = getEncumbranceRatio(player);
        double rawLoad = Math.max(encumbrance * smoothManipulationEffort, currentTetherStrain * Math.max(0.35, encumbrance));
        double loadAlpha = rawLoad > smoothAppliedLoad ? 0.18 : 0.12;
        smoothAppliedLoad = Mth.lerp(loadAlpha, smoothAppliedLoad, rawLoad);
        if (!Double.isFinite(smoothAppliedLoad) || smoothAppliedLoad < 0.002) {
            smoothAppliedLoad = 0.0;
        }
    } else {
        forceResetAndNotify();
    }
}

public static Vec3 getCurrentObjectPosition() {
    if (!isHoldingGrab || grabbedSubLevelId == null || localGrabPivot == null) return null;
    Minecraft mc = Minecraft.getInstance();
    if (mc == null || mc.level == null) return null;

    SubLevelContainer container = SubLevelContainer.getContainer(mc.level);
    if (container != null) {
        SubLevel subLevel = container.getSubLevel(grabbedSubLevelId);
        if (subLevel != null && !subLevel.isRemoved()) {
            Vector3d actualGlobalPosJoml = subLevel.logicalPose().transformPosition(new Vector3d(localGrabPivot));
            if (!Double.isFinite(actualGlobalPosJoml.x) || !Double.isFinite(actualGlobalPosJoml.y) || !Double.isFinite(actualGlobalPosJoml.z)) {
                return null;
            }
            return new Vec3(actualGlobalPosJoml.x, actualGlobalPosJoml.y, actualGlobalPosJoml.z);
        }
    }
    return null;
}

public static double getEncumbranceRatio(Player player) {
    if (player == null || !ServerConfig.INSTANCE.enableEncumbrance || !isHoldingGrab) return 0.0;
    if (player.isCreative() || player.isSpectator()) return 0.0;

    return EncumbranceHelper.getEncumbranceRatio(grabbedMass, player);
}

public static double getEffectiveEncumbranceRatio(Player player) {
    if (player == null) return 0.0;
    if (ClientAssemblyTracker.isActive()) return 1.0;
    if (isHoldingGrab) {
        return getEncumbranceRatio(player);
    }
    return 0.0;
}

}
