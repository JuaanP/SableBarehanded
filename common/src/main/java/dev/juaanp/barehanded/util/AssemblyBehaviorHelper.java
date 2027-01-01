package dev.juaanp.barehanded.util;

import dev.juaanp.barehanded.Constants;
import dev.juaanp.barehanded.config.ServerConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.material.Fluids;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.LinkedList;
import java.util.List;
import java.util.Queue;
import java.util.Set;

public class AssemblyBehaviorHelper {

private static final int DEFAULT_BFS_CAP = 4096;
private static final TagKey< Block > COMMON_BARRELS = TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath("c", "barrels"));

/**
 * Returns true if the given block state should be ignored during assembly/grabbing.
 */
public static boolean isIgnored(Level level, BlockPos pos, BlockState state) {
    if (level == null || pos == null || state == null || state.isAir()) return true;

    if (state.is(Constants.Tags.GRABBABLE)) return false;

    if (dev.juaanp.barehanded.compat.TreeModCompatHelper.isLogBlock(state)) {
        if (dev.juaanp.barehanded.compat.TreeModCompatHelper.getEffectiveMode() == ServerConfig.TreeAssemblyMode.BLOCK) {
            return true;
        }
    }

    if (state.is(Constants.Tags.UNGRABBABLE)) return true;

    if (ServerConfig.INSTANCE.useWhitelistMode) {
        return true;
    }
    if (state.is(Blocks.SPAWNER)) {
        return !ServerConfig.INSTANCE.allowGrabbingSpawners;
    }
    if (state.getDestroySpeed(level, pos) < 0.0F) {
        if (!ServerConfig.INSTANCE.allowGrabbingUnbreakableBlocks) {
            return true;
        }
        if (!state.getFluidState().isEmpty() && !state.isSolidRender(level, pos)) return true;
        return false;
    }
    if (!state.getFluidState().isEmpty() && !state.isSolidRender(level, pos)) {
        return true;
    }
    return false;
}

/**
 * Returns true if the block entity is non-full-cube and qualifies for fast-lift assembly timing.
 */
public static boolean isFastLift(Level level, BlockPos pos, BlockState state) {
if (level == null || pos == null || state == null) return false;
Block blk = state.getBlock();
if (blk instanceof net.minecraft.world.level.block.BeehiveBlock
|| blk instanceof BarrelBlock
|| state.is(COMMON_BARRELS)
|| blk instanceof net.minecraft.world.level.block.ShulkerBoxBlock
|| blk instanceof net.minecraft.world.level.block.JukeboxBlock
|| blk instanceof net.minecraft.world.level.block.FlowerPotBlock
|| blk instanceof net.minecraft.world.level.block.LanternBlock
|| blk instanceof net.minecraft.world.level.block.CakeBlock
|| blk instanceof net.minecraft.world.level.block.PumpkinBlock
|| blk instanceof net.minecraft.world.level.block.CarvedPumpkinBlock
|| blk == net.minecraft.world.level.block.Blocks.MELON
|| blk instanceof net.minecraft.world.level.block.TntBlock
|| blk instanceof net.minecraft.world.level.block.HayBlock
|| blk instanceof net.minecraft.world.level.block.ComposterBlock
|| blk instanceof net.minecraft.world.level.block.NoteBlock
|| blk instanceof net.minecraft.world.level.block.SlimeBlock
|| blk instanceof net.minecraft.world.level.block.HoneyBlock) {
return true;
}
if (!state.hasBlockEntity()) return false;
return !state.isCollisionShapeFullBlock(level, pos);
}

/**
 * Collects the multiblock group and any adjacent dependent blocks that would break if detached.
 */
public static List<BlockPos> getConnectedBlocks(Level level, BlockPos pos) {
    if (level == null || pos == null) return new ArrayList<>();
    BlockState baseState = level.getBlockState(pos);
    List<BlockPos> blocks = getMultiblockGroup(level, pos, baseState);

    int configLimit = ServerConfig.INSTANCE.blockLimit;
    int maxLimit = configLimit > 0 ? configLimit : DEFAULT_BFS_CAP;

    Set<BlockPos> assembly = new java.util.LinkedHashSet<>(blocks);
    Queue<BlockPos> queue = new LinkedList<>(blocks);

    LevelReader simulatedLevel = (LevelReader) Proxy.newProxyInstance(
            LevelReader.class.getClassLoader(),
            new Class<?>[]{LevelReader.class},
            (proxy, method, args) -> {
                if (args != null && args.length == 1 && args[0] instanceof BlockPos p) {
                    if (assembly.contains(p)) {
                        Class<?> returnType = method.getReturnType();
                        if (returnType == BlockState.class) {
                            return Blocks.AIR.defaultBlockState();
                        } else if (returnType == net.minecraft.world.level.material.FluidState.class) {
                            return Fluids.EMPTY.defaultFluidState();
                        } else if (returnType == net.minecraft.world.level.block.entity.BlockEntity.class) {
                            return null;
                        } else if (returnType == boolean.class && "isEmptyBlock".equals(method.getName())) {
                            return true;
                        }
                    }
                }
                try {
                    return method.invoke(level, args);
                } catch (InvocationTargetException e) {
                    throw e.getCause();
                }
            }
    );

    while (!queue.isEmpty() && assembly.size() < maxLimit) {
        BlockPos current = queue.poll();
        for (net.minecraft.core.Direction dir : net.minecraft.core.Direction.values()) {
            if (assembly.size() >= maxLimit) break;

            BlockPos adj = current.relative(dir);
            if (assembly.contains(adj)) continue;

            BlockState adjState = level.getBlockState(adj);

            if (isIgnored(level, adj, adjState)) continue;

            if (adjState.getBlock() instanceof net.minecraft.world.level.block.FallingBlock) continue;

            if (!adjState.canSurvive(simulatedLevel, adj)) {
                List<BlockPos> adjGroup = getMultiblockGroup(level, adj, adjState);
                List<BlockPos> toAdd = new ArrayList<>(adjGroup.size());
                boolean groupValid = true;
                for (BlockPos member : adjGroup) {
                    if (assembly.contains(member)) continue;
                    BlockState memberState = member.equals(adj) ? adjState : level.getBlockState(member);
                    if (isIgnored(level, member, memberState)) {
                        groupValid = false;
                        break;
                    }
                    toAdd.add(member);
                }
                if (!groupValid) continue;
                if (assembly.size() + toAdd.size() > maxLimit) {
                    continue;
                }
                for (BlockPos member : toAdd) {
                    assembly.add(member);
                    queue.add(member);
                }
            }
        }
    }

    return new ArrayList<>(assembly);
}

private static List<BlockPos> getMultiblockGroup(Level level, BlockPos pos, BlockState baseState) {
    List<BlockPos> group = new ArrayList<>(2);
    group.add(pos);

    if (baseState.getBlock() instanceof ChestBlock && baseState.hasProperty(ChestBlock.TYPE)) {
        var type = baseState.getValue(ChestBlock.TYPE);
        if (type != ChestType.SINGLE) {
            BlockPos other = pos.relative(ChestBlock.getConnectedDirection(baseState));
            if (level.getBlockState(other).is(baseState.getBlock())) {
                group.add(other);
            }
        }
    } else {
        addMultiblockPartners(level, pos, baseState, group);
    }

    return group;
}

/**
 * Collects all block positions that belong to a newly physics-placed block (e.g., doors, beds, tall plants).
 * Double chests are detached back into single chests so placing next to a world chest does not steal it.
 */
public static List<BlockPos> getPlacedMultiblockBlocks(Level level, BlockPos pos) {
    List<BlockPos> blocks = new ArrayList<>();
    if (level == null || pos == null) return blocks;
    BlockState baseState = level.getBlockState(pos);
    if (baseState.isAir()) return blocks;

    blocks.add(pos);

    if (baseState.getBlock() instanceof ChestBlock && baseState.hasProperty(ChestBlock.TYPE)) {
        ChestType type = baseState.getValue(ChestBlock.TYPE);
        if (type != ChestType.SINGLE) {
            BlockPos neighborPos = pos.relative(ChestBlock.getConnectedDirection(baseState));
            BlockState neighborState = level.getBlockState(neighborPos);
            if (neighborState.is(baseState.getBlock()) && neighborState.hasProperty(ChestBlock.TYPE)
                    && neighborState.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
                level.setBlock(neighborPos, neighborState.setValue(ChestBlock.TYPE, ChestType.SINGLE), 2);
            }
            level.setBlock(pos, baseState.setValue(ChestBlock.TYPE, ChestType.SINGLE), 2);
        }
        return blocks;
    }

    addMultiblockPartners(level, pos, baseState, blocks);
    return blocks;
}

private static void addMultiblockPartners(Level level, BlockPos pos, BlockState baseState, List<BlockPos> blocks) {
    Block baseBlock = baseState.getBlock();
    if (baseState.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) {
        DoubleBlockHalf half = baseState.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF);
        BlockPos other = half == DoubleBlockHalf.LOWER ? pos.above() : pos.below();
        if (level.getBlockState(other).is(baseBlock)) {
            blocks.add(other);
        }
    } else if (baseBlock instanceof BedBlock && baseState.hasProperty(BedBlock.PART) && baseState.hasProperty(BedBlock.FACING)) {
        BedPart part = baseState.getValue(BedBlock.PART);
        var facing = baseState.getValue(BedBlock.FACING);
        BlockPos other = part == BedPart.HEAD ? pos.relative(facing.getOpposite()) : pos.relative(facing);
        if (level.getBlockState(other).is(baseBlock)) {
            blocks.add(other);
        }
    }
}

/**
 * Calculates the number of ticks required for the player to detach/assemble the given blocks.
 */
public static int calculateAssemblyTicks(Player player, Level level, List<BlockPos> blocks) {
    if (player == null || level == null || blocks == null || blocks.isEmpty()) return 1;

    boolean isCreativeSuper = player.isCreative() && ServerConfig.INSTANCE.creativeSuperStrength;
    if (isCreativeSuper) return 1;

    long totalTicks = 0;
    for (BlockPos pos : blocks) {
        if (pos == null) continue;
        BlockState state = level.getBlockState(pos);
        if (isFastLift(level, pos, state)) {
            totalTicks += Math.max(1, ServerConfig.INSTANCE.fastLiftAssemblyTicks);
        } else {
            float progressPerTick = state.getDestroyProgress(player, level, pos);

            if (dev.juaanp.barehanded.compat.TreeModCompatHelper.isLogBlock(state)) {
                float standardLogProgress = getStandardLogDestroyProgress(player, level, pos, state);
                if (progressPerTick > standardLogProgress || progressPerTick >= 0.1F) {
                    progressPerTick = standardLogProgress;
                }
            }

            if (progressPerTick > 0.0F && Float.isInfinite(progressPerTick)) continue;
            if (!Float.isFinite(progressPerTick) || progressPerTick <= 0.0F) {
                if ((ServerConfig.INSTANCE.allowGrabbingUnbreakableBlocks || state.is(Constants.Tags.GRABBABLE))
                        && !isIgnored(level, pos, state)) {
                    totalTicks += Math.max(ServerConfig.INSTANCE.fastLiftAssemblyTicks, 60);
                } else {
                    return Integer.MAX_VALUE;
                }
            } else {
                int vanillaTicks = (int) Math.ceil(1.0F / progressPerTick);
                totalTicks += vanillaTicks;
            }
        }
    }

double rawStrength = EncumbranceHelper.getStrengthMultiplier(player);
double strengthMulti = Double.isFinite(rawStrength) ? Math.max(0.01, rawStrength) : 1.0;
double rawSpeed = ServerConfig.INSTANCE.barehandedAssemblySpeedMultiplier;
double speedMulti = Double.isFinite(rawSpeed) ? Math.max(0.01, rawSpeed) : 1.0;
net.minecraft.world.effect.MobEffectInstance haste = player.getEffect(net.minecraft.world.effect.MobEffects.DIG_SPEED);
if (haste != null) {
speedMulti *= 1.0 + ((Math.max(0, haste.getAmplifier()) + 1) * 0.20);
}
net.minecraft.world.effect.MobEffectInstance fatigue = player.getEffect(net.minecraft.world.effect.MobEffects.DIG_SLOWDOWN);
if (fatigue != null) {
speedMulti *= Math.max(0.25, 1.0 - ((Math.max(0, fatigue.getAmplifier()) + 1) * 0.20));
}
double assemblyStrengthMulti = strengthMulti > 1.0
        ? (1.0 + Math.sqrt(strengthMulti - 1.0))
        : strengthMulti;
double scaled = (totalTicks / assemblyStrengthMulti) / speedMulti;
    int result = (!Double.isFinite(scaled) || scaled >= Integer.MAX_VALUE) ? Integer.MAX_VALUE : (int) Math.max(1L, Math.round(scaled));

    if (blocks.size() == 1 && dev.juaanp.barehanded.compat.TreeModCompatHelper.isLogBlock(level.getBlockState(blocks.get(0)))) {
        return Math.max(result, 20);
    }

    return result;
}

private static float getStandardLogDestroyProgress(Player player, Level level, BlockPos pos, BlockState state) {
    float hardness = 2.0F;
    boolean canHarvest = player.hasCorrectToolForDrops(state) || state.is(net.minecraft.tags.BlockTags.LOGS);
    float speed = player.getDestroySpeed(state);
    if (!Float.isFinite(speed) || speed <= 0.0F) speed = 1.0F;
    int i = canHarvest ? 30 : 100;
    return speed / hardness / (float) i;
}

}