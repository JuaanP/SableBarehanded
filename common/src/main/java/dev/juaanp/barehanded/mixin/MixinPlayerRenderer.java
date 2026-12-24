package dev.juaanp.barehanded.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.juaanp.barehanded.client.handler.ClientRenderState;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = PlayerRenderer.class, priority = 10)
public class MixinPlayerRenderer {

@Unique private boolean barehanded_didPushRight = false;
@Unique private boolean barehanded_didPushLeft = false;

@Inject(method = "renderRightHand", at = @At("HEAD"))
private void barehanded_gatekeepRightHand(PoseStack poseStack, MultiBufferSource buffer, int combinedLight, AbstractClientPlayer player, CallbackInfo ci) {
    barehanded_didPushRight = ClientRenderState.shouldHideFirstPersonBody(player);
    if (barehanded_didPushRight) {
        poseStack.pushPose();
        poseStack.scale(0.001F, 0.001F, 0.001F);
    }
}

@Inject(method = "renderRightHand", at = @At("RETURN"))
private void barehanded_gatekeepRightHandReturn(PoseStack poseStack, MultiBufferSource buffer, int combinedLight, AbstractClientPlayer player, CallbackInfo ci) {
    if (barehanded_didPushRight) {
        poseStack.popPose();
        barehanded_didPushRight = false;
    }
}

@Inject(method = "renderLeftHand", at = @At("HEAD"))
private void barehanded_gatekeepLeftHand(PoseStack poseStack, MultiBufferSource buffer, int combinedLight, AbstractClientPlayer player, CallbackInfo ci) {
    barehanded_didPushLeft = ClientRenderState.shouldHideFirstPersonBody(player);
    if (barehanded_didPushLeft) {
        poseStack.pushPose();
        poseStack.scale(0.001F, 0.001F, 0.001F);
    }
}

@Inject(method = "renderLeftHand", at = @At("RETURN"))
private void barehanded_gatekeepLeftHandReturn(PoseStack poseStack, MultiBufferSource buffer, int combinedLight, AbstractClientPlayer player, CallbackInfo ci) {
    if (barehanded_didPushLeft) {
        poseStack.popPose();
        barehanded_didPushLeft = false;
    }
}

}