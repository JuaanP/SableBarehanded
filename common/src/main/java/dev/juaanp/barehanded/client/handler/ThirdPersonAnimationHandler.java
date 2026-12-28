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

public class ThirdPersonAnimationHandler {


public static void applyGrabPose(LivingEntity entity, ModelPart rightArm, ModelPart leftArm, ModelPart rightSleeve, ModelPart leftSleeve, float swimAmount, float partialTick) {
    if (rightArm == null || leftArm == null || rightSleeve == null || leftSleeve == null) return;

    // Always reset arm stretch on the shared PlayerModel so non-pulling players never stay stretched.
    rightArm.yScale = 1.0F;
    leftArm.yScale = 1.0F;
    rightSleeve.yScale = 1.0F;
    leftSleeve.yScale = 1.0F;

    if (!(entity instanceof Player player)) return;
    if (ClientConfig.INSTANCE == null) return;
    if (ClientConfig.INSTANCE.hideThirdPersonArms || ClientConfig.INSTANCE.hideHandsWhileGrabbing) return;
    if (player.getUUID() == null) return;

    Minecraft mc = Minecraft.getInstance();
    boolean isLocalPlayer = mc != null && player == mc.player;
    boolean isGrabbing = ClientPayloadHandler.GRABBING_PLAYERS.contains(player.getUUID());
    boolean isAssembling = false;
    float pullIntensity = 0.0F;
    float chargeProgress = 0.0F;

    if (isLocalPlayer) {
        if (ClientAssemblyTracker.isActive()) {
            isAssembling = true;
            isGrabbing = true;
            float rawPull = ClientAssemblyTracker.smoothPullIntensity;
            pullIntensity = Float.isFinite(rawPull) ? Mth.clamp(rawPull, 0.0F, 1.0F) : 0.0F;
            float maxTicks = Math.max(1.0F, (float) ClientAssemblyTracker.currentRequiredAssemblyTicks);
            chargeProgress = Mth.clamp((float) ClientAssemblyTracker.assemblyChargeTicks / maxTicks, 0.0F, 1.0F);
        } else {
            isGrabbing = isGrabbing || (ClientGrabSession.isHoldingGrab && !ClientGrabSession.isWaitingForGrabSync);
        }
    } else {
        ClientPayloadHandler.RemoteAssemblyState remote = ClientPayloadHandler.getRemoteAssemblyState(player.getUUID());
        if (remote != null) {
            isAssembling = true;
            isGrabbing = true;
            pullIntensity = remote.pullIntensity();
            chargeProgress = remote.chargeProgress();
        } else if (ClientPayloadHandler.ASSEMBLING_PLAYERS.contains(player.getUUID())) {
            isAssembling = true;
            isGrabbing = true;
            pullIntensity = 0.5F;
        }
    }

    if (!isGrabbing) return;

    if (!player.isFallFlying() && !player.isAutoSpinAttack() && !player.isSleeping()) {
        player.yBodyRot = player.yHeadRot;
        player.yBodyRotO = player.yHeadRotO;
    }

    float progress = 1.0F;
    if (isAssembling) {
        progress = Math.max(0.35F, pullIntensity);
    }

    float safeSwim = Float.isFinite(swimAmount) ? Mth.clamp(swimAmount, 0.0F, 1.0F) : 0.0F;
    float safePartial = Float.isFinite(partialTick) ? partialTick : 0.0F;

    boolean appliedImmersive = isLocalPlayer
            && ImmersiveHandGrabState.applyThirdPersonArmAim(player, rightArm, leftArm, progress, safeSwim, safePartial);
    if (!appliedImmersive) {
        float pitchRad = (float) Math.toRadians(Mth.clamp(player.getXRot(), -65.0F, 65.0F)) * 0.75F;
        float targetRotX = ((float) Math.toRadians(-90.0) + pitchRad) * progress;
        if (safeSwim > 0.0F) {
            targetRotX += safeSwim * ((float) Math.PI / 2.0F);
        }
        rightArm.xRot = Mth.lerp(progress, rightArm.xRot, targetRotX);
        rightArm.yRot = -0.10F * progress;
        rightArm.zRot = 0.0F;
        leftArm.xRot = Mth.lerp(progress, leftArm.xRot, targetRotX);
        leftArm.yRot = 0.10F * progress;
        leftArm.zRot = 0.0F;
        if (isLocalPlayer) {
            ImmersiveHandGrabState.applyThirdPersonContinuousOffsets(rightArm, leftArm);
        }
    }

    // Visible arm stretching and straining shake during block pulling (third person and remote players).
    if (isAssembling && pullIntensity > 0.01F) {
        float stretchScale = 1.0F + pullIntensity * (0.14F + 0.06F * chargeProgress);
        rightArm.yScale = stretchScale;
        leftArm.yScale = stretchScale;

        float visualThreshold = (float) ClientConfig.INSTANCE.visualShakeThreshold;
        float strain = (chargeProgress >= visualThreshold && pullIntensity >= 0.45F)
                ? (0.40F + 0.60F * chargeProgress)
                : 0.0F;
        float shakeAmp = pullIntensity * strain * (float) ClientConfig.INSTANCE.assemblyShakeMultiplier;
        if (shakeAmp > 0.0005F) {
            float time = player.tickCount + safePartial;
            float fx = (float) ClientConfig.INSTANCE.shakeFrequencyX * 1.15F;
            float fy = (float) ClientConfig.INSTANCE.shakeFrequencyY * 1.15F;
            float fz = (float) ClientConfig.INSTANCE.shakeFrequencyZ * 1.15F;
            float rotShake = shakeAmp * 2.8F;
            rightArm.xRot += Mth.sin(time * fx) * rotShake;
            rightArm.yRot += Mth.cos(time * fy) * rotShake * 0.75F;
            rightArm.zRot += Mth.sin(time * fz) * rotShake * 0.65F;
            leftArm.xRot += Mth.sin(time * fx + 1.3F) * rotShake;
            leftArm.yRot += Mth.cos(time * fy + 1.7F) * rotShake * 0.75F;
            leftArm.zRot += Mth.sin(time * fz + 2.1F) * rotShake * 0.65F;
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
