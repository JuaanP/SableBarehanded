package dev.juaanp.barehanded.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.juaanp.barehanded.client.ClientAssemblyTracker;
import dev.juaanp.barehanded.client.ClientGrabSession;
import dev.juaanp.barehanded.client.ClientPayloadHandler;
import dev.juaanp.barehanded.client.handler.ClientRenderState;
import dev.juaanp.barehanded.client.handler.ImmersiveFirstPersonHandRenderer;
import dev.juaanp.barehanded.client.handler.RenderAnimationHandler;
import dev.juaanp.barehanded.config.ClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.lang.ref.WeakReference;

@Mixin(value = ItemInHandRenderer.class, priority = 10)
public class MixinItemInHandRenderer {

@Shadow @Final private EntityRenderDispatcher entityRenderDispatcher;
@Shadow @Final private Minecraft minecraft;

@Unique private static final float VANILLA_HIDE_MULTIPLIER = 3.0F;
@Unique private static final double ARM_DROP_DISTANCE = 1.2D;

@Unique private float transitionProgress = 0.0F;
@Unique private float oldTransitionProgress = 0.0F;
@Unique private WeakReference<LocalPlayer> barehanded_lastPlayer = null;

@Unique
private float barehanded_calculateSmoothStep(float t) {
    return t * t * (3.0F - 2.0F * t);
}

@Unique
private void barehanded_resetTransition(LocalPlayer player) {
    this.transitionProgress = 0.0F;
    this.oldTransitionProgress = 0.0F;
    this.barehanded_lastPlayer = player != null ? new WeakReference<>(player) : null;
}

@Inject(method = "tick", at = @At("TAIL"))
private void onTick(CallbackInfo ci) {
    LocalPlayer player = this.minecraft.player;
    LocalPlayer prevPlayer = this.barehanded_lastPlayer != null ? this.barehanded_lastPlayer.get() : null;
    if (player == null || this.minecraft.level == null || player != prevPlayer || ClientRenderState.consumeArmTransitionReset()) {
        barehanded_resetTransition(player);
        if (player == null || this.minecraft.level == null) {
            return;
        }
    }

    this.oldTransitionProgress = this.transitionProgress;

    boolean isGrabbing =
            ClientPayloadHandler.GRABBING_PLAYERS.contains(player.getUUID()) ||
                    (ClientGrabSession.isHoldingGrab && !ClientGrabSession.isWaitingForGrabSync) ||
                    ClientAssemblyTracker.isActive();

    float speed = (float) ClientConfig.INSTANCE.armTransitionSpeed;
    if (!Float.isFinite(speed) || speed <= 0.0F) {
        speed = 0.13F;
    }
    if (isGrabbing) {
        this.transitionProgress += speed;
    } else {
        this.transitionProgress -= speed;
    }
    this.transitionProgress = Mth.clamp(this.transitionProgress, 0.0F, 1.0F);
}

@Inject(method = "renderHandsWithItems", at = @At("HEAD"))
private void barehanded_onRenderHandsWithItems(float partialTicks, PoseStack poseStack, MultiBufferSource.BufferSource buffer, LocalPlayer player, int combinedLight, CallbackInfo ci) {
    LocalPlayer prevPlayer = this.barehanded_lastPlayer != null ? this.barehanded_lastPlayer.get() : null;
    if (player != prevPlayer || ClientRenderState.consumeArmTransitionReset()) {
        barehanded_resetTransition(player);
    }

    float t = Mth.lerp(partialTicks, this.oldTransitionProgress, this.transitionProgress);
    int charge = ClientAssemblyTracker.assemblyChargeTicks;

    if (charge > 0 && ClientAssemblyTracker.smoothPullIntensity > 0.01F && player.getMainHandItem().isEmpty()) {
        float maxTicks = Math.max(1.0F, (float) ClientAssemblyTracker.currentRequiredAssemblyTicks);
        float progress = Math.min((float) charge / maxTicks, 1.0F);

        float visualThreshold = (float) ClientConfig.INSTANCE.visualShakeThreshold;
        if (progress >= visualThreshold) {
            float pullFactor = ClientAssemblyTracker.smoothPullIntensity;
            float shakeIntensity = progress * pullFactor * (float) ClientConfig.INSTANCE.assemblyShakeMultiplier;

            if (shakeIntensity > 0.001F) {
                float time = player.tickCount + partialTicks;
                poseStack.translate(
                        Mth.sin(time * (float) ClientConfig.INSTANCE.shakeFrequencyX) * shakeIntensity,
                        Mth.cos(time * (float) ClientConfig.INSTANCE.shakeFrequencyY) * shakeIntensity,
                        Mth.sin(time * (float) ClientConfig.INSTANCE.shakeFrequencyZ) * shakeIntensity
                );
            }
        }
    }

if (t <= 0.0F || player.isInvisible()) {
ClientRenderState.lastFirstPersonEase = 0.0F;
return;
}
if (ClientConfig.INSTANCE.hideFirstPersonArms && !ClientConfig.INSTANCE.hideHandsWhileGrabbing) {
ClientRenderState.lastFirstPersonEase = 0.0F;
return;
}
float ease = barehanded_calculateSmoothStep(t);
ClientRenderState.lastFirstPersonEase = ease;
float vanillaT = Mth.clamp(t * VANILLA_HIDE_MULTIPLIER, 0.0F, 1.0F);
boolean renderedImmersive = ImmersiveFirstPersonHandRenderer.renderFirstPersonHands(
player, partialTicks, poseStack, buffer, combinedLight, this.entityRenderDispatcher, ease
);
if (!renderedImmersive) {
float rawAttackAnim = player.getAttackAnim(partialTicks);
float attackAnim = Float.isFinite(rawAttackAnim) ? Mth.clamp(rawAttackAnim, 0.0F, 1.0F) : 0.0F;
float mainSwing = (player.swingingArm == null || player.swingingArm == InteractionHand.MAIN_HAND) ? attackAnim : 0.0F;
float offSwing = player.swingingArm == InteractionHand.OFF_HAND ? attackAnim : 0.0F;
poseStack.pushPose();
try {
poseStack.translate(0.0D, -(1.0F - ease) * ARM_DROP_DISTANCE, 0.0D);
RenderAnimationHandler.renderGrabArm(
player, InteractionHand.MAIN_HAND, mainSwing, 0.0F,
player.getMainHandItem(), poseStack, buffer, combinedLight, this.entityRenderDispatcher, ease);
RenderAnimationHandler.renderGrabArm(
player, InteractionHand.OFF_HAND, offSwing, 0.0F,
player.getOffhandItem(), poseStack, buffer, combinedLight, this.entityRenderDispatcher, ease);
} finally {
poseStack.popPose();
}
}
float vanillaEase = barehanded_calculateSmoothStep(vanillaT);
poseStack.translate(0.0D, -vanillaEase * ARM_DROP_DISTANCE, 0.0D);
}

}