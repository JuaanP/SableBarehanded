package dev.juaanp.barehanded.physics;

import dev.ryanhcode.sable.api.physics.PhysicsPipeline;
import dev.ryanhcode.sable.api.physics.constraint.PhysicsConstraintHandle;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import net.minecraft.util.Mth;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;

public class GrabSession {
public final ServerSubLevel subLevel;
public float distance;
public float targetDistance;
public final PhysicsPipeline pipeline;
public PhysicsConstraintHandle constraintHandle;

public final Vector3d localPivot;
public final Vector3d localCenterOfMass;

public boolean isRotating = false;
public int rotationTicksLeft = 0;
public boolean rotateAroundCenter = false;
public double snapYawAccum = 0.0;
public double snapPitchAccum = 0.0;
public boolean wasSnapRotating = false;
public double lastSnapAngleDegrees = 0.0;
public boolean snapLockedToGrid = false;
public final Quaterniond lastOrientationForSwoosh = new Quaterniond();
public boolean hasLastOrientationForSwoosh = false;
public int rotationSwooshCooldownTicks = 0;
public double smoothedAngularSpeed = 0.0;

public int suspendTicksLeft = 0;
public boolean isAltDown = false;

public byte lastCollisionMask = -1;
public boolean hasSyncedGhostState = false;

public final Vector3d anchorGlobalOrigin = new Vector3d();
public final Vector3d smoothedTargetAnchor = new Vector3d();
public boolean hasSmoothedTarget = false;
public final Vector3d lastPlayerEyePos = new Vector3d();
public final Vector3d smoothedPlayerEyeDelta = new Vector3d();
public boolean hasLastPlayerEyePos = false;
public final Quaterniond baseOrientation = new Quaterniond();
public final Quaterniond targetGlobalOrientation = new Quaterniond();
public final Quaterniond desiredGridOrientation = new Quaterniond();
public boolean hasDesiredGridOrientation = false;
public final double approxRadius;
public final Quaterniond relativeOrientation = new Quaterniond();
public boolean hasSyncedRelativeOrientation = false;

public double lastAppliedMovementPenalty = 0.0;

public final Vector3d accumulatedPivotOffset = new Vector3d();

public int impactTicks = 0;

public final boolean containsSurfMechanicalBlocks;

public GrabSession(ServerSubLevel subLevel, float distance, Vector3d localPivot, Vector3d localCenterOfMass,
                   Vector3d initialTarget, Quaterniond initialOrient, PhysicsPipeline pipeline,
                   boolean containsSurfMechanicalBlocks) {
    this.subLevel = subLevel;
    this.distance = distance;
    this.targetDistance = distance;
    this.localPivot = localPivot;
    this.localCenterOfMass = localCenterOfMass;
    this.pipeline = pipeline;
    this.containsSurfMechanicalBlocks = containsSurfMechanicalBlocks;

    this.anchorGlobalOrigin.set(initialTarget);
    this.smoothedTargetAnchor.set(initialTarget);
    this.hasSmoothedTarget = true;
    this.baseOrientation.set(initialOrient);
    this.targetGlobalOrientation.set(initialOrient);
    this.desiredGridOrientation.set(initialOrient);
    this.approxRadius = computeApproxRadius(subLevel);
}

private static double computeApproxRadius(ServerSubLevel subLevel) {
    if (subLevel == null || subLevel.getPlot() == null) return 0.866;
    try {
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        boolean found = false;
        for (PlotChunkHolder chunk : subLevel.getPlot().getLoadedChunks()) {
            if (chunk == null || chunk.getBoundingBox() == null) continue;
            var b = chunk.getBoundingBox();
            if (b.minX() > b.maxX() || b.minY() > b.maxY() || b.minZ() > b.maxZ()) continue;
            int bx = chunk.getPos().getMinBlockX();
            int bz = chunk.getPos().getMinBlockZ();
            minX = Math.min(minX, bx + b.minX());
            maxX = Math.max(maxX, bx + b.maxX());
            minY = Math.min(minY, b.minY());
            maxY = Math.max(maxY, b.maxY());
            minZ = Math.min(minZ, bz + b.minZ());
            maxZ = Math.max(maxZ, bz + b.maxZ());
            found = true;
        }
        if (!found) return 0.866;
        double dx = (maxX - minX) + 1.0;
        double dy = (maxY - minY) + 1.0;
        double dz = (maxZ - minZ) + 1.0;
        double halfDiag = 0.5 * Math.sqrt(dx * dx + dy * dy + dz * dz);
        return Mth.clamp(halfDiag, 0.5, 12.0);
    } catch (Exception e) {
        return 0.866;
    }
}

public void syncRelativeOrientation(net.minecraft.world.entity.player.Player player, Quaterniondc worldOrientation) {
    Quaterniond playerYaw = new Quaterniond().rotateY(Math.toRadians(-player.getYRot()));
    this.relativeOrientation.set(playerYaw).invert().mul(worldOrientation).normalize();
    this.hasSyncedRelativeOrientation = true;
}

public static boolean hasSuperStrength(net.minecraft.world.entity.player.Player player) {
    return (player.isCreative() && dev.juaanp.barehanded.config.ServerConfig.INSTANCE.creativeSuperStrength) ||
            (player.isSpectator() && dev.juaanp.barehanded.config.ServerConfig.INSTANCE.spectatorSuperStrength) ||
ServerGrabManager.hasSuperStrengthOverride(player);
}

}