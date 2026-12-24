package dev.juaanp.barehanded.physics;

import dev.juaanp.barehanded.config.ServerConfig;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class GrabCollisionHandler {
private static final Map<UUID, ClientGhostState> CLIENT_GHOST_STATES = new ConcurrentHashMap<>();

public static void setClientGhostState(UUID subLevelId, UUID grabberId, byte collisionMask) {
    if (grabberId == null) {
        return;
    }
    if (collisionMask == 0 || subLevelId == null) {
        CLIENT_GHOST_STATES.remove(grabberId);
    } else {
        CLIENT_GHOST_STATES.put(grabberId, new ClientGhostState(subLevelId, collisionMask));
    }
}

public static void clearClientGhostStates() {
    CLIENT_GHOST_STATES.clear();
}

public static boolean shouldIgnoreEntityCollision(SubLevel subLevel, Entity entity) {
    if (subLevel == null || entity == null || subLevel.getLevel() == null) {
        return false;
    }

    if (subLevel.getLevel().isClientSide()) {
        if (ClientCollisionHelper.shouldIgnoreLocalPlayerCollision(subLevel, entity)) {
            return true;
        }

        UUID subLevelId = subLevel.getUniqueId();
        if (subLevelId == null) {
            return false;
        }

        for (Map.Entry<UUID, ClientGhostState> entry : CLIENT_GHOST_STATES.entrySet()) {
            ClientGhostState state = entry.getValue();
            if (state != null && subLevelId.equals(state.subLevelId)) {
                if (state.ignoreEverything) {
                    return true;
                }

                if (entity instanceof Player player) {
                    boolean isSelf = player.getUUID().equals(entry.getKey());
                    if (isSelf ? state.ignoreSelf : state.ignoreOthers) {
                        return true;
                    }
                } else if (state.ignoreEntities) {
                    return true;
                }
            }
        }
        return false;
    }

    for (Map.Entry<UUID, GrabSession> entry : ServerGrabManager.getActiveGrabs().entrySet()) {
        GrabSession session = entry.getValue();
        if (session != null && subLevel.equals(session.subLevel)) {
            UUID grabberId = entry.getKey();
            boolean isRotating = session.isRotating;

            boolean ignoreEverything = isRotating
                    ? ServerConfig.INSTANCE.ignoreCollisionsRotationEverything
                    : ServerConfig.INSTANCE.ignoreCollisionsGrabEverything;
            if (ignoreEverything) {
                return true;
            }

            if (entity instanceof Player player) {
                boolean ignoreSelf = isRotating
                        ? ServerConfig.INSTANCE.ignoreCollisionsRotationSelf
                        : ServerConfig.INSTANCE.ignoreCollisionsGrabSelf;
                boolean ignoreOthers = isRotating
                        ? ServerConfig.INSTANCE.ignoreCollisionsRotationOtherPlayers
                        : ServerConfig.INSTANCE.ignoreCollisionsGrabOtherPlayers;
                boolean isSelf = player.getUUID().equals(grabberId);

                if (isSelf) {
                    if (ignoreSelf) {
                        return true;
                    }

                    if (session.localPivot != null) {
                        Vector3d blockPos = session.subLevel.logicalPose().transformPosition(new Vector3d(session.localPivot));
                        double distSq = player.getEyePosition().distanceToSqr(new Vec3(blockPos.x, blockPos.y, blockPos.z));
                        if (distSq < ServerConfig.INSTANCE.selfCollisionIgnoreDistanceSq) {
                            return true;
                        }
                    }
                }

                if (isSelf ? ignoreSelf : ignoreOthers) {
                    return true;
                }
            } else if (isRotating
                    ? ServerConfig.INSTANCE.ignoreCollisionsRotationEntities
                    : ServerConfig.INSTANCE.ignoreCollisionsGrabEntities) {
                return true;
            }
        }
    }
    return false;
}

/**
 * Isolated inner holder so client-only classes (LocalPlayer, ClientGrabSession, KeyBindings)
 * are never referenced in GrabCollisionHandler's class metadata or loaded on a dedicated server.
 */
private static final class ClientCollisionHelper {
    private static boolean shouldIgnoreLocalPlayerCollision(SubLevel subLevel, Entity entity) {
        if (entity instanceof net.minecraft.client.player.LocalPlayer
                && dev.juaanp.barehanded.client.ClientGrabSession.isHoldingGrab
                && dev.juaanp.barehanded.client.ClientGrabSession.grabbedSubLevelId != null
                && dev.juaanp.barehanded.client.ClientGrabSession.grabbedSubLevelId.equals(subLevel.getUniqueId())) {
            boolean isRotating = dev.juaanp.barehanded.client.KeyBindings.ROTATE_KEY != null
                    && dev.juaanp.barehanded.client.KeyBindings.ROTATE_KEY.isDown();
            boolean ignoreEverything = isRotating
                    ? ServerConfig.INSTANCE.ignoreCollisionsRotationEverything
                    : ServerConfig.INSTANCE.ignoreCollisionsGrabEverything;
            if (ignoreEverything) {
                return true;
            }

            boolean ignoreSelf = isRotating
                    ? ServerConfig.INSTANCE.ignoreCollisionsRotationSelf
                    : ServerConfig.INSTANCE.ignoreCollisionsGrabSelf;
            if (ignoreSelf) {
                return true;
            }

            if (dev.juaanp.barehanded.client.ClientGrabSession.localGrabPivot != null) {
                Vector3d blockPos = subLevel.logicalPose().transformPosition(
                        new Vector3d(dev.juaanp.barehanded.client.ClientGrabSession.localGrabPivot));
                double distSq = entity.getEyePosition().distanceToSqr(new Vec3(blockPos.x, blockPos.y, blockPos.z));
                if (distSq < ServerConfig.INSTANCE.selfCollisionIgnoreDistanceSq) {
                    return true;
                }
            }
        }
        return false;
    }
}

}