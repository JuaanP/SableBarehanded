package dev.juaanp.barehanded.compat;

import dev.juaanp.barehanded.Constants;
import dev.juaanp.barehanded.config.ServerConfig;
import dev.leo.sableplayerragdoll.api.RagdollAPI;
import dev.leo.sableplayerragdoll.api.RagdollSession;
import dev.leo.sableplayerragdoll.mob.MobRagdollAssembly;
import dev.leo.sableplayerragdoll.mob.MobRagdollSavedData;
import dev.leo.sableplayerragdoll.mob.block.entity.MobRagdollPartBlockEntity;
import dev.leo.sableplayerragdoll.physics.RagdollSessionManager;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.ModList;

import java.util.Map;
import java.util.UUID;

public final class NeoForgeRagdollCompat implements IRagdollCompat {
    private static final String RAGDOLL_MOD_ID = "sable_player_ragdoll";
    private static final String PLAYER_ID_NBT_KEY = "playerId";
    private final boolean loaded;

    public NeoForgeRagdollCompat() {
        this.loaded = ModList.get().isLoaded(RAGDOLL_MOD_ID);
        if (loaded) {
            Constants.LOG.info("[Barehanded] Sable Player Ragdolls detected - compatibility enabled");
        }
    }

    @Override
    public boolean isLoaded() {
        return loaded;
    }

    @Override
    public boolean isPlayerRagdollSubLevel(ServerSubLevel subLevel) {
        if (!loaded || subLevel == null || subLevel.isRemoved()) return false;
        try {
            return RagdollAPI.isRagdollSubLevel(subLevel);
        } catch (Throwable t) {
            return false;
        }
    }

    @Override
    public boolean isMobRagdollSubLevel(ServerSubLevel subLevel) {
        if (!loaded || subLevel == null || subLevel.isRemoved()) return false;
        try {
            return MobRagdollAssembly.isRagdollPart(subLevel.getUniqueId());
        } catch (Throwable t) {
            return false;
        }
    }

    public boolean canGrabMobRagdoll(ServerSubLevel subLevel) {
        if (!loaded || subLevel == null || subLevel.isRemoved()) return false;

        try {
            if (!MobRagdollAssembly.isRagdollPart(subLevel.getUniqueId())) {
                return false;
            }

            LivingEntity mob = findMobRagdollEntity(subLevel);
            if (mob == null) return false;

            double mobSize = getMobSize(mob);
            if (mobSize > ServerConfig.INSTANCE.sableRagdollsCompatMobRagdollMaxSize) {
                return false;
            }

            return true;
        } catch (Throwable t) {
            Constants.LOG.warn("[Barehanded] Failed to check mob ragdoll grabability", t);
            return false;
        }
    }

private LivingEntity findMobRagdollEntity(ServerSubLevel subLevel) {
if (subLevel == null || !(subLevel.getLevel() instanceof ServerLevel level)) {
return null;
}
return findMobRagdollEntity(level, subLevel);
}


private LivingEntity findMobRagdollEntity(ServerLevel level, ServerSubLevel subLevel) {
    if (level == null || subLevel == null) return null;
    try {
        UUID ownerId = findMobRagdollOwnerId(level, subLevel);
        if (ownerId == null) return null;
        Entity entity = level.getEntity(ownerId);
        if (entity instanceof LivingEntity living && RagdollAPI.isMobRagdolled(living)) {
            return living;
        }
    } catch (Throwable t) {
        Constants.LOG.warn("[Barehanded] Failed to find mob ragdoll entity", t);
    }
    return null;
}

private UUID findMobRagdollOwnerId(ServerLevel level, ServerSubLevel subLevel) {
    UUID subLevelId = subLevel.getUniqueId();
    try {
        MobRagdollSavedData savedData = MobRagdollSavedData.get(level);
        if (savedData != null) {
            for (Map.Entry<UUID, MobRagdollSavedData.Entry> entry : savedData.entries().entrySet()) {
                MobRagdollSavedData.Entry data = entry.getValue();
                if (data != null && data.partIds() != null && data.partIds().containsValue(subLevelId)) {
                    return entry.getKey();
                }
            }
        }
    } catch (Throwable t) {
        Constants.LOG.warn("[Barehanded] Failed to query MobRagdollSavedData for sublevel {}", subLevelId, t);
    }

    if (subLevel.getPlot() != null) {
        try {
            BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
            for (PlotChunkHolder chunk : subLevel.getPlot().getLoadedChunks()) {
                BoundingBox3ic bounds = chunk.getBoundingBox();
                if (bounds == null || bounds == BoundingBox3i.EMPTY) continue;
                int baseX = chunk.getPos().getMinBlockX();
                int baseZ = chunk.getPos().getMinBlockZ();
                for (int x = bounds.minX(); x <= bounds.maxX(); x++) {
                    for (int y = bounds.minY(); y <= bounds.maxY(); y++) {
                        for (int z = bounds.minZ(); z <= bounds.maxZ(); z++) {
                            cursor.set(x + baseX, y, z + baseZ);
                            BlockEntity blockEntity = level.getBlockEntity(cursor);
                            if (blockEntity instanceof MobRagdollPartBlockEntity partBe && partBe.sourceEntityId() != null) {
                                return partBe.sourceEntityId();
                            }
                        }
                    }
                }
            }
        } catch (Throwable t) {
            Constants.LOG.warn("[Barehanded] Failed to inspect mob ragdoll part block entities", t);
        }
    }
    return null;
}

private double getMobSize(LivingEntity mob) {
    double width = mob.getBbWidth();
    double height = mob.getBbHeight();
    return Math.max(width, height);
}

@Override
public boolean containsRagdollBlocks(ServerSubLevel subLevel) {
    if (!loaded || subLevel == null || subLevel.isRemoved()) return false;
    if (subLevel.getPlot() == null) return false;
    if (!(subLevel.getLevel() instanceof ServerLevel level)) return false;

    try {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (PlotChunkHolder chunk : subLevel.getPlot().getLoadedChunks()) {
            BoundingBox3ic bounds = chunk.getBoundingBox();
            if (bounds == null || bounds == BoundingBox3i.EMPTY) continue;
            int baseX = chunk.getPos().getMinBlockX();
            int baseZ = chunk.getPos().getMinBlockZ();
            for (int x = bounds.minX(); x <= bounds.maxX(); x++) {
                for (int y = bounds.minY(); y <= bounds.maxY(); y++) {
                    for (int z = bounds.minZ(); z <= bounds.maxZ(); z++) {
                        pos.set(x + baseX, y, z + baseZ);
                        BlockState state = level.getBlockState(pos);
                        if (!state.isAir()) {
                            ResourceLocation blockId = state.getBlock()
                                    .builtInRegistryHolder().key().location();
                            if (RAGDOLL_MOD_ID.equals(blockId.getNamespace())) {
                                return true;
                            }
                        }
                    }
                }
            }
        }
    } catch (Throwable t) {
        Constants.LOG.warn("[Barehanded] Failed to check ragdoll blocks in sublevel", t);
    }
    return false;
}


    @Override
    public boolean isAnyRagdollSubLevel(ServerSubLevel subLevel) {
        if (isPlayerRagdollSubLevel(subLevel)) return true;
        if (isMobRagdollSubLevel(subLevel)) return true;
        return containsRagdollBlocks(subLevel);
    }

    @Override
    public boolean releaseRagdoll(ServerLevel level, ServerSubLevel subLevel) {
        if (!loaded || subLevel == null || level == null) return false;
        try {
            if (isPlayerRagdollSubLevel(subLevel)) {
                return releasePlayerRagdoll(level, subLevel);
            } else if (isMobRagdollSubLevel(subLevel)) {
                return releaseMobRagdoll(level, subLevel);
            }
        } catch (Throwable t) {
            Constants.LOG.error("[Barehanded] Failed to release ragdoll", t);
        }
        return false;
    }

private boolean releasePlayerRagdoll(ServerLevel level, ServerSubLevel subLevel) {
UUID playerId = extractPlayerIdFromSubLevel(subLevel);
if (playerId != null) {
ServerPlayer player = level.getServer().getPlayerList().getPlayer(playerId);
if (player != null) {
RagdollSession session = RagdollAPI.activeSession(player);
if (session != null) {
session.release();
return true;
}
}
}


    UUID torsoId = RagdollAPI.torsoSubLevelId(subLevel.getUniqueId());
    if (torsoId != null) {
        for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
            if (!RagdollAPI.isRagdolled(player)) continue;
            ServerSubLevel activeTorso = RagdollSessionManager.activeRagdollForPlayer(level, player.getUUID());
            if (activeTorso != null && torsoId.equals(activeTorso.getUniqueId())) {
                RagdollSession session = RagdollAPI.activeSession(player);
                if (session != null) {
                    session.release();
                    return true;
                }
            }
        }
    }
    return false;
}

private UUID extractPlayerIdFromSubLevel(ServerSubLevel subLevel) {
    try {
        CompoundTag tag = subLevel.getUserDataTag();
        if (tag != null && tag.hasUUID(PLAYER_ID_NBT_KEY)) {
            return tag.getUUID(PLAYER_ID_NBT_KEY);
        }
    } catch (Throwable t) {
        Constants.LOG.warn("[Barehanded] Failed to read playerId from subLevel NBT", t);
    }
    return null;
}

private boolean releaseMobRagdoll(ServerLevel level, ServerSubLevel subLevel) {
    LivingEntity owner = findMobRagdollEntity(level, subLevel);
    if (owner != null) {
        RagdollAPI.releaseMob(owner);
        return true;
    }
    return false;
}

@Override
public boolean isPlayerRidingOwnRagdoll(Player player, ServerSubLevel targetSubLevel) {
    if (!loaded || player == null || targetSubLevel == null) return false;
    try {
        Entity vehicle = player.getVehicle();
        if (vehicle != null && vehicle.getClass().getName().contains("RagdollSeatEntity")) {
            return true;
        }

        if (isPlayerRagdollSubLevel(targetSubLevel)) {
            UUID ownerId = extractPlayerIdFromSubLevel(targetSubLevel);
            if (player.getUUID().equals(ownerId)) {
                return true;
            }
            if (player instanceof ServerPlayer serverPlayer && RagdollAPI.isRagdolled(serverPlayer)) {
                UUID targetTorsoId = RagdollAPI.torsoSubLevelId(targetSubLevel.getUniqueId());
                if (targetTorsoId != null && targetSubLevel.getLevel() instanceof ServerLevel level) {
                    ServerSubLevel activeTorso = RagdollSessionManager.activeRagdollForPlayer(level, serverPlayer.getUUID());
                    if (activeTorso != null && targetTorsoId.equals(activeTorso.getUniqueId())) {
                        return true;
                    }
                }
            }
        }

        dev.ryanhcode.sable.sublevel.SubLevel trackingSubLevel =
                dev.ryanhcode.sable.Sable.HELPER.getTrackingSubLevel(player);
        if (trackingSubLevel instanceof ServerSubLevel serverTracking) {
            boolean trackingIsRagdoll = isPlayerRagdollSubLevel(serverTracking) || isMobRagdollSubLevel(serverTracking);
            if (trackingIsRagdoll && (isPlayerRagdollSubLevel(targetSubLevel) || isMobRagdollSubLevel(targetSubLevel))) {
                return true;
            }
        }
    } catch (Throwable t) {
        Constants.LOG.warn("[Barehanded] Failed to check if player is riding own ragdoll", t);
    }
    return false;
}


    @Override
    public boolean isLocalPlayerRidingRagdoll(Player player) {
        if (!loaded || player == null) return false;
        Entity vehicle = player.getVehicle();
        if (vehicle == null) return false;
        String className = vehicle.getClass().getName();
        return className.contains("RagdollSeatEntity") ||
                className.contains("sableplayerragdoll");
    }

    @Override
    public boolean canGrabSubLevel(Player player, ServerSubLevel subLevel) {
        if (!loaded || subLevel == null || subLevel.isRemoved()) return true;

        try {
            if (isPlayerRidingOwnRagdoll(player, subLevel)) {
                return false;
            }

            if (isPlayerRagdollSubLevel(subLevel)) {
                return ServerConfig.INSTANCE.sableRagdollsCompatAllowGrabbingPlayerRagdolls;
            }

            if (isMobRagdollSubLevel(subLevel)) {
                if (!ServerConfig.INSTANCE.sableRagdollsCompatAllowGrabbingMobRagdolls) {
                    return false;
                }
                return canGrabMobRagdoll(subLevel);
            }
        } catch (Throwable t) {
            Constants.LOG.warn("[Barehanded] Error checking ragdoll grab permission", t);
        }

        return true;
    }
}
