package dev.juaanp.barehanded.client.handler;

import dev.juaanp.barehanded.client.ClientAssemblyTracker;
import dev.juaanp.barehanded.client.ClientGrabSession;
import dev.juaanp.barehanded.client.ClientPayloadHandler;
import dev.juaanp.barehanded.config.ClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * Applies third-person grabbing and swing arm poses to player models.
 */
public class ThirdPersonAnimationHandler {

    /**
     * Poses the player arms forward while grabbing or assembling, blending any active swing animation.
     */
    public static void applyGrabPose(LivingEntity entity, ModelPart rightArm, ModelPart leftArm, ModelPart rightSleeve, ModelPart leftSleeve, float swimAmount, float partialTick) {
        if (!(entity instanceof Player player)) return;
        if (rightArm == null || leftArm == null || rightSleeve == null || leftSleeve == null) return;
        if (ClientConfig.INSTANCE == null) return;
        if (ClientConfig.INSTANCE.hideThirdPersonArms || ClientConfig.INSTANCE.hideHandsWhileGrabbing) return;
        if (player.getUUID() == null) return;

        Minecraft mc = Minecraft.getInstance();
        boolean isLocalPlayer = mc != null && player == mc.player;
        boolean isGrabbing = ClientPayloadHandler.GRABBING_PLAYERS.contains(player.getUUID());
        boolean isAssemblingNetwork = ClientPayloadHandler.ASSEMBLING_PLAYERS.contains(player.getUUID());

        if (isLocalPlayer) {
            isGrabbing = isGrabbing || (ClientGrabSession.isHoldingGrab && !ClientGrabSession.isWaitingForGrabSync) || ClientAssemblyTracker.isActive();
        } else if (isAssemblingNetwork) {
            isGrabbing = true;
        }

if (!isGrabbing) return;
if (!player.isFallFlying() && !player.isAutoSpinAttack() && !player.isSleeping()) {
player.yBodyRot = player.yHeadRot;
player.yBodyRotO = player.yHeadRotO;
}
float progress = 1.0F;
if (isLocalPlayer && ClientAssemblyTracker.isActive()) {
float rawProgress = ClientAssemblyTracker.smoothPullIntensity;
progress = Float.isFinite(rawProgress) ? Mth.clamp(rawProgress, 0.0F, 1.0F) : 1.0F;
}

        float safeSwim = Float.isFinite(swimAmount) ? Mth.clamp(swimAmount, 0.0F, 1.0F) : 0.0F;
        float safePartial = Float.isFinite(partialTick) ? partialTick : 0.0F;

boolean appliedImmersive = isLocalPlayer
&& ImmersiveHandGrabState.applyThirdPersonArmAim(player, rightArm, leftArm, progress, safeSwim, safePartial);
if (!appliedImmersive) {
float targetRotX = (float) Math.toRadians(-90.0) * progress;
if (safeSwim > 0.0F) {
targetRotX += safeSwim * ((float) Math.PI / 2.0F);
}
rightArm.xRot = Mth.lerp(progress, rightArm.xRot, targetRotX);
rightArm.yRot = 0.0F;
rightArm.zRot = 0.0F;
leftArm.xRot = Mth.lerp(progress, leftArm.xRot, targetRotX);
leftArm.yRot = 0.0F;
leftArm.zRot = 0.0F;
if (isLocalPlayer) {
ImmersiveHandGrabState.applyThirdPersonContinuousOffsets(rightArm, leftArm);
}
}
        float rawSwing = player.getAttackAnim(safePartial);
        float swingProgress = Float.isFinite(rawSwing) ? Mth.clamp(rawSwing, 0.0F, 1.0F) : 0.0F;
        if (swingProgress > 0.0F && progress > 0.0F) {
            HumanoidArm mainArm = player.getMainArm() != null ? player.getMainArm() : HumanoidArm.RIGHT;
            HumanoidArm swingingArm = (player.swingingArm == null || player.swingingArm == InteractionHand.MAIN_HAND)
                    ? mainArm
                    : mainArm.getOpposite();
            boolean swingRight = (swingingArm == HumanoidArm.RIGHT);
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
