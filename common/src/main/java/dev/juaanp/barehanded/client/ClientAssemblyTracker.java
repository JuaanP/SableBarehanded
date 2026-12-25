package dev.juaanp.barehanded.client;

import dev.juaanp.barehanded.config.ClientConfig;
import dev.juaanp.barehanded.config.ServerConfig;
import dev.juaanp.barehanded.mixin.accesor.MultiPlayerGameModeAccessor;
import dev.juaanp.barehanded.platform.Services;
import dev.juaanp.barehanded.util.AssemblyBehaviorHelper;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

/**
 * Tracks client-side barehanded assembly charging, pull intensity, and tether constraints.
 */
public class ClientAssemblyTracker {
    public static int assemblyChargeTicks = 0;
    public static BlockPos assemblyTargetPos = null;
    public static SubLevel assemblySubLevel = null;
    public static int currentRequiredAssemblyTicks = 20;
    public static double initialAssemblyDistance = 0.0;
    public static boolean isPulling = false;
    public static float smoothPullIntensity = 0.0F;
    public static boolean smoothPullIntensityInitialized = false;
    public static boolean initiatedWithGrabKey = false;

    /**
     * Returns whether a client-side assembly charge is currently active.
     *
     * @return {@code true} if an assembly target is set
     */
    public static boolean isActive() {
        return assemblyTargetPos != null;
    }

    /**
     * Resets all assembly tracking fields without clearing the grab toggle key state.
     */
    public static void reset() {
        assemblyChargeTicks = 0;
        assemblyTargetPos = null;
        assemblySubLevel = null;
        initialAssemblyDistance = 0.0;
        isPulling = false;
        smoothPullIntensity = 0.0F;
        smoothPullIntensityInitialized = false;
        initiatedWithGrabKey = false;
    }

    /**
     * Cancels the active assembly charge and clears the client grab toggle state.
     */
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

    /**
     * Applies the assembly tether constraint keeping the player within maximum assembly distance.
     *
     * @param mc the active Minecraft client instance
     */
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
        if (!Double.isFinite(currentDist) || !Double.isFinite(maxDist) || !Double.isFinite(buffer)) {
            cancel();
            return;
        }

        if (currentDist > maxDist + buffer) {
            cancel();
            return;
        }

        if (currentDist > maxDist) {
            smoothPullIntensity = 1.0F;
            isPulling = true;

            Vec3 diff = targetCenter.subtract(playerEye);
            if (diff.lengthSqr() < 1.0e-8) return;
            Vec3 toTarget = diff.normalize();
            Vec3 awayDir = toTarget.scale(-1.0);
            Vec3 currentVel = mc.player.getDeltaMovement();
            double awaySpeed = currentVel.dot(awayDir);

            if (awaySpeed > 0.0) {
                Vec3 newVel = currentVel.subtract(awayDir.scale(awaySpeed));
                double overStretch = currentDist - maxDist;
                newVel = newVel.add(toTarget.scale(overStretch * ServerConfig.INSTANCE.assemblyTetherStiffness));
                if (Double.isFinite(newVel.x) && Double.isFinite(newVel.y) && Double.isFinite(newVel.z)) {
                    mc.player.setDeltaMovement(newVel);
                }
            }
        }
    }

    /**
     * Advances the assembly charge timer and sends the assemble-grab packet once complete.
     *
     * @param mc         the active Minecraft client instance
     * @param isSneaking whether the local player is currently sneaking
     */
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
            if (pullThreshold <= 0.0 || stretch > pullThreshold) {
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

        if (mc.gameMode != null) mc.gameMode.stopDestroyBlock();

        if (assemblyChargeTicks >= currentRequiredAssemblyTicks) {
            Services.NETWORK.sendAssembleGrabRequest(assemblyTargetPos, ClientConfig.INSTANCE.unsneakOnTreeBreak);
            ClientGrabSession.startWaiting();
            reset();
        }
    }

    /**
     * Attempts to start a barehanded assembly charge at the hit block position.
     *
     * @param mc         the active Minecraft client instance
     * @param blockHit   the block raycast hit result
     * @param isSneaking whether the player is sneaking
     * @param isAltDown  whether the pivot/ALT modifier is held
     * @return {@code true} if an assembly charge was started
     */
    public static boolean tryStartAssembly(Minecraft mc, BlockHitResult blockHit, boolean isSneaking, boolean isAltDown) {
        return tryStartAssembly(mc, blockHit, isSneaking, isAltDown, false);
    }

    /**
     * Attempts to start a barehanded assembly charge at the hit block position.
     *
     * @param mc         the active Minecraft client instance
     * @param blockHit   the block raycast hit result
     * @param isSneaking whether the player is sneaking
     * @param isAltDown  whether the pivot/ALT modifier is held
     * @param viaGrabKey whether the action was initiated via the dedicated grab key
     * @return {@code true} if an assembly charge was started
     */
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
        smoothPullIntensity = 0.0F;
        smoothPullIntensityInitialized = false;
        initialAssemblyDistance = distanceToHit;
        initiatedWithGrabKey = viaGrabKey;

        var blocksToAssemble = AssemblyBehaviorHelper.getConnectedBlocks(levelToUse, currentPos);
        currentRequiredAssemblyTicks = AssemblyBehaviorHelper.calculateAssemblyTicks(mc.player, levelToUse, blocksToAssemble);

        if (mc.gameMode != null) mc.gameMode.stopDestroyBlock();
        return true;
    }
}
