package dev.juaanp.barehanded.client;

import dev.juaanp.barehanded.config.ServerConfig;
import dev.juaanp.barehanded.platform.Services;
import dev.juaanp.barehanded.util.EncumbranceHelper;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

import java.util.UUID;

/**
 * Client-side snapshot of the local player's active grab session and tether strain.
 */
public class ClientGrabSession {
    public static boolean isHoldingGrab = false;
    public static boolean isWaitingForGrabSync = false;
    public static boolean pendingStopGrab = false;
    public static int waitingTicks = 0;

    public static double grabbedMass = 0.0;
    public static UUID grabbedSubLevelId = null;
    public static Vector3d localGrabPivot = null;
public static double grabRestDistance = 0.0;
public static double currentTetherStrain = 0.0;
public static boolean isChargingThrow = false;
public static float throwChargeProgress = 0.0f;
public static int fatigueCueCooldownTicks = 0;

    /**
     * Marks the client as awaiting a server grab-sync response after requesting a grab.
     */
    public static void startWaiting() {
        isWaitingForGrabSync = true;
        ClientInputTracker.awaitingInitialUseRelease = true;
        currentTetherStrain = 0.0;
        waitingTicks = 0;
    }

    /**
     * Synchronizes the local grab session state from a server packet.
     *
     * @param entityId   the entity ID of the grabbed sub-level
     * @param mass       the mass of the grabbed sub-level
     * @param subLevelId the unique ID of the grabbed sub-level
     * @param localPivot the grab pivot point in sub-level local coordinates
     * @param distance   the initial rest distance from the player eye position
     */
    public static void syncFromServer(int entityId, double mass, UUID subLevelId, Vector3d localPivot, double distance) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.level == null) return;

        isHoldingGrab = true;
        isWaitingForGrabSync = false;
        waitingTicks = 0;
        ClientInputTracker.awaitingInitialUseRelease = true;
        grabbedMass = Double.isFinite(mass) ? Math.max(0.0, mass) : 0.0;
        grabbedSubLevelId = subLevelId;
        ClientGrabSession.localGrabPivot = (localPivot != null && Double.isFinite(localPivot.x) && Double.isFinite(localPivot.y) && Double.isFinite(localPivot.z)) ? new Vector3d(localPivot) : null;
        grabRestDistance = Double.isFinite(distance) ? Math.max(0.0, distance) : 0.0;
        currentTetherStrain = 0.0;
    }

    /**
     * Clears all local grab session fields without notifying the server.
     */
    public static void reset() {
        grabbedMass = 0.0;
grabRestDistance = 0.0;
currentTetherStrain = 0.0;
isChargingThrow = false;
throwChargeProgress = 0.0f;
fatigueCueCooldownTicks = 0;
isHoldingGrab = false;
        currentTetherStrain = 0.0;
        isHoldingGrab = false;
        isWaitingForGrabSync = false;
        pendingStopGrab = false;
        waitingTicks = 0;
    }

    /**
     * Resets the local grab session and notifies the server to stop grabbing if a session was active or pending.
     */
    public static void forceResetAndNotify() {
        boolean shouldNotify = isHoldingGrab || isWaitingForGrabSync;
        reset();
        if (shouldNotify) {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.getConnection() != null) {
                Services.NETWORK.sendStopGrabbingRequest();
            }
        }
    }

    /**
     * Updates the normalized tether strain value based on the current stretch beyond rest distance.
     *
     * @param player the local player holding the sub-level
     */
    public static void tickTetherStrain(Player player) {
        if (player == null || !isHoldingGrab || grabbedSubLevelId == null || localGrabPivot == null) return;
        if (player.isCreative() || player.isSpectator()) return;
        if (!ServerConfig.INSTANCE.enablePhysicalTether) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null) return;

        SubLevelContainer container = SubLevelContainer.getContainer(mc.level);
        if (container == null) {
            forceResetAndNotify();
            return;
        }

        SubLevel subLevel = container.getSubLevel(grabbedSubLevelId);
        if (subLevel != null && !subLevel.isRemoved()) {
            Vector3d actualGlobalPosJoml = subLevel.logicalPose().transformPosition(new Vector3d(localGrabPivot));
            if (!Double.isFinite(actualGlobalPosJoml.x) || !Double.isFinite(actualGlobalPosJoml.y) || !Double.isFinite(actualGlobalPosJoml.z)) {
                currentTetherStrain = 0.0;
                return;
            }
            Vec3 actualPos = new Vec3(actualGlobalPosJoml.x, actualGlobalPosJoml.y, actualGlobalPosJoml.z);

            double currentDist = player.getEyePosition().distanceTo(actualPos);
            double stretchBeyondRest = currentDist - grabRestDistance;
            if (!Double.isFinite(stretchBeyondRest)) {
                currentTetherStrain = 0.0;
                return;
            }

            if (stretchBeyondRest > ServerConfig.INSTANCE.armStretchTolerance) {
                double activeStretch = stretchBeyondRest - ServerConfig.INSTANCE.armStretchTolerance;
                currentTetherStrain = Mth.clamp(activeStretch / 2.0, 0.0, 1.0);
            } else {
                currentTetherStrain *= 0.85;
            }
        } else {
            forceResetAndNotify();
        }
    }

    /**
     * Computes the current world-space position of the grabbed pivot point.
     *
     * @return the world-space pivot {@link Vec3}, or {@code null} if unavailable or non-finite
     */
    public static Vec3 getCurrentObjectPosition() {
        if (!isHoldingGrab || grabbedSubLevelId == null || localGrabPivot == null) return null;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null) return null;

        SubLevelContainer container = SubLevelContainer.getContainer(mc.level);
        if (container != null) {
            SubLevel subLevel = container.getSubLevel(grabbedSubLevelId);
            if (subLevel != null && !subLevel.isRemoved()) {
                Vector3d actualGlobalPosJoml = subLevel.logicalPose().transformPosition(new Vector3d(localGrabPivot));
                if (!Double.isFinite(actualGlobalPosJoml.x) || !Double.isFinite(actualGlobalPosJoml.y) || !Double.isFinite(actualGlobalPosJoml.z)) {
                    return null;
                }
                return new Vec3(actualGlobalPosJoml.x, actualGlobalPosJoml.y, actualGlobalPosJoml.z);
            }
        }
        return null;
    }

    /**
     * Returns the encumbrance ratio for the currently grabbed sub-level.
     *
     * @param player the local player
     * @return encumbrance ratio in {@code [0.0, 1.0]}, or {@code 0.0} if disabled or inapplicable
     */
    public static double getEncumbranceRatio(Player player) {
        if (player == null || !ServerConfig.INSTANCE.enableEncumbrance || !isHoldingGrab) return 0.0;
        if (player.isCreative() || player.isSpectator()) return 0.0;

        return EncumbranceHelper.getEncumbranceRatio(grabbedMass, player);
    }

    /**
     * Returns the effective encumbrance ratio, returning {@code 1.0} while actively assembling.
     *
     * @param player the local player
     * @return effective encumbrance ratio in {@code [0.0, 1.0]}
     */
    public static double getEffectiveEncumbranceRatio(Player player) {
        if (player == null) return 0.0;
        if (ClientAssemblyTracker.isActive()) return 1.0;
        if (isHoldingGrab) {
            return getEncumbranceRatio(player);
        }
        return 0.0;
    }
}
