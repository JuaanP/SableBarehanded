package dev.juaanp.barehanded.api;

import dev.juaanp.barehanded.physics.GrabActionHandler;
import dev.juaanp.barehanded.physics.GrabPhysicsController;
import dev.juaanp.barehanded.physics.GrabRotationController;
import dev.juaanp.barehanded.physics.GrabSession;
import dev.juaanp.barehanded.physics.ServerGrabManager;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Public entry point for querying and controlling Barehanded grab sessions on the server.
 */
public class BarehandedAPI {

    /**
     * Checks whether the given player is currently grabbing any sub-level.
     *
     * @param player the player to inspect
     * @return {@code true} if the player has an active grab session
     */
    public static boolean isPlayerGrabbing(@NotNull Player player) {
        return ServerGrabManager.isPlayerGrabbing(player);
    }

    /**
     * Checks whether the given player is currently holding the specified sub-level.
     *
     * @param player   the player to inspect
     * @param subLevel the sub-level to compare against the player's active grab
     * @return {@code true} if the player is currently holding {@code subLevel}
     */
    public static boolean isHoldingSubLevel(@NotNull Player player, @NotNull ServerSubLevel subLevel) {
        return ServerGrabManager.isHoldingSubLevel(player, subLevel);
    }

    /**
     * Returns the sub-level currently grabbed by the given player, if any.
     *
     * @param player the player to inspect
     * @return the grabbed {@link ServerSubLevel}, or {@code null} if the player is not grabbing anything
     */
    @Nullable
    public static ServerSubLevel getGrabbedSubLevel(@NotNull Player player) {
        return ServerGrabManager.getGrabbedSubLevel(player);
    }

    /**
     * Calculates the effective grab reach distance for the given player.
     *
     * @param player the player whose reach to compute
     * @return the grab reach distance in blocks
     */
    public static double getGrabReach(@NotNull Player player) {
        return GrabPhysicsController.getGrabReach(player);
    }

    /**
     * Forces the given player to release whatever sub-level they are currently grabbing.
     *
     * @param player the player whose active grab session should be stopped
     */
    public static void forceDrop(@NotNull Player player) {
        ServerGrabManager.stopGrabbing(player.getUUID());
    }

    /**
     * Initiates a server-side grab attempt for the given player at the target block position.
     *
     * @param serverPlayer the player initiating the grab
     * @param targetPos    the target block position to grab
     */
    public static void forceGrab(@NotNull ServerPlayer serverPlayer, @NotNull BlockPos targetPos) {
        GrabActionHandler.startGrabbing(serverPlayer, targetPos);
    }

    /**
     * Attempts to assemble connected blocks starting at {@code targetPos} and grab the resulting sub-level.
     *
     * @param player    the player initiating the assemble-and-grab action
     * @param targetPos the world block position to assemble from
     */
    public static void forceAssembleAndGrab(@NotNull Player player, @NotNull BlockPos targetPos) {
        GrabActionHandler.assembleAndGrab(player, targetPos);
    }

    /**
     * Applies a rotational input delta to the sub-level currently grabbed by the given player.
     *
     * @param player             the player holding the sub-level
     * @param yaw                the yaw rotation delta
     * @param pitch              the pitch rotation delta
     * @param rotateAroundCenter {@code true} to pivot around the sub-level center, {@code false} for the grab point
     */
    public static void applyRotation(@NotNull Player player, double yaw, double pitch, boolean rotateAroundCenter) {
        GrabRotationController.applyRotation(player, yaw, pitch, rotateAroundCenter);
    }

    /**
     * Returns the tracked mass of the sub-level currently grabbed by the given player.
     *
     * @param player the player to inspect
     * @return the mass of the grabbed sub-level, or {@code 0.0} if the player is not grabbing anything
     */
    public static double getGrabbedMass(@NotNull Player player) {
        ServerSubLevel subLevel = getGrabbedSubLevel(player);
        if (subLevel == null) return 0.0;
        return subLevel.getMassTracker().getMass();
    }

    /**
     * Checks whether the given player currently has super-strength grab capabilities.
     *
     * @param player the player to inspect
     * @return {@code true} if the player has super-strength enabled or granted
     */
    public static boolean hasSuperStrength(@NotNull Player player) {
        return GrabSession.hasSuperStrength(player);
    }
}
