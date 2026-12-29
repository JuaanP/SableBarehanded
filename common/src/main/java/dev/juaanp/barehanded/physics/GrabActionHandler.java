package dev.juaanp.barehanded.physics;

import dev.juaanp.barehanded.Constants;
import dev.juaanp.barehanded.api.BarehandedEvents;
import dev.juaanp.barehanded.compat.RagdollCompatService;
import dev.juaanp.barehanded.compat.SimulatedCompatHelper;
import dev.juaanp.barehanded.config.ServerConfig;
import dev.juaanp.barehanded.platform.Services;
import dev.juaanp.barehanded.util.AssemblyBehaviorHelper;
import dev.juaanp.barehanded.util.GrabSessionHelper;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.physics.PhysicsPipeline;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.companion.math.JOMLConversion;
import dev.ryanhcode.sable.platform.SableAssemblyPlatform;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.ObserverBlock;
import net.minecraft.world.level.block.RedstoneTorchBlock;
import net.minecraft.world.level.block.ScaffoldingBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;

public class GrabActionHandler {

public static void startGrabbing(Player player, BlockPos pos) {
    Level level = player.level();
    if (level.isClientSide()) return;

    if (!ServerGrabManager.canPlayerGrab(player) || !player.getMainHandItem().isEmpty()
            || SimulatedCompatHelper.isPlayerHoldingHandle(player)) {
        Services.NETWORK.sendStopGrabbingAnimation(player);
        return;
    }

    SubLevel target = Sable.HELPER.getContaining(level, pos);
    if (!(target instanceof ServerSubLevel serverSubLevel)) {
        Services.NETWORK.sendStopGrabbingAnimation(player);
        return;
    }

    if (!RagdollCompatService.get().canGrabSubLevel(player, serverSubLevel)) {
        Services.NETWORK.sendStopGrabbingAnimation(player);
        return;
    }

    Vector3d localGrabPosJoml = computeBlockShapeCenter(serverSubLevel.getLevel(), pos);
    Vector3d globalGrabBlockPos = serverSubLevel.logicalPose().transformPosition(new Vector3d(localGrabPosJoml));

    float distance = (float) player.getEyePosition().distanceTo(new Vec3(globalGrabBlockPos.x, globalGrabBlockPos.y, globalGrabBlockPos.z));
    double reach = GrabPhysicsController.getGrabReach(player);

    double serverTolerance = ServerConfig.INSTANCE.assemblyServerDistanceTolerance;

    if (distance > (reach + serverTolerance)) {
        Services.NETWORK.sendStopGrabbingAnimation(player);
        return;
    }

    if (!BarehandedEvents.fireBeforeGrab(player, serverSubLevel)) {
        Services.NETWORK.sendStopGrabbingAnimation(player);
        return;
    }

    PhysicsPipeline pipeline = ((ServerSubLevelContainer) SubLevelContainer.getContainer(level)).physicsSystem().getPipeline();

    org.joml.Vector3dc com = serverSubLevel.getMassTracker().getCenterOfMass();
    if (com == null || serverSubLevel.getMassTracker().getMass() <= ServerConfig.INSTANCE.minPhysicsMass) {
        Services.NETWORK.sendStopGrabbingAnimation(player);
        return;
    }

    int limit = ServerConfig.INSTANCE.blockLimit;
    boolean checkUngrabbable = ServerConfig.INSTANCE.preventGrabbingSubLevelsWithUngrabbableBlocks;
    boolean useWhitelist = ServerConfig.INSTANCE.useWhitelistMode;

    if (limit > 0 || checkUngrabbable || useWhitelist) {
        int blockCount = 0;
        ServerLevel subLevelLevel = (ServerLevel) serverSubLevel.getLevel();
        BlockPos.MutableBlockPos iterPos = new BlockPos.MutableBlockPos();
        for (dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder chunk : serverSubLevel.getPlot().getLoadedChunks()) {
            BoundingBox3ic bounds = chunk.getBoundingBox();
            if (bounds == null) continue;
            int chunkMinX = chunk.getPos().getMinBlockX();
            int chunkMinZ = chunk.getPos().getMinBlockZ();
            for (int x = bounds.minX(); x <= bounds.maxX(); x++) {
                for (int y = bounds.minY(); y <= bounds.maxY(); y++) {
                    for (int z = bounds.minZ(); z <= bounds.maxZ(); z++) {
                        iterPos.set(x + chunkMinX, y, z + chunkMinZ);
                        BlockState state = subLevelLevel.getBlockState(iterPos);

                        if (!state.isAir()) {
                            boolean explicitlyGrabbable = state.is(Constants.Tags.GRABBABLE);
                            boolean blockedByWhitelist = useWhitelist && !explicitlyGrabbable;
                            boolean blockedByBlacklist = checkUngrabbable && !explicitlyGrabbable && state.is(Constants.Tags.UNGRABBABLE);
                            if (blockedByWhitelist || blockedByBlacklist) {
                                if (ServerConfig.INSTANCE.showDisassembleMessages) {
                                    player.displayClientMessage(
                                            Component.translatable("message.barehanded.grab.cannot_grab_ungrabbable")
                                                    .withStyle(ChatFormatting.RED), true);
                                }
                                Services.NETWORK.sendStopGrabbingAnimation(player);
                                return;
                            }

                            if (limit > 0) {
                                blockCount++;
                                if (blockCount > limit) {
                                    player.displayClientMessage(
                                            Component.translatable("message.barehanded.grab.too_many_blocks", limit)
                                                    .withStyle(ChatFormatting.RED), true);
                                    Services.NETWORK.sendStopGrabbingAnimation(player);
                                    return;
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    Vector3d localCenterOfMass = new Vector3d(com);
    Vector3d crosshairTarget = JOMLConversion.toJOML(player.getEyePosition().add(player.getLookAngle().scale(Math.max(ServerConfig.INSTANCE.minDistance, distance))));
    Quaterniond initialOrient = new Quaterniond(serverSubLevel.logicalPose().orientation());

    boolean hasSurf = GrabSessionHelper.containsSurfMechanicalBlocks(serverSubLevel);

    GrabSession session = new GrabSession(
            serverSubLevel, distance, localGrabPosJoml, localCenterOfMass,
            crosshairTarget, initialOrient, pipeline, hasSurf
    );

    pipeline.wakeUp(serverSubLevel);
    GrabPhysicsController.rebuildConstraint(session);
    GrabPhysicsController.setGraceTicks(player, 5);

    Services.NETWORK.sendStartGrabbingAnimation(player);
    Services.NETWORK.sendSyncGrabState(player,
            serverSubLevel.getMassTracker().getMass(),
            serverSubLevel.getUniqueId(),
            localGrabPosJoml,
            distance
    );
    ServerGrabManager.registerGrab(player, session);
    BarehandedEvents.fireOnGrab(player, serverSubLevel);
}

public static void assembleAndGrab(Player player, BlockPos pos) {
    assembleAndGrab(player, pos, true);
}

public static void assembleAndGrab(Player player, BlockPos pos, boolean unsneakOnTreeBreak) {
    Level level = player.level();
    if (level.isClientSide()) return;

    if (!ServerGrabManager.canPlayerGrab(player) || !player.getMainHandItem().isEmpty()
            || SimulatedCompatHelper.isPlayerHoldingHandle(player)) {
        Services.NETWORK.sendStopGrabbingAnimation(player);
        return;
    }

    SubLevel existingSubLevel = Sable.HELPER.getContaining(level, pos);
    if (existingSubLevel instanceof ServerSubLevel serverSubLevel) {
        if (!ServerConfig.INSTANCE.enableRipOffBlocks) {
            Services.NETWORK.sendStopGrabbingAnimation(player);
            return;
        }

        if (!RagdollCompatService.get().canGrabSubLevel(player, serverSubLevel)) {
            Services.NETWORK.sendStopGrabbingAnimation(player);
            return;
        }

        ripBlockOffAndGrab(player, serverSubLevel, pos, unsneakOnTreeBreak);
        return;
}



if (player instanceof net.minecraft.server.level.ServerPlayer sp && level instanceof ServerLevel sl) {
    if (!dev.juaanp.barehanded.compat.ProtectionCompatHelper.canModifyBlock(sp, sl, pos, false)) {
        Services.NETWORK.sendStopGrabbingAnimation(player);
        return;
    }
}

double reach = GrabPhysicsController.getGrabReach(player);
if (player.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos)) > (reach * reach)) {
Services.NETWORK.sendStopGrabbingAnimation(player);
return;
}

    double maxDist = ServerConfig.INSTANCE.barehandedAssemblyMaxDistance + ServerConfig.INSTANCE.assemblyServerDistanceTolerance;
    if (player.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos)) > (maxDist * maxDist)) {
        Services.NETWORK.sendStopGrabbingAnimation(player);
        return;
    }

    BlockState mainState = level.getBlockState(pos);
    if (AssemblyBehaviorHelper.isIgnored(level, pos, mainState)) {
        Services.NETWORK.sendStopGrabbingAnimation(player);
        return;
    }

    ServerConfig.TreeAssemblyMode treeMode = dev.juaanp.barehanded.compat.TreeModCompatHelper.getEffectiveAction(player, level, pos, mainState);
    if (treeMode == ServerConfig.TreeAssemblyMode.BLOCK) {
        Services.NETWORK.sendStopGrabbingAnimation(player);
        return;
    } else if (treeMode == ServerConfig.TreeAssemblyMode.BREAK) {
        Services.NETWORK.sendStopGrabbingAnimation(player);
        dev.juaanp.barehanded.compat.TreeModCompatHelper.breakBlockAsPlayer(player, level, pos, unsneakOnTreeBreak);
        return;
    }

    var blocks = AssemblyBehaviorHelper.getConnectedBlocks(level, pos);

    if (!BarehandedEvents.fireBeforeAssemble(player, pos, blocks)) {
        Services.NETWORK.sendStopGrabbingAnimation(player);
        return;
    }

    for (BlockPos bPos : blocks) {
        if (Sable.HELPER.getContaining(level, bPos) != null) {
            Services.NETWORK.sendStopGrabbingAnimation(player);
            return;
        }
    }

    ServerLevel serverLevel = (ServerLevel) level;
    BlockPos[] orderedArray = blocks.toArray(new BlockPos[0]);
    java.util.Arrays.sort(orderedArray, (a, b) -> {
        boolean depA = isDependentBlock(serverLevel, a, serverLevel.getBlockState(a));
        boolean depB = isDependentBlock(serverLevel, b, serverLevel.getBlockState(b));
        if (depA != depB) {
            return depA ? -1 : 1;
        }
        return Integer.compare(b.getY(), a.getY());
    });
    var orderedBlocks = java.util.Arrays.asList(orderedArray);

    BoundingBox3i bounds = BoundingBox3i.from(orderedBlocks);
    SubLevel subLevel = SubLevelAssemblyHelper.assembleBlocks(serverLevel, pos, orderedBlocks, bounds);

    if (subLevel instanceof ServerSubLevel serverSubLevel) {
        refreshAssembledSubLevelBlocks(serverSubLevel);
        BarehandedEvents.fireOnAssemble(player, serverSubLevel, orderedBlocks);

        boolean isFastLift = AssemblyBehaviorHelper.isFastLift(level, pos, mainState);

        if (!isFastLift) {
            SoundType soundType = mainState.getSoundType();
            level.playSound(null, pos, soundType.getBreakSound(), SoundSource.BLOCKS, 1.0f, 1.0f);
            level.levelEvent(2001, pos, Block.getId(mainState));
        } else {
            level.playSound(null, pos, SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.2f, 0.5f);
        }

        var assembledSet = new java.util.HashSet<>(orderedBlocks);
        for (BlockPos bPos : orderedBlocks) {
            for (net.minecraft.core.Direction dir : net.minecraft.core.Direction.values()) {
                BlockPos neighbor = bPos.relative(dir);
                if (!assembledSet.contains(neighbor)) {
                    BlockState neighborState = level.getBlockState(neighbor);

                    if (neighborState.getBlock() instanceof FallingBlock) {
                        level.scheduleTick(neighbor, neighborState.getBlock(), 15);
                    } else {
                        level.neighborChanged(neighbor, Blocks.AIR, bPos);

                        net.minecraft.world.level.material.FluidState fluid = level.getFluidState(neighbor);
                        if (!fluid.isEmpty()) {
                            level.scheduleTick(neighbor, fluid.getType(), fluid.getType().getTickDelay(level));
                        }
                    }
                }
            }
        }

        ServerSubLevelContainer container = (ServerSubLevelContainer) SubLevelContainer.getContainer(level);

        if (container != null) {
            container.physicsSystem().getPipeline().wakeUp(serverSubLevel);
        }

        BlockPos localPos = serverSubLevel.getPlot().getCenterBlock();
        forceGrab(player, serverSubLevel, localPos);
    } else {
        Services.NETWORK.sendStopGrabbingAnimation(player);
    }
}

private static void ripBlockOffAndGrab(Player player, ServerSubLevel serverSubLevel, BlockPos localPos, boolean unsneakOnTreeBreak) {
    ServerLevel subLevelLevel = (ServerLevel) serverSubLevel.getLevel();
    BlockState stateToRip = subLevelLevel.getBlockState(localPos);

    if (stateToRip.isAir() || AssemblyBehaviorHelper.isIgnored(subLevelLevel, localPos, stateToRip)) {
        Services.NETWORK.sendStopGrabbingAnimation(player);
        return;
    }

    int totalSubLevelBlocks = DisassembleHandler.getBlockCount(serverSubLevel);
    if (totalSubLevelBlocks <= 1) {
        forceGrab(player, serverSubLevel, localPos);
        return;
    }

    var localBlocksToRip = AssemblyBehaviorHelper.getConnectedBlocks(subLevelLevel, localPos);
    if (localBlocksToRip.isEmpty()) {
        Services.NETWORK.sendStopGrabbingAnimation(player);
        return;
    }

    if (localBlocksToRip.size() >= totalSubLevelBlocks) {
        forceGrab(player, serverSubLevel, localPos);
        return;
    }

    int limit = ServerConfig.INSTANCE.blockLimit;
    if (limit > 0 && localBlocksToRip.size() > limit) {
        player.displayClientMessage(
                Component.translatable("message.barehanded.grab.too_many_blocks", limit)
                        .withStyle(ChatFormatting.RED), true);
        Services.NETWORK.sendStopGrabbingAnimation(player);
        return;
    }

    for (BlockPos ripPos : localBlocksToRip) {
        BlockState ripState = subLevelLevel.getBlockState(ripPos);
        if (ripState.isAir() || AssemblyBehaviorHelper.isIgnored(subLevelLevel, ripPos, ripState)) {
            Services.NETWORK.sendStopGrabbingAnimation(player);
            return;
        }
    }

    if (!BarehandedEvents.fireBeforeAssemble(player, localPos, localBlocksToRip)) {
        Services.NETWORK.sendStopGrabbingAnimation(player);
        return;
    }

    int mainIndex = localBlocksToRip.indexOf(localPos);
    if (mainIndex == -1) mainIndex = 0;

    BlockPos mainLocalPos = localBlocksToRip.get(mainIndex);
    Vector3d localCenter = new Vector3d(mainLocalPos.getX() + 0.5, mainLocalPos.getY() + 0.5, mainLocalPos.getZ() + 0.5);
    Vector3d globalCenter = serverSubLevel.logicalPose().transformPosition(localCenter);
    BlockPos mainGlobalPos = BlockPos.containing(globalCenter.x, globalCenter.y, globalCenter.z);

    ServerLevel worldLevel = (ServerLevel) player.level();
    BlockPos stagingMainPos = findStagingOrigin(worldLevel, mainGlobalPos, localBlocksToRip, mainLocalPos);
    if (stagingMainPos == null) {
        Services.NETWORK.sendStopGrabbingAnimation(player);
        return;
    }

    int count = localBlocksToRip.size();
    BlockPos[] globalBlocksToRip = new BlockPos[count];
    for (int i = 0; i < count; i++) {
        BlockPos ripPos = localBlocksToRip.get(i);
        int offsetX = ripPos.getX() - mainLocalPos.getX();
        int offsetY = ripPos.getY() - mainLocalPos.getY();
        int offsetZ = ripPos.getZ() - mainLocalPos.getZ();
        globalBlocksToRip[i] = stagingMainPos.offset(offsetX, offsetY, offsetZ);
    }

    BlockState[] statesToRip = new BlockState[count];
    net.minecraft.nbt.CompoundTag[] blockEntities = new net.minecraft.nbt.CompoundTag[count];
    BlockState[] replacedWorldStates = new BlockState[count];
    boolean[] dependentFlags = new boolean[count];
    Integer[] removalOrder = new Integer[count];
    Integer[] placementOrder = new Integer[count];
    for (int i = 0; i < count; i++) {
        BlockPos ripPos = localBlocksToRip.get(i);
        BlockState ripState = subLevelLevel.getBlockState(ripPos);
        statesToRip[i] = ripState;
        dependentFlags[i] = isDependentBlock(subLevelLevel, ripPos, ripState);
        removalOrder[i] = i;
        placementOrder[i] = i;
        net.minecraft.world.level.block.entity.BlockEntity be = subLevelLevel.getBlockEntity(ripPos);
        if (be != null) {
            blockEntities[i] = be.saveWithFullMetadata(worldLevel.registryAccess());
        }
        replacedWorldStates[i] = worldLevel.getBlockState(globalBlocksToRip[i]);
    }

    // Remove dependent/non-full blocks first (Y-descending) before their supporting solid blocks
    java.util.Arrays.sort(removalOrder, (a, b) -> {
        if (dependentFlags[a] != dependentFlags[b]) {
            return dependentFlags[a] ? -1 : 1;
        }
        return Integer.compare(localBlocksToRip.get(b).getY(), localBlocksToRip.get(a).getY());
    });

    // Place solid full blocks first (Y-ascending) before dependent/attached blocks
    java.util.Arrays.sort(placementOrder, (a, b) -> {
        if (dependentFlags[a] != dependentFlags[b]) {
            return dependentFlags[a] ? 1 : -1;
        }
        return Integer.compare(globalBlocksToRip[a].getY(), globalBlocksToRip[b].getY());
    });

    int removeFlags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
    int placeFlags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
    for (int idx : removalOrder) {
        BlockPos ripPos = localBlocksToRip.get(idx);
        if (subLevelLevel.getBlockEntity(ripPos) != null) {
            subLevelLevel.removeBlockEntity(ripPos);
        }
        subLevelLevel.setBlock(ripPos, Blocks.AIR.defaultBlockState(), removeFlags);
    }

    for (int idx : placementOrder) {
        worldLevel.setBlock(globalBlocksToRip[idx], statesToRip[idx], placeFlags);
    }
    for (int idx : placementOrder) {
        net.minecraft.nbt.CompoundTag tag = blockEntities[idx];
        if (tag != null) {
            net.minecraft.world.level.block.entity.BlockEntity be = net.minecraft.world.level.block.entity.BlockEntity.loadStatic(
                    globalBlocksToRip[idx], statesToRip[idx], tag, worldLevel.registryAccess()
            );
            if (be != null) {
                worldLevel.setBlockEntity(be);
            }
        }
    }

    BlockPos[] orderedGlobalArray = new BlockPos[count];
    for (int i = 0; i < count; i++) {
        orderedGlobalArray[i] = globalBlocksToRip[removalOrder[i]];
    }
    var orderedGlobalBlocks = java.util.Arrays.asList(orderedGlobalArray);

    SubLevel newSubLevel = SubLevelAssemblyHelper.assembleBlocks(
            worldLevel,
            stagingMainPos,
            orderedGlobalBlocks,
            BoundingBox3i.from(orderedGlobalBlocks)
    );

    if (newSubLevel instanceof ServerSubLevel newServerSubLevel) {
        refreshAssembledSubLevelBlocks(newServerSubLevel);
        var rippedSet = new java.util.HashSet<>(localBlocksToRip);
        for (BlockPos ripPos : localBlocksToRip) {
            for (net.minecraft.core.Direction dir : net.minecraft.core.Direction.values()) {
                BlockPos neighbor = ripPos.relative(dir);
                if (!rippedSet.contains(neighbor)) {
                    subLevelLevel.neighborChanged(neighbor, Blocks.AIR, ripPos);
                }
            }
        }

        PhysicsPipeline pipeline = ((ServerSubLevelContainer) SubLevelContainer.getContainer(worldLevel)).physicsSystem().getPipeline();

        serverSubLevel.getPlot().updateBoundingBox();
        serverSubLevel.updateBoundingBox();
        serverSubLevel.updateMergedMassData(1.0f);
        pipeline.onStatsChanged(serverSubLevel);
        pipeline.wakeUp(serverSubLevel);

        worldLevel.playSound(null, player.blockPosition(), stateToRip.getSoundType().getBreakSound(), SoundSource.BLOCKS, 1.0f, 1.0f);
        BarehandedEvents.fireOnAssemble(player, newServerSubLevel, orderedGlobalBlocks);

        BlockPos newLocalPos = newServerSubLevel.getPlot().getCenterBlock();

        Vector3d newLocalCenter = new Vector3d(newLocalPos.getX() + 0.5, newLocalPos.getY() + 0.5, newLocalPos.getZ() + 0.5);

        Quaterniond originalRot = new Quaterniond(serverSubLevel.logicalPose().orientation());

        Vector3d rotPoint = newServerSubLevel.logicalPose().rotationPoint();
        Vector3d offsetFromRot = new Vector3d(newLocalCenter).sub(rotPoint);
        Vector3d rotatedOffset = new Vector3d(offsetFromRot).rotate(originalRot);
        Vector3d targetPos = new Vector3d(globalCenter).sub(rotatedOffset);

        newServerSubLevel.logicalPose().position().set(targetPos);
        newServerSubLevel.logicalPose().orientation().set(originalRot);

        pipeline.teleport(newServerSubLevel, targetPos, originalRot);

        newServerSubLevel.latestLinearVelocity.set(serverSubLevel.latestLinearVelocity);
        newServerSubLevel.latestAngularVelocity.set(serverSubLevel.latestAngularVelocity);
        pipeline.wakeUp(newServerSubLevel);

        forceGrab(player, newServerSubLevel, newLocalPos);
        return;
    }

    for (int idx : removalOrder) {
        BlockPos globalPos = globalBlocksToRip[idx];
        if (worldLevel.getBlockEntity(globalPos) != null) {
            worldLevel.removeBlockEntity(globalPos);
        }
        worldLevel.setBlock(globalPos, replacedWorldStates[idx], removeFlags);
    }
    for (int idx : placementOrder) {
        BlockPos ripPos = localBlocksToRip.get(idx);
        subLevelLevel.setBlock(ripPos, statesToRip[idx], placeFlags);
    }
    for (int idx : placementOrder) {
        BlockPos ripPos = localBlocksToRip.get(idx);
        net.minecraft.nbt.CompoundTag tag = blockEntities[idx];
        if (tag != null) {
            net.minecraft.world.level.block.entity.BlockEntity be = net.minecraft.world.level.block.entity.BlockEntity.loadStatic(
                    ripPos, statesToRip[idx], tag, subLevelLevel.registryAccess()
            );
            if (be != null) {
                subLevelLevel.setBlockEntity(be);
            }
        }
    }
    Services.NETWORK.sendStopGrabbingAnimation(player);
}

private static BlockPos findStagingOrigin(ServerLevel worldLevel, BlockPos preferredOrigin, java.util.List<BlockPos> localBlocks, BlockPos mainLocalPos) {
    if (canPlaceAllAt(worldLevel, preferredOrigin, localBlocks, mainLocalPos)) {
        return preferredOrigin;
    }
    int[] dyOrder = {0, 1, 2, 3, 4, -1, -2};
    for (int dist = 1; dist <= 4; dist++) {
        for (int dy : dyOrder) {
            if (Math.abs(dy) > dist) continue;
            for (int dx = -dist; dx <= dist; dx++) {
                for (int dz = -dist; dz <= dist; dz++) {
                    if (Math.max(Math.abs(dx), Math.max(Math.abs(dy), Math.abs(dz))) != dist) continue;
                    BlockPos candidate = preferredOrigin.offset(dx, dy, dz);
                    if (canPlaceAllAt(worldLevel, candidate, localBlocks, mainLocalPos)) {
                        return candidate;
                    }
                }
            }
        }
    }
    return null;
}

private static boolean canPlaceAllAt(ServerLevel worldLevel, BlockPos origin, java.util.List<BlockPos> localBlocks, BlockPos mainLocalPos) {
    for (BlockPos ripPos : localBlocks) {
        BlockPos globalPos = origin.offset(
                ripPos.getX() - mainLocalPos.getX(),
                ripPos.getY() - mainLocalPos.getY(),
                ripPos.getZ() - mainLocalPos.getZ()
        );
        if (!worldLevel.isInWorldBounds(globalPos)
                || !worldLevel.isLoaded(globalPos)
                || !worldLevel.getBlockState(globalPos).canBeReplaced()
                || Sable.HELPER.getContaining(worldLevel, globalPos) != null) {
            return false;
        }
    }
    return true;
}

private static boolean isDependentBlock(ServerLevel level, BlockPos pos, BlockState state) {
    if (state.isAir()) {
        return false;
    }
    if (state.getPistonPushReaction() == net.minecraft.world.level.material.PushReaction.DESTROY) {
        return true;
    }
    return !state.isCollisionShapeFullBlock(level, pos);
}

private static Vector3d computeBlockShapeCenter(Level level, BlockPos pos) {
    if (level != null) {
        BlockState state = level.getBlockState(pos);
        VoxelShape shape = state.getShape(level, pos);
        if (shape.isEmpty()) {
            shape = state.getCollisionShape(level, pos);
        }
        if (!shape.isEmpty()) {
            double sumX = 0.0;
            double sumY = 0.0;
            double sumZ = 0.0;
            double totalVolume = 0.0;
            for (AABB box : shape.toAabbs()) {
                double dx = Math.max(0.0, box.maxX - box.minX);
                double dy = Math.max(0.0, box.maxY - box.minY);
                double dz = Math.max(0.0, box.maxZ - box.minZ);
                double volume = dx * dy * dz;
                if (volume > 0.0) {
                    sumX += ((box.minX + box.maxX) * 0.5) * volume;
                    sumY += ((box.minY + box.maxY) * 0.5) * volume;
                    sumZ += ((box.minZ + box.maxZ) * 0.5) * volume;
                    totalVolume += volume;
                }
            }
            if (totalVolume > 1.0E-9) {
                return new Vector3d(
                        pos.getX() + (sumX / totalVolume),
                        pos.getY() + (sumY / totalVolume),
                        pos.getZ() + (sumZ / totalVolume)
                );
            }
            AABB bounds = shape.bounds();
            return new Vector3d(
                    pos.getX() + ((bounds.minX + bounds.maxX) * 0.5),
                    pos.getY() + ((bounds.minY + bounds.maxY) * 0.5),
                    pos.getZ() + ((bounds.minZ + bounds.maxZ) * 0.5)
            );
        }
    }
    return new Vector3d(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
}

public static void forceGrab(Player player, ServerSubLevel serverSubLevel, BlockPos localGrabBlock) {
    if (!ServerGrabManager.canPlayerGrab(player)) return;

    if (SimulatedCompatHelper.isPlayerHoldingHandle(player)) {
        Services.NETWORK.sendStopGrabbingAnimation(player);
        return;
    }

    if (!RagdollCompatService.get().canGrabSubLevel(player, serverSubLevel)) {
        Services.NETWORK.sendStopGrabbingAnimation(player);
        return;
    }

    PhysicsPipeline pipeline = ((ServerSubLevelContainer) SubLevelContainer.getContainer(player.level())).physicsSystem().getPipeline();

    org.joml.Vector3dc com = serverSubLevel.getMassTracker().getCenterOfMass();
    if (com == null || serverSubLevel.getMassTracker().getMass() <= ServerConfig.INSTANCE.minPhysicsMass) {
        Services.NETWORK.sendStopGrabbingAnimation(player);
        return;
    }

    Vector3d localCenterOfMass = new Vector3d(com);
    Vector3d localGrabPosJoml = computeBlockShapeCenter(serverSubLevel.getLevel(), localGrabBlock);

    Vector3d globalGrabBlockPos = serverSubLevel.logicalPose().transformPosition(new Vector3d(localGrabPosJoml));
    float distance = (float) player.getEyePosition().distanceTo(new Vec3(globalGrabBlockPos.x, globalGrabBlockPos.y, globalGrabBlockPos.z));

    Vector3d crosshairTarget = JOMLConversion.toJOML(player.getEyePosition().add(player.getLookAngle().scale(Math.max(ServerConfig.INSTANCE.minDistance, distance))));
    Quaterniond initialOrient = new Quaterniond(serverSubLevel.logicalPose().orientation());

    boolean hasSurf = GrabSessionHelper.containsSurfMechanicalBlocks(serverSubLevel);

    GrabSession session = new GrabSession(
            serverSubLevel, distance, localGrabPosJoml, localCenterOfMass,
            crosshairTarget, initialOrient, pipeline, hasSurf
    );

    pipeline.wakeUp(serverSubLevel);
    GrabPhysicsController.rebuildConstraint(session);
    GrabPhysicsController.setGraceTicks(player, 5);

    Services.NETWORK.sendStartGrabbingAnimation(player);
    Services.NETWORK.sendSyncGrabState(player,
            serverSubLevel.getMassTracker().getMass(),
            serverSubLevel.getUniqueId(),
            localGrabPosJoml,
            distance
    );
    ServerGrabManager.registerGrab(player, session);
    BarehandedEvents.fireOnGrab(player, serverSubLevel);
}

private record ShapeUpdate(BlockPos pos, BlockState oldState, BlockState newState) {}

public static void refreshAssembledSubLevelBlocks(ServerSubLevel subLevel) {
    if (subLevel == null || subLevel.isRemoved()) return;
    if (!(subLevel.getLevel() instanceof ServerLevel plotLevel)) return;
    LevelPlot plot = subLevel.getPlot();
    if (plot == null) return;

    List<BlockPos> plotPositions = new ArrayList<>();
    for (PlotChunkHolder chunk : plot.getLoadedChunks()) {
        BoundingBox3ic bounds = chunk.getBoundingBox();
        if (bounds == null || bounds == BoundingBox3i.EMPTY) continue;
        int minBx = chunk.getPos().getMinBlockX();
        int minBz = chunk.getPos().getMinBlockZ();
        for (int x = bounds.minX(); x <= bounds.maxX(); x++) {
            for (int y = bounds.minY(); y <= bounds.maxY(); y++) {
                for (int z = bounds.minZ(); z <= bounds.maxZ(); z++) {
                    BlockPos pos = new BlockPos(x + minBx, y, z + minBz);
                    if (!plotLevel.getBlockState(pos).isAir()) {
                        plotPositions.add(pos);
                    }
                }
            }
        }
    }

    if (plotPositions.isEmpty()) return;

    List<ShapeUpdate> shapeUpdates = null;
    for (BlockPos pos : plotPositions) {
        try {
            BlockState currentState = plotLevel.getBlockState(pos);
            if (currentState.isAir()
                    || currentState.getBlock() instanceof ObserverBlock
                    || currentState.getBlock() instanceof ScaffoldingBlock) {
                continue;
            }
            if (!currentState.canSurvive(plotLevel, pos)) continue;
            BlockState updatedState = Block.updateFromNeighbourShapes(currentState, plotLevel, pos);
            if (updatedState != currentState && !updatedState.isAir() && updatedState.is(currentState.getBlock())) {
                if (shapeUpdates == null) {
                    shapeUpdates = new ArrayList<>();
                }
                shapeUpdates.add(new ShapeUpdate(pos, currentState, updatedState));
            }
        } catch (Exception e) {
            Constants.LOG.error("Failed to refresh neighbor shapes for assembled block at {}", pos, e);
        }
    }

    if (shapeUpdates != null) {
        SableAssemblyPlatform.INSTANCE.setIgnoreOnPlace(plotLevel, true);
        try {
            for (ShapeUpdate update : shapeUpdates) {
                BlockPos pos = update.pos();
                try {
                    LevelChunk chunk = plotLevel.getChunk(
                            SectionPos.blockToSectionCoord(pos.getX()),
                            SectionPos.blockToSectionCoord(pos.getZ())
                    );
                    chunk.setBlockState(pos, update.newState(), true);
                } catch (Exception e) {
                    Constants.LOG.error("Failed to apply neighbor shape update for assembled block at {}", pos, e);
                }
            }
        } finally {
            SableAssemblyPlatform.INSTANCE.setIgnoreOnPlace(plotLevel, false);
        }

        for (ShapeUpdate update : shapeUpdates) {
            try {
                plotLevel.sendBlockUpdated(update.pos(), update.oldState(), update.newState(), Block.UPDATE_ALL);
            } catch (Exception e) {
                Constants.LOG.error("Failed to sync neighbor shape update for assembled block at {}", update.pos(), e);
            }
        }
    }

    for (BlockPos pos : plotPositions) {
        try {
            BlockState currentState = plotLevel.getBlockState(pos);
            if (currentState.isAir()) continue;
            if (currentState.isSignalSource()) {
                for (Direction dir : Direction.values()) {
                    if (currentState.getDirectSignal(plotLevel, pos, dir.getOpposite()) > 0) {
                        plotLevel.updateNeighborsAt(pos.relative(dir), currentState.getBlock());
                    }
                }
            }
            currentState = plotLevel.getBlockState(pos);
            if (currentState.isAir()) continue;
            boolean canSafelyNotify = currentState.canSurvive(plotLevel, pos)
                    || currentState.getBlock() instanceof DoorBlock
                    || currentState.getBlock() instanceof RedstoneTorchBlock
                    || currentState.getBlock() instanceof BellBlock;
            if (!canSafelyNotify) continue;

            Block sourceBlock = Blocks.AIR;
            BlockPos sourcePos = pos;
            for (Direction dir : Direction.values()) {
                BlockPos adjPos = pos.relative(dir);
                BlockState adjState = plotLevel.getBlockState(adjPos);
                if (adjState.is(currentState.getBlock())) continue;
                if (plotLevel.getSignal(adjPos, dir) > 0) {
                    sourceBlock = adjState.getBlock();
                    sourcePos = adjPos;
                    break;
                }
                if (adjState.isSignalSource() && sourceBlock == Blocks.AIR) {
                    sourceBlock = adjState.getBlock();
                    sourcePos = adjPos;
                }
            }
            plotLevel.neighborChanged(pos, sourceBlock, sourcePos);
        } catch (Exception e) {
            Constants.LOG.error("Failed to trigger post-assembly neighbor update at {}", pos, e);
        }
    }
}

}