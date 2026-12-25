package dev.juaanp.barehanded.client.handler;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.juaanp.barehanded.config.ClientConfig;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Renders the custom first-person grabbing arm with smooth transition, swing blending, and state restoration.
 */
public class RenderAnimationHandler {

    /**
     * Renders a single grabbing arm in first-person, safely restoring pose stack and player model state.
     */
    public static void renderGrabArm(
        AbstractClientPlayer player, InteractionHand hand,
        float swingProgress, float equippedProgress, ItemStack stack, PoseStack poseStack, MultiBufferSource buffer,
        int combinedLight, EntityRenderDispatcher dispatcher, float ease) {

    if (player == null || hand == null || poseStack == null || buffer == null || dispatcher == null) return;
    if (ClientConfig.INSTANCE == null || ClientConfig.INSTANCE.hideFirstPersonArms || ClientConfig.INSTANCE.hideHandsWhileGrabbing) return;
    if (stack == null) stack = ItemStack.EMPTY;
    float safeEase = Float.isFinite(ease) ? Mth.clamp(ease, 0.0F, 1.0F) : 0.0F;
    float safeEquipped = Float.isFinite(equippedProgress) ? equippedProgress : 0.0F;
    float safeSwing = Float.isFinite(swingProgress) ? Mth.clamp(swingProgress, 0.0F, 1.0F) : 0.0F;
    ease = safeEase; equippedProgress = safeEquipped; swingProgress = safeSwing;
    EntityRenderer<? super AbstractClientPlayer> renderer = dispatcher.getRenderer(player);
    if (!(renderer instanceof PlayerRenderer playerRenderer)) return;

    boolean isMainHand = (hand == InteractionHand.MAIN_HAND);
    boolean isVanillaVisible = isMainHand || !stack.isEmpty();
    boolean needsSwapOffset = !stack.isEmpty() || !isVanillaVisible;

    HumanoidArm mainArm = player.getMainArm() != null ? player.getMainArm() : HumanoidArm.RIGHT;
    HumanoidArm arm = isMainHand ? mainArm : mainArm.getOpposite();
    boolean isRight = (arm == HumanoidArm.RIGHT);
    float side = isRight ? 1.0F : -1.0F;

    PoseStack vanillaStack = new PoseStack();
    vanillaStack.translate(side * 0.64F, -0.6F + equippedProgress * -0.6F, -0.72F);
    vanillaStack.mulPose(Axis.YP.rotationDegrees(side * 45.0F));
    vanillaStack.translate(side * -1.0F, 3.6F, 3.5F);
    vanillaStack.mulPose(Axis.ZP.rotationDegrees(side * 120.0F));
    vanillaStack.mulPose(Axis.XP.rotationDegrees(200.0F));
    vanillaStack.mulPose(Axis.YP.rotationDegrees(side * -135.0F));
    vanillaStack.translate(side * 5.6F, 0.0F, 0.0F);
    Matrix4f matVanilla = vanillaStack.last().pose();

    PoseStack customStack = new PoseStack();
    customStack.translate(
            side * (Double.isFinite(ClientConfig.INSTANCE.grabArmOffsetX) ? (float) ClientConfig.INSTANCE.grabArmOffsetX : 0.0F),
            (Double.isFinite(ClientConfig.INSTANCE.grabArmOffsetY) ? (float) ClientConfig.INSTANCE.grabArmOffsetY : 0.0F) + equippedProgress * -0.6F,
            (Double.isFinite(ClientConfig.INSTANCE.grabArmOffsetZ) ? (float) ClientConfig.INSTANCE.grabArmOffsetZ : 0.0F)
    );
    customStack.mulPose(Axis.XP.rotationDegrees(-60.0F));
    customStack.mulPose(Axis.YP.rotationDegrees(side * 5.0F));
    customStack.mulPose(Axis.ZP.rotationDegrees(side * 15.0F));
    customStack.mulPose(Axis.YP.rotationDegrees(side * 200.0F));
    Matrix4f matCustom = customStack.last().pose();

    Vector3f transVanilla = matVanilla.getTranslation(new Vector3f());
    Vector3f transCustom = matCustom.getTranslation(new Vector3f());
    Quaternionf rotVanilla = matVanilla.getNormalizedRotation(new Quaternionf());
    Quaternionf rotCustom = matCustom.getNormalizedRotation(new Quaternionf());

    Vector3f lerpedTrans = transVanilla.lerp(transCustom, ease);
    Quaternionf slerpedRot = rotVanilla.slerp(rotCustom, ease);

    float customArmYOffset = needsSwapOffset ? -(1.0F - ease) * 1.5F : 0.0F;
    float dip = (float) Math.sin(ease * Math.PI);

    poseStack.pushPose();
    try {
        poseStack.translate(lerpedTrans.x(), lerpedTrans.y() - (0.8F * dip) + customArmYOffset, lerpedTrans.z());
        poseStack.mulPose(Axis.XP.rotationDegrees(50.0F * dip));

if (swingProgress > 0.0F) {
float sinSwing = Mth.sin(swingProgress * (float) Math.PI);
float sqrtSin = Mth.sin(Mth.sqrt(swingProgress) * (float) Math.PI);

        if (ease < 1.0F) {
            float swingBlend = swingProgress * (1.0F - ease);
            float swingRotX = Mth.sin(Mth.sqrt(swingProgress) * (float) Math.PI * 2.0F) * 0.3F * swingBlend;
            poseStack.mulPose(Axis.XP.rotation(swingRotX));
        }

        if (ease > 0.0F) {
            poseStack.translate(
                    -side * 0.14F * sqrtSin * ease,
                    0.10F * sinSwing * ease,
                    -0.22F * sqrtSin * ease
            );
            poseStack.mulPose(Axis.XP.rotationDegrees(-28.0F * sqrtSin * ease));
            poseStack.mulPose(Axis.YP.rotationDegrees(side * 18.0F * sqrtSin * ease));
            poseStack.mulPose(Axis.ZP.rotationDegrees(-side * 12.0F * sinSwing * ease));
        }
    }


        poseStack.mulPose(slerpedRot);

        PlayerModel<AbstractClientPlayer> model = playerRenderer.getModel();

        if (model == null) return;

        ModelPart armPart = isRight ? model.rightArm : model.leftArm;
        ModelPart sleevePart = isRight ? model.rightSleeve : model.leftSleeve;
        if (armPart == null || sleevePart == null) return;

        ResourceLocation texture = playerRenderer.getTextureLocation(player);
        if (texture == null) return;

        float oldArmRotX = armPart.xRot;
        float oldArmRotY = armPart.yRot;
        float oldArmRotZ = armPart.zRot;
        float oldArmPosX = armPart.x;
        float oldArmPosY = armPart.y;
        float oldArmPosZ = armPart.z;
        boolean oldArmVisible = armPart.visible;

        float oldSleeveRotX = sleevePart.xRot;
        float oldSleeveRotY = sleevePart.yRot;
        float oldSleeveRotZ = sleevePart.zRot;
        float oldSleevePosX = sleevePart.x;
        float oldSleevePosY = sleevePart.y;
        float oldSleevePosZ = sleevePart.z;
        boolean oldSleeveVisible = sleevePart.visible;

        boolean isSlim = player.getSkin() != null && player.getSkin().model() == net.minecraft.client.resources.PlayerSkin.Model.SLIM;
        float defaultY = isSlim ? 2.5F : 2.0F;
        float defaultX = isRight ? -5.0F : 5.0F;

        boolean prevRenderingCustomArm = ClientRenderState.isRenderingCustomArm;
        try {
            armPart.x = defaultX;
            armPart.y = defaultY;
            armPart.z = 0.0F;
            armPart.xRot = 0.0F;
            armPart.yRot = 0.0F;
            armPart.zRot = 0.0F;
            armPart.visible = true;

            sleevePart.x = defaultX;
            sleevePart.y = defaultY;
            sleevePart.z = 0.0F;
            sleevePart.xRot = 0.0F;
            sleevePart.yRot = 0.0F;
            sleevePart.zRot = 0.0F;
            sleevePart.visible = true;

            ClientRenderState.isRenderingCustomArm = true;

            VertexConsumer solidBuffer = buffer.getBuffer(RenderType.entitySolid(texture));
            armPart.render(poseStack, solidBuffer, combinedLight, OverlayTexture.NO_OVERLAY);

            VertexConsumer translucentBuffer = buffer.getBuffer(RenderType.entityTranslucent(texture));
            sleevePart.render(poseStack, translucentBuffer, combinedLight, OverlayTexture.NO_OVERLAY);
        } finally {
            ClientRenderState.isRenderingCustomArm = prevRenderingCustomArm;

            armPart.x = oldArmPosX;
            armPart.y = oldArmPosY;
            armPart.z = oldArmPosZ;
            armPart.xRot = oldArmRotX;
            armPart.yRot = oldArmRotY;
            armPart.zRot = oldArmRotZ;
            armPart.visible = oldArmVisible;

            sleevePart.x = oldSleevePosX;
            sleevePart.y = oldSleevePosY;
            sleevePart.z = oldSleevePosZ;
            sleevePart.xRot = oldSleeveRotX;
            sleevePart.yRot = oldSleeveRotY;
            sleevePart.zRot = oldSleeveRotZ;
            sleevePart.visible = oldSleeveVisible;
        }
    } finally {
        poseStack.popPose();
    }
}

}