package dev.juaanp.barehanded.client.handler;

import dev.juaanp.barehanded.client.ClientAssemblyTracker;
import dev.juaanp.barehanded.client.ClientGrabSession;
import dev.juaanp.barehanded.client.ClientPayloadHandler;
import dev.juaanp.barehanded.config.ClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

public class ThirdPersonAnimationHandler {

public static void applyGrabPose(LivingEntity entity, ModelPart rightArm, ModelPart leftArm, ModelPart rightSleeve, ModelPart leftSleeve, float swimAmount, float partialTick) {
if (!(entity instanceof Player player)) return;

    if (ClientConfig.INSTANCE.hideThirdPersonArms || ClientConfig.INSTANCE.hideHandsWhileGrabbing) return;

    boolean isLocalPlayer = player == Minecraft.getInstance().player;
    boolean isGrabbing = ClientPayloadHandler.GRABBING_PLAYERS.contains(player.getUUID());
    boolean isAssemblingNetwork = ClientPayloadHandler.ASSEMBLING_PLAYERS.contains(player.getUUID());

    if (isLocalPlayer) {
        isGrabbing = isGrabbing || (ClientGrabSession.isHoldingGrab && !ClientGrabSession.isWaitingForGrabSync) || ClientAssemblyTracker.isActive();
    } else if (isAssemblingNetwork) {
        isGrabbing = true;
    }

    if (!isGrabbing) return;

    player.yBodyRot = player.yHeadRot;
    player.yBodyRotO = player.yHeadRotO;

    float progress = 1.0F;
    if (isLocalPlayer && ClientAssemblyTracker.isActive()) {
        progress = ClientAssemblyTracker.smoothPullIntensity;
    }

    float targetRotX = (float) Math.toRadians(-90.0) * progress;
    float targetRotY = 0.0F;
    float targetRotZ = 0.0F;

    if (swimAmount > 0.0F) {
        targetRotX += swimAmount * ((float) Math.PI / 2F);
    }

    rightArm.xRot = Mth.lerp(progress, rightArm.xRot, targetRotX);
    rightArm.yRot = targetRotY;
    rightArm.zRot = targetRotZ;

    leftArm.xRot = Mth.lerp(progress, leftArm.xRot, targetRotX);
    leftArm.yRot = targetRotY;
    leftArm.zRot = targetRotZ;

    float swingProgress = player.getAttackAnim(partialTick);
    if (swingProgress > 0.0F && progress > 0.0F) {
        net.minecraft.world.entity.HumanoidArm swingingArm =
                (player.swingingArm == null || player.swingingArm == net.minecraft.world.InteractionHand.MAIN_HAND)
                        ? player.getMainArm()
                        : player.getMainArm().getOpposite();
        boolean swingRight = (swingingArm == net.minecraft.world.entity.HumanoidArm.RIGHT);
        float side = swingRight ? 1.0F : -1.0F;
        ModelPart activeArm = swingRight ? rightArm : leftArm;

        float sinSwing = Mth.sin(swingProgress * (float) Math.PI);
        float sqrtSin = Mth.sin(Mth.sqrt(swingProgress) * (float) Math.PI);

        activeArm.xRot -= (float) Math.toRadians(35.0) * sqrtSin * progress;
        activeArm.yRot -= side * (float) Math.toRadians(20.0) * sqrtSin * progress;
        activeArm.zRot += side * (float) Math.toRadians(12.0) * sinSwing * progress;
    }

    rightSleeve.copyFrom(rightArm);
    leftSleeve.copyFrom(leftArm);
}

}