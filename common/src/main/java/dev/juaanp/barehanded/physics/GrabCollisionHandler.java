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
     if (state == null || state.subLevelId == null) {
         continue;
     }
     if (subLevelId.equals(state.subLevelId)) {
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
     } else if (state.isRotating && state.ignoreSelf && config.ignoreCollisionsRotationSelf && entity instanceof Player player) {
         UUID grabberId = entry.getKey();
         if (grabberId != null && grabberId.equals(player.getUUID())) {
             dev.ryanhcode.sable.api.sublevel.SubLevelContainer container = dev.ryanhcode.sable.api.sublevel.SubLevelContainer.getContainer(subLevel.getLevel());
             if (container != null) {
                 SubLevel grabbed = container.getSubLevel(state.subLevelId);
                 if (isAttachedRotatingPart(subLevel, grabbed, player)) {
                     return true;
                 }
             }
         }
     }
 }
 return false;

}

for (Map.Entry<UUID, GrabSession> entry : ServerGrabManager.getActiveGrabs().entrySet()) {
GrabSession session = entry.getValue();
if (session == null || session.subLevel == null) {
    continue;
}
UUID grabberId = entry.getKey();
boolean isRotating = session.isRotationProtectionActive();

if (!subLevel.equals(session.subLevel)) {
    if (isRotating && config.ignoreCollisionsRotationSelf && entity instanceof Player player
            && grabberId != null && grabberId.equals(player.getUUID())
            && isAttachedRotatingPart(subLevel, session.subLevel, player)) {
        return true;
    }
    continue;
}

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
return false;
}

private static boolean isAttachedRotatingPart(SubLevel candidate, SubLevel grabbed, Player player) {
    if (candidate == null || grabbed == null || player == null || candidate.equals(grabbed)) {
        return false;
    }
    if (dev.ryanhcode.sable.Sable.HELPER != null
            && candidate.equals(dev.ryanhcode.sable.Sable.HELPER.getTrackingSubLevel(player))) {
        return false;
    }
    dev.ryanhcode.sable.companion.math.BoundingBox3dc candBox = candidate.boundingBox();
    dev.ryanhcode.sable.companion.math.BoundingBox3dc grabBox = grabbed.boundingBox();
    if (candBox == null || grabBox == null) {
        return false;
    }
    if (candBox.maxY() <= player.getY() + 0.15) {
        return false;
    }
    boolean intersectsInflated = candBox.maxX() >= grabBox.minX() - 1.0
            && candBox.minX() <= grabBox.maxX() + 1.0
            && candBox.maxY() >= grabBox.minY() - 1.0
            && candBox.minY() <= grabBox.maxY() + 1.0
            && candBox.maxZ() >= grabBox.minZ() - 1.0
            && candBox.minZ() <= grabBox.maxZ() + 1.0;
    if (!intersectsInflated) {
        return false;
    }
    double cdx = candBox.maxX() - candBox.minX();
    double cdy = candBox.maxY() - candBox.minY();
    double cdz = candBox.maxZ() - candBox.minZ();
    double gdx = grabBox.maxX() - grabBox.minX();
    double gdy = grabBox.maxY() - grabBox.minY();
    double gdz = grabBox.maxZ() - grabBox.minZ();
    double candDiagSq = cdx * cdx + cdy * cdy + cdz * cdz;
    double grabDiagSq = gdx * gdx + gdy * gdy + gdz * gdz;
    return Double.isFinite(candDiagSq) && Double.isFinite(grabDiagSq) && candDiagSq <= grabDiagSq * 1.25;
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
&& dev.juaanp.barehanded.client.ClientGrabSession.grabbedSubLevelId != null) {
UUID grabbedId = dev.juaanp.barehanded.client.ClientGrabSession.grabbedSubLevelId;
ClientGhostState ghostState = CLIENT_GHOST_STATES.get(entity.getUUID());
boolean isRotating = (dev.juaanp.barehanded.client.KeyBindings.ROTATE_KEY != null
&& dev.juaanp.barehanded.client.KeyBindings.ROTATE_KEY.isDown())
|| (ghostState != null && grabbedId.equals(ghostState.subLevelId) && ghostState.isRotating);
if (grabbedId.equals(subLevel.getUniqueId())) {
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
if (isRotating && config.ignoreCollisionsRotationSelf && entity instanceof Player player && subLevel.getLevel() != null) {
dev.ryanhcode.sable.api.sublevel.SubLevelContainer container = dev.ryanhcode.sable.api.sublevel.SubLevelContainer.getContainer(subLevel.getLevel());
if (container != null) {
SubLevel grabbed = container.getSubLevel(grabbedId);
if (isAttachedRotatingPart(subLevel, grabbed, player)) {
return true;
}
}
}
 }
 return false;

}
}
}
