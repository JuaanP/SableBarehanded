package dev.juaanp.barehanded.physics;

import dev.juaanp.barehanded.api.BarehandedEvents;
import dev.juaanp.barehanded.compat.RagdollCompatService;
import dev.juaanp.barehanded.config.ServerConfig;
import dev.juaanp.barehanded.util.BlockReplacementHelper;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.block.BlockSubLevelAssemblyListener;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.index.SableTags;
import dev.ryanhcode.sable.platform.SableAssemblyPlatform;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import dev.ryanhcode.sable.sublevel.plot.ServerLevelPlot;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.FrontAndTop;
import net.minecraft.core.SectionPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Clearable;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.BasePressurePlateBlock;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.BaseTorchBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.CarpetBlock;
import net.minecraft.world.level.block.DiodeBlock;
import net.minecraft.world.level.block.FaceAttachedHorizontalDirectionalBlock;
import net.minecraft.world.level.block.RedStoneWireBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.SugarCaneBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public class DisassembleHandler {

public record PlacementResult(BlockPos plotAnchor, BlockPos disassemblyGoal, Rotation rotation) {}

private record BlockTransferEntry(
        BlockPos srcPos,
        BlockPos dstPos,
        BlockState srcState,
        BlockState dstState,
        CompoundTag blockEntityTag
) {}

private record OrthoRotation(
    int m00, int m01, int m02,
    int m10, int m11, int m12,
    int m20, int m21, int m22,
    Quaterniond quaternion,
    boolean pureY,
    Rotation yRotation
) {
    int rotX(int x, int y, int z) { return m00 * x + m01 * y + m02 * z; }
    int rotY(int x, int y, int z) { return m10 * x + m11 * y + m12 * z; }
    int rotZ(int x, int y, int z) { return m20 * x + m21 * y + m22 * z; }
    double rotX(double x, double y, double z) { return m00 * x + m01 * y + m02 * z; }
    double rotY(double x, double y, double z) { return m10 * x + m11 * y + m12 * z; }
    double rotZ(double x, double y, double z) { return m20 * x + m21 * y + m22 * z; }
    BlockPos applyPos(BlockPos pos, BlockPos srcAnchor, BlockPos dstAnchor) {
        int dx = pos.getX() - srcAnchor.getX();
        int dy = pos.getY() - srcAnchor.getY();
        int dz = pos.getZ() - srcAnchor.getZ();
        return new BlockPos(dstAnchor.getX() + rotX(dx, dy, dz), dstAnchor.getY() + rotY(dx, dy, dz), dstAnchor.getZ() + rotZ(dx, dy, dz));
    }
    Direction rotateDirection(Direction dir) {
        Direction mapped = Direction.fromDelta(rotX(dir.getStepX(), dir.getStepY(), dir.getStepZ()), rotY(dir.getStepX(), dir.getStepY(), dir.getStepZ()), rotZ(dir.getStepX(), dir.getStepY(), dir.getStepZ()));
        return mapped != null ? mapped : dir;
    }
    Direction.Axis rotateAxis(Direction.Axis axis) {
        int dx = axis == Direction.Axis.X ? 1 : 0;
        int dy = axis == Direction.Axis.Y ? 1 : 0;
        int dz = axis == Direction.Axis.Z ? 1 : 0;
        if (rotX(dx, dy, dz) != 0) return Direction.Axis.X;
        if (rotY(dx, dy, dz) != 0) return Direction.Axis.Y;
        return Direction.Axis.Z;
    }
    @SuppressWarnings("unchecked")
    BlockState applyState(BlockState state) {
        if (state == null || state.isAir()) return state;
        if (pureY) return state.rotate(yRotation);
        BlockState result = state;
        for (Property<?> prop : state.getProperties()) {
            if (prop instanceof EnumProperty<?> enumProp) {
                Class<?> valueClass = enumProp.getValueClass();
                if (valueClass == Direction.class) {
                    Property<Direction> dirProp = (Property<Direction>) enumProp;
                    Direction next = rotateDirection(result.getValue(dirProp));
                    if (dirProp.getPossibleValues().contains(next)) {
                        result = result.setValue(dirProp, next);
                    }
                } else if (valueClass == Direction.Axis.class) {
                    Property<Direction.Axis> axisProp = (Property<Direction.Axis>) enumProp;
                    Direction.Axis next = rotateAxis(result.getValue(axisProp));
                    if (axisProp.getPossibleValues().contains(next)) {
                        result = result.setValue(axisProp, next);
                    }
                } else if (valueClass == FrontAndTop.class) {
                    Property<FrontAndTop> oriProp = (Property<FrontAndTop>) enumProp;
                    FrontAndTop oldOri = result.getValue(oriProp);
                    FrontAndTop next = FrontAndTop.fromFrontAndTop(rotateDirection(oldOri.front()), rotateDirection(oldOri.top()));
                    if (oriProp.getPossibleValues().contains(next)) {
                        result = result.setValue(oriProp, next);
                    }
                }
            }
        }
        return result;
    }
}


private static final class OrthoAssemblyTransform extends SubLevelAssemblyHelper.AssemblyTransform {
    private final BlockPos srcAnchor;
    private final BlockPos dstAnchor;
    private final OrthoRotation ortho;
    OrthoAssemblyTransform(BlockPos srcAnchor, BlockPos dstAnchor, OrthoRotation ortho, ServerLevel resultingLevel) {
        super(srcAnchor, dstAnchor, 0, Rotation.NONE, resultingLevel);
        this.srcAnchor = srcAnchor;
        this.dstAnchor = dstAnchor;
        this.ortho = ortho;
    }
    @Override
    public Vec3 apply(Vec3 pos) {
        double dx = pos.x - (srcAnchor.getX() + 0.5);
        double dy = pos.y - (srcAnchor.getY() + 0.5);
        double dz = pos.z - (srcAnchor.getZ() + 0.5);
        return new Vec3(dstAnchor.getX() + 0.5 + ortho.rotX(dx, dy, dz), dstAnchor.getY() + 0.5 + ortho.rotY(dx, dy, dz), dstAnchor.getZ() + 0.5 + ortho.rotZ(dx, dy, dz));
    }
    @Override
    public BlockPos apply(BlockPos pos) {
        return ortho.applyPos(pos, srcAnchor, dstAnchor);
    }
    @Override
    public BlockState apply(BlockState state) {
        return ortho.applyState(state);
    }
}

private static SubLevelAssemblyHelper.AssemblyTransform createTransform(BlockPos srcAnchor, BlockPos dstAnchor, OrthoRotation ortho, ServerLevel resultingLevel) {
    if (ortho.pureY()) {
        Rotation yRot = ortho.yRotation();
        int angle = yRot == Rotation.NONE ? 0 : (4 - yRot.ordinal());
        return new SubLevelAssemblyHelper.AssemblyTransform(srcAnchor, dstAnchor, angle, yRot, resultingLevel);
    }
    return new OrthoAssemblyTransform(srcAnchor, dstAnchor, ortho, resultingLevel);
}

private static final OrthoRotation IDENTITY_ORTHO = new OrthoRotation(1, 0, 0, 0, 1, 0, 0, 0, 1, new Quaterniond(), true, Rotation.NONE);
private static final OrthoRotation[] CARDINAL_ORIENTATIONS = buildCardinalOrientations();

private static OrthoRotation[] buildCardinalOrientations() {
    List<OrthoRotation> list = new ArrayList<>(24);
    for (int rx = 0; rx < 3; rx++) {
        for (int sx = -1; sx <= 1; sx += 2) {
            int c0x = rx == 0 ? sx : 0;
            int c0y = rx == 1 ? sx : 0;
            int c0z = rx == 2 ? sx : 0;
            for (int ry = 0; ry < 3; ry++) {
                if (ry == rx) continue;
                for (int sy = -1; sy <= 1; sy += 2) {
                    int c1x = ry == 0 ? sy : 0;
                    int c1y = ry == 1 ? sy : 0;
                    int c1z = ry == 2 ? sy : 0;
                    int c2x = c0y * c1z - c0z * c1y;
                    int c2y = c0z * c1x - c0x * c1z;
                    int c2z = c0x * c1y - c0y * c1x;
                    Quaterniond q = new Matrix3d(c0x, c0y, c0z, c1x, c1y, c1z, c2x, c2y, c2z).getUnnormalizedRotation(new Quaterniond()).normalize();
                    boolean pureY = c1x == 0 && c1y == 1 && c1z == 0;
                    Rotation yRot = Rotation.NONE;
                    if (pureY) {
                        if (c0x == 1 && c2z == 1) yRot = Rotation.NONE;
                        else if (c0z == 1 && c2x == -1) yRot = Rotation.CLOCKWISE_90;
                        else if (c0x == -1 && c2z == -1) yRot = Rotation.CLOCKWISE_180;
                        else yRot = Rotation.COUNTERCLOCKWISE_90;
                    }
                    list.add(new OrthoRotation(c0x, c1x, c2x, c0y, c1y, c2y, c0z, c1z, c2z, q, pureY, yRot));
                }
            }
        }
    }
    return list.toArray(new OrthoRotation[0]);
}

private static OrthoRotation getNearestOrthoRotation(Quaterniond orientation) {
    if (orientation == null) return IDENTITY_ORTHO;
    double lenSq = orientation.lengthSquared();
    if (!Double.isFinite(lenSq) || lenSq < 1e-12) return IDENTITY_ORTHO;
    Quaterniond q = new Quaterniond(orientation).normalize();
    OrthoRotation best = IDENTITY_ORTHO;
    double bestDot = -1.0;
    for (OrthoRotation candidate : CARDINAL_ORIENTATIONS) {
        double absDot = Math.abs(q.dot(candidate.quaternion()));
        if (absDot > bestDot) {
            bestDot = absDot;
            best = candidate;
        }
    }
    return best;
}

private static void moveBlocksSafely(ServerLevel sourceLevel, ServerLevel destLevel, ServerSubLevel sourceSubLevel,
                                     SubLevelAssemblyHelper.AssemblyTransform transform, List<BlockPos> blocks) {
if (sourceLevel == null || destLevel == null || transform == null || blocks == null || blocks.isEmpty()) return;

    BlockPos firstBlock = blocks.get(0);
    int minChunkX = Integer.MAX_VALUE;
    int minChunkZ = Integer.MAX_VALUE;
    int maxChunkX = Integer.MIN_VALUE;
    int maxChunkZ = Integer.MIN_VALUE;

    for (BlockPos block : blocks) {
        BlockPos dst = transform.apply(block);
        int cx = SectionPos.blockToSectionCoord(dst.getX());
        int cz = SectionPos.blockToSectionCoord(dst.getZ());
        if (cx < minChunkX) minChunkX = cx;
        if (cz < minChunkZ) minChunkZ = cz;
        if (cx > maxChunkX) maxChunkX = cx;
        if (cz > maxChunkZ) maxChunkZ = cz;
    }

SubLevel destSubLevel = Sable.HELPER.getContaining(destLevel, transform.apply(firstBlock));
if (destSubLevel != null) {
LevelPlot destPlot = destSubLevel.getPlot();
if (destPlot != null) {
for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++) {
for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++) {
ChunkPos chunkPos = new ChunkPos(chunkX, chunkZ);
if (destPlot.getChunkHolder(destPlot.toLocal(chunkPos)) == null) {
destPlot.newEmptyChunk(chunkPos);
}
}
}
}
}

    List<BlockTransferEntry> solidBlocks = new ArrayList<>();
    List<BlockTransferEntry> dependentBlocks = new ArrayList<>();

    for (BlockPos srcPos : blocks) {
        BlockState srcState = sourceLevel.getBlockState(srcPos);
        if (srcState.isAir()) continue;

        BlockPos dstPos = transform.apply(srcPos);
        BlockState dstState = transform.apply(srcState);

        CompoundTag beTag = null;
        BlockEntity blockEntity = sourceLevel.getBlockEntity(srcPos);
        if (blockEntity != null) {
            beTag = blockEntity.saveWithFullMetadata(sourceLevel.registryAccess());
            beTag.putInt("x", dstPos.getX());
            beTag.putInt("y", dstPos.getY());
            beTag.putInt("z", dstPos.getZ());
        }

        BlockTransferEntry entry = new BlockTransferEntry(srcPos, dstPos, srcState, dstState, beTag);
        if (srcState.isCollisionShapeFullBlock(sourceLevel, srcPos)
                && srcState.getPistonPushReaction() != PushReaction.DESTROY) {
            solidBlocks.add(entry);
        } else {
            dependentBlocks.add(entry);
        }
    }

    if (solidBlocks.isEmpty() && dependentBlocks.isEmpty()) return;

    solidBlocks.sort(Comparator.comparingInt(e -> e.dstPos().getY()));
    dependentBlocks.sort(Comparator.comparingInt(e -> e.dstPos().getY()));

    List<BlockTransferEntry> placementOrder = new ArrayList<>(solidBlocks.size() + dependentBlocks.size());
    placementOrder.addAll(solidBlocks);
    placementOrder.addAll(dependentBlocks);

    List<BlockTransferEntry> dependentRemoval = new ArrayList<>(dependentBlocks);
    dependentRemoval.sort((a, b) -> Integer.compare(b.srcPos().getY(), a.srcPos().getY()));
    List<BlockTransferEntry> solidRemoval = new ArrayList<>(solidBlocks);
    solidRemoval.sort((a, b) -> Integer.compare(b.srcPos().getY(), a.srcPos().getY()));

    List<BlockTransferEntry> removalOrder = new ArrayList<>(placementOrder.size());
    removalOrder.addAll(dependentRemoval);
    removalOrder.addAll(solidRemoval);

    for (BlockTransferEntry entry : removalOrder) {
        BlockPos srcPos = entry.srcPos();
        BlockState srcState = entry.srcState();
        BlockEntity blockEntity = sourceLevel.getBlockEntity(srcPos);
        if (blockEntity == null) continue;

        if (srcState.is(SableTags.SILENT_ASSEMBLY_REMOVAL)) {
            sourceLevel.removeBlockEntity(srcPos);
        } else {
            if (blockEntity instanceof RandomizableContainer container) {
                container.setLootTable(null);
            }
            Clearable.tryClear(blockEntity);
        }
    }

    BlockState airState = Blocks.AIR.defaultBlockState();

    SableAssemblyPlatform.INSTANCE.setIgnoreOnPlace(destLevel, true);
    try {
        for (BlockTransferEntry entry : placementOrder) {
            BlockPos srcPos = entry.srcPos();
            BlockPos dstPos = entry.dstPos();
            BlockState srcState = entry.srcState();
            BlockState dstState = entry.dstState();

            try {
                if (srcState.getBlock() instanceof BlockSubLevelAssemblyListener listener) {
                    listener.beforeMove(sourceLevel, destLevel, srcState, srcPos, dstPos);
                }

                LevelChunk dstChunk = destLevel.getChunk(
                        SectionPos.blockToSectionCoord(dstPos.getX()),
                        SectionPos.blockToSectionCoord(dstPos.getZ())
                );
                dstChunk.setBlockState(dstPos, dstState, true);

                if (entry.blockEntityTag() != null) {
                    BlockEntity newBlockEntity = destLevel.getBlockEntity(dstPos);
                    if (newBlockEntity != null) {
                        newBlockEntity.loadWithComponents(entry.blockEntityTag(), sourceLevel.registryAccess());
                    }
                }

                if (srcState.getBlock() instanceof BlockSubLevelAssemblyListener listener) {
                    listener.afterMove(sourceLevel, destLevel, srcState, srcPos, dstPos);
                }

                destLevel.onBlockStateChange(dstPos, airState, dstState);
            } catch (Exception e) {
                Sable.LOGGER.error("Failed to move block {} at {} to {}", srcState, srcPos, dstPos, e);
            }
        }
    } finally {
        SableAssemblyPlatform.INSTANCE.setIgnoreOnPlace(destLevel, false);
    }

    SableAssemblyPlatform.INSTANCE.setIgnoreOnPlace(sourceLevel, true);
    try {
        for (BlockTransferEntry entry : removalOrder) {
            BlockPos srcPos = entry.srcPos();
            try {
                LevelChunk srcChunk = sourceLevel.getChunk(
                        SectionPos.blockToSectionCoord(srcPos.getX()),
                        SectionPos.blockToSectionCoord(srcPos.getZ())
                );
                BlockState oldSrcState = srcChunk.getBlockState(srcPos);
                sourceLevel.onBlockStateChange(srcPos, oldSrcState, airState);
                srcChunk.setBlockState(srcPos, airState, true);
            } catch (Exception e) {
                Sable.LOGGER.error("Failed to clear source block at {}", srcPos, e);
            }
        }
    } finally {
        SableAssemblyPlatform.INSTANCE.setIgnoreOnPlace(sourceLevel, false);
    }

    for (BlockTransferEntry entry : placementOrder) {
        BlockPos dstPos = entry.dstPos();
        try {
            LevelChunk dstChunk = destLevel.getChunk(
                    SectionPos.blockToSectionCoord(dstPos.getX()),
                    SectionPos.blockToSectionCoord(dstPos.getZ())
            );
            SubLevelAssemblyHelper.markAndNotifyBlock(
                    destLevel,
                    dstPos,
                    dstChunk,
                    airState,
                    entry.dstState(),
                    Block.UPDATE_CLIENTS | Block.UPDATE_NEIGHBORS,
                    512
            );
        } catch (Exception e) {
            Sable.LOGGER.error("Failed to mark & notify block at {} (from {})", dstPos, entry.srcPos(), e);
        }
    }

for (BlockTransferEntry entry : removalOrder) {
sourceLevel.sendBlockUpdated(entry.srcPos(), entry.srcState(), airState, Block.UPDATE_ALL);
}
}

private static double getMinCardinalAngleDegrees(Quaterniond orientation) {
    if (orientation == null) return 180.0;
    double lenSq = orientation.lengthSquared();
    if (!Double.isFinite(lenSq) || lenSq < 1e-12) return 180.0;
    Quaterniond q = new Quaterniond(orientation).normalize();
    double minAngle = 180.0;
    for (OrthoRotation cardinal : CARDINAL_ORIENTATIONS) {
        double clampedDot = Math.min(1.0, Math.max(0.0, Math.abs(q.dot(cardinal.quaternion()))));
        double angle = Math.toDegrees(2.0 * Math.acos(clampedDot));
        if (angle < minAngle) {
            minAngle = angle;
        }
    }
    return minAngle;
}

// Finds all non-removed sub-levels whose bounding boxes are within 1 block of source,
// sorted by squared distance between bounding-box centers (closest first).
public static List<ServerSubLevel> findTargetSubLevels(ServerLevel level, ServerSubLevel source) {
List<ServerSubLevel> candidates = new ArrayList<>();
if (level == null || source == null || source.isRemoved()) return candidates;
SubLevelContainer container = SubLevelContainer.getContainer(level);
if (container == null) return candidates;

double margin = 1.0;
BoundingBox3dc sourceBounds = source.boundingBox();
if (sourceBounds == null) return candidates;

double sourceCenterX = (sourceBounds.minX() + sourceBounds.maxX()) * 0.5;
double sourceCenterY = (sourceBounds.minY() + sourceBounds.maxY()) * 0.5;
double sourceCenterZ = (sourceBounds.minZ() + sourceBounds.maxZ()) * 0.5;
if (!Double.isFinite(sourceCenterX) || !Double.isFinite(sourceCenterY) || !Double.isFinite(sourceCenterZ)) {
return candidates;
}

for (SubLevel sl : container.getAllSubLevels()) {
if (sl == source || sl.isRemoved() || !(sl instanceof ServerSubLevel target)) continue;

 BoundingBox3dc targetBounds = target.boundingBox();
 if (targetBounds == null) continue;

 if (sourceBounds.minX() <= targetBounds.maxX() + margin && sourceBounds.maxX() >= targetBounds.minX() - margin &&
         sourceBounds.minY() <= targetBounds.maxY() + margin && sourceBounds.maxY() >= targetBounds.minY() - margin &&
         sourceBounds.minZ() <= targetBounds.maxZ() + margin && sourceBounds.maxZ() >= targetBounds.minZ() - margin) {
     candidates.add(target);
 }

}

candidates.sort(Comparator.comparingDouble(target -> {
BoundingBox3dc tb = target.boundingBox();
if (tb == null) return Double.MAX_VALUE;
double dx = ((tb.minX() + tb.maxX()) * 0.5) - sourceCenterX;
double dy = ((tb.minY() + tb.maxY()) * 0.5) - sourceCenterY;
double dz = ((tb.minZ() + tb.maxZ()) * 0.5) - sourceCenterZ;
double distSq = dx * dx + dy * dy + dz * dz;
return Double.isFinite(distSq) ? distSq : Double.MAX_VALUE;
}));
return candidates;
}

// Returns the closest merge-candidate sub-level near source, or null if none exist.
public static ServerSubLevel findTargetSubLevel(ServerLevel level, ServerSubLevel source) {
List<ServerSubLevel> targets = findTargetSubLevels(level, source);
return targets.isEmpty() ? null : targets.get(0);
}

// Attempts to merge source into target using the configured impact tolerances and showing error messages to player on failure.
public static boolean disassembleIntoSubLevel(ServerLevel worldLevel, ServerSubLevel source, ServerSubLevel target, ServerPlayer player) {
return disassembleIntoSubLevel(
worldLevel, source, target, player,
ServerConfig.INSTANCE.impactRotationTolerance,
ServerConfig.INSTANCE.impactPositionTolerance,
true
);
}

// Attempts to merge all blocks and tracking points from source into target.
// Returns true if the merge succeeded and source was removed.
public static boolean disassembleIntoSubLevel(ServerLevel worldLevel, ServerSubLevel source, ServerSubLevel target,
ServerPlayer player, double rotationTolerance, double positionTolerance,
boolean showErrorMessages) {
if (worldLevel == null || source == null || target == null || source == target
|| source.isRemoved() || target.isRemoved()) {
return false;
}

double safeRotTol = Double.isFinite(rotationTolerance) ? Math.max(0.0, rotationTolerance) : 0.0;
double safePosTol = Double.isFinite(positionTolerance) ? Math.max(0.0, positionTolerance) : 0.0;
boolean notifyPlayer = player != null && showErrorMessages && ServerConfig.INSTANCE.showDisassembleMessages;

var ragdollCompat = RagdollCompatService.get();
if (ragdollCompat != null && (ragdollCompat.isAnyRagdollSubLevel(source) || ragdollCompat.isAnyRagdollSubLevel(target))) {
if (notifyPlayer) {
player.displayClientMessage(
net.minecraft.network.chat.Component.translatable("message.barehanded.disassemble.cannot_merge_ragdolls")
.withStyle(net.minecraft.ChatFormatting.RED), true);
}
return false;
}

if (player != null && !BarehandedEvents.fireBeforeDisassemble(player, source)) {
    return false;
}

if (!(source.getLevel() instanceof ServerLevel plotLevel)) return false;

LevelPlot sourcePlot = source.getPlot();
LevelPlot targetPlot = target.getPlot();
if (sourcePlot == null || targetPlot == null) return false;

BlockPos sourceAnchor = getFirstSolidBlockPos(source);
if (sourceAnchor == null) return false;

BlockState placedBlockState = plotLevel.getBlockState(sourceAnchor);

OrthoRotation relativeOrtho = getRelativeOrthoRotation(source, target);
if (!isRelativelyAligned(source, target, safeRotTol, safePosTol)) {
if (notifyPlayer) {
player.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.barehanded.disassemble.merge_failed_alignment").withStyle(net.minecraft.ChatFormatting.RED), true);
}
return false;
}

Vector3d localAnchor = new Vector3d(sourceAnchor.getX() + 0.5, sourceAnchor.getY() + 0.5, sourceAnchor.getZ() + 0.5);
Vector3d globalAnchor = source.logicalPose().transformPosition(localAnchor);
Vector3d targetLocalAnchor = target.logicalPose().transformPositionInverse(new Vector3d(globalAnchor));
if (!isFinite(globalAnchor) || !isFinite(targetLocalAnchor)) return false;

BlockPos targetPlotAnchor = BlockPos.containing(targetLocalAnchor.x, targetLocalAnchor.y, targetLocalAnchor.z);

    ObjectArrayList<BlockPos> blocks = new ObjectArrayList<>();
    for (PlotChunkHolder chunk : sourcePlot.getLoadedChunks()) {
        BoundingBox3ic bounds = chunk.getBoundingBox();
        if (bounds == null || bounds == BoundingBox3i.EMPTY) continue;
        for (int x = bounds.minX(); x <= bounds.maxX(); x++) {
            for (int y = bounds.minY(); y <= bounds.maxY(); y++) {
                for (int z = bounds.minZ(); z <= bounds.maxZ(); z++) {
                    BlockPos p = new BlockPos(x + chunk.getPos().getMinBlockX(), y, z + chunk.getPos().getMinBlockZ());
                    if (!plotLevel.getBlockState(p).isAir()) blocks.add(p);
                }
            }
        }
    }

    if (blocks.isEmpty()) return false;

    SubLevelAssemblyHelper.AssemblyTransform transform = createTransform(
            sourceAnchor, targetPlotAnchor, relativeOrtho, plotLevel
    );

    ObjectArrayList<BlockPos> structuralBlocks = new ObjectArrayList<>();
    ObjectArrayList<BlockPos> fragileToDrop = new ObjectArrayList<>();
    for (BlockPos p : blocks) {
        if (!isClearableObstacle(plotLevel.getBlockState(p), plotLevel, p)) {
            structuralBlocks.add(p);
        }
    }
    boolean hasStructural = !structuralBlocks.isEmpty();
    ObjectArrayList<BlockPos> blocksToDestroy = new ObjectArrayList<>();
    for (BlockPos p : blocks) {
        boolean isFragile = isClearableObstacle(plotLevel.getBlockState(p), plotLevel, p);
        BlockPos tp = transform.apply(p);
        if (!plotLevel.isInWorldBounds(tp) || !targetPlot.contains(tp.getX() + 0.5, tp.getZ() + 0.5)) {
            if (isFragile && hasStructural) {
                fragileToDrop.add(p);
                continue;
            }
            if (notifyPlayer) {
                player.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.barehanded.disassemble.merge_failed_overlapping").withStyle(net.minecraft.ChatFormatting.RED), true);
            }
            return false;
        }
        BlockState targetState = plotLevel.getBlockState(tp);
        if (!targetState.isAir()) {
            boolean replaceable = isClearableObstacle(targetState, plotLevel, tp);
            if (replaceable) {
                if (!blocksToDestroy.contains(tp)) {
                    blocksToDestroy.add(tp);
                }
            } else if (isFragile && hasStructural) {
                fragileToDrop.add(p);
            } else {
                if (notifyPlayer) {
                    player.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.barehanded.disassemble.merge_failed_overlapping").withStyle(net.minecraft.ChatFormatting.RED), true);
                }
                return false;
            }
        }
    }

    boolean hasSupport = false;
    ObjectArrayList<BlockPos> supportCandidates = hasStructural ? structuralBlocks : blocks;
    for (BlockPos p : supportCandidates) {
        BlockPos tp = transform.apply(p);
        for (Direction dir : Direction.values()) {
            BlockPos adjacent = tp.relative(dir);
            if (!plotLevel.isInWorldBounds(adjacent) || !targetPlot.contains(adjacent.getX() + 0.5, adjacent.getZ() + 0.5)) {
                continue;
            }
            if (blocksToDestroy.contains(adjacent)) {
                continue;
            }
            BlockState adjacentState = plotLevel.getBlockState(adjacent);
            if (!isClearableObstacle(adjacentState, plotLevel, adjacent) && adjacentState.getFluidState().isEmpty()) {
                hasSupport = true;
                break;
            }
        }
        if (hasSupport) break;
    }

    if (!hasSupport) {
if (notifyPlayer) {
player.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.barehanded.disassemble.merge_failed_no_support").withStyle(net.minecraft.ChatFormatting.RED), true);
}
        return false;
    }

    ObjectArrayList<BlockPos> blocksToMove = fragileToDrop.isEmpty() ? blocks : new ObjectArrayList<>(blocks.size());
    if (!fragileToDrop.isEmpty()) {
        for (BlockPos p : blocks) {
            if (!fragileToDrop.contains(p)) {
                blocksToMove.add(p);
            }
        }
    }
    for (BlockPos p : blocksToMove) {
        BlockPos tp = transform.apply(p);
        targetPlot.expandIfNecessary(tp);
    }

    for (BlockPos pos : blocksToDestroy) {
        plotLevel.destroyBlock(pos, true);
    }

if (sourcePlot instanceof ServerLevelPlot serverSourcePlot) {
serverSourcePlot.kickAllEntities();
}
    moveBlocksSafely(plotLevel, plotLevel, source, transform, blocksToMove);
    dropAndRemoveFragileBlocks(plotLevel, worldLevel, fragileToDrop, BlockPos.containing(globalAnchor.x, globalAnchor.y, globalAnchor.z), target, transform);

BoundingBox3i plotBounds = new BoundingBox3i(sourcePlot.getBoundingBox());
SubLevelAssemblyHelper.moveTrackingPoints(worldLevel, plotBounds, target, transform);

source.markRemoved();

SubLevelContainer container = SubLevelContainer.getContainer(worldLevel);
dev.ryanhcode.sable.api.physics.PhysicsPipeline pipeline =
        container instanceof ServerSubLevelContainer serverContainer ? serverContainer.physicsSystem().getPipeline() : null;
if (pipeline != null) {
    pipeline.wakeUp(target);
}

target.getPlot().updateBoundingBox();
target.updateBoundingBox();
target.updateMergedMassData(1.0f);
if (pipeline != null) {
    pipeline.onStatsChanged(target);
}


    BlockPos soundPos = BlockPos.containing(globalAnchor.x, globalAnchor.y, globalAnchor.z);
    if (placedBlockState != null && !placedBlockState.isAir()) {
        SoundType placedSound = placedBlockState.getSoundType();
        worldLevel.playSound(null, soundPos, placedSound.getPlaceSound(), SoundSource.BLOCKS, 1.5f, 0.8f);
        spawnPlacementParticles(worldLevel, soundPos, Direction.UP, placedBlockState);
    } else {
worldLevel.playSound(null, soundPos, net.minecraft.sounds.SoundEvents.STONE_PLACE, SoundSource.BLOCKS, 1.0f, 1.0f);
}

if (player != null) {
    BarehandedEvents.fireOnDisassemble(player, source);
}

return true;

}

private static boolean isFinite(Vector3d v) {
return v != null && Double.isFinite(v.x) && Double.isFinite(v.y) && Double.isFinite(v.z);
}

private static OrthoRotation getRelativeOrthoRotation(ServerSubLevel source, ServerSubLevel target) {
    if (source == null || target == null || source.logicalPose() == null || target.logicalPose() == null) return IDENTITY_ORTHO;
    Quaterniond targetInv = new Quaterniond(target.logicalPose().orientation()).invert();
    Quaterniond rel = targetInv.mul(source.logicalPose().orientation());
    return getNearestOrthoRotation(rel);
}

private static Rotation getRelativeRotation(ServerSubLevel source, ServerSubLevel target) {
Quaterniond targetInv = new Quaterniond(target.logicalPose().orientation()).invert();
Quaterniond rel = targetInv.mul(source.logicalPose().orientation());
if (!Double.isFinite(rel.lengthSquared()) || rel.lengthSquared() < 1e-12) return Rotation.NONE;
rel.normalize();
double yaw = Math.atan2(2.0 * (rel.y * rel.w - rel.x * rel.z), 1.0 - 2.0 * (rel.y * rel.y + rel.x * rel.x));
if (!Double.isFinite(yaw)) return Rotation.NONE;
double degrees = (Math.toDegrees(yaw) + 360) % 360;
if (degrees >= 315 || degrees < 45) return Rotation.NONE;
if (degrees >= 45 && degrees < 135) return Rotation.COUNTERCLOCKWISE_90;
if (degrees >= 135 && degrees < 225) return Rotation.CLOCKWISE_180;
return Rotation.CLOCKWISE_90;
}

private static boolean isRelativelyAligned(ServerSubLevel source, ServerSubLevel target, double rotTol, double posTol) {
if (source == null || target == null || !Double.isFinite(rotTol) || !Double.isFinite(posTol)) return false;
Quaterniond targetInv = new Quaterniond(target.logicalPose().orientation()).invert();
Quaterniond rel = targetInv.mul(source.logicalPose().orientation());

double rotDev = getMinCardinalAngleDegrees(rel);
if (rotDev > rotTol) return false;

if (posTol >= 1.0) return true;

BlockPos sAnchor = getFirstSolidBlockPos(source);
if (sAnchor == null) return false;
Vector3d localAnchor = new Vector3d(sAnchor.getX() + 0.5, sAnchor.getY() + 0.5, sAnchor.getZ() + 0.5);
Vector3d globalAnchor = source.logicalPose().transformPosition(localAnchor);
Vector3d targetLocal = target.logicalPose().transformPositionInverse(new Vector3d(globalAnchor));
if (!isFinite(targetLocal)) return false;

    double fracX = Math.abs(targetLocal.x - Math.floor(targetLocal.x));
    double fracY = Math.abs(targetLocal.y - Math.floor(targetLocal.y));
    double fracZ = Math.abs(targetLocal.z - Math.floor(targetLocal.z));

    double errX = Math.abs(fracX - 0.5);
    double errY = Math.abs(fracY - 0.5);
    double errZ = Math.abs(fracZ - 0.5);

    int goodCoords = 0;
    if (errX <= posTol) goodCoords++;
    if (errY <= posTol) goodCoords++;
    if (errZ <= posTol) goodCoords++;
    return goodCoords >= 2;
}

// Disassembles subLevel back into worldLevel at disassemblyGoal without extra replaceable blocks to clear.
public static boolean disassemble(ServerLevel worldLevel, ServerSubLevel subLevel,
BlockPos subLevelAnchor, BlockPos disassemblyGoal, Rotation rotation,
BlockState impactedBlock, Direction impactFace, BlockState placedBlockState) {
return disassemble(worldLevel, subLevel, subLevelAnchor, disassemblyGoal, rotation,
impactedBlock, impactFace, placedBlockState, null);
}

// Disassembles subLevel back into worldLevel if all target positions are in world bounds,
// unobstructed (or replaceable), and supported by at least one adjacent solid block.
// Returns true if the sub-level was disassembled and removed.
public static boolean disassemble(ServerLevel worldLevel, ServerSubLevel subLevel,
BlockPos subLevelAnchor, BlockPos disassemblyGoal, Rotation rotation,
BlockState impactedBlock, Direction impactFace, BlockState placedBlockState,
List<BlockPos> extraBlocksToBreak) {
return disassemble(worldLevel, subLevel, subLevelAnchor, disassemblyGoal, rotation,
impactedBlock, impactFace, placedBlockState, extraBlocksToBreak, null);
}

// Disassembles subLevel back into worldLevel, firing BarehandedEvents before/after hooks when player is non-null.
public static boolean disassemble(ServerLevel worldLevel, ServerSubLevel subLevel,
BlockPos subLevelAnchor, BlockPos disassemblyGoal, Rotation rotation,
BlockState impactedBlock, Direction impactFace, BlockState placedBlockState,
List<BlockPos> extraBlocksToBreak, ServerPlayer player) {
if (worldLevel == null || subLevel == null || subLevelAnchor == null || disassemblyGoal == null
|| rotation == null || subLevel.isRemoved()) {
return false;
}

var ragdollCompat = RagdollCompatService.get();
if (ragdollCompat != null && (ragdollCompat.isAnyRagdollSubLevel(subLevel) || ragdollCompat.containsRagdollBlocks(subLevel))) {
    return false;
}

if (player != null && !BarehandedEvents.fireBeforeDisassemble(player, subLevel)) {
    return false;
}

LevelPlot plot = subLevel.getPlot();
if (plot == null || !(subLevel.getLevel() instanceof ServerLevel subLevelLevel)) {
return false;
}

BoundingBox3i plotBounds = new BoundingBox3i(plot.getBoundingBox());

OrthoRotation ortho = getSubLevelOrthoRotation(subLevel);
SubLevelAssemblyHelper.AssemblyTransform transform;
if (!ortho.pureY()) {
    transform = createTransform(subLevelAnchor, disassemblyGoal, ortho, worldLevel);
} else {
    int angle = rotation == Rotation.NONE ? 0 : (4 - rotation.ordinal());
    transform = new SubLevelAssemblyHelper.AssemblyTransform(
            subLevelAnchor, disassemblyGoal, angle, rotation, worldLevel
    );
}

ObjectArrayList<BlockPos> blocks = new ObjectArrayList<>();

    for (PlotChunkHolder chunk : plot.getLoadedChunks()) {
        BoundingBox3ic localChunkBounds = chunk.getBoundingBox();
        if (localChunkBounds == null || localChunkBounds == BoundingBox3i.EMPTY) continue;

        for (int x = localChunkBounds.minX(); x <= localChunkBounds.maxX(); x++) {
            for (int y = localChunkBounds.minY(); y <= localChunkBounds.maxY(); y++) {
                for (int z = localChunkBounds.minZ(); z <= localChunkBounds.maxZ(); z++) {
                    BlockPos pos = new BlockPos(
                            x + chunk.getPos().getMinBlockX(), y,
                            z + chunk.getPos().getMinBlockZ()
                    );
                    BlockState state = subLevelLevel.getBlockState(pos);
                    if (!state.isAir()) blocks.add(pos);
                }
            }
        }
    }

    if (!blocks.isEmpty()) {
        ObjectArrayList<BlockPos> structuralBlocks = new ObjectArrayList<>();
        ObjectArrayList<BlockPos> fragileToDrop = new ObjectArrayList<>();
        for (BlockPos plotPos : blocks) {
            if (!isClearableObstacle(subLevelLevel.getBlockState(plotPos), subLevelLevel, plotPos)) {
                structuralBlocks.add(plotPos);
            }
        }
        boolean hasStructural = !structuralBlocks.isEmpty();
        ObjectArrayList<BlockPos> blocksToDestroy = new ObjectArrayList<>();

        for (BlockPos plotPos : blocks) {
            boolean isFragile = isClearableObstacle(subLevelLevel.getBlockState(plotPos), subLevelLevel, plotPos);
            BlockPos worldPos = transform.apply(plotPos);
            if (!worldLevel.isInWorldBounds(worldPos) || Sable.HELPER.getContaining(worldLevel, worldPos) != null) {
                if (isFragile && hasStructural) {
                    fragileToDrop.add(plotPos);
                    continue;
                }
                return false;
            }
            BlockState existingState = worldLevel.getBlockState(worldPos);

            if (!existingState.isAir()) {
                if (isClearableObstacle(existingState, worldLevel, worldPos)) {
                    if (!blocksToDestroy.contains(worldPos)) {
                        blocksToDestroy.add(worldPos);
                    }
                } else if (isFragile && hasStructural) {
                    fragileToDrop.add(plotPos);
                } else {
                    return false;
                }
            }
        }

        boolean hasSupport = false;
        ObjectArrayList<BlockPos> supportCandidates = hasStructural ? structuralBlocks : blocks;
        for (BlockPos plotPos : supportCandidates) {
            BlockPos worldPos = transform.apply(plotPos);
            if (hasAdjacentSolidBlock(worldLevel, worldPos, blocksToDestroy)) {
                hasSupport = true;
                break;
            }
        }

        if (!hasSupport) return false;

        if (extraBlocksToBreak != null) {
            for (BlockPos pos : extraBlocksToBreak) {
                if (Sable.HELPER.getContaining(worldLevel, pos) != null) {
                    continue;
                }
                if (!blocksToDestroy.contains(pos) &&
                        isClearableObstacle(worldLevel.getBlockState(pos), worldLevel, pos)) {
                    blocksToDestroy.add(pos);
                }
            }
        }

        for (BlockPos pos : blocksToDestroy) {
            if (Sable.HELPER.getContaining(worldLevel, pos) == null) {
                worldLevel.destroyBlock(pos, true);
            }
        }

if (plot instanceof ServerLevelPlot serverPlot) {
serverPlot.kickAllEntities();
}
        ObjectArrayList<BlockPos> blocksToMove = fragileToDrop.isEmpty() ? blocks : new ObjectArrayList<>(blocks.size());
        if (!fragileToDrop.isEmpty()) {
            for (BlockPos plotPos : blocks) {
                if (!fragileToDrop.contains(plotPos)) {
                    blocksToMove.add(plotPos);
                }
            }
        }
        moveBlocksSafely(subLevelLevel, worldLevel, subLevel, transform, blocksToMove);
        dropAndRemoveFragileBlocks(subLevelLevel, worldLevel, fragileToDrop, disassemblyGoal, null, transform);
        SubLevelAssemblyHelper.moveTrackingPoints(worldLevel, plotBounds, null, transform);
        subLevel.markRemoved();
    } else {
        subLevel.markRemoved();
        SubLevelAssemblyHelper.moveTrackingPoints(worldLevel, plotBounds, null, transform);
    }

    boolean hasImpactEffects = impactedBlock != null && impactFace != null;
    boolean hasPlacementEffects = placedBlockState != null && !placedBlockState.isAir();

    if (hasImpactEffects) {
        SoundType impactedSound = impactedBlock.getSoundType();
        worldLevel.playSound(null, disassemblyGoal, impactedSound.getBreakSound(), SoundSource.BLOCKS, 1.0f, 0.8f);
        spawnImpactParticles(worldLevel, disassemblyGoal, impactFace, impactedBlock);
    }

    if (hasPlacementEffects) {
        SoundType placedSound = placedBlockState.getSoundType();
        float placePitch = hasImpactEffects ? 1.2f : 0.8f;
        float placeVolume = hasImpactEffects ? 0.9f : 1.5f;
        worldLevel.playSound(null, disassemblyGoal, placedSound.getPlaceSound(), SoundSource.BLOCKS, placeVolume, placePitch);
        Direction placementFace = hasImpactEffects ? impactFace.getOpposite() : Direction.UP;
        spawnPlacementParticles(worldLevel, disassemblyGoal, placementFace, placedBlockState);
    } else if (!hasImpactEffects) {
worldLevel.playSound(null, disassemblyGoal, net.minecraft.sounds.SoundEvents.STONE_PLACE, SoundSource.BLOCKS, 1.0f, 1.0f);
}

if (player != null) {
    BarehandedEvents.fireOnDisassemble(player, subLevel);
}

return true;

}

private static boolean isClearableObstacle(BlockState state, ServerLevel level, BlockPos pos) {
    if (state == null || level == null || pos == null) return false;
    if (state.isAir() || state.canBeReplaced()) return true;
    if (ServerConfig.INSTANCE.impactBreakReplaceableBlocks && BlockReplacementHelper.isReplaceable(state, level, pos)) return true;
    if (state.hasBlockEntity()) return false;
    float destroySpeed = state.getDestroySpeed(level, pos);
    if (!Float.isFinite(destroySpeed) || destroySpeed < 0.0f) return false;
    if (state.isCollisionShapeFullBlock(level, pos)) return false;
    Block block = state.getBlock();
    if (block instanceof FaceAttachedHorizontalDirectionalBlock
            || block instanceof BasePressurePlateBlock
            || block instanceof RedStoneWireBlock
            || block instanceof BaseTorchBlock
            || block instanceof BushBlock
            || block instanceof DiodeBlock
            || block instanceof CarpetBlock
            || block instanceof BaseRailBlock
            || block instanceof SnowLayerBlock
            || block instanceof SugarCaneBlock
            || block instanceof VineBlock) {
        return true;
    }
    if (state.getCollisionShape(level, pos).isEmpty()) return true;
    return state.getPistonPushReaction() == PushReaction.DESTROY;
}

private static boolean hasAdjacentSolidBlock(ServerLevel level, BlockPos pos, ObjectArrayList<BlockPos> blocksToDestroy) {
    for (Direction dir : Direction.values()) {
        BlockPos adjacent = pos.relative(dir);
        if (blocksToDestroy != null && blocksToDestroy.contains(adjacent)) continue;

        BlockState state = level.getBlockState(adjacent);
        if (!isClearableObstacle(state, level, adjacent) && state.getFluidState().isEmpty()) return true;
    }
    return false;
}

private static void dropAndRemoveFragileBlocks(ServerLevel sourceLevel, ServerLevel dropLevel, ObjectArrayList<BlockPos> fragileToDrop, BlockPos fallbackWorldPos, ServerSubLevel targetSubLevel, SubLevelAssemblyHelper.AssemblyTransform transform) {
    if (sourceLevel == null || dropLevel == null || fragileToDrop == null || fragileToDrop.isEmpty()) return;
    BlockState airState = Blocks.AIR.defaultBlockState();
    for (BlockPos srcPos : fragileToDrop) {
        BlockState srcState = sourceLevel.getBlockState(srcPos);
        if (srcState.isAir()) continue;
        BlockPos dropPos = resolveFragileDropPos(dropLevel, targetSubLevel, transform, srcPos, fallbackWorldPos);
        if (dropPos != null) {
            BlockEntity be = sourceLevel.getBlockEntity(srcPos);
            List<net.minecraft.world.item.ItemStack> drops = Block.getDrops(srcState, sourceLevel, srcPos, be);
            for (net.minecraft.world.item.ItemStack stack : drops) {
                if (!stack.isEmpty()) {
                    Block.popResource(dropLevel, dropPos, stack);
                }
            }
        }
        sourceLevel.setBlock(srcPos, airState, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }
}

private static BlockPos resolveFragileDropPos(ServerLevel dropLevel, ServerSubLevel targetSubLevel, SubLevelAssemblyHelper.AssemblyTransform transform, BlockPos srcPos, BlockPos fallbackWorldPos) {
    BlockPos candidate = null;
    if (targetSubLevel == null) {
        candidate = transform.apply(srcPos);
    } else {
        BlockPos tp = transform.apply(srcPos);
        Vector3d wp = targetSubLevel.logicalPose().transformPosition(new Vector3d(tp.getX() + 0.5, tp.getY() + 0.5, tp.getZ() + 0.5));
        if (isFinite(wp)) {
            candidate = BlockPos.containing(wp.x, wp.y, wp.z);
        }
    }
    if (candidate != null && isValidFragileDropPos(dropLevel, candidate)) return candidate;
    if (candidate != null) {
        for (Direction dir : Direction.values()) {
            BlockPos adj = candidate.relative(dir);
            if (isValidFragileDropPos(dropLevel, adj)) return adj;
        }
    }
    if (fallbackWorldPos != null && isValidFragileDropPos(dropLevel, fallbackWorldPos)) return fallbackWorldPos;
    if (fallbackWorldPos != null && isValidFragileDropPos(dropLevel, fallbackWorldPos.above())) return fallbackWorldPos.above();
    if (fallbackWorldPos != null) {
        for (Direction dir : Direction.values()) {
            BlockPos adj = fallbackWorldPos.relative(dir);
            if (isValidFragileDropPos(dropLevel, adj)) return adj;
        }
    }
    return fallbackWorldPos;
}

private static boolean isValidFragileDropPos(ServerLevel level, BlockPos pos) {
    if (level == null || pos == null || !level.isInWorldBounds(pos)) return false;
    if (Sable.HELPER.getContaining(level, pos) != null) return false;
    return isClearableObstacle(level.getBlockState(pos), level, pos);
}

// Computes the anchor, world goal position, and cardinal rotation for an impact disassembly against targetWorldBlock along impactFace.
public static PlacementResult computePlacement(ServerSubLevel subLevel, Direction impactFace, BlockPos targetWorldBlock) {
if (subLevel == null || impactFace == null || targetWorldBlock == null) {
return new PlacementResult(BlockPos.ZERO, targetWorldBlock != null ? targetWorldBlock : BlockPos.ZERO, Rotation.NONE);
}
BoundingBox3dc bounds = subLevel.boundingBox();
Vec3 faceCenterWorld = getFaceCenter(bounds, impactFace);
Vector3d localContactPoint = subLevel.logicalPose().transformPositionInverse(new Vector3d(faceCenterWorld.x, faceCenterWorld.y, faceCenterWorld.z));
if (!isFinite(localContactPoint)) {
return computePlacementAtCurrentPosition(subLevel);
}

BlockPos plotAnchor = findNearestSolidPlotBlock(subLevel, localContactPoint);
if (plotAnchor == null) plotAnchor = BlockPos.containing(localContactPoint.x, localContactPoint.y, localContactPoint.z);

Vec3 targetFaceCenter = Vec3.atCenterOf(targetWorldBlock).add(
impactFace.getOpposite().getStepX() * 0.5,
impactFace.getOpposite().getStepY() * 0.5,
impactFace.getOpposite().getStepZ() * 0.5
);

Vector3d plotAnchorCenter = new Vector3d(plotAnchor.getX() + 0.5, plotAnchor.getY() + 0.5, plotAnchor.getZ() + 0.5);
Vector3d offset = new Vector3d(localContactPoint).sub(plotAnchorCenter);

OrthoRotation ortho = getSubLevelOrthoRotation(subLevel);
Rotation rotation = ortho.pureY() ? ortho.yRotation() : Rotation.NONE;
Vector3d rotatedOffset = new Vector3d(
    ortho.rotX(offset.x, offset.y, offset.z),
    ortho.rotY(offset.x, offset.y, offset.z),
    ortho.rotZ(offset.x, offset.y, offset.z)
);

Vector3d disassemblyGoalCenter = new Vector3d(targetFaceCenter.x, targetFaceCenter.y, targetFaceCenter.z).sub(rotatedOffset);
BlockPos disassemblyGoal = isFinite(disassemblyGoalCenter)
? BlockPos.containing(disassemblyGoalCenter.x, disassemblyGoalCenter.y, disassemblyGoalCenter.z)
: targetWorldBlock;

return new PlacementResult(plotAnchor, disassemblyGoal, rotation);
}

// Computes placement anchored at the sub-level's first non-air block in its current world pose.
public static PlacementResult computePlacementAtCurrentPosition(ServerSubLevel subLevel) {
if (subLevel == null) {
return new PlacementResult(BlockPos.ZERO, BlockPos.ZERO, Rotation.NONE);
}
BlockPos plotAnchor = getFirstSolidBlockPos(subLevel);
if (plotAnchor == null) plotAnchor = BlockPos.ZERO;

Vector3d localCenter = new Vector3d(plotAnchor.getX() + 0.5, plotAnchor.getY() + 0.5, plotAnchor.getZ() + 0.5);
Vector3d worldCenter = subLevel.logicalPose().transformPosition(localCenter);

BlockPos disassemblyGoal = isFinite(worldCenter)
? BlockPos.containing(worldCenter.x, worldCenter.y, worldCenter.z)
: BlockPos.ZERO;
OrthoRotation ortho = getSubLevelOrthoRotation(subLevel);
Rotation rotation = ortho.pureY() ? ortho.yRotation() : Rotation.NONE;

return new PlacementResult(plotAnchor, disassemblyGoal, rotation);
}

// Returns the position of the first non-air block found in subLevel's loaded plot chunks, or null if empty or unavailable.
public static BlockPos getFirstSolidBlockPos(ServerSubLevel subLevel) {
if (subLevel == null || !(subLevel.getLevel() instanceof ServerLevel subLevelLevel)) return null;
LevelPlot plot = subLevel.getPlot();
if (plot == null) return null;
BlockPos fallback = null;
for (PlotChunkHolder chunk : plot.getLoadedChunks()) {
BoundingBox3ic bounds = chunk.getBoundingBox();
if (bounds == null || bounds == BoundingBox3i.EMPTY) continue;
for (int x = bounds.minX(); x <= bounds.maxX(); x++) {
for (int y = bounds.minY(); y <= bounds.maxY(); y++) {
for (int z = bounds.minZ(); z <= bounds.maxZ(); z++) {
BlockPos pos = new BlockPos(x + chunk.getPos().getMinBlockX(), y, z + chunk.getPos().getMinBlockZ());
BlockState st = subLevelLevel.getBlockState(pos);
if (!st.isAir()) {
if (st.isCollisionShapeFullBlock(subLevelLevel, pos)) return pos;
if (fallback == null) fallback = pos;
}
}
}
}
}
return fallback;
}

// Returns the BlockState of the first non-air block in subLevel, or null if none exists.
public static BlockState getFirstBlockState(ServerSubLevel subLevel) {
if (subLevel == null || !(subLevel.getLevel() instanceof ServerLevel subLevelLevel)) return null;
BlockPos pos = getFirstSolidBlockPos(subLevel);
if (pos != null) {
return subLevelLevel.getBlockState(pos);
}
return null;
}

private static BlockPos findNearestSolidPlotBlock(ServerSubLevel subLevel, Vector3d targetLocal) {
if (subLevel == null || targetLocal == null || !(subLevel.getLevel() instanceof ServerLevel subLevelLevel)) {
return null;
}
LevelPlot plot = subLevel.getPlot();
if (plot == null) return null;
    BlockPos nearest = null;
    double minDist = Double.MAX_VALUE;
    BlockPos nearestFallback = null;
    double minFallbackDist = Double.MAX_VALUE;

    for (PlotChunkHolder chunk : plot.getLoadedChunks()) {
        BoundingBox3ic localChunkBounds = chunk.getBoundingBox();
        if (localChunkBounds == null || localChunkBounds == BoundingBox3i.EMPTY) continue;

        for (int x = localChunkBounds.minX(); x <= localChunkBounds.maxX(); x++) {
            for (int y = localChunkBounds.minY(); y <= localChunkBounds.maxY(); y++) {
                for (int z = localChunkBounds.minZ(); z <= localChunkBounds.maxZ(); z++) {
                    BlockPos pos = new BlockPos(x + chunk.getPos().getMinBlockX(), y, z + chunk.getPos().getMinBlockZ());
                    BlockState state = subLevelLevel.getBlockState(pos);
                    if (!state.isAir()) {
                        double dist = pos.distToCenterSqr(targetLocal.x, targetLocal.y, targetLocal.z);
                        if (state.isCollisionShapeFullBlock(subLevelLevel, pos)) {
                            if (dist < minDist) { minDist = dist; nearest = pos; }
                        } else if (dist < minFallbackDist) {
                            minFallbackDist = dist; nearestFallback = pos;
                        }
                    }
                }
            }
        }
    }
    return nearest != null ? nearest : nearestFallback;
}

private static void spawnPlacementParticles(ServerLevel level, BlockPos pos, Direction face, BlockState state) {
    Vec3 center = Vec3.atCenterOf(pos);
    double x = center.x + face.getStepX() * 0.5;
    double y = center.y + face.getStepY() * 0.5;
    double z = center.z + face.getStepZ() * 0.5;
    BlockParticleOption data = new BlockParticleOption(ParticleTypes.BLOCK, state);
    for (int i = 0; i < 20; i++) {
        double sx = face.getAxis() == Direction.Axis.X ? 0 : (level.random.nextDouble() - 0.5) * 0.8;
        double sy = face.getAxis() == Direction.Axis.Y ? 0 : (level.random.nextDouble() - 0.5) * 0.8;
        double sz = face.getAxis() == Direction.Axis.Z ? 0 : (level.random.nextDouble() - 0.5) * 0.8;
        double vx = face.getStepX() * 0.15 + (level.random.nextDouble() - 0.5) * 0.15;
        double vy = face.getStepY() * 0.15 + (level.random.nextDouble() - 0.5) * 0.15;
        double vz = face.getStepZ() * 0.15 + (level.random.nextDouble() - 0.5) * 0.15;
        level.sendParticles(data, x + sx, y + sy, z + sz, 1, vx, vy, vz, 0.1);
    }
}

private static void spawnImpactParticles(ServerLevel level, BlockPos pos, Direction face, BlockState state) {
    Vec3 center = Vec3.atCenterOf(pos);
    double x = center.x + face.getStepX() * 0.5;
    double y = center.y + face.getStepY() * 0.5;
    double z = center.z + face.getStepZ() * 0.5;
    BlockParticleOption data = new BlockParticleOption(ParticleTypes.BLOCK, state);
    for (int i = 0; i < 30; i++) {
        double sx = face.getAxis() == Direction.Axis.X ? 0 : (level.random.nextDouble() - 0.5) * 0.8;
        double sy = face.getAxis() == Direction.Axis.Y ? 0 : (level.random.nextDouble() - 0.5) * 0.8;
        double sz = face.getAxis() == Direction.Axis.Z ? 0 : (level.random.nextDouble() - 0.5) * 0.8;
        double vx = face.getStepX() * 0.3 + (level.random.nextDouble() - 0.5) * 0.2;
        double vy = face.getStepY() * 0.3 + (level.random.nextDouble() - 0.5) * 0.2;
        double vz = face.getStepZ() * 0.3 + (level.random.nextDouble() - 0.5) * 0.2;
        level.sendParticles(data, x + sx, y + sy, z + sz, 1, vx, vy, vz, 0.1);
    }
}

// Returns the center point of the specified face on bounds, or Vec3.ZERO if bounds is null.
public static Vec3 getFaceCenter(BoundingBox3dc bounds, Direction face) {
if (bounds == null) return Vec3.ZERO;
double x = (bounds.minX() + bounds.maxX()) / 2.0;
double y = (bounds.minY() + bounds.maxY()) / 2.0;
double z = (bounds.minZ() + bounds.maxZ()) / 2.0;
if (face == Direction.EAST) x = bounds.maxX();
else if (face == Direction.WEST) x = bounds.minX();
else if (face == Direction.UP) y = bounds.maxY();
else if (face == Direction.DOWN) y = bounds.minY();
else if (face == Direction.SOUTH) z = bounds.maxZ();
else if (face == Direction.NORTH) z = bounds.minZ();
return new Vec3(x, y, z);
}

// Returns the nearest cardinal Y Rotation corresponding to subLevel's current orientation.
private static OrthoRotation getSubLevelOrthoRotation(ServerSubLevel subLevel) {
if (subLevel == null || subLevel.logicalPose() == null) return IDENTITY_ORTHO;
return getNearestOrthoRotation(subLevel.logicalPose().orientation());
}

public static Rotation getSubLevelRotation(ServerSubLevel subLevel) {
if (subLevel == null || subLevel.logicalPose() == null) return Rotation.NONE;
Quaterniond raw = subLevel.logicalPose().orientation();
if (raw == null || !Double.isFinite(raw.lengthSquared()) || raw.lengthSquared() < 1e-12) return Rotation.NONE;
Quaterniond q = new Quaterniond(raw).normalize();
double yaw = Math.atan2(2.0 * (q.y * q.w - q.x * q.z), 1.0 - 2.0 * (q.y * q.y + q.x * q.x));
if (!Double.isFinite(yaw)) return Rotation.NONE;
double degrees = (Math.toDegrees(yaw) + 360) % 360;
if (degrees >= 315 || degrees < 45) return Rotation.NONE;
if (degrees >= 45 && degrees < 135) return Rotation.COUNTERCLOCKWISE_90;
if (degrees >= 135 && degrees < 225) return Rotation.CLOCKWISE_180;
return Rotation.CLOCKWISE_90;
}

// Checks whether subLevel is aligned to the world block grid within the given tolerances.
public static boolean isAlignedToGrid(ServerSubLevel subLevel, double rotationTolerance, double positionTolerance) {
if (subLevel == null || subLevel.logicalPose() == null
|| !Double.isFinite(rotationTolerance) || !Double.isFinite(positionTolerance)) {
return false;
}
Quaterniond orientation = subLevel.logicalPose().orientation();
double rotationDeviation = getMinCardinalAngleDegrees(orientation);
if (rotationDeviation > rotationTolerance) return false;

if (positionTolerance >= 1.0) return true;

BlockPos anchor = getFirstSolidBlockPos(subLevel);
if (anchor == null) anchor = BlockPos.ZERO;
Vector3d localCenter = new Vector3d(anchor.getX() + 0.5, anchor.getY() + 0.5, anchor.getZ() + 0.5);
Vector3d worldCenter = subLevel.logicalPose().transformPosition(localCenter);
if (!isFinite(worldCenter)) return false;
    double fracX = Math.abs(worldCenter.x - Math.floor(worldCenter.x));
    double fracY = Math.abs(worldCenter.y - Math.floor(worldCenter.y));
    double fracZ = Math.abs(worldCenter.z - Math.floor(worldCenter.z));

    double errX = Math.abs(fracX - 0.5);
    double errY = Math.abs(fracY - 0.5);
    double errZ = Math.abs(fracZ - 0.5);

    int goodCoords = 0;
    if (errX <= positionTolerance) goodCoords++;
    if (errY <= positionTolerance) goodCoords++;
    if (errZ <= positionTolerance) goodCoords++;
    return goodCoords >= 2;
}

// Counts the number of non-air blocks across all loaded plot chunks of subLevel.
public static int getBlockCount(ServerSubLevel subLevel) {
if (subLevel == null || !(subLevel.getLevel() instanceof ServerLevel subLevelLevel)) return 0;
LevelPlot plot = subLevel.getPlot();
if (plot == null) return 0;
int count = 0;
for (PlotChunkHolder chunk : plot.getLoadedChunks()) {
BoundingBox3ic bounds = chunk.getBoundingBox();
if (bounds == null || bounds == BoundingBox3i.EMPTY) continue;
for (int x = bounds.minX(); x <= bounds.maxX(); x++) {
for (int y = bounds.minY(); y <= bounds.maxY(); y++) {
for (int z = bounds.minZ(); z <= bounds.maxZ(); z++) {
BlockPos pos = new BlockPos(x + chunk.getPos().getMinBlockX(), y, z + chunk.getPos().getMinBlockZ());
if (!subLevelLevel.getBlockState(pos).isAir()) {
count++;
}
}
}
}
}
return count;
}

}
