package dev.juaanp.barehanded.client.handler;

import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;

// Shape-agnostic surface anchor solver that computes natural left/right hand grip points
// strictly on the exposed VoxelShape surface of the grabbed block.
public final class ImmersiveHandAnchorSolver {


private static final int MAX_FALLBACK_BLOCKS = 256;
private static final double IDEAL_HALF_SPAN = 0.36;
private static final double MULTI_BLOCK_HALF_SPAN = 0.46;
private static final double SURFACE_SKIN_OFFSET = 0.025;
private static final double INTERIOR_PROBE_EPS = 0.045;
private static final double MIN_HAND_SEPARATION = 0.20;
private static final double MULTI_BLOCK_MIN_SEPARATION = 0.28;
private static final double THIN_SHAPE_WIDTH_THRESHOLD = 0.36;
private static final double THIN_SHAPE_VERTICAL_STAGGER = 0.13;

private ImmersiveHandAnchorSolver() {
}

public record SurfaceAnchor(Vector3d localPos, Vector3d localNormal, BlockPos blockPos) {
}

public record SolvedPair(SurfaceAnchor left, SurfaceAnchor right) {
}

// Resolves the single non-air block at or immediately adjacent to localPivot.
public static BlockPos resolveGrabbedBlockPos(Level level, Vector3d localPivot) {
    if (localPivot == null) {
        return null;
    }
    BlockPos base = BlockPos.containing(localPivot.x, localPivot.y, localPivot.z);
    if (level == null || hasSurfaceShape(level, base)) {
        return base;
    }

    BlockPos bestPos = base;
    double bestDistSq = Double.POSITIVE_INFINITY;
    BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
    for (int dx = -1; dx <= 1; dx++) {
        for (int dy = -1; dy <= 1; dy++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dy == 0 && dz == 0) continue;
                cursor.set(base.getX() + dx, base.getY() + dy, base.getZ() + dz);
                double distSq = distanceSqToBlockShape(level, cursor, localPivot);
                if (distSq < bestDistSq) {
                    bestDistSq = distSq;
                    bestPos = cursor.immutable();
                }
            }
        }
    }
    return bestPos;
}

// Collects local-space VoxelShape AABBs for the grabbed block and exposed immediate neighbors
// so hands can transition smoothly across adjacent blocks on multi-block structures.
public static List<AABB> collectSubLevelSurfaceBoxes(SubLevel subLevel, Vector3d localPivot) {
    List<AABB> boxes = new ArrayList<>();
    if (subLevel == null || subLevel.isRemoved() || localPivot == null) {
        return boxes;
    }
    Level subWorld = subLevel.getLevel();
    if (subWorld == null) {
        return boxes;
    }
    BlockPos grabbedBlock = resolveGrabbedBlockPos(subWorld, localPivot);
    if (grabbedBlock != null) {
        addBlockShapeBoxes(subWorld, grabbedBlock, boxes);
        BlockPos.MutableBlockPos neighbor = new BlockPos.MutableBlockPos();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dy == 0 && dz == 0) continue;
                    neighbor.set(grabbedBlock.getX() + dx, grabbedBlock.getY() + dy, grabbedBlock.getZ() + dz);
                    if (hasExposedFace(subWorld, neighbor)) {
                        addBlockShapeBoxes(subWorld, neighbor, boxes);
                    }
                }
            }
        }
    }
    if (!boxes.isEmpty()) {
        return boxes;
    }

    LevelPlot plot = subLevel.getPlot();
    if (plot == null) {
        return boxes;
    }
    BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
    BlockPos closestBlock = null;
    double bestDistSq = Double.POSITIVE_INFINITY;
    int visited = 0;
    for (PlotChunkHolder chunk : plot.getLoadedChunks()) {
        if (chunk == null) continue;
        BoundingBox3ic bounds = chunk.getBoundingBox();
        if (bounds == null) continue;
        int chunkMinX = chunk.getPos().getMinBlockX();
        int chunkMinZ = chunk.getPos().getMinBlockZ();
        for (int x = bounds.minX(); x <= bounds.maxX(); x++) {
            for (int y = bounds.minY(); y <= bounds.maxY(); y++) {
                for (int z = bounds.minZ(); z <= bounds.maxZ(); z++) {
                    cursor.set(x + chunkMinX, y, z + chunkMinZ);
                    double distSq = distanceSqToBlockShape(subWorld, cursor, localPivot);
                    if (distSq < bestDistSq) {
                        bestDistSq = distSq;
                        closestBlock = cursor.immutable();
                    }
                    visited++;
                    if (visited >= MAX_FALLBACK_BLOCKS && closestBlock != null) {
                        addBlockShapeBoxes(subWorld, closestBlock, boxes);
                        return boxes;
                    }
                }
            }
        }
    }
    if (closestBlock != null) {
        addBlockShapeBoxes(subWorld, closestBlock, boxes);
    }
    return boxes;
}

// Collects VoxelShape AABBs for a single world or sub-level block.
public static List<AABB> collectWorldBlockSurfaceBoxes(Level world, BlockPos targetPos) {
    List<AABB> boxes = new ArrayList<>();
    if (world == null || targetPos == null) {
        return boxes;
    }
    addBlockShapeBoxes(world, targetPos, boxes);
    return boxes;
}

public static Vector3d computeBoxesCenter(List<AABB> boxes, Vector3d fallback) {
    if (boxes == null || boxes.isEmpty()) {
        return fallback != null ? new Vector3d(fallback) : new Vector3d();
    }
    double minX = Double.POSITIVE_INFINITY;
    double minY = Double.POSITIVE_INFINITY;
    double minZ = Double.POSITIVE_INFINITY;
    double maxX = Double.NEGATIVE_INFINITY;
    double maxY = Double.NEGATIVE_INFINITY;
    double maxZ = Double.NEGATIVE_INFINITY;
    for (AABB box : boxes) {
        if (box == null) continue;
        if (box.minX < minX) minX = box.minX;
        if (box.minY < minY) minY = box.minY;
        if (box.minZ < minZ) minZ = box.minZ;
        if (box.maxX > maxX) maxX = box.maxX;
        if (box.maxY > maxY) maxY = box.maxY;
        if (box.maxZ > maxZ) maxZ = box.maxZ;
    }
    if (!Double.isFinite(minX) || !Double.isFinite(maxX)) {
        return fallback != null ? new Vector3d(fallback) : new Vector3d();
    }
    return new Vector3d((minX + maxX) * 0.5, (minY + maxY) * 0.5, (minZ + maxZ) * 0.5);
}

public static boolean hasMultipleBlocks(List<AABB> boxes) {
    if (boxes == null || boxes.size() <= 1) {
        return false;
    }
    int baseX = 0;
    int baseY = 0;
    int baseZ = 0;
    boolean initialized = false;
    for (AABB box : boxes) {
        if (box == null) continue;
        int bx = Mth.floor((box.minX + box.maxX) * 0.5);
        int by = Mth.floor((box.minY + box.maxY) * 0.5);
        int bz = Mth.floor((box.minZ + box.maxZ) * 0.5);
        if (!initialized) {
            baseX = bx;
            baseY = by;
            baseZ = bz;
            initialized = true;
        } else if (bx != baseX || by != baseY || bz != baseZ) {
            return true;
        }
    }
    return false;
}

private static boolean hasExposedFace(Level level, BlockPos pos) {
    if (level == null || pos == null) return false;
    BlockState state = level.getBlockState(pos);
    if (state == null || state.isAir()) return false;
    if (!state.isCollisionShapeFullBlock(level, pos)) {
        return true;
    }
    BlockPos.MutableBlockPos neighbor = new BlockPos.MutableBlockPos();
    for (net.minecraft.core.Direction dir : net.minecraft.core.Direction.values()) {
        neighbor.setWithOffset(pos, dir);
        BlockState ns = level.getBlockState(neighbor);
        if (ns == null || ns.isAir() || !ns.isCollisionShapeFullBlock(level, neighbor)) {
            return true;
        }
    }
    return false;
}

private static boolean hasSurfaceShape(Level level, BlockPos pos) {
    if (level == null || pos == null) return false;
    BlockState state = level.getBlockState(pos);
    if (state == null || state.isAir()) return false;
    VoxelShape shape = state.getShape(level, pos);
    if (shape.isEmpty()) {
        shape = state.getCollisionShape(level, pos);
    }
    return !shape.isEmpty();
}

private static double distanceSqToBlockShape(Level level, BlockPos pos, Vector3d point) {
    BlockState state = level.getBlockState(pos);
    if (state == null || state.isAir()) return Double.POSITIVE_INFINITY;
    VoxelShape shape = state.getShape(level, pos);
    if (shape.isEmpty()) {
        shape = state.getCollisionShape(level, pos);
    }
    if (shape.isEmpty()) return Double.POSITIVE_INFINITY;
    double best = Double.POSITIVE_INFINITY;
    int bx = pos.getX();
    int by = pos.getY();
    int bz = pos.getZ();
    for (AABB b : shape.toAabbs()) {
        if (b == null) continue;
        double cx = Mth.clamp(point.x, b.minX + bx, b.maxX + bx);
        double cy = Mth.clamp(point.y, b.minY + by, b.maxY + by);
        double cz = Mth.clamp(point.z, b.minZ + bz, b.maxZ + bz);
        double dx = point.x - cx;
        double dy = point.y - cy;
        double dz = point.z - cz;
        double dSq = dx * dx + dy * dy + dz * dz;
        if (dSq < best) best = dSq;
    }
    return best;
}

private static void addBlockShapeBoxes(Level level, BlockPos pos, List<AABB> out) {
    BlockState state = level.getBlockState(pos);
    if (state == null || state.isAir()) {
        return;
    }
    VoxelShape shape = state.getShape(level, pos);
    if (shape.isEmpty()) {
        shape = state.getCollisionShape(level, pos);
    }
    if (shape.isEmpty()) {
        return;
    }
    int bx = pos.getX();
    int by = pos.getY();
    int bz = pos.getZ();
    for (AABB localBox : shape.toAabbs()) {
        if (localBox == null) continue;
        out.add(localBox.move(bx, by, bz));
    }
}

public static SolvedPair solveAnchors(
        List<AABB> localBoxes,
        Vector3d localPivot,
        Pose3dc pose,
        Vec3 worldForward,
        Vec3 worldRight,
        Vec3 worldUp,
        Vec3 worldLeftShoulder,
        Vec3 worldRightShoulder
) {
    return solveAnchors(localBoxes, localPivot, pose, null, null, worldForward, worldRight, worldUp, worldLeftShoulder, worldRightShoulder);
}

// Solves both left and right surface anchors in local space (or world space when pose is null).
public static SolvedPair solveAnchors(
        List<AABB> localBoxes,
        Vector3d localPivot,
        Pose3dc pose,
        Level shapeLevel,
        BlockPos grabbedBlockPos,
        Vec3 worldForward,
        Vec3 worldRight,
        Vec3 worldUp,
        Vec3 worldLeftShoulder,
        Vec3 worldRightShoulder
) {
    if (localBoxes == null || localBoxes.isEmpty() || localPivot == null) {
        return null;
    }
    Vector3d localForward = worldDirToLocal(pose, worldForward);
    Vector3d localRight = worldDirToLocal(pose, worldRight);
    Vector3d localUp = worldDirToLocal(pose, worldUp);
    Vector3d localLeftShoulder = worldPosToLocal(pose, worldLeftShoulder);
    Vector3d localRightShoulder = worldPosToLocal(pose, worldRightShoulder);
    if (!isFinite(localForward) || !isFinite(localRight) || !isFinite(localUp)
            || !isFinite(localLeftShoulder) || !isFinite(localRightShoulder)) {
        return null;
    }
    boolean multiBlock = grabbedBlockPos == null && hasMultipleBlocks(localBoxes);
    double maxHalfSpan = multiBlock ? MULTI_BLOCK_HALF_SPAN : IDEAL_HALF_SPAN;
    double minSep = multiBlock ? MULTI_BLOCK_MIN_SEPARATION : MIN_HAND_SEPARATION;
    double lateralExtent = measureLocalLateralExtent(localBoxes, localPivot, localRight);
    boolean isThinShape = lateralExtent < THIN_SHAPE_WIDTH_THRESHOLD;
    double effectiveSpread = Mth.clamp(lateralExtent * (multiBlock ? 0.34 : 0.42), 0.16, maxHalfSpan);
    double rightVerticalBias = isThinShape ? THIN_SHAPE_VERTICAL_STAGGER : -0.015;
    double leftVerticalBias = isThinShape ? -THIN_SHAPE_VERTICAL_STAGGER : -0.065;
    SurfaceAnchor rightAnchor = solveSingleHand(
            localBoxes, localPivot, shapeLevel, grabbedBlockPos, 1.0, effectiveSpread, rightVerticalBias,
            minSep, localForward, localRight, localUp, localRightShoulder, null
    );
    SurfaceAnchor leftAnchor = solveSingleHand(
            localBoxes, localPivot, shapeLevel, grabbedBlockPos, -1.0, effectiveSpread, leftVerticalBias,
            minSep, localForward, localRight, localUp, localLeftShoulder, rightAnchor != null ? rightAnchor.localPos() : null
    );
    if (rightAnchor == null || leftAnchor == null) {
        return null;
    }
    return new SolvedPair(leftAnchor, rightAnchor);
}

public static SurfaceAnchor solveSingleHandForWorld(
        List<AABB> localBoxes,
        Vector3d localPivot,
        Pose3dc pose,
        Level shapeLevel,
        BlockPos requiredBlockPos,
        double side,
        boolean multiBlock,
        Vec3 worldForward,
        Vec3 worldRight,
        Vec3 worldUp,
        Vec3 worldShoulder,
        Vector3d otherHandLocalPos
) {
    if (localBoxes == null || localBoxes.isEmpty() || localPivot == null) {
        return null;
    }
    Vector3d localForward = worldDirToLocal(pose, worldForward);
    Vector3d localRight = worldDirToLocal(pose, worldRight);
    Vector3d localUp = worldDirToLocal(pose, worldUp);
    Vector3d localShoulder = worldPosToLocal(pose, worldShoulder);
    if (!isFinite(localForward) || !isFinite(localRight) || !isFinite(localUp) || !isFinite(localShoulder)) {
        return null;
    }
    double maxHalfSpan = multiBlock ? MULTI_BLOCK_HALF_SPAN : IDEAL_HALF_SPAN;
    double minSep = multiBlock ? MULTI_BLOCK_MIN_SEPARATION : MIN_HAND_SEPARATION;
    double lateralExtent = measureLocalLateralExtent(localBoxes, localPivot, localRight);
    boolean isThinShape = lateralExtent < THIN_SHAPE_WIDTH_THRESHOLD;
    double effectiveSpread = Mth.clamp(lateralExtent * (multiBlock ? 0.34 : 0.42), 0.16, maxHalfSpan);
    double verticalBias = isThinShape ? (side > 0.0 ? THIN_SHAPE_VERTICAL_STAGGER : -THIN_SHAPE_VERTICAL_STAGGER)
            : (side > 0.0 ? -0.015 : -0.065);
    return solveSingleHand(
            localBoxes, localPivot, shapeLevel, requiredBlockPos, side, effectiveSpread, verticalBias,
            minSep, localForward, localRight, localUp, localShoulder, otherHandLocalPos
    );
}

// Solves a single hand anchor (side = -1 for left, +1 for right).
public static SurfaceAnchor solveSingleHand(
        List<AABB> localBoxes,
        Vector3d localPivot,
        Level shapeLevel,
        BlockPos grabbedBlockPos,
        double side,
        double spread,
        double verticalBias,
        Vector3d localForward,
        Vector3d localRight,
        Vector3d localUp,
        Vector3d localShoulder,
        Vector3d otherHandPos
) {
    return solveSingleHand(
            localBoxes, localPivot, shapeLevel, grabbedBlockPos, side, spread, verticalBias,
            MIN_HAND_SEPARATION, localForward, localRight, localUp, localShoulder, otherHandPos
    );
}

public static SurfaceAnchor solveSingleHand(
        List<AABB> localBoxes,
        Vector3d localPivot,
        Level shapeLevel,
        BlockPos grabbedBlockPos,
        double side,
        double spread,
        double verticalBias,
        double minSeparation,
        Vector3d localForward,
        Vector3d localRight,
        Vector3d localUp,
        Vector3d localShoulder,
        Vector3d otherHandPos
) {
    if (localBoxes == null || localBoxes.isEmpty() || localPivot == null) {
        return null;
    }
    Vector3d idealTarget = new Vector3d(localPivot)
            .fma(side * spread, localRight)
            .fma(verticalBias, localUp)
            .fma(-0.14, localForward);
    Vector3d sideProbe = new Vector3d(localPivot)
            .fma(side * (spread + 0.35), localRight)
            .fma(verticalBias, localUp)
            .fma(-0.08, localForward);
    Vector3d frontProbe = new Vector3d(localPivot)
            .fma(side * (spread * 0.85), localRight)
            .fma(verticalBias, localUp)
            .fma(-0.65, localForward);
    Vector3d bestPos = null;
    Vector3d bestNormal = null;
    double bestScore = Double.POSITIVE_INFINITY;
    Vector3d candPos = new Vector3d();
    Vector3d candNormal = new Vector3d();
    Vector3d[] probes = new Vector3d[]{idealTarget, sideProbe, frontProbe};
    for (AABB box : localBoxes) {
        if (box == null) continue;
        double cx = (box.minX + box.maxX) * 0.5;
        double cy = (box.minY + box.maxY) * 0.5;
        double cz = (box.minZ + box.maxZ) * 0.5;
        double dx = cx - localPivot.x;
        double dy = cy - localPivot.y;
        double dz = cz - localPivot.z;
        if (dx * dx + dy * dy + dz * dz > 16.0) {
            continue;
        }
        for (Vector3d probe : probes) {
            closestPointOnBoxSurface(box, probe, candPos, candNormal);
            double score = scoreCandidate(
                    candPos, candNormal, box, localBoxes, shapeLevel, grabbedBlockPos,
                    localPivot, idealTarget, side, minSeparation,
                    localForward, localRight, localShoulder, otherHandPos
            );
            if (score < bestScore) {
                bestScore = score;
                bestPos = new Vector3d(candPos);
                bestNormal = new Vector3d(candNormal);
            }
        }
    }
    if (bestPos == null || bestNormal == null) {
        return null;
    }
    Vector3d finalPos = new Vector3d(bestPos).fma(SURFACE_SKIN_OFFSET, bestNormal);
    BlockPos anchorBlock = grabbedBlockPos != null ? grabbedBlockPos : BlockPos.containing(
            bestPos.x - bestNormal.x * 0.02,
            bestPos.y - bestNormal.y * 0.02,
            bestPos.z - bestNormal.z * 0.02
    );
    return new SurfaceAnchor(finalPos, bestNormal, anchorBlock);
}

private static double scoreCandidate(
        Vector3d pos,
        Vector3d normal,
        AABB sourceBox,
        List<AABB> allBoxes,
        Level shapeLevel,
        BlockPos grabbedBlockPos,
        Vector3d localPivot,
        Vector3d idealTarget,
        double side,
        double minSeparation,
        Vector3d localForward,
        Vector3d localRight,
        Vector3d localShoulder,
        Vector3d otherHandPos
) {
    double score = pos.distance(idealTarget) * 2.2;
    score += pos.distance(localShoulder) * 0.22;
    double relX = pos.x - localPivot.x;
    double relY = pos.y - localPivot.y;
    double relZ = pos.z - localPivot.z;
    double sideDot = (relX * localRight.x + relY * localRight.y + relZ * localRight.z) * side;
    if (sideDot < -0.05) {
        score += (-sideDot) * 4.0 + 1.2;
    } else {
        score -= Math.min(sideDot, 0.55) * 0.35;
    }
    double frontDot = -(normal.x * localForward.x + normal.y * localForward.y + normal.z * localForward.z);
    double sideNormalDot = (normal.x * localRight.x + normal.y * localRight.y + normal.z * localRight.z) * side;
    double bestGripDot = Math.max(frontDot, sideNormalDot * 0.95);
    if (bestGripDot < 0.0) {
        score += (-bestGripDot) * 3.5 + 1.0;
    } else {
        score -= bestGripDot * 0.45;
    }
    double probeX = pos.x + normal.x * INTERIOR_PROBE_EPS;
    double probeY = pos.y + normal.y * INTERIOR_PROBE_EPS;
    double probeZ = pos.z + normal.z * INTERIOR_PROBE_EPS;
    boolean occluded = false;
    for (AABB other : allBoxes) {
        if (other == sourceBox || other == null) continue;
        if (probeX > other.minX + 1.0e-4 && probeX < other.maxX - 1.0e-4
                && probeY > other.minY + 1.0e-4 && probeY < other.maxY - 1.0e-4
                && probeZ > other.minZ + 1.0e-4 && probeZ < other.maxZ - 1.0e-4) {
            occluded = true;
            break;
        }
    }
    if (!occluded && shapeLevel != null) {
        BlockPos probeBlock = BlockPos.containing(probeX, probeY, probeZ);
        if (grabbedBlockPos == null || !probeBlock.equals(grabbedBlockPos)) {
            BlockState neighborState = shapeLevel.getBlockState(probeBlock);
            if (neighborState != null && !neighborState.isAir()) {
                VoxelShape neighborShape = neighborState.getShape(shapeLevel, probeBlock);
                if (neighborShape.isEmpty()) {
                    neighborShape = neighborState.getCollisionShape(shapeLevel, probeBlock);
                }
                if (!neighborShape.isEmpty()) {
                    int nbx = probeBlock.getX();
                    int nby = probeBlock.getY();
                    int nbz = probeBlock.getZ();
                    for (AABB nb : neighborShape.toAabbs()) {
                        if (nb == null) continue;
                        if (probeX > nb.minX + nbx + 1.0e-4 && probeX < nb.maxX + nbx - 1.0e-4
                                && probeY > nb.minY + nby + 1.0e-4 && probeY < nb.maxY + nby - 1.0e-4
                                && probeZ > nb.minZ + nbz + 1.0e-4 && probeZ < nb.maxZ + nbz - 1.0e-4) {
                            occluded = true;
                            break;
                        }
                    }
                }
            }
        }
    }
    if (occluded) {
        score += 12.0;
    }
    if (otherHandPos != null) {
        double sep = pos.distance(otherHandPos);
        if (sep < minSeparation) {
            score += (minSeparation - sep) * 7.5;
        }
    }
    return score;
}

public static double computeAnchorDiscomfort(
        SurfaceAnchor anchor,
        Level level,
        BlockPos requiredBlockPos,
        Vector3d localPivot,
        Pose3dc pose,
        double side,
        Vec3 worldForward,
        Vec3 worldRight,
        boolean isRotating,
        Vector3d otherHandLocalPos
) {
    if (anchor == null || anchor.localPos() == null || anchor.localNormal() == null || localPivot == null) {
        return Double.POSITIVE_INFINITY;
    }
    if (requiredBlockPos != null && anchor.blockPos() != null && !requiredBlockPos.equals(anchor.blockPos())) {
        return Double.POSITIVE_INFINITY;
    }
    if (level != null && anchor.blockPos() != null) {
        BlockState state = level.getBlockState(anchor.blockPos());
        if (state == null || state.isAir()) {
            return Double.POSITIVE_INFINITY;
        }
    }
    Vector3d localForward = worldDirToLocal(pose, worldForward);
    Vector3d localRight = worldDirToLocal(pose, worldRight);
    if (!isFinite(localForward) || !isFinite(localRight)) {
        return Double.POSITIVE_INFINITY;
    }
    Vector3d pos = anchor.localPos();
    Vector3d normal = anchor.localNormal();
    double relX = pos.x - localPivot.x;
    double relY = pos.y - localPivot.y;
    double relZ = pos.z - localPivot.z;
    double dist = Math.sqrt(relX * relX + relY * relY + relZ * relZ);
    double maxComfortDist = isRotating ? 1.55 : 1.75;
    double distDiscomfort = Math.max(0.0, (dist - 0.75) / (maxComfortDist - 0.75));
    double sideDot = (relX * localRight.x + relY * localRight.y + relZ * localRight.z) * side;
    double sideDiscomfort = sideDot < 0.02 ? (0.02 - sideDot) / 0.24 : 0.0;
    double frontDot = -(normal.x * localForward.x + normal.y * localForward.y + normal.z * localForward.z);
    double sideNormalDot = (normal.x * localRight.x + normal.y * localRight.y + normal.z * localRight.z) * side;
    double bestNormalDot = Math.max(frontDot, sideNormalDot);
    double normalDiscomfort = bestNormalDot < 0.12 ? (0.12 - bestNormalDot) / 0.34 : 0.0;
    double depthBehind = relX * localForward.x + relY * localForward.y + relZ * localForward.z;
    double depthRange = isRotating ? 0.52 : 0.75;
    double depthDiscomfort = depthBehind > 0.28 ? (depthBehind - 0.28) / depthRange : 0.0;
    double sepPenalty = 0.0;
    if (otherHandLocalPos != null) {
        double sep = pos.distance(otherHandLocalPos);
        if (sep < 0.20) {
            sepPenalty = (0.20 - sep) / 0.12;
        }
    }
    return Math.max(
            Math.max(distDiscomfort, sideDiscomfort),
            Math.max(normalDiscomfort, Math.max(depthDiscomfort, sepPenalty))
    );
}

public static boolean isAnchorStillComfortable(
        SurfaceAnchor anchor,
        Level level,
        Vector3d localPivot,
        Pose3dc pose,
        double side,
        Vec3 worldForward,
        Vec3 worldRight
) {
    return isAnchorStillComfortable(anchor, level, null, localPivot, pose, side, worldForward, worldRight);
}

// Hysteresis check to keep hands planted during gentle motion/rotation on the grabbed block.
public static boolean isAnchorStillComfortable(
        SurfaceAnchor anchor,
        Level level,
        BlockPos requiredBlockPos,
        Vector3d localPivot,
        Pose3dc pose,
        double side,
        Vec3 worldForward,
        Vec3 worldRight
) {
    return computeAnchorDiscomfort(anchor, level, requiredBlockPos, localPivot, pose, side, worldForward, worldRight, false, null) < 1.0;
}

private static double measureLocalLateralExtent(List<AABB> boxes, Vector3d pivot, Vector3d localRight) {
    double minProj = Double.POSITIVE_INFINITY;
    double maxProj = Double.NEGATIVE_INFINITY;
    for (AABB box : boxes) {
        if (box == null) continue;
        double cx = (box.minX + box.maxX) * 0.5;
        double cy = (box.minY + box.maxY) * 0.5;
        double cz = (box.minZ + box.maxZ) * 0.5;
        double dx = cx - pivot.x;
        double dy = cy - pivot.y;
        double dz = cz - pivot.z;
        if (dx * dx + dy * dy + dz * dz > 2.25) continue;
        double[] xs = {box.minX, box.maxX};
        double[] ys = {box.minY, box.maxY};
        double[] zs = {box.minZ, box.maxZ};
        for (double x : xs) {
            for (double y : ys) {
                for (double z : zs) {
                    double proj = (x - pivot.x) * localRight.x
                            + (y - pivot.y) * localRight.y
                            + (z - pivot.z) * localRight.z;
                    if (proj < minProj) minProj = proj;
                    if (proj > maxProj) maxProj = proj;
                }
            }
        }
    }
    if (!Double.isFinite(minProj) || !Double.isFinite(maxProj) || maxProj < minProj) {
        return 1.0;
    }
    return maxProj - minProj;
}

// Projects query onto the closest exterior surface point of box and writes the outward unit normal.
public static void closestPointOnBoxSurface(AABB box, Vector3d query, Vector3d outPos, Vector3d outNormal) {
    double cx = Mth.clamp(query.x, box.minX, box.maxX);
    double cy = Mth.clamp(query.y, box.minY, box.maxY);
    double cz = Mth.clamp(query.z, box.minZ, box.maxZ);
    double dx = query.x - cx;
    double dy = query.y - cy;
    double dz = query.z - cz;
    double distSq = dx * dx + dy * dy + dz * dz;
    if (distSq > 1.0e-10) {
        outPos.set(cx, cy, cz);
        double invLen = 1.0 / Math.sqrt(distSq);
        outNormal.set(dx * invLen, dy * invLen, dz * invLen);
        return;
    }
    double dMinX = Math.abs(query.x - box.minX);
    double dMaxX = Math.abs(box.maxX - query.x);
    double dMinY = Math.abs(query.y - box.minY);
    double dMaxY = Math.abs(box.maxY - query.y);
    double dMinZ = Math.abs(query.z - box.minZ);
    double dMaxZ = Math.abs(box.maxZ - query.z);
    double best = dMinX;
    int face = 0;
    if (dMaxX < best) { best = dMaxX; face = 1; }
    if (dMinY < best) { best = dMinY; face = 2; }
    if (dMaxY < best) { best = dMaxY; face = 3; }
    if (dMinZ < best) { best = dMinZ; face = 4; }
    if (dMaxZ < best) { face = 5; }
    switch (face) {
        case 0 -> { outPos.set(box.minX, cy, cz); outNormal.set(-1, 0, 0); }
        case 1 -> { outPos.set(box.maxX, cy, cz); outNormal.set(1, 0, 0); }
        case 2 -> { outPos.set(cx, box.minY, cz); outNormal.set(0, -1, 0); }
        case 3 -> { outPos.set(cx, box.maxY, cz); outNormal.set(0, 1, 0); }
        case 4 -> { outPos.set(cx, cy, box.minZ); outNormal.set(0, 0, -1); }
        default -> { outPos.set(cx, cy, box.maxZ); outNormal.set(0, 0, 1); }
    }
}

public static Vector3d worldPosToLocal(Pose3dc pose, Vec3 worldPos) {
    if (pose == null) {
        return new Vector3d(worldPos.x, worldPos.y, worldPos.z);
    }
    Vec3 local = pose.transformPositionInverse(worldPos);
    if (local == null) {
        return new Vector3d(Double.NaN, Double.NaN, Double.NaN);
    }
    return new Vector3d(local.x, local.y, local.z);
}

public static Vector3d worldDirToLocal(Pose3dc pose, Vec3 worldDir) {
    Vector3d v = new Vector3d(worldDir.x, worldDir.y, worldDir.z);
    if (pose != null && pose.orientation() != null) {
        Quaterniond inv = new Quaterniond(pose.orientation()).invert();
        inv.transform(v);
    }
    double lenSq = v.lengthSquared();
    if (lenSq > 1.0e-12) {
        v.div(Math.sqrt(lenSq));
    }
    return v;
}

public static Vec3 localPosToWorld(Pose3dc pose, Vector3d localPos) {
    if (pose == null) {
        return new Vec3(localPos.x, localPos.y, localPos.z);
    }
    Vector3d world = pose.transformPosition(new Vector3d(localPos));
    return new Vec3(world.x, world.y, world.z);
}

public static Vec3 localDirToWorld(Pose3dc pose, Vector3d localDir) {
    Vector3d v = new Vector3d(localDir);
    if (pose != null && pose.orientation() != null) {
        pose.orientation().transform(v);
    }
    double lenSq = v.lengthSquared();
    if (lenSq > 1.0e-12) {
        v.div(Math.sqrt(lenSq));
    }
    return new Vec3(v.x, v.y, v.z);
}

private static boolean isFinite(Vector3d v) {
    return v != null && Double.isFinite(v.x) && Double.isFinite(v.y) && Double.isFinite(v.z);
}

}
