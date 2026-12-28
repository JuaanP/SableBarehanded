package dev.juaanp.barehanded.client;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.mojang.math.Axis;
import dev.juaanp.barehanded.config.ClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.List;

public class AnimationStyleOnboardingScreen extends Screen {
private static final int GL_DEPTH_BUFFER_BIT = 256;
private static final double MODEL_ARM_REACH_BLOCKS = 12.0 / 16.0;
private static boolean promptedThisSession = false;
private final Screen parent;
private final long openedNanos;
private PlayerModel< ? > previewModel;
private ResourceLocation previewSkinTexture;
private boolean previewSkinSlim;
private int panelX;
private int panelY;
private int panelW;
private int panelH;
private int cardW;
private int cardH;
private int leftCardX;
private int rightCardX;
private int cardY;

public AnimationStyleOnboardingScreen(Screen parent) {
super(Component.translatable("screen.barehanded.animation_style.title"));
this.parent = parent;
this.openedNanos = System.nanoTime();
}

public static void tryShowOnTitleScreen(Minecraft mc) {
if (mc == null || promptedThisSession) {
return;
}
if (ClientConfig.INSTANCE.animationStylePromptVersion >= ClientConfig.ANIMATION_STYLE_PROMPT_VERSION) {
promptedThisSession = true;
return;
}
if (mc.screen instanceof TitleScreen && mc.getOverlay() == null) {
promptedThisSession = true;
mc.setScreen(new AnimationStyleOnboardingScreen(mc.screen));
}
}

@Override
protected void init() {
this.panelW = Math.min(460, this.width - 20);
this.panelH = Math.min(276, this.height - 20);
this.panelX = (this.width - this.panelW) / 2;
this.panelY = (this.height - this.panelH) / 2;
int gap = 12;
this.cardW = (this.panelW - 24 - gap) / 2;
this.cardH = this.panelH - 80;
this.leftCardX = this.panelX + 12;
this.rightCardX = this.leftCardX + this.cardW + gap;
this.cardY = this.panelY + 46;
int btnW = this.cardW - 16;
int btnH = 20;
int btnY = this.cardY + this.cardH - btnH - 8;
this.addRenderableWidget(Button.builder(
Component.translatable("screen.barehanded.animation_style.vanilla.button"),
b -> selectStyle(false)
).bounds(this.leftCardX + 8, btnY, btnW, btnH).build());
this.addRenderableWidget(Button.builder(
Component.translatable("screen.barehanded.animation_style.immersive.button"),
b -> selectStyle(true)
).bounds(this.rightCardX + 8, btnY, btnW, btnH).build());
ensurePreviewAssets();
}

private void ensurePreviewAssets() {
if (this.previewModel != null || this.minecraft == null) {
return;
}
PlayerSkin skin = this.minecraft.getSkinManager().getInsecureSkin(this.minecraft.getGameProfile());
this.previewSkinTexture = skin != null ? skin.texture() : DefaultPlayerSkin.getDefaultTexture();
this.previewSkinSlim = skin != null && skin.model() == PlayerSkin.Model.SLIM;
this.previewModel = new PlayerModel< >(
this.minecraft.getEntityModels().bakeLayer(this.previewSkinSlim ? ModelLayers.PLAYER_SLIM : ModelLayers.PLAYER),
this.previewSkinSlim
);
}

private void selectStyle(boolean immersive) {
ClientConfig.INSTANCE.experimentalImmersiveHandGrabbing = immersive;
ClientConfig.INSTANCE.animationStylePromptVersion = ClientConfig.ANIMATION_STYLE_PROMPT_VERSION;
ClientConfig.save();
if (this.minecraft != null) {
this.minecraft.setScreen(this.parent);
}
}

@Override
public void onClose() {
ClientConfig.INSTANCE.animationStylePromptVersion = ClientConfig.ANIMATION_STYLE_PROMPT_VERSION;
ClientConfig.save();
if (this.minecraft != null) {
this.minecraft.setScreen(this.parent);
}
}

@Override
public boolean mouseClicked(double mouseX, double mouseY, int button) {
if (super.mouseClicked(mouseX, mouseY, button)) {
return true;
}
if (button == 0) {
if (isInside(mouseX, mouseY, this.leftCardX, this.cardY, this.cardW, this.cardH)) {
selectStyle(false);
return true;
}
if (isInside(mouseX, mouseY, this.rightCardX, this.cardY, this.cardW, this.cardH)) {
selectStyle(true);
return true;
}
}
return false;
}

private static boolean isInside(double mx, double my, int x, int y, int w, int h) {
return mx >= x && mx <= x + w && my >= y && my <= y + h;
}

@Override
public void renderBackground(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
super.renderBackground(guiGraphics, mouseX, mouseY, partialTick);
drawOutline(guiGraphics, this.panelX - 1, this.panelY - 1, this.panelW + 2, this.panelH + 2, 0x40FFFFFF);
guiGraphics.fill(this.panelX, this.panelY, this.panelX + this.panelW, this.panelY + this.panelH, 0x40000000);
guiGraphics.drawCenteredString(this.font, this.title, this.width / 2, this.panelY + 12, 0xFFFFFFFF);
Component subtitle = Component.translatable("screen.barehanded.animation_style.subtitle");
guiGraphics.drawCenteredString(this.font, subtitle, this.width / 2, this.panelY + 27, 0xFFCCCCCC);
float timeSec = (float) ((System.nanoTime() - this.openedNanos) * 1.0e-9);
boolean leftHover = isInside(mouseX, mouseY, this.leftCardX, this.cardY, this.cardW, this.cardH);
boolean rightHover = isInside(mouseX, mouseY, this.rightCardX, this.cardY, this.cardW, this.cardH);
renderCard(
guiGraphics,
this.leftCardX,
this.cardY,
this.cardW,
this.cardH,
Component.translatable("screen.barehanded.animation_style.vanilla.title"),
Component.translatable("screen.barehanded.animation_style.vanilla.desc"),
false,
leftHover,
timeSec
);
renderCard(
guiGraphics,
this.rightCardX,
this.cardY,
this.cardW,
this.cardH,
Component.translatable("screen.barehanded.animation_style.immersive.title"),
Component.translatable("screen.barehanded.animation_style.immersive.desc"),
true,
rightHover,
timeSec
);
Component footer = Component.translatable("screen.barehanded.animation_style.footer");
guiGraphics.drawCenteredString(this.font, footer, this.width / 2, this.panelY + this.panelH - 18, 0xFFAAAAAA);
}

private static void drawOutline(GuiGraphics g, int x, int y, int w, int h, int color) {
g.fill(x, y, x + w, y + 1, color);
g.fill(x, y + h - 1, x + w, y + h, color);
g.fill(x, y + 1, x + 1, y + h - 1, color);
g.fill(x + w - 1, y + 1, x + w, y + h - 1, color);
}

@Override
public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
super.render(guiGraphics, mouseX, mouseY, partialTick);
}

private void renderCard(
GuiGraphics guiGraphics,
int x,
int y,
int w,
int h,
Component heading,
Component description,
boolean immersive,
boolean hovered,
float timeSec
) {
int borderColor = hovered ? 0xFFFFFFFF : 0x33FFFFFF;
int bgColor = hovered ? 0x50222222 : 0x28000000;
guiGraphics.fill(x, y, x + w, y + h, bgColor);
drawOutline(guiGraphics, x - 1, y - 1, w + 2, h + 2, borderColor);
guiGraphics.drawCenteredString(this.font, heading, x + w / 2, y + 7, 0xFFFFFFFF);
int vpX = x + 8;
int vpY = y + 20;
int vpW = w - 16;
int vpH = Math.max(78, h - 84);
renderPreviewViewport(guiGraphics, vpX, vpY, vpW, vpH, immersive, timeSec);
int descY = vpY + vpH + 6;
List< FormattedCharSequence > lines = this.font.split(description, w - 16);
int maxLines = Math.min(3, lines.size());
for (int i = 0; i < maxLines; i++) {
guiGraphics.drawCenteredString(this.font, lines.get(i), x + w / 2, descY + i * 10, 0xFFDDDDDD);
}
}

private void renderPreviewViewport(
GuiGraphics guiGraphics,
int x,
int y,
int w,
int h,
boolean immersive,
float timeSec
) {
guiGraphics.fillGradient(x, y, x + w, y + h, 0x38000000, 0x48000000);
guiGraphics.fill(x, y + (int) (h * 0.74F), x + w, y + h, 0x18000000);
drawOutline(guiGraphics, x - 1, y - 1, w + 2, h + 2, 0x33FFFFFF);
if (this.minecraft == null) {
return;
}
ensurePreviewAssets();
guiGraphics.flush();
double guiScale = this.minecraft.getWindow().getGuiScale();
int fbTotalW = this.minecraft.getWindow().getWidth();
int fbTotalH = this.minecraft.getWindow().getHeight();
int vpFbX = Math.max(0, (int) Math.round(x * guiScale));
int vpFbW = Math.max(1, (int) Math.round(w * guiScale));
int vpFbH = Math.max(1, (int) Math.round(h * guiScale));
int vpFbY = Math.max(0, fbTotalH - (int) Math.round((y + h) * guiScale));
Matrix4fStack mvStack = RenderSystem.getModelViewStack();
RenderSystem.backupProjectionMatrix();
mvStack.pushMatrix();
try {
RenderSystem.viewport(vpFbX, vpFbY, vpFbW, vpFbH);
RenderSystem.enableScissor(vpFbX, vpFbY, vpFbW, vpFbH);
RenderSystem.enableDepthTest();
RenderSystem.depthMask(true);
RenderSystem.clear(256, Minecraft.ON_OSX);
Lighting.setupFor3DItems();
Matrix4f persp = new Matrix4f().setPerspective(
(float) Math.toRadians(70.0),
(float) vpFbW / (float) vpFbH,
0.05F,
50.0F
);
RenderSystem.setProjectionMatrix(persp, VertexSorting.DISTANCE_TO_ORIGIN);
mvStack.identity();
RenderSystem.applyModelViewMatrix();
float scrollWave = 0.5F - 0.5F * Mth.cos(timeSec * 1.45F);
float easedScroll = scrollWave * scrollWave * (3.0F - 2.0F * scrollWave);
float scrollVel = Mth.sin(timeSec * 1.45F);
float zPos = Mth.lerp(easedScroll, -1.62F, -2.85F);
float yPos = Mth.lerp(easedScroll, -0.02F, 0.06F) + Mth.sin(timeSec * 2.1F) * 0.012F;
float rotY = 18.0F + Mth.sin(timeSec * 0.9F) * 2.5F;
float rotX = 10.0F - scrollVel * 4.0F;
float rotZ = Mth.cos(timeSec * 0.9F) * 1.5F;
Vector3f blockCenter = new Vector3f(0.0F, yPos, zPos);
Quaternionf blockRot = new Quaternionf()
.rotateY((float) Math.toRadians(rotY))
.rotateX((float) Math.toRadians(rotX))
.rotateZ((float) Math.toRadians(rotZ));
MultiBufferSource.BufferSource buffer = guiGraphics.bufferSource();
PoseStack blockPose = new PoseStack();
blockPose.translate(blockCenter.x, blockCenter.y, blockCenter.z);
blockPose.mulPose(blockRot);
blockPose.translate(-0.5F, -0.5F, -0.5F);
this.minecraft.getBlockRenderer().renderSingleBlock(
Blocks.CRAFTING_TABLE.defaultBlockState(),
blockPose,
buffer,
LightTexture.FULL_BRIGHT,
OverlayTexture.NO_OVERLAY
);
buffer.endBatch();
RenderSystem.clear(256, Minecraft.ON_OSX);
if (this.previewModel != null && this.previewSkinTexture != null) {
if (immersive) {
float closeFactor = 1.0F - easedScroll;
Vector3f leftTarget = findCubeGraspPoint(blockCenter, blockRot, -1.0F);
Vector3f rightTarget = findCubeGraspPoint(blockCenter, blockRot, 1.0F);
Vector3f leftNorm = new Vector3f(leftTarget).sub(blockCenter).normalize();
Vector3f rightNorm = new Vector3f(rightTarget).sub(blockCenter).normalize();
renderImmersivePreviewArm(buffer, false, leftTarget, leftNorm, closeFactor);
renderImmersivePreviewArm(buffer, true, rightTarget, rightNorm, closeFactor);
} else {
renderVanillaPreviewArm(buffer, false);
renderVanillaPreviewArm(buffer, true);
}
}
buffer.endBatch();
} finally {
mvStack.popMatrix();
RenderSystem.applyModelViewMatrix();
RenderSystem.disableScissor();
RenderSystem.viewport(0, 0, fbTotalW, fbTotalH);
RenderSystem.restoreProjectionMatrix();
Lighting.setupForFlatItems();
}
}

private static Vector3f findCubeGraspPoint(Vector3f center, Quaternionf rot, float side) {
Vector3f localDir = new Vector3f(side * 0.88F, -0.08F, 0.45F).normalize();
Quaternionf invRot = new Quaternionf(rot).invert();
localDir.rotate(invRot);
float maxAxis = Math.max(Math.abs(localDir.x), Math.max(Math.abs(localDir.y), Math.abs(localDir.z)));
if (maxAxis > 1.0e-4F) {
localDir.mul(0.5F / maxAxis);
}
localDir.rotate(rot).add(center);
return localDir;
}

private void renderVanillaPreviewArm(MultiBufferSource buffer, boolean isRight) {
float side = isRight ? 1.0F : -1.0F;
PoseStack customStack = new PoseStack();
customStack.translate(side * 0.18F, -0.60F, -0.20F);
customStack.mulPose(Axis.XP.rotationDegrees(-60.0F));
customStack.mulPose(Axis.YP.rotationDegrees(side * 5.0F));
customStack.mulPose(Axis.ZP.rotationDegrees(side * 15.0F));
customStack.mulPose(Axis.YP.rotationDegrees(side * 200.0F));
Matrix4f matCustom = customStack.last().pose();
Vector3f transCustom = matCustom.getTranslation(new Vector3f());
Quaternionf rotCustom = matCustom.getNormalizedRotation(new Quaternionf());
PoseStack pose = new PoseStack();
pose.translate(transCustom.x(), transCustom.y(), transCustom.z());
pose.mulPose(rotCustom);
ModelPart arm = isRight ? this.previewModel.rightArm : this.previewModel.leftArm;
ModelPart sleeve = isRight ? this.previewModel.rightSleeve : this.previewModel.leftSleeve;
float defaultY = this.previewSkinSlim ? 2.5F : 2.0F;
float defaultX = isRight ? -5.0F : 5.0F;
arm.x = defaultX;
arm.y = defaultY;
arm.z = 0.0F;
arm.xRot = 0.0F;
arm.yRot = 0.0F;
arm.zRot = 0.0F;
arm.xScale = 1.0F;
arm.yScale = 1.0F;
arm.zScale = 1.0F;
arm.visible = true;
sleeve.copyFrom(arm);
sleeve.visible = true;
VertexConsumer vc = buffer.getBuffer(RenderType.entityTranslucent(this.previewSkinTexture));
arm.render(pose, vc, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
sleeve.render(pose, vc, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
}

private void renderImmersivePreviewArm(
MultiBufferSource buffer,
boolean isRight,
Vector3f targetHandView,
Vector3f normView,
float closeFactor
) {
float side = isRight ? 1.0F : -1.0F;
float shX = Mth.lerp(closeFactor, 0.34F, 0.38F);
float shY = Mth.lerp(closeFactor, -0.50F, -0.47F);
float shZ = Mth.lerp(closeFactor, -0.28F, -0.16F);
Vector3f shoulderView = new Vector3f(side * shX, shY, shZ);
Vector3f armVec = new Vector3f(targetHandView).sub(shoulderView);
float dist = armVec.length();
if (!Float.isFinite(dist) || dist < 0.08F) {
return;
}
Vector3f dir = new Vector3f(armVec).div(dist);
double vanillaLen = MODEL_ARM_REACH_BLOCKS;
double targetStretchLen = Math.min(dist, 1.45);
double visualLen = Mth.lerp(0.06, vanillaLen, targetStretchLen);
float scaleY = (float) Mth.clamp(visualLen / vanillaLen, 0.85, 1.12);
double renderedLen = vanillaLen * scaleY;
Vector3f originView = new Vector3f(shoulderView);
if (dist < renderedLen) {
originView.fma((float) (dist - renderedLen), dir);
}
Vector3f yAxis = new Vector3f(dir).normalize();
Vector3f desiredTop = new Vector3f(
normView.x * 0.45F + side * 0.18F,
0.65F + normView.y * 0.45F,
normView.z * 0.45F
);
Vector3f zAxis = new Vector3f(-desiredTop.x, -desiredTop.y, -desiredTop.z);
float dotYZ = zAxis.dot(yAxis);
zAxis.fma(-dotYZ, yAxis);
if (zAxis.lengthSquared() < 1.0e-5F) {
zAxis.set(0.0F, -1.0F, 0.0F);
zAxis.fma(-zAxis.dot(yAxis), yAxis);
}
zAxis.normalize();
Vector3f xAxis = new Vector3f(yAxis).cross(zAxis).normalize();
zAxis.set(xAxis).cross(yAxis).normalize();
Matrix3f rotMat = new Matrix3f(
xAxis.x, xAxis.y, xAxis.z,
yAxis.x, yAxis.y, yAxis.z,
zAxis.x, zAxis.y, zAxis.z
);
Quaternionf quat = new Quaternionf().setFromNormalized(rotMat);
ModelPart arm = isRight ? this.previewModel.rightArm : this.previewModel.leftArm;
ModelPart sleeve = isRight ? this.previewModel.rightSleeve : this.previewModel.leftSleeve;
arm.x = 0.0F;
arm.y = 0.0F;
arm.z = 0.0F;
arm.xRot = 0.0F;
arm.yRot = 0.0F;
arm.zRot = 0.0F;
arm.xScale = 1.0F;
arm.yScale = 1.0F;
arm.zScale = 1.0F;
arm.visible = true;
sleeve.copyFrom(arm);
sleeve.visible = true;
float cubeCenterX = (isRight ? -1.0F : 1.0F) * (this.previewSkinSlim ? 0.5F : 1.0F) / 16.0F;
PoseStack pose = new PoseStack();
pose.translate(originView.x, originView.y, originView.z);
pose.mulPose(quat);
if (Math.abs(scaleY - 1.0F) > 1.0e-4F) {
pose.scale(1.0F, scaleY, 1.0F);
}
pose.translate(-cubeCenterX, 0.0F, 0.0F);
VertexConsumer vc = buffer.getBuffer(RenderType.entityTranslucent(this.previewSkinTexture));
arm.render(pose, vc, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
sleeve.render(pose, vc, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
}
}