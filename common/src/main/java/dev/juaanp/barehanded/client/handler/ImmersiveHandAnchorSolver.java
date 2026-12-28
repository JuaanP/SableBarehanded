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
// on the exposed VoxelShape surface of any Sable sub-level (or world block during assembly).
public final class ImmersiveHandAnchorSolver {

private static final int LOCAL_SEARCH_RADIUS = 2;
private static final int MAX_FALLBACK_BLOCKS = 256;
private static final double IDEAL_HALF_SPAN = 0.44;
private static final double SURFACE_SKIN_OFFSET = 0.025;
private static final double INTERIOR_PROBE_EPS = 0.045;
private static final double MIN_HAND_SEPARATION = 0.22;
private static final double THIN_SHAPE_WIDTH_THRESHOLD = 0.36;
private static final double THIN_SHAPE_VERTICAL_STAGGER = 0.13;

private ImmersiveHandAnchorSolver() {
}

public record SurfaceAnchor(Vector3d localPos, Vector3d localNormal, BlockPos blockPos) {
}

public record SolvedPair(SurfaceAnchor left, SurfaceAnchor right) {
}

// Collects all local-space VoxelShape AABBs around localPivot on a sub-level.
public static List< AABB > collectSubLevelSurfaceBoxes(SubLevel subLevel, Vector3d localPivot) {
List< AABB > boxes = new ArrayList<>();
if (subLevel == null || subLevel.isRemoved() || localPivot == null) {
return boxes;
}
Level subWorld = subLevel.getLevel();
if (subWorld == null) {
return boxes;
}
BlockPos centerBlock = BlockPos.containing(localPivot.x, localPivot.y, localPivot.z);
collectNeighborhoodBoxes(subWorld, centerBlock, LOCAL_SEARCH_RADIUS, boxes);
if (!boxes.isEmpty()) {
return boxes;
}
LevelPlot plot = subLevel.getPlot();
if (plot == null) {
return boxes;
}
BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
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
addBlockShapeBoxes(subWorld, cursor, boxes);
visited++;
if (visited >= MAX_FALLBACK_BLOCKS && !boxes.isEmpty()) {
return boxes;
}
}
}
}
}
return boxes;
}

// Collects VoxelShape AABBs for a single world block during barehanded assembly.
public static List< AABB > collectWorldBlockSurfaceBoxes(Level world, BlockPos targetPos) {
List< AABB > boxes = new ArrayList<>();
if (world == null || targetPos == null) {
return boxes;
}
addBlockShapeBoxes(world, targetPos, boxes);
return boxes;
}

private static void collectNeighborhoodBoxes(Level level, BlockPos center, int radius, List< AABB > out) {
BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
for (int dx = -radius; dx <= radius; dx++) {
for (int dy = -radius; dy <= radius; dy++) {
for (int dz = -radius; dz <= radius; dz++) {
cursor.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
addBlockShapeBoxes(level, cursor, out);
}
}
}
}

private static void addBlockShapeBoxes(Level level, BlockPos pos, List< AABB > out) {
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

// Solves both left and right surface anchors in local space (or world space when pose is null).
public static SolvedPair solveAnchors(
List< AABB > localBoxes,
Vector3d localPivot,
Pose3dc pose,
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
double lateralExtent = measureLocalLateralExtent(localBoxes, localPivot, localRight);
boolean isThinShape = lateralExtent < THIN_SHAPE_WIDTH_THRESHOLD;
double effectiveSpread = Mth.clamp(lateralExtent * 0.52, 0.16, IDEAL_HALF_SPAN);
double rightVerticalBias = isThinShape ? THIN_SHAPE_VERTICAL_STAGGER : -0.04;
double leftVerticalBias = isThinShape ? -THIN_SHAPE_VERTICAL_STAGGER : -0.04;
SurfaceAnchor rightAnchor = solveSingleHand(
localBoxes, localPivot, 1.0, effectiveSpread, rightVerticalBias,
localForward, localRight, localUp, localRightShoulder, null
);
SurfaceAnchor leftAnchor = solveSingleHand(
localBoxes, localPivot, -1.0, effectiveSpread, leftVerticalBias,
localForward, localRight, localUp, localLeftShoulder, rightAnchor != null ? rightAnchor.localPos() : null
);
if (rightAnchor == null || leftAnchor == null) {
return null;
}
return new SolvedPair(leftAnchor, rightAnchor);
}

// Solves a single hand anchor (side = -1 for left, +1 for right).
public static SurfaceAnchor solveSingleHand(
List< AABB > localBoxes,
Vector3d localPivot,
double side,
double spread,
double verticalBias,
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
candPos, candNormal, box, localBoxes,
localPivot, idealTarget, side,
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
BlockPos anchorBlock = BlockPos.containing(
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
List< AABB > allBoxes,
Vector3d localPivot,
Vector3d idealTarget,
double side,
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
for (AABB other : allBoxes) {
if (other == sourceBox || other == null) continue;
if (probeX > other.minX + 1.0e-4 && probeX < other.maxX - 1.0e-4
&& probeY > other.minY + 1.0e-4 && probeY < other.maxY - 1.0e-4
&& probeZ > other.minZ + 1.0e-4 && probeZ < other.maxZ - 1.0e-4) {
score += 12.0;
break;
}
}
if (otherHandPos != null) {
double sep = pos.distance(otherHandPos);
if (sep < MIN_HAND_SEPARATION) {
score += (MIN_HAND_SEPARATION - sep) * 7.5;
}
}
return score;
}

// Hysteresis check to keep hands planted during gentle motion/rotation.
public static boolean isAnchorStillComfortable(
SurfaceAnchor anchor,
Level level,
Vector3d localPivot,
Pose3dc pose,
double side,
Vec3 worldForward,
Vec3 worldRight
) {
if (anchor == null || anchor.localPos() == null || anchor.localNormal() == null || localPivot == null) {
return false;
}
if (level != null && anchor.blockPos() != null) {
BlockState state = level.getBlockState(anchor.blockPos());
if (state == null || state.isAir()) {
return false;
}
}
Vector3d localForward = worldDirToLocal(pose, worldForward);
Vector3d localRight = worldDirToLocal(pose, worldRight);
if (!isFinite(localForward) || !isFinite(localRight)) {
return false;
}
Vector3d pos = anchor.localPos();
Vector3d normal = anchor.localNormal();
if (pos.distanceSquared(localPivot) > 1.85 * 1.85) {
return false;
}
double relX = pos.x - localPivot.x;
double relY = pos.y - localPivot.y;
double relZ = pos.z - localPivot.z;
double sideDot = (relX * localRight.x + relY * localRight.y + relZ * localRight.z) * side;
if (sideDot < -0.22) {
return false;
}
double frontDot = -(normal.x * localForward.x + normal.y * localForward.y + normal.z * localForward.z);
double sideNormalDot = (normal.x * localRight.x + normal.y * localRight.y + normal.z * localRight.z) * side;
return Math.max(frontDot, sideNormalDot) > -0.25;
}

private static double measureLocalLateralExtent(List< AABB > boxes, Vector3d pivot, Vector3d localRight) {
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