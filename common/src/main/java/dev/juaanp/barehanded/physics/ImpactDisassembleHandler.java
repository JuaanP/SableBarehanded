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

// Evaluates whether the held subLevel experienced an intentional high-speed impact
// this tick and disassembles or merges it if criteria are met.
// Returns true if the grab session was ended or is no longer active for this sub-level.
public static boolean checkImpact(ServerPlayer player, ServerSubLevel subLevel, GrabSession grab) {
if (player == null || subLevel == null || grab == null) {
return false;
}
UUID subLevelId = subLevel.getUniqueId();
if (subLevel.isRemoved()) {
cleanup(subLevelId);
return true;
}
if (!ServerConfig.INSTANCE.enableImpactDisassemble || !ServerGrabManager.isClientDisassemblyEnabled(player)) {
return false;
}

GrabSession currentGrab = ServerGrabManager.getGrabSession(player);
if (currentGrab != grab || currentGrab.subLevel != subLevel) {
cleanup(subLevelId);
return true;
}

grab.impactTicks++;

if (subLevel.logicalPose() == null) {
cleanup(subLevelId);
return false;
}
Vector3d currentPosition = subLevel.logicalPose().position();
if (currentPosition == null
|| !Double.isFinite(currentPosition.x)
|| !Double.isFinite(currentPosition.y)
|| !Double.isFinite(currentPosition.z)) {
cleanup(subLevelId);
return false;
}

if (grab.isRotationProtectionActive() || player.isShiftKeyDown() || player.containerMenu != player.inventoryMenu) {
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
if (!Double.isFinite(currentVelocity.x)
|| !Double.isFinite(currentVelocity.y)
|| !Double.isFinite(currentVelocity.z)) {
previousPositions.put(subLevelId, new Vector3d(currentPosition));
calculatedVelocities.remove(subLevelId);
return false;
}

previousPositions.put(subLevelId, new Vector3d(currentPosition));
calculatedVelocities.put(subLevelId, new Vector3d(currentVelocity));
    if (grab.impactTicks < 8) return false;
    if (previousVelocity == null) return false;

    if (!meetsImpactCriteria(previousVelocity, currentVelocity, subLevel)) return false;

    Vec3 approachDir = PlayerIntentValidator.getApproachDirection(previousVelocity);
    if (!PlayerIntentValidator.wasIntentionalImpact(player, subLevel, previousVelocity, approachDir)) return false;

    var ragdollCompat = RagdollCompatService.get();
    if (ragdollCompat != null && (ragdollCompat.isAnyRagdollSubLevel(subLevel) || ragdollCompat.containsRagdollBlocks(subLevel))) {
        return false;
    }

    int limit = ServerGrabManager.getDisassembleBlockLimit(player);
    if (limit > 0 && DisassembleHandler.getBlockCount(subLevel) > limit) {
        return false;
    }

if (!(player.level() instanceof ServerLevel level)) return false;
if (dev.juaanp.barehanded.util.SubLevelMaterialHelper.tryShatterPotsOnSlam(subLevel) == 2) {
ServerGrabManager.stopGrabbing(player.getUUID());
cleanup(subLevel.getUniqueId());
return true;
}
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
if (previousVelocity == null || currentVelocity == null || subLevel == null) return false;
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

var massTracker = subLevel.getMassTracker();
if (massTracker == null) return false;
double mass = massTracker.getMass();
if (!Double.isFinite(mass) || mass <= 0.0) return false;

double impactForce = mass * deltaV_MS;
return Double.isFinite(impactForce) && impactForce >= ServerConfig.INSTANCE.impactForceThreshold;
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

// Removes cached impact tracking state for the given sub-level UUID.
public static void cleanup(UUID subLevelId) {
if (subLevelId == null) return;
previousPositions.remove(subLevelId);
calculatedVelocities.remove(subLevelId);
}

// Clears all cached impact tracking state across all sub-levels.
public static void clearAll() {
previousPositions.clear();
calculatedVelocities.clear();
}

}