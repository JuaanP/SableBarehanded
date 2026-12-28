package dev.juaanp.barehanded.mixin;

import dev.juaanp.barehanded.client.ClientGrabSession;
import dev.juaanp.barehanded.client.handler.RotationInputHandler;
import dev.juaanp.barehanded.config.ServerConfig;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(Entity.class)
public abstract class MixinEntity {

@ModifyVariable(method = "turn", at = @At("HEAD"), ordinal = 0, argsOnly = true)
private double barehanded$modifyYaw(double yaw) {
    if ((Object) this instanceof LocalPlayer player && player.level().isClientSide()) {
        return barehanded$applyCameraPhysics(player, yaw, true);
    }
    return yaw;
}

@ModifyVariable(method = "turn", at = @At("HEAD"), ordinal = 1, argsOnly = true)
private double barehanded$modifyPitch(double pitch) {
    if ((Object) this instanceof LocalPlayer player && player.level().isClientSide()) {
        return barehanded$applyCameraPhysics(player, pitch, false);
    }
    return pitch;
}

private double barehanded$applyCameraPhysics(LocalPlayer player, double deltaRot, boolean isYaw) {
    if (!Double.isFinite(deltaRot)) return 0.0;

    if (RotationInputHandler.handleRotation(isYaw ? deltaRot : 0.0, isYaw ? 0.0 : deltaRot)) {
        if (ClientGrabSession.isHoldingGrab && Math.abs(deltaRot) >= 0.001) {
            ClientGrabSession.recordRotateInput(Math.abs(deltaRot));
        }
        return 0.0;
    }

    if (Math.abs(deltaRot) < 0.001) return deltaRot;

    if (ClientGrabSession.isHoldingGrab) {
        ClientGrabSession.recordTurnInput(Math.abs(deltaRot));
    }

    double encumbrance = ClientGrabSession.getEffectiveEncumbranceRatio(player);
    if (encumbrance > 0.0 && ServerConfig.INSTANCE.maxCameraPenalty > 0.0) {
        double scale = 1.0 - (encumbrance * ServerConfig.INSTANCE.maxCameraPenalty);

        Vec3 objectPos = ClientGrabSession.getCurrentObjectPosition();
        if (objectPos != null) {
            Vec3 playerEye = player.getEyePosition();
            Vec3 toObjectRaw = objectPos.subtract(playerEye);
            if (toObjectRaw.lengthSqr() > 1.0E-6) {
                Vec3 toObject = toObjectRaw.normalize();
                Vec3 currentLook = player.getLookAngle();
                double currentDot = currentLook.dot(toObject);

                float deltaDegrees = (float) (deltaRot * 0.15);
                Vec3 predictedLook = isYaw
                        ? Vec3.directionFromRotation(player.getXRot(), player.getYRot() + deltaDegrees)
                        : Vec3.directionFromRotation(Mth.clamp(player.getXRot() + deltaDegrees, -90.0F, 90.0F), player.getYRot());
                double turningAway = currentDot - predictedLook.dot(toObject);

                if (turningAway > 0.0) {
                    double penaltyScale = ServerConfig.INSTANCE.maxCameraPenalty;
                    double dynamicResistance = turningAway * encumbrance * 15.0 * penaltyScale;
                    double currentAwayness = Math.max(0.0, 1.0 - currentDot);
                    double angleResistance = currentAwayness * encumbrance * 2.5 * penaltyScale;
                    double directionalScale = 1.0 - (dynamicResistance + angleResistance);
                    scale *= Math.max(0.0, directionalScale);
                }
            }
        }
        return deltaRot * Math.max(0.01, scale);
    }

    return deltaRot;
}

}