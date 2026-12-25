package dev.juaanp.barehanded.util;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Helper for determining whether fragile/soft world blocks may be replaced or broken
 * during disassembly or impact placement.
 */
public final class BlockReplacementHelper {
    private BlockReplacementHelper() {}

    /**
     * Returns true if the given block state is soft, small, and safe to replace/break.
     * @param state the block state to inspect
     * @param level the server level
     * @param pos the block position
     * @return true if replaceable, false if null, air, solid, unbreakable, or too large/hard
     */
    public static boolean isReplaceable(BlockState state, ServerLevel level, BlockPos pos) {
        if (state == null || level == null || pos == null || state.isAir()) return false;

        VoxelShape shape = state.getCollisionShape(level, pos);
        if (!shape.isEmpty()) {
            AABB bounds = shape.bounds();
            double volume = (bounds.maxX - bounds.minX) * (bounds.maxY - bounds.minY) * (bounds.maxZ - bounds.minZ);
            if (!Double.isFinite(volume) || volume > 0.05) return false;
        }

        if (state.getLightBlock(level, pos) > 1) return false;
        float destroyTime = state.getBlock().defaultDestroyTime();
        if (!Float.isFinite(destroyTime) || destroyTime < 0.0f || destroyTime > 0.5f) return false;

        PushReaction pushReaction = state.getPistonPushReaction();
        if (pushReaction == PushReaction.DESTROY) return true;
        if (state.canBeReplaced()) return true;

        return false;
    }

    /**
     * Destroys the block at the given position (dropping items) if it is deemed replaceable.
     * @param level the server level
     * @param pos the block position
     * @return true if the block was broken, false otherwise
     */
    public static boolean breakIfReplaceable(ServerLevel level, BlockPos pos) {
        if (level == null || pos == null) return false;
        BlockState state = level.getBlockState(pos);
        if (isReplaceable(state, level, pos)) {
            level.destroyBlock(pos, true);
            return true;
        }
        return false;
    }
}
