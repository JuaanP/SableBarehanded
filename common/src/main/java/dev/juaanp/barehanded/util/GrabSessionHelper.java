package dev.juaanp.barehanded.util;

import dev.juaanp.barehanded.Constants;
import dev.juaanp.barehanded.config.ServerConfig;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashSet;
import java.util.Set;

public class GrabSessionHelper {

private static volatile Set<ResourceLocation> dangerousBlockCache = null;

public static void clearCache() {
    dangerousBlockCache = null;
}

private static Set<ResourceLocation> getSurfBlocks() {
    Set<ResourceLocation> cache = dangerousBlockCache;
    if (cache == null) {
        cache = new HashSet<>();
        String[] configured = ServerConfig.INSTANCE.surfMechanicalBlocks;
        if (configured != null) {
            for (String blockName : configured) {
                try {
                    if (blockName != null && !blockName.isEmpty()) {
                        ResourceLocation loc = ResourceLocation.parse(blockName);
                        cache.add(loc);
                    }
} catch (Exception e) {
Constants.LOG.warn("[Barehanded] Invalid ResourceLocation in surfMechanicalBlocks: '{}'", blockName, e);
}
}
}
cache = Set.copyOf(cache);
dangerousBlockCache = cache;
    }
    return cache;
}

public static boolean containsSurfMechanicalBlocks(ServerSubLevel subLevel) {
    Set<ResourceLocation> dangerousBlocks = getSurfBlocks();
    if (dangerousBlocks.isEmpty()) return false;

    ServerLevel level = (ServerLevel) subLevel.getLevel();
    if (level == null) return false;

    BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    for (PlotChunkHolder chunk : subLevel.getPlot().getLoadedChunks()) {
        if (chunk == null || chunk.getBoundingBox() == null) continue;

        var bounds = chunk.getBoundingBox();
        int minX = bounds.minX() + chunk.getPos().getMinBlockX();
        int maxX = bounds.maxX() + chunk.getPos().getMinBlockX();
        int minZ = bounds.minZ() + chunk.getPos().getMinBlockZ();
        int maxZ = bounds.maxZ() + chunk.getPos().getMinBlockZ();

        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                for (int y = bounds.minY(); y <= bounds.maxY(); y++) {
                    pos.set(x, y, z);
                    BlockState state = level.getBlockState(pos);
                    if (state.isAir()) continue;

ResourceLocation blockId = BuiltInRegistries.BLOCK.getKey(state.getBlock());

                    if (dangerousBlocks.contains(blockId)) {
                        return true;
                    }
                }
            }
        }
    }

    return false;
}

}