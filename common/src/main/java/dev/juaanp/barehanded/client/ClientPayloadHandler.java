package dev.juaanp.barehanded.client;

import dev.juaanp.barehanded.client.handler.AssemblyParticleHandler;
import dev.juaanp.barehanded.network.AssemblyStateS2CPacket;
import dev.juaanp.barehanded.network.StartGrabbingAnimationPacket;
import dev.juaanp.barehanded.network.StopGrabbingAnimationPacket;
import dev.juaanp.barehanded.network.SyncGhostStatePacket;
import dev.juaanp.barehanded.network.SyncGrabStatePacket;
import dev.juaanp.barehanded.physics.GrabCollisionHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class ClientPayloadHandler {
private static final long REMOTE_ASSEMBLY_STALE_MS = 3000L;


public record RemoteAssemblyState(float pullIntensity, float chargeProgress, BlockPos targetPos, long updatedAtMs) {}

public static final Set<UUID> GRABBING_PLAYERS = ConcurrentHashMap.newKeySet();
public static final Set<UUID> ASSEMBLING_PLAYERS = ConcurrentHashMap.newKeySet();
public static final Map<UUID, RemoteAssemblyState> ASSEMBLING_STATES = new ConcurrentHashMap<>();

public static void reset() {
    clear();
}

public static void clear() {
    GRABBING_PLAYERS.clear();
    ASSEMBLING_PLAYERS.clear();
    ASSEMBLING_STATES.clear();
    AssemblyParticleHandler.clearRemoteCache();
}

public static RemoteAssemblyState getRemoteAssemblyState(UUID playerId) {
    if (playerId == null) return null;
    RemoteAssemblyState state = ASSEMBLING_STATES.get(playerId);
    if (state == null) return null;
    if (System.currentTimeMillis() - state.updatedAtMs() > REMOTE_ASSEMBLY_STALE_MS) {
        ASSEMBLING_STATES.remove(playerId);
        ASSEMBLING_PLAYERS.remove(playerId);
        return null;
    }
    return state;
}

public static void handleStartGrabbingAnimation(StartGrabbingAnimationPacket packet) {
    if (packet == null) return;
    Player player = getPlayerFromId(packet.entityId());
    if (player != null) {
        GRABBING_PLAYERS.add(player.getUUID());
        ASSEMBLING_PLAYERS.remove(player.getUUID());
        ASSEMBLING_STATES.remove(player.getUUID());
    }
}

public static void handleSyncGrabState(SyncGrabStatePacket packet) {
    if (packet == null) return;
    Minecraft mc = Minecraft.getInstance();
    if (mc == null || mc.player == null) return;
    Player player = getPlayerFromId(packet.entityId());
    if (player == mc.player) {
        ClientGrabSession.syncFromServer(packet.entityId(), packet.mass(), packet.subLevelId(), packet.localPivot(), packet.distance());
    }
}

public static void handleStopGrabbingAnimation(StopGrabbingAnimationPacket packet) {
    if (packet == null) return;
    Minecraft mc = Minecraft.getInstance();
    Player player = getPlayerFromId(packet.entityId());
    if (player != null) {
        GRABBING_PLAYERS.remove(player.getUUID());
        ASSEMBLING_PLAYERS.remove(player.getUUID());
        ASSEMBLING_STATES.remove(player.getUUID());
        if (mc != null && player == mc.player) {
            boolean wasWaiting = ClientGrabSession.isWaitingForGrabSync;
            if (ClientGrabSession.isHoldingGrab) {
                dev.juaanp.barehanded.client.handler.ImmersiveHandGrabState.triggerServerStopOrSlamImpulse();
            }
            ClientGrabSession.reset();
            ClientAssemblyTracker.reset();
            ClientInputTracker.grabToggleActive = false;
            if (wasWaiting) {
                ClientInputTracker.preventRegrabUntilRelease = true;
                ClientInputTracker.keysReleasedTicks = 0;
            }
        }
    }
}

public static void handleSyncGhostState(SyncGhostStatePacket packet) {
    if (packet == null) return;
    GrabCollisionHandler.setClientGhostState(packet.subLevelId(), packet.grabberId(), packet.collisionMask());
}

private static Player getPlayerFromId(int entityId) {
    Minecraft mc = Minecraft.getInstance();
    if (mc != null && mc.level != null) {
        Entity entity = mc.level.getEntity(entityId);
        if (entity instanceof Player player) {
            return player;
        }
    }
    return null;
}

public static void handleAssemblyStateSync(AssemblyStateS2CPacket packet) {
    if (packet == null) return;
    Player player = getPlayerFromId(packet.entityId());
    if (player != null) {
        if (packet.active()) {
            float pull = Float.isFinite(packet.pullIntensity()) ? Math.max(0.0F, Math.min(1.0F, packet.pullIntensity())) : 0.0F;
            float charge = Float.isFinite(packet.chargeProgress()) ? Math.max(0.0F, Math.min(1.0F, packet.chargeProgress())) : 0.0F;
            BlockPos targetPos = packet.hasTargetPos() ? packet.targetPos() : null;
            ASSEMBLING_PLAYERS.add(player.getUUID());
            ASSEMBLING_STATES.put(player.getUUID(), new RemoteAssemblyState(pull, charge, targetPos, System.currentTimeMillis()));
        } else {
            ASSEMBLING_PLAYERS.remove(player.getUUID());
            ASSEMBLING_STATES.remove(player.getUUID());
        }
    }
}

}
