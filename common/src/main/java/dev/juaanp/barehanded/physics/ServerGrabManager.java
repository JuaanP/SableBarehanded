package dev.juaanp.barehanded.physics;

import dev.juaanp.barehanded.Constants;
import dev.juaanp.barehanded.api.BarehandedEvents;
import dev.juaanp.barehanded.config.ServerConfig;
import dev.juaanp.barehanded.platform.Services;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class ServerGrabManager {
private static final ResourceLocation MOVEMENT_PENALTY_ID = ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "grab_movement_penalty");
private static final Map<UUID, GrabSession> ACTIVE_GRABS = new HashMap<>();
private static final Set<UUID> PENDING_PHYSICS_PLACEMENTS = new HashSet<>();
private static final Map<UUID, Boolean> CLIENT_DISASSEMBLY_ENABLED = new HashMap<>();

public static Map<UUID, GrabSession> getActiveGrabs() {
    return ACTIVE_GRABS;
}

public static void markPendingPhysicsPlacement(Player player) {
    PENDING_PHYSICS_PLACEMENTS.add(player.getUUID());
}

public static void clearPendingPhysicsPlacement(Player player) {
    PENDING_PHYSICS_PLACEMENTS.remove(player.getUUID());
}

public static boolean hasPendingPhysicsPlacement(Player player) {
    return PENDING_PHYSICS_PLACEMENTS.contains(player.getUUID());
}

public static void setClientDisassemblyEnabled(Player player, boolean enabled) {
    CLIENT_DISASSEMBLY_ENABLED.put(player.getUUID(), enabled);
}

public static boolean isClientDisassemblyEnabled(Player player) {
    return CLIENT_DISASSEMBLY_ENABLED.getOrDefault(player.getUUID(), true);
}

public static boolean canPlayerGrab(Player player) {
    if (player.isSpectator() && !ServerConfig.INSTANCE.allowSpectatorGrabbing) return false;
    if (ACTIVE_GRABS.containsKey(player.getUUID())) return false;

    if (ServerConfig.INSTANCE.preventGrabbingWhilePassenger &&
            player.isPassenger() && player.getVehicle() != null) {
        return false;
    }

    return true;
}

public static boolean isHoldingSubLevel(Player player, ServerSubLevel subLevel) {
    GrabSession grab = ACTIVE_GRABS.get(player.getUUID());
    return grab != null && subLevel.equals(grab.subLevel);
}

public static boolean isPlayerGrabbing(Player player) {
    return ACTIVE_GRABS.containsKey(player.getUUID());
}

public static ServerSubLevel getGrabbedSubLevel(Player player) {
    GrabSession grab = ACTIVE_GRABS.get(player.getUUID());
    return grab != null ? grab.subLevel : null;
}

public static GrabSession getGrabSession(Player player) {
    return ACTIVE_GRABS.get(player.getUUID());
}

public static void registerGrab(Player player, GrabSession session) {
    session.syncRelativeOrientation(player, session.targetGlobalOrientation);
    ACTIVE_GRABS.put(player.getUUID(), session);
}

public static void stopGrabbing(UUID playerId) {
    GrabSession session = ACTIVE_GRABS.remove(playerId);
    GrabPhysicsController.cleanupPlayer(playerId);
    if (session != null) {
        ImpactDisassembleHandler.cleanup(session.subLevel.getUniqueId());
        Level level = session.subLevel.getLevel();
        Player player = level != null ? level.getPlayerByUUID(playerId) : null;
        if (session.constraintHandle != null && !session.subLevel.isRemoved()) {
            session.pipeline.wakeUp(session.subLevel);
            session.constraintHandle.remove();
        }
        clampReleaseVelocity(session, player);
        Services.NETWORK.sendGhostStateSync(session.subLevel, playerId, (byte) 0);
        if (player != null) {
            clearPlayerMovementPenalty(player);
            Services.NETWORK.sendStopGrabbingAnimation(player);
            BarehandedEvents.fireOnRelease(player, session.subLevel);
        }
    }
}

private static void clampReleaseVelocity(GrabSession session, Player player) {
    if (session.pipeline == null || session.subLevel.isRemoved()) return;
    Vector3d linVel = session.pipeline.getLinearVelocity(session.subLevel, new Vector3d());
    Vector3d angVel = session.pipeline.getAngularVelocity(session.subLevel, new Vector3d());
    boolean modified = false;
    if (!linVel.isFinite()) { linVel.zero(); modified = true; }
    if (!angVel.isFinite()) { angVel.zero(); modified = true; }
    double maxLin = ServerConfig.INSTANCE.maxReleaseLinearSpeed;
    double maxAng = ServerConfig.INSTANCE.maxReleaseAngularSpeed;
    if (player != null && player.isShiftKeyDown()) {
        linVel.mul(0.25);
        angVel.mul(0.25);
        maxLin *= 0.35;
        maxAng *= 0.35;
        modified = true;
    } else {
        Vector3d latestLin = session.subLevel.latestLinearVelocity;
        if (latestLin != null && latestLin.isFinite() && latestLin.lengthSquared() > linVel.lengthSquared()) {
            linVel.set(latestLin);
            modified = true;
        }
        double speed = linVel.length();
        Vec3 pDelta = player != null ? player.getDeltaMovement() : Vec3.ZERO;
        boolean playerMoving = pDelta.lengthSqr() > 1.0E-4;
        if (speed > 0.35 || playerMoving) {
            if (player != null) {
                linVel.add(pDelta.x * 20.0 * 0.35, pDelta.y * 20.0 * 0.35, pDelta.z * 20.0 * 0.35);
            }
            boolean hasSuperStrength = player != null && GrabSession.hasSuperStrength(player);
            double mass = session.subLevel.getMassTracker().getMass();
            double massScale = hasSuperStrength ? 1.0 : Mth.clamp(1.0 / (1.0 + Math.log1p(Math.max(0.0, mass)) * 0.18), 0.55, 1.0);
            double throwBoost = 1.0 + (ServerConfig.INSTANCE.throwVelocityMultiplier - 1.0) * massScale;
            linVel.mul(throwBoost);
            modified = true;
        }
    }
    double linSq = linVel.lengthSquared();
    if (linSq > maxLin * maxLin) {
        linVel.mul(maxLin / Math.sqrt(linSq));
        modified = true;
    }
    double angSq = angVel.lengthSquared();
    if (angSq > maxAng * maxAng) {
        angVel.mul(maxAng / Math.sqrt(angSq));
        modified = true;
    }
    if (modified) {
        session.pipeline.resetVelocity(session.subLevel);
        session.pipeline.addLinearAndAngularVelocity(session.subLevel, linVel, angVel);
        session.subLevel.latestLinearVelocity.set(linVel);
        session.subLevel.latestAngularVelocity.set(angVel);
    }
}

public static void clearPlayerMovementPenalty(Player player) {
    AttributeInstance moveSpeed = player.getAttribute(Attributes.MOVEMENT_SPEED);
    if (moveSpeed != null && moveSpeed.getModifier(MOVEMENT_PENALTY_ID) != null) {
        moveSpeed.removeModifier(MOVEMENT_PENALTY_ID);
    }
    GrabSession grab = ACTIVE_GRABS.get(player.getUUID());
    if (grab != null) {
        grab.lastAppliedMovementPenalty = 0.0;
    }
}

public static ResourceLocation getMovementPenaltyId() {
    return MOVEMENT_PENALTY_ID;
}

public static void onPlayerLoggedOut(Player player) {
    stopGrabbing(player.getUUID());
    clearPendingPhysicsPlacement(player);
    CLIENT_DISASSEMBLY_ENABLED.remove(player.getUUID());
}

public static void onPlayerDeath(Player player) {
    stopGrabbing(player.getUUID());
    clearPendingPhysicsPlacement(player);
}

public static void clearAll() {
    for (GrabSession session : ACTIVE_GRABS.values()) {
        if (session != null && session.constraintHandle != null && !session.subLevel.isRemoved()) {
            session.constraintHandle.remove();
        }
    }
    ACTIVE_GRABS.clear();
    PENDING_PHYSICS_PLACEMENTS.clear();
    CLIENT_DISASSEMBLY_ENABLED.clear();
    GrabPhysicsController.clearAll();
}

}