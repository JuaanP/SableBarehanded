package dev.juaanp.barehanded.physics;

import dev.juaanp.barehanded.config.ServerConfig;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.AxisAngle4d;
import org.joml.Quaterniond;
import org.joml.Vector3d;

public class GrabRotationController {
private static final double VECTOR_EPSILON = 1.0E-7;
private static final double ANGLE_EPSILON = 1.0E-7;

private static void snapOrientationToGrid(Quaterniond orientation, double snapStepRad) {
    Vector3d eulers = new Vector3d();
    orientation.getEulerAnglesXYZ(eulers);
    double sx = Math.round(eulers.x / snapStepRad) * snapStepRad;
    double sy = Math.round(eulers.y / snapStepRad) * snapStepRad;
    double sz = Math.round(eulers.z / snapStepRad) * snapStepRad;
    orientation.identity().rotateXYZ(sx, sy, sz).normalize();
}

public static void applyRotation(Player player, double yaw, double pitch, boolean clientPrefersCenter) {
    if (!ServerConfig.INSTANCE.enableRotation) return;

    GrabSession grab = ServerGrabManager.getGrabSession(player);
    if (grab == null || grab.subLevel.isRemoved()) return;

    grab.rotateAroundCenter = clientPrefersCenter;

    if (grab.rotationTicksLeft == 0) {
        grab.baseOrientation.set(grab.subLevel.logicalPose().orientation());
        grab.targetGlobalOrientation.set(grab.baseOrientation);
        grab.syncRelativeOrientation(player, grab.baseOrientation);
        grab.snapYawAccum = 0.0;
        grab.snapPitchAccum = 0.0;
        grab.wasSnapRotating = false;
        Vector3d currentActualPivotPos = grab.subLevel.logicalPose().transformPosition(new Vector3d(grab.localPivot));
        grab.anchorGlobalOrigin.set(currentActualPivotPos);
        if (!ServerConfig.INSTANCE.ignoreCollisionsRotationEverything) {
            GrabPhysicsController.rebuildConstraint(grab);
        }
    }

    grab.rotationTicksLeft = ServerConfig.INSTANCE.rotationTicksWindow;

    boolean hasSuperStrength = GrabSession.hasSuperStrength(player);
    double mass = grab.subLevel.getMassTracker().getMass();
    double massFactor = hasSuperStrength ? 1.0 : Math.max(0.15, 1.0 / (1.0 + mass * ServerConfig.INSTANCE.rotationMassDampingFactor));

    double yawDelta = yaw * massFactor;
    double pitchDelta = pitch * massFactor;

    final Vec3 look = player.getLookAngle();
    final Vec3 worldUp = new Vec3(0.0, 1.0, 0.0);

    Vec3 right = look.cross(worldUp);
    double rLen = right.length();
    if (rLen < VECTOR_EPSILON) {
        double yr = Math.toRadians(player.getYRot());
        right = new Vec3(Math.cos(yr), 0.0, Math.sin(yr));
    } else {
        right = right.scale(1.0 / rLen);
    }

    boolean snapMode = ServerConfig.INSTANCE.enableSnapRotation && player.isShiftKeyDown();
    if (snapMode) {
        double snapStepRad = Math.toRadians(ServerConfig.INSTANCE.rotationSnapAngle);
        if (!grab.wasSnapRotating) {
            grab.wasSnapRotating = true;
            grab.snapYawAccum = 0.0;
            grab.snapPitchAccum = 0.0;
            snapOrientationToGrid(grab.targetGlobalOrientation, snapStepRad);
            grab.syncRelativeOrientation(player, grab.targetGlobalOrientation);
        }
        grab.snapYawAccum += yawDelta;
        grab.snapPitchAccum += pitchDelta;
        double triggerRad = Math.max(0.18, snapStepRad * 0.45);
        boolean snapped = false;
        while (Math.abs(grab.snapYawAccum) >= triggerRad) {
            double dir = Math.signum(grab.snapYawAccum);
            grab.snapYawAccum -= dir * triggerRad;
            grab.targetGlobalOrientation.premul(new Quaterniond().rotateY(dir * snapStepRad));
            snapped = true;
        }
        while (Math.abs(grab.snapPitchAccum) >= triggerRad) {
            double dir = Math.signum(grab.snapPitchAccum);
            grab.snapPitchAccum -= dir * triggerRad;
            double ax = Math.abs(right.x) >= Math.abs(right.z) ? Math.signum(right.x) : 0.0;
            double az = Math.abs(right.x) >= Math.abs(right.z) ? 0.0 : Math.signum(right.z);
            grab.targetGlobalOrientation.premul(new Quaterniond(new AxisAngle4d(dir * snapStepRad, ax, 0.0, az)));
            snapped = true;
        }
        if (snapped) {
            snapOrientationToGrid(grab.targetGlobalOrientation, snapStepRad);
            grab.syncRelativeOrientation(player, grab.targetGlobalOrientation);
        }
        return;
    }

    if (grab.wasSnapRotating) {
        grab.wasSnapRotating = false;
        grab.snapYawAccum = 0.0;
        grab.snapPitchAccum = 0.0;
    }

    if (player.isShiftKeyDown()) {
        yawDelta *= 0.35;
        pitchDelta *= 0.35;
    }

    if (ServerConfig.INSTANCE.preventFastRotations) {
        double magnitude = Math.sqrt(yawDelta * yawDelta + pitchDelta * pitchDelta);
        if (magnitude > ServerConfig.INSTANCE.maxRotationSpeed) {
            double scale = ServerConfig.INSTANCE.maxRotationSpeed / magnitude;
            yawDelta *= scale;
            pitchDelta *= scale;
        }
    }

    boolean rotated = false;
    if (Math.abs(yawDelta) > ANGLE_EPSILON) {
        grab.targetGlobalOrientation.premul(new Quaterniond().rotateY(yawDelta));
        rotated = true;
    }
    if (Math.abs(pitchDelta) > ANGLE_EPSILON) {
        grab.targetGlobalOrientation.premul(new Quaterniond(new AxisAngle4d(pitchDelta, right.x, right.y, right.z)));
        rotated = true;
    }
    if (rotated) {
        grab.targetGlobalOrientation.normalize();
        grab.syncRelativeOrientation(player, grab.targetGlobalOrientation);
    }
}

}
