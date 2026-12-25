package dev.juaanp.barehanded.physics.impact;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

import java.util.List;

/**
 * Result of detecting a high-speed impact between a held sub-level and a world block.
 *
 * @param face          the sub-level face oriented toward the collision
 * @param worldBlock    the solid world block position that was struck
 * @param score         non-negative alignment and proximity score (defaults to {@code 0.0} if non-finite)
 * @param blocksToBreak replaceable world blocks cleared along the impact path (never {@code null})
 */
public record ImpactResult(
        Direction face,
        BlockPos worldBlock,
        double score,
        List<BlockPos> blocksToBreak
) {
    public ImpactResult {
        if (!Double.isFinite(score)) {
            score = 0.0;
        }
        blocksToBreak = blocksToBreak == null ? List.of() : List.copyOf(blocksToBreak);
    }
}
