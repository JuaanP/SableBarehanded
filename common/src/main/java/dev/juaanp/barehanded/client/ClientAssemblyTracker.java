package dev.juaanp.barehanded.client;

import dev.juaanp.barehanded.config.ClientConfig;
import dev.juaanp.barehanded.config.ServerConfig;
import dev.juaanp.barehanded.mixin.accesor.MultiPlayerGameModeAccessor;
import dev.juaanp.barehanded.platform.Services;
import dev.juaanp.barehanded.util.AssemblyBehaviorHelper;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

// Tracks client-side barehanded assembly charging, pull intensity, and tether constraints.
public class ClientAssemblyTracker {
private static final double MAX_ARM_PULL_LEAN = 0.20;


public static int assemblyChargeTicks = 0;
public static BlockPos assemblyTargetPos = null;
public static SubLevel assemblySubLevel = null;
public static int currentRequiredAssemblyTicks = 20;
public static double initialAssemblyDistance = 0.0;
public static boolean isPulling = false;
public static boolean isPressingPullAway = false;
public static float smoothPullIntensity = 0.0F;
public static boolean smoothPullIntensityInitialized = false;
public static boolean initiatedWithGrabKey = false;
public static java.util.List<dev.juaanp.barehanded.client.handler.AssemblyParticleHandler.AttachedSeam> attachedSeams = java.util.Collections.emptyList();

public static boolean isActive() {
    return assemblyTargetPos != null;
}

public static void reset() {
    assemblyChargeTicks = 0;
    assemblyTargetPos = null;
    assemblySubLevel = null;
    initialAssemblyDistance = 0.0;
    isPulling = false;
    isPressingPullAway = false;
    smoothPullIntensity = 0.0F;
    smoothPullIntensityInitialized = false;
    initiatedWithGrabKey = false;
    attachedSeams = java.util.Collections.emptyList();
}

public static void cancel() {
    reset();
    ClientInputTracker.grabToggleActive = false;
}

private static Vec3 getTargetGlobalCenter() {
    if (assemblyTargetPos == null) {
        return null;
    }
    if (assemblySubLevel != null && !assemblySubLevel.isRemoved()) {
        Vector3d localCenter = new Vector3d(assemblyTargetPos.getX() + 0.5, assemblyTargetPos.getY() + 0.5, assemblyTargetPos.getZ() + 0.5);
        Vector3d globalCenter = assemblySubLevel.logicalPose().transformPosition(localCenter);
        if (!Double.isFinite(globalCenter.x) || !Double.isFinite(globalCenter.y) || !Double.isFinite(globalCenter.z)) {
            return null;
        }
        return new Vec3(globalCenter.x, globalCenter.y, globalCenter.z);
    }
    return Vec3.atCenterOf(assemblyTargetPos);
}

public static double getTautDistance() {
    double maxDist = ServerConfig.INSTANCE.barehandedAssemblyMaxDistance;
    double pullAllowance = Math.max(ServerConfig.INSTANCE.pullThreshold + 0.12, MAX_ARM_PULL_LEAN);
    return Math.min(maxDist, initialAssemblyDistance + pullAllowance);
}

public static Vec3 constrainMovementInput(LocalPlayer player, Vec3 movementInput) {
    if (!isActive() || player == null || movementInput == null) {
        isPressingPullAway = false;
        return movementInput;
    }
    Vec3 targetCenter = getTargetGlobalCenter();
    if (targetCenter == null) {
        isPressingPullAway = false;
        return movementInput;
    }

    Vec3 playerEye = player.getEyePosition();
    double currentDist = playerEye.distanceTo(targetCenter);
    double tautDist = getTautDistance();
    if (!Double.isFinite(currentDist) || !Double.isFinite(tautDist)) {
        isPressingPullAway = false;
        return movementInput;
    }

    double awayX = playerEye.x - targetCenter.x;
    double awayZ = playerEye.z - targetCenter.z;
    double awayHorizLenSq = awayX * awayX + awayZ * awayZ;

    if (awayHorizLenSq <= 1.0e-6) {
        isPressingPullAway = movementInput.z < -0.05;
        return movementInput;
    }

    double invHorizLen = 1.0 / Math.sqrt(awayHorizLenSq);
    double awayDirX = awayX * invHorizLen;
    double awayDirZ = awayZ * invHorizLen;

    float yawRad = player.getYRot() * ((float) Math.PI / 180.0F);
    double sin = Mth.sin(yawRad);
    double cos = Mth.cos(yawRad);

    double worldX = movementInput.x * cos - movementInput.z * sin;
    double worldZ = movementInput.z * cos + movementInput.x * sin;

    double outwardIntent = worldX * awayDirX + worldZ * awayDirZ;
    isPressingPullAway = outwardIntent > 0.05;

    if (outwardIntent > 0.0) {
        double remainingSlack = tautDist - currentDist;
        if (remainingSlack <= 0.02) {
            worldX -= awayDirX * outwardIntent;
            worldZ -= awayDirZ * outwardIntent;
            worldX = worldX * 0.5;
            worldZ = worldZ * 0.5;
        } else {
            double maxSlack = Math.max(0.05, tautDist - initialAssemblyDistance);
            double slackRatio = Mth.clamp(remainingSlack / maxSlack, 0.0, 1.0);
            double outwardScale = slackRatio * (1.0 - ServerConfig.INSTANCE.assemblyMovementDamping * 0.5);
            double trim = outwardIntent * (1.0 - outwardScale);
            worldX -= awayDirX * trim;
            worldZ -= awayDirZ * trim;
        }

        double localX = worldX * cos + worldZ * sin;
        double localZ = worldZ * cos - worldX * sin;
        if (Double.isFinite(localX) && Double.isFinite(localZ)) {
            return new Vec3(localX, movementInput.y, localZ);
        }
    }

    return movementInput;
}

public static void tickAssemblyTether(Minecraft mc) {
    if (!isActive() || mc == null || mc.player == null) return;

    if (assemblySubLevel != null && assemblySubLevel.isRemoved()) {
        cancel();
        return;
    }

    Vec3 targetCenter = getTargetGlobalCenter();
    if (targetCenter == null) {
        cancel();
        return;
    }
    Vec3 playerEye = mc.player.getEyePosition();
    double currentDist = playerEye.distanceTo(targetCenter);

    double maxDist = ServerConfig.INSTANCE.barehandedAssemblyMaxDistance;
    double buffer = ServerConfig.INSTANCE.assemblyMaxStretchBuffer;
    double tautDist = getTautDistance();
    if (!Double.isFinite(currentDist) || !Double.isFinite(maxDist) || !Double.isFinite(buffer) || !Double.isFinite(tautDist)) {
        cancel();
        return;
    }

    if (currentDist > maxDist + buffer) {
        cancel();
        return;
    }

    if (currentDist > tautDist) {
        Vec3 diff = targetCenter.subtract(playerEye);
        if (diff.lengthSqr() < 1.0e-8) return;
        Vec3 toTarget = diff.normalize();
        Vec3 awayDir = toTarget.scale(-1.0);
        Vec3 currentVel = mc.player.getDeltaMovement();
        Vec3 newVel = currentVel;

        double awaySpeed = currentVel.dot(awayDir);
        if (awaySpeed > 0.0) {
            newVel = newVel.subtract(awayDir.scale(awaySpeed));
        }

        double overStretch = currentDist - tautDist;
        if (overStretch > 0.01) {
            double stiffness = Math.max(0.35, ServerConfig.INSTANCE.assemblyTetherStiffness);
            double pullMag = Math.min(0.18, overStretch * stiffness);
            double pullY = mc.player.onGround() ? toTarget.y * pullMag * 0.25 : toTarget.y * pullMag;
            newVel = newVel.add(toTarget.x * pullMag, pullY, toTarget.z * pullMag);
        }

        if (Double.isFinite(newVel.x) && Double.isFinite(newVel.y) && Double.isFinite(newVel.z)) {
            mc.player.setDeltaMovement(newVel);
        }
    }
}

public static void tickCharge(Minecraft mc, boolean isSneaking) {
    if (!isActive() || mc == null || mc.player == null) {
        cancel();
        return;
    }
    if (assemblySubLevel != null && assemblySubLevel.isRemoved()) {
        cancel();
        return;
    }
    if (initiatedWithGrabKey) {
        if (!ClientInputTracker.grabToggleActive) {
            cancel();
            return;
        }
    } else if (!isSneaking) {
        cancel();
        return;
    }

    Vec3 targetCenter = getTargetGlobalCenter();
    if (targetCenter == null) {
        cancel();
        return;
    }
    Vec3 playerEyePos = mc.player.getEyePosition();
    double currentDist = playerEyePos.distanceTo(targetCenter);
    double stretch = currentDist - initialAssemblyDistance;
    if (!Double.isFinite(currentDist) || !Double.isFinite(stretch)) {
        cancel();
        return;
    }

    boolean requiresPulling = currentRequiredAssemblyTicks > 2;
    float targetPull = 0.0F;
    boolean shouldAdvanceCharge = false;

    if (!requiresPulling) {
        targetPull = 1.0F;
        shouldAdvanceCharge = true;
    } else {
        double pullThreshold = ServerConfig.INSTANCE.pullThreshold;
        if (pullThreshold <= 0.0 || isPressingPullAway || stretch > pullThreshold) {
            targetPull = 1.0F;
            shouldAdvanceCharge = true;
        } else if (stretch > 0.05) {
            targetPull = (float) Math.min(1.0, stretch / pullThreshold);
            shouldAdvanceCharge = true;
        }
    }

    if (!smoothPullIntensityInitialized) {
        smoothPullIntensity = targetPull;
        smoothPullIntensityInitialized = true;
    } else {
        smoothPullIntensity += (targetPull - smoothPullIntensity) * 0.15F;
    }
    isPulling = smoothPullIntensity > 0.05F;

    if (shouldAdvanceCharge) {
        assemblyChargeTicks++;
    }
    float particleCharge = Math.max(0.0F, Math.min(1.0F, (float) assemblyChargeTicks / Math.max(1.0F, (float) currentRequiredAssemblyTicks)));
    dev.juaanp.barehanded.client.handler.AssemblyParticleHandler.tickLocalAssemblyParticles(mc, assemblyTargetPos, assemblySubLevel, attachedSeams, smoothPullIntensity, particleCharge);

    if (mc.gameMode != null) mc.gameMode.stopDestroyBlock();

    if (assemblyChargeTicks >= currentRequiredAssemblyTicks) {
        dev.juaanp.barehanded.client.handler.AssemblyParticleHandler.spawnLocalDetachBurst(mc, assemblyTargetPos, assemblySubLevel, attachedSeams);
        Services.NETWORK.sendAssembleGrabRequest(assemblyTargetPos, ClientConfig.INSTANCE.unsneakOnTreeBreak);
        ClientGrabSession.startWaiting();
        reset();
    }
}

public static boolean tryStartAssembly(Minecraft mc, BlockHitResult blockHit, boolean isSneaking, boolean isAltDown) {
    return tryStartAssembly(mc, blockHit, isSneaking, isAltDown, false);
}

public static boolean tryStartAssembly(Minecraft mc, BlockHitResult blockHit, boolean isSneaking, boolean isAltDown, boolean viaGrabKey) {
    if (mc == null || mc.player == null || mc.level == null || blockHit == null || blockHit.getBlockPos() == null) return false;
    if (!ClientConfig.INSTANCE.enableClientAssembly || !ServerConfig.INSTANCE.enableBarehandedAssembly) return false;
    if (!isSneaking && !viaGrabKey) return false;

    BlockPos currentPos = blockHit.getBlockPos();
    SubLevel subLevel = Sable.HELPER.getContaining(mc.level, currentPos);
    if (subLevel == null) {
        Vector3d hitPos = new Vector3d(blockHit.getLocation().x, blockHit.getLocation().y, blockHit.getLocation().z);
        subLevel = Sable.HELPER.getContaining(mc.level, hitPos);
    }
    if (subLevel != null && (!isAltDown || !ServerConfig.INSTANCE.enableRipOffBlocks)) return false;

    Level levelToUse = subLevel != null ? subLevel.getLevel() : mc.level;
    if (levelToUse == null) return false;

    Vec3 blockCenter;
    if (subLevel != null) {
        Vector3d localCenter = new Vector3d(currentPos.getX() + 0.5, currentPos.getY() + 0.5, currentPos.getZ() + 0.5);
        Vector3d globalCenter = subLevel.logicalPose().transformPosition(localCenter);
        if (!Double.isFinite(globalCenter.x) || !Double.isFinite(globalCenter.y) || !Double.isFinite(globalCenter.z)) return false;
        blockCenter = new Vec3(globalCenter.x, globalCenter.y, globalCenter.z);
    } else {
        blockCenter = Vec3.atCenterOf(currentPos);
    }

    double distanceToHit = mc.player.getEyePosition().distanceTo(blockCenter);
    if (!Double.isFinite(distanceToHit) || distanceToHit > ServerConfig.INSTANCE.barehandedAssemblyMaxDistance) return false;

    BlockState state = levelToUse.getBlockState(currentPos);
    if (AssemblyBehaviorHelper.isIgnored(levelToUse, currentPos, state)) return false;

    if (ClientConfig.INSTANCE.preventAssemblyWhenMining && mc.gameMode != null) {
        float miningProgress = ((MultiPlayerGameModeAccessor) mc.gameMode).getDestroyProgress();
        if (miningProgress > ClientConfig.INSTANCE.barehandedAssemblyMiningThreshold) return false;
    }

    assemblySubLevel = subLevel;
    assemblyTargetPos = currentPos;
    assemblyChargeTicks = 1;
    isPulling = false;
    isPressingPullAway = false;
    smoothPullIntensity = 0.0F;
    smoothPullIntensityInitialized = false;
    initialAssemblyDistance = distanceToHit;
    initiatedWithGrabKey = viaGrabKey;

    var blocksToAssemble = AssemblyBehaviorHelper.getConnectedBlocks(levelToUse, currentPos);
    currentRequiredAssemblyTicks = AssemblyBehaviorHelper.calculateAssemblyTicks(mc.player, levelToUse, blocksToAssemble);
    attachedSeams = dev.juaanp.barehanded.client.handler.AssemblyParticleHandler.collectAttachedSeams(levelToUse, currentPos, blocksToAssemble);

    if (mc.gameMode != null) mc.gameMode.stopDestroyBlock();
    return true;
}

}
