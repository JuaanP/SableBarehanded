package dev.juaanp.barehanded.client;

import dev.juaanp.barehanded.network.AssemblyStateS2CPacket;
import dev.juaanp.barehanded.network.StartGrabbingAnimationPacket;
import dev.juaanp.barehanded.network.StopGrabbingAnimationPacket;
import dev.juaanp.barehanded.network.SyncGhostStatePacket;
import dev.juaanp.barehanded.network.SyncGrabStatePacket;
import dev.juaanp.barehanded.physics.GrabCollisionHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Client-side handlers for incoming Barehanded state synchronization packets.
 */
public class ClientPayloadHandler {
    /**
     * UUIDs of players currently animating a grab on the client.
     */
    public static final Set<UUID> GRABBING_PLAYERS = ConcurrentHashMap.newKeySet();
    /**
     * UUIDs of players currently charging an assembly on the client.
     */
    public static final Set<UUID> ASSEMBLING_PLAYERS = ConcurrentHashMap.newKeySet();

    /**
     * Resets all tracked remote player grab and assembly animation states.
     */
    public static void reset() {
        clear();
    }

    /**
     * Clears all tracked remote player grab and assembly animation sets.
     */
    public static void clear() {
        GRABBING_PLAYERS.clear();
        ASSEMBLING_PLAYERS.clear();
    }

    /**
     * Handles a packet indicating a player started grabbing a sub-level.
     *
     * @param packet the start-grabbing animation payload
     */
    public static void handleStartGrabbingAnimation(StartGrabbingAnimationPacket packet) {
        if (packet == null) return;
        Player player = getPlayerFromId(packet.entityId());
        if (player != null) {
            GRABBING_PLAYERS.add(player.getUUID());
        }
    }

    /**
     * Synchronizes the local player's active grab session from a server packet.
     *
     * @param packet the grab state synchronization payload
     */
    public static void handleSyncGrabState(SyncGrabStatePacket packet) {
        if (packet == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null) return;
        Player player = getPlayerFromId(packet.entityId());
        if (player == mc.player) {
            ClientGrabSession.syncFromServer(packet.entityId(), packet.mass(), packet.subLevelId(), packet.localPivot(), packet.distance());
        }
    }

    /**
     * Handles a packet indicating a player stopped grabbing a sub-level.
     *
     * @param packet the stop-grabbing animation payload
     */
    public static void handleStopGrabbingAnimation(StopGrabbingAnimationPacket packet) {
        if (packet == null) return;
        Minecraft mc = Minecraft.getInstance();
        Player player = getPlayerFromId(packet.entityId());
        if (player != null) {
            GRABBING_PLAYERS.remove(player.getUUID());
            if (mc != null && player == mc.player) {
                boolean wasWaiting = ClientGrabSession.isWaitingForGrabSync;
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

    /**
     * Updates the client-side ghost collision state for a grabbed sub-level.
     *
     * @param packet the ghost collision state payload
     */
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

    /**
     * Updates the assembly-charge animation state for the specified player.
     *
     * @param packet the assembly state synchronization payload
     */
    public static void handleAssemblyStateSync(AssemblyStateS2CPacket packet) {
        if (packet == null) return;
        Player player = getPlayerFromId(packet.entityId());
        if (player != null) {
            if (packet.active()) {
                ASSEMBLING_PLAYERS.add(player.getUUID());
            } else {
                ASSEMBLING_PLAYERS.remove(player.getUUID());
            }
        }
    }
}
