package dev.juaanp.barehanded.physics.impact;

import dev.juaanp.barehanded.config.ServerConfig;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

/**
 * Validates whether a sub-level collision was caused by an intentional player throw
 * or slam rather than incidental walking or brushing contact.
 */
public final class PlayerIntentValidator {
    private static final double M_S_TO_B_T = 1.0 / 20.0;
    private static final double MIN_APPROACH_LEN_SQ = 1.0E-4;
    private static final double MIN_OBJECT_SPEED = 0.01;
    private static final double MIN_SPEED_RATIO_DENOM = 0.01;
    private static final double MIN_LOOK_DOT = 0.25;
    private static final double DELIBERATE_DOWNWARD_Y = -0.45;

    private PlayerIntentValidator() {}

    /**
     * Determines whether the impact implied by {@code previousVelocity} reflects intentional
     * player throwing or slamming motion.
     *
     * @param player           the player holding the sub-level
     * @param subLevel         the held sub-level
     * @param previousVelocity sub-level linear velocity in meters per second prior to impact
     * @return {@code true} if the impact should be treated as intentional
     */
    public static boolean wasIntentionalImpact(ServerPlayer player, ServerSubLevel subLevel, Vector3d previousVelocity) {
        return wasIntentionalImpact(player, subLevel, previousVelocity, getApproachDirection(previousVelocity));
    }

    /**
     * Determines whether the impact implied by {@code previousVelocity} and {@code approachDir}
     * reflects intentional player throwing or slamming motion.
     *
     * @param player           the player holding the sub-level
     * @param subLevel         the held sub-level
     * @param previousVelocity sub-level linear velocity in meters per second prior to impact
     * @param approachDir      normalized approach direction vector toward the impact surface
     * @return {@code true} if the impact should be treated as intentional
     */
    public static boolean wasIntentionalImpact(ServerPlayer player, ServerSubLevel subLevel, Vector3d previousVelocity, Vec3 approachDir) {
        if (ServerConfig.INSTANCE == null) return false;
        if (!ServerConfig.INSTANCE.impactRequireIntentionalThrow) return true;
        if (player == null || !isFinite(previousVelocity) || !isFinite(approachDir)) return false;

        Vec3 playerVelocity = player.getDeltaMovement();
        if (!isFinite(playerVelocity)) return false;

        double playerSpeed = playerVelocity.length();
        double objectSpeed = previousVelocity.length() * M_S_TO_B_T;
        if (!Double.isFinite(playerSpeed) || !Double.isFinite(objectSpeed) || objectSpeed < MIN_OBJECT_SPEED) {
            return false;
        }

        double approachLenSq = approachDir.lengthSqr();
        if (!Double.isFinite(approachLenSq) || approachLenSq < MIN_APPROACH_LEN_SQ) return false;

        Vec3 lookAngle = player.getLookAngle();
        if (!isFinite(lookAngle)) return false;

        double lookDot = approachDir.dot(lookAngle);
        if (!Double.isFinite(lookDot)) return false;

        double minSpeed = ServerConfig.INSTANCE.impactMinSpeed;
        double throwSpeedRatio = ServerConfig.INSTANCE.impactThrowSpeedRatio;
        if (!Double.isFinite(minSpeed) || !Double.isFinite(throwSpeedRatio)) return false;

        boolean towardLook = lookDot >= MIN_LOOK_DOT;
        boolean deliberateDownward = approachDir.y <= DELIBERATE_DOWNWARD_Y;
        double speedRatio = objectSpeed / Math.max(playerSpeed, MIN_SPEED_RATIO_DENOM);
        if (!Double.isFinite(speedRatio)) return false;

        boolean deliberateCameraSwing = objectSpeed >= minSpeed * 1.1
                && (playerSpeed < 0.15 || speedRatio >= throwSpeedRatio * 0.85);
        if (!towardLook && !deliberateDownward && !deliberateCameraSwing) return false;

        if (playerSpeed < 0.1) {
            return objectSpeed >= minSpeed * 1.05;
        }

        return speedRatio >= throwSpeedRatio;
    }

    /**
     * Returns the unit approach direction vector derived from {@code velocity}, or
     * {@link Vec3#ZERO} when {@code velocity} is null, non-finite, or below threshold.
     *
     * @param velocity linear velocity vector in meters per second
     * @return normalized approach direction or {@link Vec3#ZERO}
     */
    public static Vec3 getApproachDirection(Vector3d velocity) {
        if (!isFinite(velocity)) return Vec3.ZERO;
        double lenSq = velocity.lengthSquared();
        if (!Double.isFinite(lenSq) || lenSq < MIN_APPROACH_LEN_SQ) return Vec3.ZERO;
        double len = Math.sqrt(lenSq);
        if (!Double.isFinite(len) || len <= 0.0) return Vec3.ZERO;
        return new Vec3(velocity.x / len, velocity.y / len, velocity.z / len);
    }

    private static boolean isFinite(Vector3d v) {
        return v != null && Double.isFinite(v.x) && Double.isFinite(v.y) && Double.isFinite(v.z);
    }

    private static boolean isFinite(Vec3 v) {
        return v != null && Double.isFinite(v.x) && Double.isFinite(v.y) && Double.isFinite(v.z);
    }
}
