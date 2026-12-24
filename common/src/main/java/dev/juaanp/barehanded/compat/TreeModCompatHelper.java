package dev.juaanp.barehanded.compat;

import dev.juaanp.barehanded.Constants;
import dev.juaanp.barehanded.config.ServerConfig;
import dev.juaanp.barehanded.platform.Services;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Queue;
import java.util.Set;
import java.util.regex.Pattern;

public class TreeModCompatHelper {


private static final List<String> TREE_MOD_IDS = List.of(
        "dynamictrees",
        "treephysics",
        "fallingtree",
        "fallingtrees",
        "falling_trees",
        "treechop",
        "ht_tree_plant",
        "ht_treeplant",
        "tree_harvester",
        "treeharvester",
        "lumberjack",
        "timber",
        "timbermod",
        "capitate",
        "treecapitator",
        "tree_capitator",
        "treefeller",
        "tree_feller",
        "chopping",
        "cutthrough"
);
private static final Set<String> TREE_MOD_ID_SET = Set.copyOf(TREE_MOD_IDS);
private static final Pattern PATH_SPLIT_PATTERN = Pattern.compile("[_/.-]");

private static final TagKey<Block> C_LOGS = TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath("c", "logs"));
private static final TagKey<Block> C_STRIPPED_LOGS = TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath("c", "stripped_logs"));
private static final TagKey<Block> NEOFORGE_LOGS = TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath("neoforge", "logs"));
private static final TagKey<Block> FORGE_LOGS = TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath("forge", "logs"));
private static final Set<String> LOG_PATH_TOKENS = Set.of("log", "logs", "stem", "stems", "branch", "trunk", "chopped");
private static final int MAX_TREE_CHECK_LOGS = 32;

private static volatile Boolean anyTreeModDetected = null;

    public static boolean isAnyTreeModLoaded() {
        if (anyTreeModDetected == null) {
            boolean found = false;
            for (String modId : TREE_MOD_IDS) {
                if (Services.PLATFORM.isModLoaded(modId)) {
                    found = true;
                    Constants.LOG.info("[Barehanded] Tree mod detected: {}", modId);
                    break;
                }
            }
            anyTreeModDetected = found;
        }
        return anyTreeModDetected;
    }

    public static boolean isLogBlock(BlockState state) {
        if (state == null || state.isAir()) return false;

        if (state.is(C_STRIPPED_LOGS)) {
            return false;
        }

ResourceLocation id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
if (id != null && id.getPath().toLowerCase(Locale.ROOT).contains("stripped")) {
return false;
}


    if (state.is(BlockTags.LOGS) || state.is(Constants.Tags.TREE_LOGS)
            || state.is(C_LOGS) || state.is(NEOFORGE_LOGS) || state.is(FORGE_LOGS)) {
        return true;
    }

    if (id != null) {
        String path = id.getPath().toLowerCase(Locale.ROOT);
        for (String token : PATH_SPLIT_PATTERN.split(path)) {
            if (LOG_PATH_TOKENS.contains(token)) {
                return true;
            }
        }
        String namespace = id.getNamespace().toLowerCase(Locale.ROOT);
        if (TREE_MOD_ID_SET.contains(namespace)) {
            return true;
        }
    }

    return false;
}

public static boolean isPartOfNaturalTree(Level level, BlockPos startPos) {
    if (level == null || startPos == null || !level.isLoaded(startPos)) {
        return false;
    }

    BlockState startState = level.getBlockState(startPos);
    ResourceLocation id = BuiltInRegistries.BLOCK.getKey(startState.getBlock());
    if (id != null && TREE_MOD_ID_SET.contains(id.getNamespace().toLowerCase(Locale.ROOT))) {
        return true;
    }

    Set<BlockPos> visited = new HashSet<>();
    Queue<BlockPos> queue = new ArrayDeque<>();
    BlockPos startImmutable = startPos.immutable();
    visited.add(startImmutable);
    queue.add(startImmutable);

    BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
    while (!queue.isEmpty()) {
        BlockPos current = queue.poll();
        int cx = current.getX();
        int cy = current.getY();
        int cz = current.getZ();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dy == 0 && dz == 0) continue;
                    cursor.set(cx + dx, cy + dy, cz + dz);
                    if (visited.contains(cursor) || !level.isLoaded(cursor)) continue;
                    BlockState neighborState = level.getBlockState(cursor);
                    if (neighborState.is(BlockTags.LEAVES)) {
                        if (!neighborState.hasProperty(LeavesBlock.PERSISTENT) || !neighborState.getValue(LeavesBlock.PERSISTENT)) {
                            return true;
                        }
                    } else if (dy >= 0 && visited.size() < MAX_TREE_CHECK_LOGS && isLogBlock(neighborState)) {
                        BlockPos nextPos = cursor.immutable();
                        visited.add(nextPos);
                        queue.add(nextPos);
                    }
                }
            }
        }
    }

    return false;
}

public static ServerConfig.TreeAssemblyMode getEffectiveAction(Player player, Level level, BlockPos pos, BlockState state) {
    if (level == null || pos == null || !isLogBlock(state)) {
        return ServerConfig.TreeAssemblyMode.NONE;
    }
    ServerConfig.TreeAssemblyMode mode = ServerConfig.INSTANCE.treeAssemblyMode;
    if (mode == null) {
        mode = ServerConfig.TreeAssemblyMode.AUTO;
    }
    if (mode == ServerConfig.TreeAssemblyMode.NONE || mode == ServerConfig.TreeAssemblyMode.BLOCK) {
        return mode;
    }
    if (mode == ServerConfig.TreeAssemblyMode.BREAK) {
        return (player != null && player.isCreative())
                ? ServerConfig.TreeAssemblyMode.NONE
                : ServerConfig.TreeAssemblyMode.BREAK;
    }
    if (isAnyTreeModLoaded() && (player == null || !player.isCreative()) && isPartOfNaturalTree(level, pos)) {
        return ServerConfig.TreeAssemblyMode.BREAK;
    }
    return ServerConfig.TreeAssemblyMode.NONE;
}

public static ServerConfig.TreeAssemblyMode getEffectiveMode() {
    ServerConfig.TreeAssemblyMode mode = ServerConfig.INSTANCE.treeAssemblyMode;
    if (mode == null) {
        mode = ServerConfig.TreeAssemblyMode.AUTO;
    }
    if (mode == ServerConfig.TreeAssemblyMode.AUTO) {
        return isAnyTreeModLoaded() ? ServerConfig.TreeAssemblyMode.BREAK : ServerConfig.TreeAssemblyMode.NONE;
    }
    return mode;
}

public static void breakBlockAsPlayer(Player player, Level level, BlockPos pos, boolean unsneakOnTreeBreak) {
    if (level == null || pos == null) return;
    if (player instanceof ServerPlayer serverPlayer && level instanceof ServerLevel serverLevel) {

            boolean wasShiftDown = serverPlayer.isShiftKeyDown();
            Pose originalPose = serverPlayer.getPose();
            try {
                if (unsneakOnTreeBreak) {
                    serverPlayer.setShiftKeyDown(false);
                    serverPlayer.setPose(Pose.STANDING);
                }
                Services.PLATFORM.fireBlockBreakEvent(serverPlayer, serverLevel, pos);
            } finally {
                if (unsneakOnTreeBreak) {
                    serverPlayer.setPose(originalPose);
                    serverPlayer.setShiftKeyDown(wasShiftDown);
                }
            }
        } else if (level instanceof ServerLevel serverLevel) {
            serverLevel.destroyBlock(pos, true, player);
        }
    }
}
