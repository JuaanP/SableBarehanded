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

/**
 * 
 * Evaluates whether collisions between a grabbed sub-level and an entity should be ignored
 * 
 * on both server and client sides while keeping client-only references isolated for dedicated servers.
 */
public class GrabCollisionHandler {
private static final Map<UUID, ClientGhostState> CLIENT_GHOST_STATES = new ConcurrentHashMap<>();

/**
 * 
 * Updates or removes the cached client-side ghost collision state for the given grabber.
 * 
 * @param subLevelId    the grabbed sub-level UUID; passing null clears the entry
 * 
 * @param grabberId     the grabbing player's UUID; ignored if null
 * 
 * @param collisionMask bitmask of {@link ClientGhostState} flags; 0 clears the entry
 */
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

/**
 * 
 * Removes the cached client-side ghost collision state for a single player.
 * 
 * @param grabberId the player's UUID; ignored if null
 */
public static void removeClientGhostState(UUID grabberId) {
if (grabberId != null) {
CLIENT_GHOST_STATES.remove(grabberId);
}
}

/**
 * 
 * Clears all cached client-side ghost collision states (e.g. on disconnect or level unload).
 */
public static void clearClientGhostStates() {
CLIENT_GHOST_STATES.clear();
}

/**
 * 
 * Returns true if collisions between the given sub-level and entity should be ignored
 * 
 * according to active grab state and server collision configuration.
 * 
 * @param subLevel the sub-level being tested
 * 
 * @param entity   the entity colliding with the sub-level
 * 
 * @return true when collision should be suppressed
 */
public static boolean shouldIgnoreEntityCollision(SubLevel subLevel, Entity entity) {
if (subLevel == null || entity == null || subLevel.getLevel() == null) {
return false;
}

ServerConfig config = ServerConfig.INSTANCE;
if (config == null) {
return false;
}

if (subLevel.getLevel().isClientSide()) {
if (ClientCollisionHelper.shouldIgnoreLocalPlayerCollision(subLevel, entity, config)) {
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
             UUID grabberId = entry.getKey();
             boolean isSelf = grabberId != null && grabberId.equals(player.getUUID());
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
             ? config.ignoreCollisionsRotationEverything
             : config.ignoreCollisionsGrabEverything;
     if (ignoreEverything) {
         return true;
     }

     if (entity instanceof Player player) {
         boolean ignoreSelf = isRotating
                 ? config.ignoreCollisionsRotationSelf
                 : config.ignoreCollisionsGrabSelf;
         boolean ignoreOthers = isRotating
                 ? config.ignoreCollisionsRotationOtherPlayers
                 : config.ignoreCollisionsGrabOtherPlayers;
         boolean isSelf = grabberId != null && grabberId.equals(player.getUUID());

         if (isSelf) {
             if (ignoreSelf) {
                 return true;
             }

             if (isWithinSelfIgnoreDistance(session.subLevel, session.localPivot, player, config.selfCollisionIgnoreDistanceSq)) {
                 return true;
             }
         } else if (ignoreOthers) {
             return true;
         }
     } else if (isRotating
             ? config.ignoreCollisionsRotationEntities
             : config.ignoreCollisionsGrabEntities) {
         return true;
     }
 }

}
return false;
}

private static boolean isWithinSelfIgnoreDistance(SubLevel subLevel, Vector3d localPivot, Entity entity, double maxDistSq) {
if (subLevel == null || localPivot == null || entity == null || !Double.isFinite(maxDistSq) || maxDistSq <= 0.0) {
return false;
}
if (!Double.isFinite(localPivot.x) || !Double.isFinite(localPivot.y) || !Double.isFinite(localPivot.z)) {
return false;
}
if (subLevel.logicalPose() == null) {
return false;
}
Vector3d blockPos = subLevel.logicalPose().transformPosition(new Vector3d(localPivot));
if (!Double.isFinite(blockPos.x) || !Double.isFinite(blockPos.y) || !Double.isFinite(blockPos.z)) {
return false;
}
Vec3 eyePos = entity.getEyePosition();
if (eyePos == null || !Double.isFinite(eyePos.x) || !Double.isFinite(eyePos.y) || !Double.isFinite(eyePos.z)) {
return false;
}
double distSq = eyePos.distanceToSqr(blockPos.x, blockPos.y, blockPos.z);
return Double.isFinite(distSq) && distSq < maxDistSq;
}

/**
 * 
 * Isolated inner holder so client-only classes (LocalPlayer, ClientGrabSession, KeyBindings)
 * 
 * are never referenced in GrabCollisionHandler's class metadata or loaded on a dedicated server.
 */
private static final class ClientCollisionHelper {
private static boolean shouldIgnoreLocalPlayerCollision(SubLevel subLevel, Entity entity, ServerConfig config) {
if (entity instanceof net.minecraft.client.player.LocalPlayer
&& dev.juaanp.barehanded.client.ClientGrabSession.isHoldingGrab
&& dev.juaanp.barehanded.client.ClientGrabSession.grabbedSubLevelId != null
&& dev.juaanp.barehanded.client.ClientGrabSession.grabbedSubLevelId.equals(subLevel.getUniqueId())) {
boolean isRotating = dev.juaanp.barehanded.client.KeyBindings.ROTATE_KEY != null
&& dev.juaanp.barehanded.client.KeyBindings.ROTATE_KEY.isDown();
boolean ignoreEverything = isRotating
? config.ignoreCollisionsRotationEverything
: config.ignoreCollisionsGrabEverything;
if (ignoreEverything) {
return true;
}

     boolean ignoreSelf = isRotating
             ? config.ignoreCollisionsRotationSelf
             : config.ignoreCollisionsGrabSelf;
     if (ignoreSelf) {
         return true;
     }

     return isWithinSelfIgnoreDistance(
             subLevel,
             dev.juaanp.barehanded.client.ClientGrabSession.localGrabPivot,
             entity,
             config.selfCollisionIgnoreDistanceSq
     );
 }
 return false;

}
}
}
