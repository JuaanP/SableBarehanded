package dev.juaanp.barehanded.physics;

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
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.Vec3;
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

private static final Quaterniond[] CARDINAL_Y_ROTATIONS = new Quaterniond[] {
        new Quaterniond().rotateY(0.0),
        new Quaterniond().rotateY(Math.PI / 2.0),
        new Quaterniond().rotateY(Math.PI),
        new Quaterniond().rotateY(3.0 * Math.PI / 2.0)
};

private static void moveBlocksSafely(ServerLevel sourceLevel, ServerLevel destLevel, ServerSubLevel sourceSubLevel,
                                     SubLevelAssemblyHelper.AssemblyTransform transform, List<BlockPos> blocks) {
    if (blocks == null || blocks.isEmpty()) return;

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
        for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++) {
            for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++) {
                ChunkPos chunkPos = new ChunkPos(chunkX, chunkZ);
                if (destPlot.getChunkHolder(destPlot.toLocal(chunkPos)) == null) {
                    destPlot.newEmptyChunk(chunkPos);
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

                sourceLevel.onBlockStateChange(dstPos, airState, srcState);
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

    BlockState stoneState = Blocks.STONE.defaultBlockState();
    for (BlockTransferEntry entry : removalOrder) {
        destLevel.sendBlockUpdated(entry.srcPos(), stoneState, airState, 3);
    }
}

private static double getMinCardinalAngleDegrees(Quaterniond orientation) {
    if (orientation == null) return 180.0;
    double lenSq = orientation.lengthSquared();
    if (!Double.isFinite(lenSq) || lenSq < 1e-12) return 180.0;
    Quaterniond q = new Quaterniond(orientation).normalize();
    double minAngle = 180.0;
    for (Quaterniond cardinal : CARDINAL_Y_ROTATIONS) {
        double clampedDot = Math.min(1.0, Math.max(0.0, Math.abs(q.dot(cardinal))));
        double angle = Math.toDegrees(2.0 * Math.acos(clampedDot));
        if (angle < minAngle) {
            minAngle = angle;
        }
    }
    return minAngle;
}

public static List<ServerSubLevel> findTargetSubLevels(ServerLevel level, ServerSubLevel source) {
    List<ServerSubLevel> candidates = new ArrayList<>();
    SubLevelContainer container = SubLevelContainer.getContainer(level);
    if (container == null) return candidates;

    double margin = 1.0;
    BoundingBox3dc sourceBounds = source.boundingBox();
    if (sourceBounds == null) return candidates;

    double sourceCenterX = (sourceBounds.minX() + sourceBounds.maxX()) * 0.5;
    double sourceCenterY = (sourceBounds.minY() + sourceBounds.maxY()) * 0.5;
    double sourceCenterZ = (sourceBounds.minZ() + sourceBounds.maxZ()) * 0.5;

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
        return dx * dx + dy * dy + dz * dz;
    }));
    return candidates;
}

public static ServerSubLevel findTargetSubLevel(ServerLevel level, ServerSubLevel source) {
    List<ServerSubLevel> targets = findTargetSubLevels(level, source);
    return targets.isEmpty() ? null : targets.get(0);
}

public static boolean disassembleIntoSubLevel(ServerLevel worldLevel, ServerSubLevel source, ServerSubLevel target, ServerPlayer player) {
    return disassembleIntoSubLevel(
            worldLevel, source, target, player,
            ServerConfig.INSTANCE.impactRotationTolerance,
            ServerConfig.INSTANCE.impactPositionTolerance,
            true
    );
}

public static boolean disassembleIntoSubLevel(ServerLevel worldLevel, ServerSubLevel source, ServerSubLevel target,
                                             ServerPlayer player, double rotationTolerance, double positionTolerance,
                                             boolean showErrorMessages) {
    if (source.isRemoved() || target.isRemoved()) return false;

    var ragdollCompat = RagdollCompatService.get();
    if (ragdollCompat != null && (ragdollCompat.isAnyRagdollSubLevel(source) || ragdollCompat.isAnyRagdollSubLevel(target))) {
        if (showErrorMessages && ServerConfig.INSTANCE.showDisassembleMessages) {
            player.displayClientMessage(
                    net.minecraft.network.chat.Component.translatable("message.barehanded.disassemble.cannot_merge_ragdolls")
                            .withStyle(net.minecraft.ChatFormatting.RED), true);
        }
        return false;
    }

    BlockPos sourceAnchor = getFirstSolidBlockPos(source);
    if (sourceAnchor == null) return false;

    BlockState placedBlockState = ((ServerLevel) source.getLevel()).getBlockState(sourceAnchor);

    Rotation relativeRot = getRelativeRotation(source, target);
    if (!isRelativelyAligned(source, target, rotationTolerance, positionTolerance)) {
        if (showErrorMessages && ServerConfig.INSTANCE.showDisassembleMessages) {
            player.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.barehanded.disassemble.merge_failed_alignment").withStyle(net.minecraft.ChatFormatting.RED), true);
        }
        return false;
    }

    Vector3d localAnchor = new Vector3d(sourceAnchor.getX() + 0.5, sourceAnchor.getY() + 0.5, sourceAnchor.getZ() + 0.5);
    Vector3d globalAnchor = source.logicalPose().transformPosition(localAnchor);
    Vector3d targetLocalAnchor = target.logicalPose().transformPositionInverse(new Vector3d(globalAnchor));

    BlockPos targetPlotAnchor = BlockPos.containing(targetLocalAnchor.x, targetLocalAnchor.y, targetLocalAnchor.z);

    LevelPlot sourcePlot = source.getPlot();
    LevelPlot targetPlot = target.getPlot();
    ServerLevel plotLevel = (ServerLevel) source.getLevel();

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

    int angle = relativeRot == Rotation.NONE ? 0 : (4 - relativeRot.ordinal());
    SubLevelAssemblyHelper.AssemblyTransform transform = new SubLevelAssemblyHelper.AssemblyTransform(
            sourceAnchor, targetPlotAnchor, angle, relativeRot, plotLevel
    );

    ObjectArrayList<BlockPos> blocksToDestroy = new ObjectArrayList<>();
    for (BlockPos p : blocks) {
        BlockPos tp = transform.apply(p);
        if (!plotLevel.isInWorldBounds(tp) || !targetPlot.contains(tp.getX() + 0.5, tp.getZ() + 0.5)) {
            if (showErrorMessages && ServerConfig.INSTANCE.showDisassembleMessages) {
                player.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.barehanded.disassemble.merge_failed_overlapping").withStyle(net.minecraft.ChatFormatting.RED), true);
            }
            return false;
        }
        BlockState targetState = plotLevel.getBlockState(tp);
        if (!targetState.isAir()) {
            boolean replaceable = targetState.canBeReplaced()
                    || (ServerConfig.INSTANCE.impactBreakReplaceableBlocks
                    && BlockReplacementHelper.isReplaceable(targetState, plotLevel, tp));
            if (replaceable) {
                if (!blocksToDestroy.contains(tp)) {
                    blocksToDestroy.add(tp);
                }
            } else {
                if (showErrorMessages && ServerConfig.INSTANCE.showDisassembleMessages) {
                    player.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.barehanded.disassemble.merge_failed_overlapping").withStyle(net.minecraft.ChatFormatting.RED), true);
                }
                return false;
            }
        }
    }

    boolean hasSupport = false;
    for (BlockPos p : blocks) {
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
            if (!adjacentState.isAir() && !adjacentState.canBeReplaced()) {
                hasSupport = true;
                break;
            }
        }
        if (hasSupport) break;
    }

    if (!hasSupport) {
        if (showErrorMessages && ServerConfig.INSTANCE.showDisassembleMessages) {
            player.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.barehanded.disassemble.merge_failed_no_support").withStyle(net.minecraft.ChatFormatting.RED), true);
        }
        return false;
    }

    for (BlockPos p : blocks) {
        BlockPos tp = transform.apply(p);
        targetPlot.expandIfNecessary(tp);
    }

    for (BlockPos pos : blocksToDestroy) {
        plotLevel.destroyBlock(pos, false);
    }

    ((ServerLevelPlot) sourcePlot).kickAllEntities();
    moveBlocksSafely(plotLevel, plotLevel, source, transform, blocks);

    BoundingBox3i plotBounds = new BoundingBox3i(sourcePlot.getBoundingBox());
    SubLevelAssemblyHelper.moveTrackingPoints(worldLevel, plotBounds, target, transform);

    source.markRemoved();

    dev.ryanhcode.sable.api.physics.PhysicsPipeline pipeline = ((ServerSubLevelContainer) SubLevelContainer.getContainer(worldLevel)).physicsSystem().getPipeline();
    pipeline.wakeUp(target);

    target.getPlot().updateBoundingBox();
    target.updateBoundingBox();
    target.updateMergedMassData(1.0f);
    pipeline.onStatsChanged(target);

    BlockPos soundPos = BlockPos.containing(globalAnchor.x, globalAnchor.y, globalAnchor.z);
    if (placedBlockState != null && !placedBlockState.isAir()) {
        SoundType placedSound = placedBlockState.getSoundType();
        worldLevel.playSound(null, soundPos, placedSound.getPlaceSound(), SoundSource.BLOCKS, 1.5f, 0.8f);
        spawnPlacementParticles(worldLevel, soundPos, Direction.UP, placedBlockState);
    } else {
        worldLevel.playSound(null, soundPos, net.minecraft.sounds.SoundEvents.STONE_PLACE, SoundSource.BLOCKS, 1.0f, 1.0f);
    }

    return true;
}

private static Rotation getRelativeRotation(ServerSubLevel source, ServerSubLevel target) {
    Quaterniond targetInv = new Quaterniond(target.logicalPose().orientation()).invert();
    Quaterniond rel = targetInv.mul(source.logicalPose().orientation());
    double yaw = Math.atan2(2.0 * (rel.y * rel.w - rel.x * rel.z), 1.0 - 2.0 * (rel.y * rel.y + rel.x * rel.x));
    double degrees = (Math.toDegrees(yaw) + 360) % 360;
    if (degrees >= 315 || degrees < 45) return Rotation.NONE;
    if (degrees >= 45 && degrees < 135) return Rotation.CLOCKWISE_90;
    if (degrees >= 135 && degrees < 225) return Rotation.CLOCKWISE_180;
    return Rotation.COUNTERCLOCKWISE_90;
}

private static boolean isRelativelyAligned(ServerSubLevel source, ServerSubLevel target, double rotTol, double posTol) {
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

public static boolean disassemble(ServerLevel worldLevel, ServerSubLevel subLevel,
                                  BlockPos subLevelAnchor, BlockPos disassemblyGoal, Rotation rotation,
                                  BlockState impactedBlock, Direction impactFace, BlockState placedBlockState) {
    return disassemble(worldLevel, subLevel, subLevelAnchor, disassemblyGoal, rotation,
            impactedBlock, impactFace, placedBlockState, null);
}

public static boolean disassemble(ServerLevel worldLevel, ServerSubLevel subLevel,
                                  BlockPos subLevelAnchor, BlockPos disassemblyGoal, Rotation rotation,
                                  BlockState impactedBlock, Direction impactFace, BlockState placedBlockState,
                                  List<BlockPos> extraBlocksToBreak) {
    if (subLevel.isRemoved()) return false;

    var ragdollCompat = RagdollCompatService.get();
    if (ragdollCompat != null && (ragdollCompat.isAnyRagdollSubLevel(subLevel) || ragdollCompat.containsRagdollBlocks(subLevel))) {
        return false;
    }

    BoundingBox3i plotBounds = new BoundingBox3i(subLevel.getPlot().getBoundingBox());

    int angle = rotation == Rotation.NONE ? 0 : (4 - rotation.ordinal());
    SubLevelAssemblyHelper.AssemblyTransform transform = new SubLevelAssemblyHelper.AssemblyTransform(
            subLevelAnchor, disassemblyGoal, angle, rotation, worldLevel
    );

    ObjectArrayList<BlockPos> blocks = new ObjectArrayList<>();
    LevelPlot plot = subLevel.getPlot();
    ServerLevel subLevelLevel = (ServerLevel) subLevel.getLevel();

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
        ObjectArrayList<BlockPos> blocksToDestroy = new ObjectArrayList<>();

        for (BlockPos plotPos : blocks) {
            BlockPos worldPos = transform.apply(plotPos);
            if (Sable.HELPER.getContaining(worldLevel, worldPos) != null) {
                return false;
            }
            BlockState existingState = worldLevel.getBlockState(worldPos);

            if (!existingState.isAir()) {
                if (ServerConfig.INSTANCE.impactBreakReplaceableBlocks &&
                        BlockReplacementHelper.isReplaceable(existingState, worldLevel, worldPos)) {
                    if (!blocksToDestroy.contains(worldPos)) {
                        blocksToDestroy.add(worldPos);
                    }
                } else {
                    return false;
                }
            }
        }

        boolean hasSupport = false;
        for (BlockPos plotPos : blocks) {
            BlockPos worldPos = transform.apply(plotPos);
            if (hasAdjacentSolidBlock(worldLevel, worldPos, blocksToDestroy)) {
                hasSupport = true;
                break;
            }
        }

        if (!hasSupport) return false;

        if (ServerConfig.INSTANCE.impactBreakReplaceableBlocks && extraBlocksToBreak != null) {
            for (BlockPos pos : extraBlocksToBreak) {
                if (Sable.HELPER.getContaining(worldLevel, pos) != null) {
                    continue;
                }
                if (!blocksToDestroy.contains(pos) &&
                        BlockReplacementHelper.isReplaceable(worldLevel.getBlockState(pos), worldLevel, pos)) {
                    blocksToDestroy.add(pos);
                }
            }
        }

        for (BlockPos pos : blocksToDestroy) {
            if (Sable.HELPER.getContaining(worldLevel, pos) == null) {
                worldLevel.destroyBlock(pos, true);
            }
        }

        ((ServerLevelPlot) plot).kickAllEntities();
        moveBlocksSafely(subLevelLevel, worldLevel, subLevel, transform, blocks);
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

    return true;
}

private static boolean hasAdjacentSolidBlock(ServerLevel level, BlockPos pos, ObjectArrayList<BlockPos> blocksToDestroy) {
    for (Direction dir : Direction.values()) {
        BlockPos adjacent = pos.relative(dir);
        if (blocksToDestroy != null && blocksToDestroy.contains(adjacent)) continue;

        BlockState state = level.getBlockState(adjacent);
        if (!state.isAir() && state.isCollisionShapeFullBlock(level, adjacent)) return true;
    }
    return false;
}

public static PlacementResult computePlacement(ServerSubLevel subLevel, Direction impactFace, BlockPos targetWorldBlock) {
    BoundingBox3dc bounds = subLevel.boundingBox();
    Vec3 faceCenterWorld = getFaceCenter(bounds, impactFace);
    Vector3d localContactPoint = subLevel.logicalPose().transformPositionInverse(new Vector3d(faceCenterWorld.x, faceCenterWorld.y, faceCenterWorld.z));

    BlockPos plotAnchor = findNearestSolidPlotBlock(subLevel, localContactPoint);
    if (plotAnchor == null) plotAnchor = BlockPos.containing(localContactPoint.x, localContactPoint.y, localContactPoint.z);

    Vec3 targetFaceCenter = Vec3.atCenterOf(targetWorldBlock).add(
            impactFace.getOpposite().getStepX() * 0.5,
            impactFace.getOpposite().getStepY() * 0.5,
            impactFace.getOpposite().getStepZ() * 0.5
    );

    Vector3d plotAnchorCenter = new Vector3d(plotAnchor.getX() + 0.5, plotAnchor.getY() + 0.5, plotAnchor.getZ() + 0.5);
    Vector3d offset = new Vector3d(localContactPoint).sub(plotAnchorCenter);

    Rotation rotation = getSubLevelRotation(subLevel);
    int angle = rotation == Rotation.NONE ? 0 : (4 - rotation.ordinal());
    double angleRad = angle * Math.PI / 2.0;

    double cos = Math.cos(angleRad);
    double sin = Math.sin(angleRad);
    Vector3d rotatedOffset = new Vector3d(
            offset.x * cos + offset.z * sin, offset.y,
            -offset.x * sin + offset.z * cos
    );

    Vector3d disassemblyGoalCenter = new Vector3d(targetFaceCenter.x, targetFaceCenter.y, targetFaceCenter.z).sub(rotatedOffset);
    BlockPos disassemblyGoal = BlockPos.containing(disassemblyGoalCenter.x, disassemblyGoalCenter.y, disassemblyGoalCenter.z);

    return new PlacementResult(plotAnchor, disassemblyGoal, rotation);
}

public static PlacementResult computePlacementAtCurrentPosition(ServerSubLevel subLevel) {
    BlockPos plotAnchor = getFirstSolidBlockPos(subLevel);
    if (plotAnchor == null) plotAnchor = BlockPos.ZERO;

    Vector3d localCenter = new Vector3d(plotAnchor.getX() + 0.5, plotAnchor.getY() + 0.5, plotAnchor.getZ() + 0.5);
    Vector3d worldCenter = subLevel.logicalPose().transformPosition(localCenter);

    BlockPos disassemblyGoal = BlockPos.containing(worldCenter.x, worldCenter.y, worldCenter.z);
    Rotation rotation = getSubLevelRotation(subLevel);

    return new PlacementResult(plotAnchor, disassemblyGoal, rotation);
}

public static BlockPos getFirstSolidBlockPos(ServerSubLevel subLevel) {
    ServerLevel subLevelLevel = (ServerLevel) subLevel.getLevel();
    for (PlotChunkHolder chunk : subLevel.getPlot().getLoadedChunks()) {
        BoundingBox3ic bounds = chunk.getBoundingBox();
        if (bounds == null || bounds == BoundingBox3i.EMPTY) continue;
        for (int x = bounds.minX(); x <= bounds.maxX(); x++) {
            for (int y = bounds.minY(); y <= bounds.maxY(); y++) {
                for (int z = bounds.minZ(); z <= bounds.maxZ(); z++) {
                    BlockPos pos = new BlockPos(x + chunk.getPos().getMinBlockX(), y, z + chunk.getPos().getMinBlockZ());
                    if (!subLevelLevel.getBlockState(pos).isAir()) {
                        return pos;
                    }
                }
            }
        }
    }
    return null;
}

public static BlockState getFirstBlockState(ServerSubLevel subLevel) {
    BlockPos pos = getFirstSolidBlockPos(subLevel);
    if (pos != null) {
        return ((ServerLevel) subLevel.getLevel()).getBlockState(pos);
    }
    return null;
}

private static BlockPos findNearestSolidPlotBlock(ServerSubLevel subLevel, Vector3d targetLocal) {
    LevelPlot plot = subLevel.getPlot();
    ServerLevel subLevelLevel = (ServerLevel) subLevel.getLevel();
    BlockPos nearest = null;
    double minDist = Double.MAX_VALUE;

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
                        if (dist < minDist) { minDist = dist; nearest = pos; }
                    }
                }
            }
        }
    }
    return nearest;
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

public static Vec3 getFaceCenter(BoundingBox3dc bounds, Direction face) {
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

public static Rotation getSubLevelRotation(ServerSubLevel subLevel) {
    Quaterniond q = subLevel.logicalPose().orientation();
    double yaw = Math.atan2(2.0 * (q.y * q.w - q.x * q.z), 1.0 - 2.0 * (q.y * q.y + q.x * q.x));
    double degrees = (Math.toDegrees(yaw) + 360) % 360;
    if (degrees >= 315 || degrees < 45) return Rotation.NONE;
    if (degrees >= 45 && degrees < 135) return Rotation.CLOCKWISE_90;
    if (degrees >= 135 && degrees < 225) return Rotation.CLOCKWISE_180;
    return Rotation.COUNTERCLOCKWISE_90;
}

public static boolean isAlignedToGrid(ServerSubLevel subLevel, double rotationTolerance, double positionTolerance) {
    Quaterniond orientation = subLevel.logicalPose().orientation();
    double rotationDeviation = getMinCardinalAngleDegrees(orientation);
    if (rotationDeviation > rotationTolerance) return false;

    if (positionTolerance >= 1.0) return true;

    BlockPos anchor = getFirstSolidBlockPos(subLevel);
    if (anchor == null) anchor = BlockPos.ZERO;
    Vector3d localCenter = new Vector3d(anchor.getX() + 0.5, anchor.getY() + 0.5, anchor.getZ() + 0.5);
    Vector3d worldCenter = subLevel.logicalPose().transformPosition(localCenter);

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

public static int getBlockCount(ServerSubLevel subLevel) {
    ServerLevel subLevelLevel = (ServerLevel) subLevel.getLevel();
    int count = 0;
    for (PlotChunkHolder chunk : subLevel.getPlot().getLoadedChunks()) {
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