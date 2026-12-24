package dev.juaanp.barehanded.physics.impact;

import dev.juaanp.barehanded.config.ServerConfig;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

public final class PlayerIntentValidator {
private static final double M_S_TO_B_T = 1.0 / 20.0;

private PlayerIntentValidator() {}

public static boolean wasIntentionalImpact(ServerPlayer player, ServerSubLevel subLevel, Vector3d previousVelocity) {
    return wasIntentionalImpact(player, subLevel, previousVelocity, getApproachDirection(previousVelocity));
}

public static boolean wasIntentionalImpact(ServerPlayer player, ServerSubLevel subLevel, Vector3d previousVelocity, Vec3 approachDir) {
    if (!ServerConfig.INSTANCE.impactRequireIntentionalThrow) return true;

    Vec3 playerVelocity = player.getDeltaMovement();
    double playerSpeed = playerVelocity.length();
    double objectSpeed = previousVelocity.length() * M_S_TO_B_T;

    if (objectSpeed < 0.01) return false;
    if (approachDir == null || approachDir.lengthSqr() < 1.0E-4) return false;

    double lookDot = approachDir.dot(player.getLookAngle());
    boolean towardLook = lookDot >= 0.25;
    boolean deliberateDownward = approachDir.y <= -0.45;
    double speedRatio = objectSpeed / Math.max(playerSpeed, 0.01);
    boolean deliberateCameraSwing = objectSpeed >= ServerConfig.INSTANCE.impactMinSpeed * 1.1
            && (playerSpeed < 0.15 || speedRatio >= ServerConfig.INSTANCE.impactThrowSpeedRatio * 0.85);
    if (!towardLook && !deliberateDownward && !deliberateCameraSwing) return false;

    if (playerSpeed < 0.1) {
        return objectSpeed >= ServerConfig.INSTANCE.impactMinSpeed * 1.05;
    }

    return speedRatio >= ServerConfig.INSTANCE.impactThrowSpeedRatio;
}

public static Vec3 getApproachDirection(Vector3d velocity) {
    if (velocity.lengthSquared() < 0.0001) return Vec3.ZERO;
    return new Vec3(velocity.x, velocity.y, velocity.z).normalize();
}

}