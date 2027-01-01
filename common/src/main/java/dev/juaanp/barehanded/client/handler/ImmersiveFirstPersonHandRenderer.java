package dev.juaanp.barehanded.client.handler;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.juaanp.barehanded.client.ClientAssemblyTracker;
import dev.juaanp.barehanded.client.ClientGrabSession;
import dev.juaanp.barehanded.client.ClientPayloadHandler;
import dev.juaanp.barehanded.config.ClientConfig;
import dev.juaanp.barehanded.mixin.accesor.GameRendererAccessor;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

// Renders experimental first-person immersive arms inside the fixed-FOV hand render pass,
// projecting world-space surface anchors into hand-view space with frame-rate-independent
// smoothing so all transitions (grab, regrip, assembly-to-grab, FOV changes, release) are seamless.
public final class ImmersiveFirstPersonHandRenderer {

private static final float MODEL_ARM_REACH_BLOCKS = 9.5F / 16.0F;
private static final double FOV_SMOOTH_RATE = 24.0;

private static final class SmoothedArmPose {
final double posSmoothRate;
final double rotSmoothRate;
final double scaleSmoothRate;
final Vector3f origin = new Vector3f();
final Quaternionf quat = new Quaternionf();
float scaleY = 1.0F;
long lastNanos = 0L;
boolean initialized = false;

SmoothedArmPose(double posSmoothRate, double rotSmoothRate, double scaleSmoothRate) {
  this.posSmoothRate = posSmoothRate;
  this.rotSmoothRate = rotSmoothRate;
  this.scaleSmoothRate = scaleSmoothRate;
}

void reset() {
  initialized = false;
  lastNanos = 0L;
  scaleY = 1.0F;
}

void update(Vec3 targetOrigin, Quaternionf targetQuat, float targetScaleY, long nowNanos) {
  if (!initialized) {
    origin.set((float) targetOrigin.x, (float) targetOrigin.y, (float) targetOrigin.z);
    quat.set(targetQuat).normalize();
    scaleY = targetScaleY;
    lastNanos = nowNanos;
    initialized = true;
    return;
  }
  double dt = (nowNanos - lastNanos) * 1.0e-9;
  lastNanos = nowNanos;
  if (!Double.isFinite(dt) || dt < 0.0 || dt > 0.25) {
    dt = 0.016;
  }
  float posAlpha = (float) (1.0 - Math.exp(-dt * posSmoothRate));
  float rotAlpha = (float) (1.0 - Math.exp(-dt * rotSmoothRate));
  float scaleAlpha = (float) (1.0 - Math.exp(-dt * scaleSmoothRate));
  origin.lerp(new Vector3f((float) targetOrigin.x, (float) targetOrigin.y, (float) targetOrigin.z), posAlpha);
  if (quat.dot(targetQuat) < 0.0F) {
    targetQuat = new Quaternionf(-targetQuat.x, -targetQuat.y, -targetQuat.z, -targetQuat.w);
  }
  quat.slerp(targetQuat, rotAlpha).normalize();
  scaleY = Mth.lerp(scaleAlpha, scaleY, targetScaleY);
}

}

private static final SmoothedArmPose LEFT_SMOOTH = new SmoothedArmPose(18.5, 17.0, 16.5);
private static final SmoothedArmPose RIGHT_SMOOTH = new SmoothedArmPose(23.5, 21.5, 19.5);
private static double smoothedFovScale = 1.0;
private static long lastFovNanos = 0L;
private static boolean fovScaleInitialized = false;

private ImmersiveFirstPersonHandRenderer() {
}

public static void resetSmoothing() {
LEFT_SMOOTH.reset();
RIGHT_SMOOTH.reset();
fovScaleInitialized = false;
lastFovNanos = 0L;
smoothedFovScale = 1.0;
}

public static boolean shouldOverrideFirstPersonHands(LocalPlayer player) {
if (!ImmersiveHandGrabState.isEnabled() || player == null) {
return false;
}
if (ClientConfig.INSTANCE == null || ClientConfig.INSTANCE.hideFirstPersonArms || ClientConfig.INSTANCE.hideHandsWhileGrabbing) {
return false;
}
Minecraft mc = Minecraft.getInstance();
if (mc == null || mc.options == null || mc.gameRenderer == null || !mc.options.getCameraType().isFirstPerson()) {
return false;
}
Camera camera = mc.gameRenderer.getMainCamera();
if (camera == null || camera.isDetached()) {
return false;
}
boolean hasGrab = ClientGrabSession.isHoldingGrab
&& ClientGrabSession.grabbedSubLevelId != null
&& ClientGrabSession.localGrabPivot != null;
boolean hasAssembly = ClientAssemblyTracker.isActive() && ClientAssemblyTracker.assemblyTargetPos != null;
return hasGrab || hasAssembly || ClientGrabSession.isWaitingForGrabSync || ImmersiveHandGrabState.hasCachedReleasePair();
}
public static boolean renderFirstPersonHands(
LocalPlayer player,
float partialTick,
PoseStack poseStack,
MultiBufferSource bufferSource,
int combinedLight,
EntityRenderDispatcher dispatcher,
float ease
) {
if (!shouldOverrideFirstPersonHands(player) || poseStack == null || bufferSource == null || dispatcher == null) {
resetSmoothing();
return false;
}
if (player.isInvisible() || player.isSpectator()) {
resetSmoothing();
return false;
}
Minecraft mc = Minecraft.getInstance();
if (mc == null || mc.level == null || mc.gameRenderer == null) {
return false;
}
Camera camera = mc.gameRenderer.getMainCamera();
if (camera == null || camera.isDetached()) {
resetSmoothing();
return false;
}
boolean isGrabbing =
ClientPayloadHandler.GRABBING_PLAYERS.contains(player.getUUID())
|| ClientGrabSession.isHoldingGrab
|| ClientGrabSession.isWaitingForGrabSync
|| ClientAssemblyTracker.isActive();
float safeEase = Float.isFinite(ease) ? Mth.clamp(ease, 0.0F, 1.0F) : 0.0F;
if (!isGrabbing && safeEase <= 0.001F) {
resetSmoothing();
return false;
}
if (safeEase <= 0.001F) {
return true;
}
ImmersiveHandGrabState.ResolvedHandPair pair = ImmersiveHandGrabState.resolveLocalPlayerHands(player, partialTick);
if (pair == null) {
return true;
}
EntityRenderer< ? super AbstractClientPlayer > renderer = dispatcher.getRenderer(player);
if (!(renderer instanceof PlayerRenderer playerRenderer)) {
return false;
}
PlayerModel< AbstractClientPlayer > model = playerRenderer.getModel();
if (model == null) {
return false;
}
ResourceLocation texture = playerRenderer.getTextureLocation(player);
if (texture == null) {
return false;
}
long nowNanos = System.nanoTime();
Vec3 camPos = camera.getPosition();
Vec3 camForward = new Vec3(camera.getLookVector().x(), camera.getLookVector().y(), camera.getLookVector().z());
Vec3 camUp = new Vec3(camera.getUpVector().x(), camera.getUpVector().y(), camera.getUpVector().z());
Vec3 camRight = camForward.cross(camUp);
if (camRight.lengthSqr() < 1.0e-6) {
camRight = new Vec3(1.0, 0.0, 0.0);
} else {
camRight = camRight.normalize();
}
double fovScale = computeSmoothedFovScale(mc, camera, partialTick, nowNanos);
float rawAttackAnim = player.getAttackAnim(partialTick);
float attackAnim = Float.isFinite(rawAttackAnim) ? Mth.clamp(rawAttackAnim, 0.0F, 1.0F) : 0.0F;
HumanoidArm mainArm = player.getMainArm() != null ? player.getMainArm() : HumanoidArm.RIGHT;
HumanoidArm swingingArm = (player.swingingArm == null || player.swingingArm == InteractionHand.MAIN_HAND)
? mainArm
: mainArm.getOpposite();
float rightSwing = (swingingArm == HumanoidArm.RIGHT) ? attackAnim : 0.0F;
float leftSwing = (swingingArm == HumanoidArm.LEFT) ? attackAnim : 0.0F;
if (ImmersiveInteractionAnchorTracker.isHandOverridden(true, nowNanos)
|| ImmersiveInteractionAnchorTracker.isHandOverridden(false, nowNanos)) {
rightSwing = 0.0F;
leftSwing = 0.0F;
}
boolean isSlim = player.getSkin() != null && player.getSkin().model() == PlayerSkin.Model.SLIM;
int handLight = FirstPersonHandLightHelper.resolve(player, combinedLight);
renderSingleViewArm(
model, texture, poseStack, bufferSource, handLight,
camPos, camForward, camRight, camUp, fovScale,
pair.right(), RIGHT_SMOOTH, 1.0F, true, isSlim, safeEase, rightSwing, nowNanos
);
renderSingleViewArm(
model, texture, poseStack, bufferSource, handLight,
camPos, camForward, camRight, camUp, fovScale,
pair.left(), LEFT_SMOOTH, -1.0F, false, isSlim, safeEase, leftSwing, nowNanos
);
return true;
}

private static double computeSmoothedFovScale(Minecraft mc, Camera camera, float partialTick, long nowNanos) {
double targetScale = 1.0;
try {
GameRendererAccessor accessor = (GameRendererAccessor) mc.gameRenderer;
double worldFov = Mth.clamp(accessor.barehandedGetFov(camera, partialTick, true), 10.0, 160.0);
double handFov = Mth.clamp(accessor.barehandedGetFov(camera, partialTick, false), 10.0, 160.0);
double tanWorld = Math.tan(Math.toRadians(worldFov * 0.5));
double tanHand = Math.tan(Math.toRadians(handFov * 0.5));
if (Double.isFinite(tanWorld) && Double.isFinite(tanHand) && tanWorld > 1.0e-4) {
targetScale = Mth.clamp(tanHand / tanWorld, 0.25, 4.0);
}
} catch (Throwable ignored) {
}
if (!fovScaleInitialized) {
smoothedFovScale = targetScale;
lastFovNanos = nowNanos;
fovScaleInitialized = true;
return smoothedFovScale;
}
double dt = (nowNanos - lastFovNanos) * 1.0e-9;
lastFovNanos = nowNanos;
if (!Double.isFinite(dt) || dt < 0.0 || dt > 0.25) {
dt = 0.016;
}
double alpha = 1.0 - Math.exp(-dt * FOV_SMOOTH_RATE);
smoothedFovScale = Mth.lerp(alpha, smoothedFovScale, targetScale);
return smoothedFovScale;
}

private static void renderSingleViewArm(
PlayerModel< AbstractClientPlayer > model,
ResourceLocation texture,
PoseStack poseStack,
MultiBufferSource bufferSource,
int combinedLight,
Vec3 camPos,
Vec3 camForward,
Vec3 camRight,
Vec3 camUp,
double fovScale,
ImmersiveHandGrabState.ResolvedHand hand,
SmoothedArmPose smoother,
float side,
boolean isRight,
boolean isSlim,
float ease,
float swingProgress,
long nowNanos
) {
ModelPart armPart = isRight ? model.rightArm : model.leftArm;
ModelPart sleevePart = isRight ? model.rightSleeve : model.leftSleeve;
if (armPart == null || sleevePart == null) {
return;
}
ClientConfig cfg = ClientConfig.INSTANCE;
double shX = cfg != null ? cfg.immersiveHandShoulderOffsetX : 0.34;
double shY = cfg != null ? cfg.immersiveHandShoulderOffsetY : -0.5;
double shZ = cfg != null ? cfg.immersiveHandShoulderOffsetZ : 0.3;
double tgtX = cfg != null ? cfg.immersiveHandTargetOffsetX : 0.0;
double tgtY = cfg != null ? cfg.immersiveHandTargetOffsetY : 0.0;
double tgtZ = cfg != null ? cfg.immersiveHandTargetOffsetZ : 0.0;
double stretchFactor = cfg != null ? Mth.clamp(cfg.immersiveHandStretch, 0.0, 1.0) : 0.1;
double maxLength = cfg != null ? Math.max(MODEL_ARM_REACH_BLOCKS, cfg.immersiveHandMaxLength) : 3.2;
ImmersiveHandGrabState.ViewImpulse impulse = ImmersiveHandGrabState.evaluateFirstPersonImpulse(camForward, camRight, camUp, side, nowNanos);
float impulseScale = Mth.clamp(ease * 1.4F, 0.0F, 1.0F);
Vec3 shoulderView = new Vec3(side * shX, shY, -shZ);
Vec3 restHandView = new Vec3(side * (shX + 0.11), shY - 0.34, -(shZ + 0.42));
Vec3 deltaWorld = hand.worldPos().subtract(camPos);
double cx = deltaWorld.dot(camRight);
double cy = deltaWorld.dot(camUp);
double cFwd = Math.max(0.20, deltaWorld.dot(camForward));
Vec3 targetHandView = new Vec3(
cx * fovScale + side * tgtX,
cy * fovScale + tgtY,
-cFwd - tgtZ
);
float sinSwing = 0.0F;
float sqrtSin = 0.0F;
float sinSq = 0.0F;
if (swingProgress > 0.0F) {
sinSwing = Mth.sin(swingProgress * (float) Math.PI);
sqrtSin = Mth.sin(Mth.sqrt(swingProgress) * (float) Math.PI);
sinSq = Mth.sin(swingProgress * swingProgress * (float) Math.PI);
targetHandView = targetHandView.add(
-side * 0.18 * sqrtSin * ease,
(0.13 * sinSwing - 0.08 * sinSq) * ease,
-0.22 * sqrtSin * ease
);
}
float regripArc = hand.regripArc();
float regripVel = hand.regripVel();
float settlePulse = hand.settlePulse();
Vec3 effectiveHandView = restHandView.lerp(targetHandView, ease)
.add(impulse.targetOffset().scale(impulseScale));
if (regripArc > 1.0e-4F || settlePulse > 1.0e-4F) {
effectiveHandView = effectiveHandView.add(
side * 0.032 * regripArc * impulseScale,
(0.035 * regripArc - 0.010 * settlePulse) * impulseScale,
(0.055 * regripArc - 0.014 * settlePulse) * impulseScale
);
}
Vec3 armVec = effectiveHandView.subtract(shoulderView);
double dist = armVec.length();
if (!Double.isFinite(dist) || dist < 0.08) {
return;
}
Vec3 dir = armVec.scale(1.0 / dist);
double vanillaLen = MODEL_ARM_REACH_BLOCKS;
double targetStretchLen = Math.min(dist, maxLength);
double visualLen = Mth.lerp(stretchFactor, vanillaLen, targetStretchLen);
float targetScaleY = (float) Mth.clamp(visualLen / vanillaLen, 0.55, maxLength / vanillaLen);
double renderedLen = vanillaLen * targetScaleY;
Vec3 targetOriginView = shoulderView;
if (dist < renderedLen) {
targetOriginView = shoulderView.add(dir.scale(dist - renderedLen));
}
targetOriginView = targetOriginView
.add(0.0, -(1.0 - ease) * 0.38, 0.0)
.add(impulse.originOffset().scale(impulseScale));
if (regripArc > 1.0e-4F || settlePulse > 1.0e-4F) {
targetOriginView = targetOriginView.add(
side * 0.012 * regripArc * impulseScale,
(0.012 * regripArc - 0.004 * settlePulse) * impulseScale,
(0.024 * regripArc - 0.006 * settlePulse) * impulseScale
);
}
if (swingProgress > 0.0F) {
targetOriginView = targetOriginView.add(
-side * 0.05 * sqrtSin * ease,
(0.04 * sinSwing - 0.02 * sinSq) * ease,
-0.10 * sqrtSin * ease
);
}
Vector3f yAxis = new Vector3f((float) dir.x, (float) dir.y, (float) dir.z).normalize();
Vec3 worldNorm = hand.worldNormal();
Vec3 normView = new Vec3(
worldNorm.dot(camRight),
worldNorm.dot(camUp),
-worldNorm.dot(camForward)
);
Vec3 desiredTop = new Vec3(
normView.x * 0.45 + side * 0.18,
0.65 + normView.y * 0.45,
normView.z * 0.45
);
Vector3f zAxis = new Vector3f((float) -desiredTop.x, (float) -desiredTop.y, (float) -desiredTop.z);
float dotYZ = zAxis.dot(yAxis);
zAxis.fma(-dotYZ, yAxis);
if (zAxis.lengthSquared() < 1.0e-5F) {
zAxis.set(0.0F, -1.0F, 0.0F);
zAxis.fma(-zAxis.dot(yAxis), yAxis);
}
if (zAxis.lengthSquared() < 1.0e-5F) {
zAxis.set(-1.0F, 0.0F, 0.0F);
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
Quaternionf targetQuat = new Quaternionf().setFromNormalized(rotMat);
boolean quatModified = false;
if (Math.abs(impulse.pitchRad()) > 1.0e-4F || Math.abs(impulse.rollRad()) > 1.0e-4F) {
targetQuat.rotateX(impulse.pitchRad() * impulseScale);
targetQuat.rotateY(impulse.rollRad() * impulseScale);
quatModified = true;
}
if (regripArc > 1.0e-4F || Math.abs(regripVel) > 1.0e-4F || settlePulse > 1.0e-4F) {
float wristPitch = (0.17F * regripArc + 0.075F * regripVel - 0.055F * settlePulse) * impulseScale;
float wristRoll = side * (0.15F * regripArc - 0.035F * settlePulse) * impulseScale;
float wristYaw = -side * (0.06F * regripArc) * impulseScale;
targetQuat.rotateX(wristPitch);
targetQuat.rotateY(wristRoll);
targetQuat.rotateZ(wristYaw);
quatModified = true;
}
if (swingProgress > 0.0F) {
targetQuat.rotateX(-0.26F * sqrtSin * ease);
targetQuat.rotateY(-side * 0.22F * sinSwing * ease);
targetQuat.rotateZ(side * 0.10F * sinSq * ease);
quatModified = true;
}
if (quatModified) {
targetQuat.normalize();
}
smoother.update(targetOriginView, targetQuat, targetScaleY, nowNanos);
float oldArmRotX = armPart.xRot, oldArmRotY = armPart.yRot, oldArmRotZ = armPart.zRot;
float oldArmPosX = armPart.x, oldArmPosY = armPart.y, oldArmPosZ = armPart.z;
float oldArmScaleX = armPart.xScale, oldArmScaleY = armPart.yScale, oldArmScaleZ = armPart.zScale;
boolean oldArmVisible = armPart.visible;
float oldSleeveRotX = sleevePart.xRot, oldSleeveRotY = sleevePart.yRot, oldSleeveRotZ = sleevePart.zRot;
float oldSleevePosX = sleevePart.x, oldSleevePosY = sleevePart.y, oldSleevePosZ = sleevePart.z;
float oldSleeveScaleX = sleevePart.xScale, oldSleeveScaleY = sleevePart.yScale, oldSleeveScaleZ = sleevePart.zScale;
boolean oldSleeveVisible = sleevePart.visible;
float cubeCenterX = (isRight ? -1.0F : 1.0F) * (isSlim ? 0.5F : 1.0F) / 16.0F;
boolean prevRenderingCustomArm = ClientRenderState.isRenderingCustomArm;
poseStack.pushPose();
try {
poseStack.translate(smoother.origin.x, smoother.origin.y, smoother.origin.z);
poseStack.mulPose(smoother.quat);
if (Math.abs(smoother.scaleY - 1.0F) > 1.0e-4F) {
poseStack.scale(1.0F, smoother.scaleY, 1.0F);
}
poseStack.translate(-cubeCenterX, 0.0F, 0.0F);
armPart.x = 0.0F;
armPart.y = 0.0F;
armPart.z = 0.0F;
armPart.xRot = 0.0F;
armPart.yRot = 0.0F;
armPart.zRot = 0.0F;
armPart.xScale = 1.0F;
armPart.yScale = 1.0F;
armPart.zScale = 1.0F;
armPart.visible = true;
sleevePart.x = 0.0F;
sleevePart.y = 0.0F;
sleevePart.z = 0.0F;
sleevePart.xRot = 0.0F;
sleevePart.yRot = 0.0F;
sleevePart.zRot = 0.0F;
sleevePart.xScale = 1.0F;
sleevePart.yScale = 1.0F;
sleevePart.zScale = 1.0F;
sleevePart.visible = true;
ClientRenderState.isRenderingCustomArm = true;
VertexConsumer solidBuffer = bufferSource.getBuffer(RenderType.entitySolid(texture));
armPart.render(poseStack, solidBuffer, combinedLight, OverlayTexture.NO_OVERLAY);
VertexConsumer translucentBuffer = bufferSource.getBuffer(RenderType.entityTranslucent(texture));
sleevePart.render(poseStack, translucentBuffer, combinedLight, OverlayTexture.NO_OVERLAY);
} finally {
ClientRenderState.isRenderingCustomArm = prevRenderingCustomArm;
armPart.x = oldArmPosX;
armPart.y = oldArmPosY;
armPart.z = oldArmPosZ;
armPart.xRot = oldArmRotX;
armPart.yRot = oldArmRotY;
armPart.zRot = oldArmRotZ;
armPart.xScale = oldArmScaleX;
armPart.yScale = oldArmScaleY;
armPart.zScale = oldArmScaleZ;
armPart.visible = oldArmVisible;
sleevePart.x = oldSleevePosX;
sleevePart.y = oldSleevePosY;
sleevePart.z = oldSleevePosZ;
sleevePart.xRot = oldSleeveRotX;
sleevePart.yRot = oldSleeveRotY;
sleevePart.zRot = oldSleeveRotZ;
sleevePart.xScale = oldSleeveScaleX;
sleevePart.yScale = oldSleeveScaleY;
sleevePart.zScale = oldSleeveScaleZ;
sleevePart.visible = oldSleeveVisible;
poseStack.popPose();
}
}
}