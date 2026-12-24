package dev.juaanp.barehanded.physics;

import dev.juaanp.barehanded.compat.RagdollCompatService;
import dev.juaanp.barehanded.config.ServerConfig;
import dev.juaanp.barehanded.physics.impact.ImpactFaceDetector;
import dev.juaanp.barehanded.physics.impact.ImpactResult;
import dev.juaanp.barehanded.physics.impact.PlayerIntentValidator;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public class ImpactDisassembleHandler {
private static final Map<UUID, Vector3d> previousPositions = new HashMap<>();
private static final Map<UUID, Vector3d> calculatedVelocities = new HashMap<>();
private static final double M_S_TO_B_T = 1.0 / 20.0;
private static final double TICKS_PER_SECOND = 20.0;

/**
 * @return true if the grab session was ended or is no longer active for this sub-level
 */
public static boolean checkImpact(ServerPlayer player, ServerSubLevel subLevel, GrabSession grab) {
    if (!ServerConfig.INSTANCE.enableImpactDisassemble || !ServerGrabManager.isClientDisassemblyEnabled(player)) {
        return false;
    }

    GrabSession currentGrab = ServerGrabManager.getGrabSession(player);
    if (currentGrab != grab || currentGrab.subLevel != subLevel) {
        cleanup(subLevel.getUniqueId());
        return true;
    }

    grab.impactTicks++;

    UUID subLevelId = subLevel.getUniqueId();
    Vector3d currentPosition = subLevel.logicalPose().position();

    if (grab.isRotating || player.isShiftKeyDown() || player.containerMenu != player.inventoryMenu) {
        previousPositions.put(subLevelId, new Vector3d(currentPosition));
        calculatedVelocities.remove(subLevelId);
        return false;
    }

    Vector3d previousPosition = previousPositions.get(subLevelId);

    if (previousPosition == null || grab.impactTicks == 1) {
        previousPositions.put(subLevelId, new Vector3d(currentPosition));
        calculatedVelocities.remove(subLevelId);
        return false;
    }

    Vector3d previousVelocity = calculatedVelocities.get(subLevelId);
    Vector3d positionDelta = new Vector3d(currentPosition).sub(previousPosition);
    Vector3d currentVelocity = positionDelta.mul(TICKS_PER_SECOND);

    previousPositions.put(subLevelId, new Vector3d(currentPosition));
    calculatedVelocities.put(subLevelId, new Vector3d(currentVelocity));

    if (grab.impactTicks < 15) return false;
    if (previousVelocity == null) return false;

    if (!meetsImpactCriteria(previousVelocity, currentVelocity, subLevel)) return false;

    Vec3 approachDir = PlayerIntentValidator.getApproachDirection(previousVelocity);
    if (!PlayerIntentValidator.wasIntentionalImpact(player, subLevel, previousVelocity, approachDir)) return false;

    var ragdollCompat = RagdollCompatService.get();
    if (ragdollCompat != null && (ragdollCompat.isAnyRagdollSubLevel(subLevel) || ragdollCompat.containsRagdollBlocks(subLevel))) {
        return false;
    }

    int limit = ServerConfig.INSTANCE.disassembleBlockLimit;
    if (limit > 0 && DisassembleHandler.getBlockCount(subLevel) > limit) {
        return false;
    }

    ServerLevel level = (ServerLevel) player.level();
    double rotTol = ServerConfig.INSTANCE.impactRotationTolerance;
    double posTol = ServerConfig.INSTANCE.impactPositionTolerance;

    if (grab.isAltDown) {
        for (ServerSubLevel targetShip : DisassembleHandler.findTargetSubLevels(level, subLevel)) {
            if (DisassembleHandler.disassembleIntoSubLevel(level, subLevel, targetShip, player, rotTol, posTol, false)) {
                ServerGrabManager.stopGrabbing(player.getUUID());
                cleanup(subLevel.getUniqueId());
                return true;
            }
        }
        return false;
    }

    Optional<ImpactResult> impact = ImpactFaceDetector.detectImpact(level, subLevel, approachDir);
    if (impact.isPresent() && DisassembleHandler.isAlignedToGrid(subLevel, rotTol, posTol)) {
        if (performDisassemble(level, player, subLevel, impact.get())) {
            return true;
        }
    }

    for (ServerSubLevel targetShip : DisassembleHandler.findTargetSubLevels(level, subLevel)) {
        if (DisassembleHandler.disassembleIntoSubLevel(level, subLevel, targetShip, player, rotTol, posTol, false)) {
            ServerGrabManager.stopGrabbing(player.getUUID());
            cleanup(subLevel.getUniqueId());
            return true;
        }
    }

    return false;
}

private static boolean meetsImpactCriteria(Vector3d previousVelocity, Vector3d currentVelocity, ServerSubLevel subLevel) {
    double prevSpeedMS = previousVelocity.length();
    double currSpeedMS = currentVelocity.length();
    if (!Double.isFinite(prevSpeedMS) || !Double.isFinite(currSpeedMS)) return false;

    double prevSpeedBT = prevSpeedMS * M_S_TO_B_T;
    if (prevSpeedBT < ServerConfig.INSTANCE.impactMinSpeed) return false;

    double speedReductionMS = prevSpeedMS - currSpeedMS;
    boolean hasBounced = currSpeedMS > 0.05 && currentVelocity.dot(previousVelocity) < -0.1 * prevSpeedMS * currSpeedMS;
    boolean hasSlowedDown = currSpeedMS < prevSpeedMS * (1.0 - ServerConfig.INSTANCE.impactSlowdownRatio);

    if (!hasBounced && !hasSlowedDown) return false;

    double deltaV_MS = hasBounced ? (prevSpeedMS + currSpeedMS) : Math.max(speedReductionMS, 0.0);
    if (deltaV_MS <= 0.5) return false;

    double impactForce = subLevel.getMassTracker().getMass() * deltaV_MS;
    return impactForce >= ServerConfig.INSTANCE.impactForceThreshold;
}

private static boolean performDisassemble(ServerLevel level, ServerPlayer player,
                                          ServerSubLevel subLevel, ImpactResult impact) {
    DisassembleHandler.PlacementResult placement = DisassembleHandler.computePlacement(
            subLevel, impact.face(), impact.worldBlock()
    );

    BlockState impactedBlock = level.getBlockState(impact.worldBlock());
    BlockState placedBlockState = DisassembleHandler.getFirstBlockState(subLevel);

    List<BlockPos> blocksToBreak = ServerConfig.INSTANCE.impactBreakReplaceableBlocks
            ? impact.blocksToBreak()
            : List.of();

    boolean success = DisassembleHandler.disassemble(
            level, subLevel,
            placement.plotAnchor(), placement.disassemblyGoal(), placement.rotation(),
            impactedBlock, impact.face(), placedBlockState, blocksToBreak
    );

    if (success) {
        ServerGrabManager.stopGrabbing(player.getUUID());
        cleanup(subLevel.getUniqueId());
    }

    return success;
}

public static void cleanup(UUID subLevelId) {
    previousPositions.remove(subLevelId);
    calculatedVelocities.remove(subLevelId);
}

public static void clearAll() {
    previousPositions.clear();
    calculatedVelocities.clear();
}

}