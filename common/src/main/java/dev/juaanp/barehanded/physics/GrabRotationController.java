package dev.juaanp.barehanded.physics;

import dev.juaanp.barehanded.config.ServerConfig;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.AxisAngle4d;
import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Vector3d;

public class GrabRotationController {
private static final double VECTOR_EPSILON = 1.0E-7;
private static final double ANGLE_EPSILON = 1.0E-7;
private static final double SNAP_TRIGGER_BASE_RAD = 0.14;
private static final double SNAP_TRIGGER_SCALE_RAD = 0.18;
private static final double SNAP_DOMINANT_AXIS_RATIO = 1.25;

private static final Quaterniond[] CUBE_ORIENTATIONS = buildCubeOrientations();

private static Quaterniond[] buildCubeOrientations() {
    Vector3d[] cardinals = new Vector3d[]{
            new Vector3d(1, 0, 0), new Vector3d(-1, 0, 0),
            new Vector3d(0, 1, 0), new Vector3d(0, -1, 0),
            new Vector3d(0, 0, 1), new Vector3d(0, 0, -1)
    };
    Quaterniond[] result = new Quaterniond[24];
    int idx = 0;
    for (Vector3d xDir : cardinals) {
        for (Vector3d yDir : cardinals) {
            if (Math.abs(xDir.dot(yDir)) > 0.5) continue;
            Vector3d zDir = new Vector3d(xDir).cross(yDir);
            Matrix3d mat = new Matrix3d().setColumn(0, xDir).setColumn(1, yDir).setColumn(2, zDir);
            result[idx++] = new Quaterniond().setFromNormalized(mat).normalize();
        }
    }
    return result;
}

private static void snapOrientationToGrid(Quaterniond orientation, double snapStepRad) {
    if (Math.abs(snapStepRad - Math.PI / 2.0) < 1.0E-3) {
        Quaterniond best = CUBE_ORIENTATIONS[0];
        double bestDot = -1.0;
        for (Quaterniond q : CUBE_ORIENTATIONS) {
            double d = Math.abs(q.dot(orientation));
            if (d > bestDot) {
                bestDot = d;
                best = q;
            }
        }
        Quaterniond snapped = new Quaterniond(best);
        if (snapped.dot(orientation) < 0.0) {
            snapped.set(-snapped.x, -snapped.y, -snapped.z, -snapped.w);
        }
        orientation.set(snapped);
        return;
    }
    Vector3d eulers = new Vector3d();
    orientation.getEulerAnglesYXZ(eulers);
    double sx;
    double sy;
    double sz;
    if (Math.abs(Math.abs(eulers.x) - Math.PI / 2.0) < 1.0E-3) {
        sx = Math.copySign(Math.PI / 2.0, eulers.x);
        sy = Math.round(eulers.y / snapStepRad) * snapStepRad;
        sz = 0.0;
    } else {
        sx = Math.round(eulers.x / snapStepRad) * snapStepRad;
        sy = Math.round(eulers.y / snapStepRad) * snapStepRad;
        sz = Math.round(eulers.z / snapStepRad) * snapStepRad;
    }
    Quaterniond snapped = new Quaterniond().rotationYXZ(sy, sx, sz).normalize();
    if (snapped.dot(orientation) < 0.0) {
        snapped.set(-snapped.x, -snapped.y, -snapped.z, -snapped.w);
    }
    orientation.set(snapped);
}

public static void applyRotation(Player player, double yaw, double pitch, boolean clientPrefersCenter) {
    double fallbackSnap = (ServerConfig.INSTANCE.enableSnapRotation && player.isShiftKeyDown()) ? ServerConfig.INSTANCE.rotationSnapAngle : 0.0;
    applyRotation(player, yaw, pitch, clientPrefersCenter, fallbackSnap);
}

public static void applyRotation(Player player, double yaw, double pitch, boolean clientPrefersCenter, double snapAngleDegrees) {
    if (!ServerConfig.INSTANCE.enableRotation) return;

    GrabSession grab = ServerGrabManager.getGrabSession(player);
    if (grab == null || grab.subLevel.isRemoved()) return;

    grab.rotateAroundCenter = clientPrefersCenter;

    if (grab.rotationTicksLeft == 0) {
        if (!grab.snapLockedToGrid) {
            grab.baseOrientation.set(grab.subLevel.logicalPose().orientation());
            grab.targetGlobalOrientation.set(grab.baseOrientation);
            grab.desiredGridOrientation.set(grab.baseOrientation);
            grab.hasDesiredGridOrientation = false;
            grab.syncRelativeOrientation(player, grab.baseOrientation);
            grab.lastSnapAngleDegrees = 0.0;
        } else if (!grab.hasDesiredGridOrientation) {
            grab.desiredGridOrientation.set(grab.targetGlobalOrientation);
        }
        grab.snapYawAccum = 0.0;
        grab.snapPitchAccum = 0.0;
        grab.wasSnapRotating = false;
        if (!clientPrefersCenter && !grab.usingComConstraint) {
            Vector3d currentActualPivotPos = grab.subLevel.logicalPose().transformPosition(new Vector3d(grab.localPivot));
            grab.anchorGlobalOrigin.set(currentActualPivotPos);
            if (!ServerConfig.INSTANCE.ignoreCollisionsRotationEverything) {
                GrabPhysicsController.rebuildConstraint(grab);
            }
        }
    }

    grab.rotationTicksLeft = ServerConfig.INSTANCE.rotationTicksWindow;

    boolean hasSuperStrength = GrabSession.hasSuperStrength(player);
    double mass = grab.subLevel.getMassTracker().getMass();
    double inertiaRadiusSq = Math.max(0.75, grab.approxRadius * grab.approxRadius);
    double rotStrength = Math.max(1.0, dev.juaanp.barehanded.util.EncumbranceHelper.getStrengthMultiplier(player));
    double effectiveRotMass = mass / rotStrength;
    double massFactor = hasSuperStrength ? 1.0 : Math.max(0.12, 1.0 / (1.0 + effectiveRotMass * inertiaRadiusSq * ServerConfig.INSTANCE.rotationMassDampingFactor));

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

    boolean snapMode = ServerConfig.INSTANCE.enableSnapRotation && Double.isFinite(snapAngleDegrees) && snapAngleDegrees > 0.0;
    if (snapMode) {
        double clampedSnapDeg = Mth.clamp(snapAngleDegrees, 15.0, 90.0);
        double snapStepRad = Math.toRadians(clampedSnapDeg);
        boolean relativeSnap = ServerConfig.INSTANCE.relativeSnapRotation;
        grab.snapLockedToGrid = !relativeSnap;
        if (!grab.wasSnapRotating || Math.abs(clampedSnapDeg - grab.lastSnapAngleDegrees) > 1.0E-3) {
            grab.wasSnapRotating = true;
            grab.lastSnapAngleDegrees = clampedSnapDeg;
            grab.snapYawAccum = 0.0;
            grab.snapPitchAccum = 0.0;
            if (!grab.hasDesiredGridOrientation) {
                grab.desiredGridOrientation.set(grab.targetGlobalOrientation);
            }
            if (!relativeSnap) {
                snapOrientationToGrid(grab.desiredGridOrientation, snapStepRad);
            }
            grab.hasDesiredGridOrientation = true;
        }
        double weightTriggerScale = hasSuperStrength ? 1.0 : (1.0 + (1.0 - massFactor) * 0.65);
        double triggerRad = (SNAP_TRIGGER_BASE_RAD + (clampedSnapDeg / 90.0) * SNAP_TRIGGER_SCALE_RAD) * weightTriggerScale;
        double rawYaw = Double.isFinite(yaw) ? yaw : 0.0;
        double rawPitch = Double.isFinite(pitch) ? pitch : 0.0;
        double absRawYaw = Math.abs(rawYaw);
        double absRawPitch = Math.abs(rawPitch);
        if (absRawYaw > absRawPitch * SNAP_DOMINANT_AXIS_RATIO) {
            grab.snapYawAccum += rawYaw;
            grab.snapPitchAccum *= 0.5;
        } else if (absRawPitch > absRawYaw * SNAP_DOMINANT_AXIS_RATIO) {
            grab.snapPitchAccum += rawPitch;
            grab.snapYawAccum *= 0.5;
        } else {
            double halfTrigger = triggerRad * 0.5;
            if (Math.abs(grab.snapYawAccum) >= halfTrigger && Math.abs(grab.snapYawAccum) >= Math.abs(grab.snapPitchAccum)) {
                grab.snapYawAccum += rawYaw;
            } else if (Math.abs(grab.snapPitchAccum) >= halfTrigger) {
                grab.snapPitchAccum += rawPitch;
            }
        }
        boolean yawReady = Math.abs(grab.snapYawAccum) >= triggerRad;
        boolean pitchReady = Math.abs(grab.snapPitchAccum) >= triggerRad;
        if (!hasSuperStrength && (yawReady || pitchReady) && grab.subLevel.logicalPose() != null && grab.subLevel.logicalPose().orientation() != null) {
            double lagDot = Mth.clamp(Math.abs(grab.subLevel.logicalPose().orientation().dot(grab.desiredGridOrientation)), 0.0, 1.0);
            double pendingAngle = 2.0 * Math.acos(lagDot);
            if (pendingAngle > snapStepRad * 0.85) {
                grab.snapYawAccum = Mth.clamp(grab.snapYawAccum, -triggerRad, triggerRad);
                grab.snapPitchAccum = Mth.clamp(grab.snapPitchAccum, -triggerRad, triggerRad);
                return;
            }
        }
        boolean snapped = false;
        if (yawReady && (!pitchReady || Math.abs(grab.snapYawAccum) >= Math.abs(grab.snapPitchAccum))) {
            double dir = Math.signum(grab.snapYawAccum);
            grab.snapYawAccum = 0.0;
            grab.snapPitchAccum = 0.0;
            grab.desiredGridOrientation.premul(new Quaterniond().rotateY(dir * snapStepRad));
            snapped = true;
        } else if (pitchReady) {
            double dir = Math.signum(grab.snapPitchAccum);
            grab.snapYawAccum = 0.0;
            grab.snapPitchAccum = 0.0;
            if (relativeSnap) {
                grab.desiredGridOrientation.premul(new Quaterniond(new AxisAngle4d(dir * snapStepRad, right.x, right.y, right.z)));
            } else {
                double ax = Math.abs(right.x) >= Math.abs(right.z) ? Math.signum(right.x) : 0.0;
                double az = Math.abs(right.x) >= Math.abs(right.z) ? 0.0 : Math.signum(right.z);
                grab.desiredGridOrientation.premul(new Quaterniond(new AxisAngle4d(dir * snapStepRad, ax, 0.0, az)));
            }
            snapped = true;
        }
        if (snapped) {
            if (!relativeSnap) {
                snapOrientationToGrid(grab.desiredGridOrientation, snapStepRad);
            } else {
                grab.desiredGridOrientation.normalize();
}
grab.hasDesiredGridOrientation = true;
}
return;
    }

    grab.snapLockedToGrid = false;
    grab.hasDesiredGridOrientation = false;
    if (grab.wasSnapRotating) {
        grab.wasSnapRotating = false;
        grab.lastSnapAngleDegrees = 0.0;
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
        grab.desiredGridOrientation.set(grab.targetGlobalOrientation);
        grab.syncRelativeOrientation(player, grab.targetGlobalOrientation);
    }
}

}
