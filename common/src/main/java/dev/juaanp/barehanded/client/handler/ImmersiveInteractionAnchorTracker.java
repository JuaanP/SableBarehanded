package dev.juaanp.barehanded.client.handler;

import dev.juaanp.barehanded.client.ClientGrabSession;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.FaceAttachedHorizontalDirectionalBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Vector3d;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

// Tracks temporary per-hand interaction anchors on grabbed sublevels (levers, buttons, rotary cranks, and generic interactables).
public final class ImmersiveInteractionAnchorTracker {

private enum AnchorKind {
NONE,
LEVER,
BUTTON,
ROTARY_HOLD,
GENERIC
}

private static final double LEVER_DURATION_NANOS = 360_000_000.0;
private static final double BUTTON_DURATION_NANOS = 300_000_000.0;
private static final double GENERIC_DURATION_NANOS = 290_000_000.0;
private static final double ROTARY_BLEND_IN_NANOS = 120_000_000.0;
private static final double ROTARY_BLEND_OUT_NANOS = 180_000_000.0;
private static final long ROTARY_HOLD_GRACE_NANOS = 260_000_000L;
private static final double ROTARY_FALLBACK_RAD_PER_SEC = 5.2;

private static final Map< Class< ? >, Method > CRANK_ANGLE_METHOD_CACHE = new ConcurrentHashMap<>();
private static final Map< Class< ? >, Field > CRANK_ANGLE_FIELD_CACHE = new ConcurrentHashMap<>();
private static final Object MISSING_MEMBER = new Object();
private static final Map< Class< ? >, Object > CRANK_LOOKUP_DONE = new ConcurrentHashMap<>();

private static AnchorKind activeKind = AnchorKind.NONE;
private static UUID activeSubLevelId = null;
private static BlockPos activeBlockPos = null;
private static boolean activeUseRightHand = true;
private static long startNanos = 0L;
private static long lastRefreshNanos = 0L;
private static long releaseNanos = 0L;
private static boolean rotaryReleasing = false;

private static final Vector3d pivotLocal = new Vector3d();
private static final Vector3d outwardLocal = new Vector3d(0.0, 1.0, 0.0);
private static final Vector3d flipAxisLocal = new Vector3d(0.0, 0.0, 1.0);
private static final Vector3d basisULocal = new Vector3d(1.0, 0.0, 0.0);
private static final Vector3d basisVLocal = new Vector3d(0.0, 1.0, 0.0);
private static double leverStartAngle = -0.7853981633974483;
private static double leverEndAngle = 0.7853981633974483;
private static double rotaryRadius = 0.28;
private static double rotaryAngleRad = 0.0;
private static long rotaryLastAngleNanos = 0L;
private static double rotaryDirection = 1.0;

private ImmersiveInteractionAnchorTracker() {
}

public static void reset() {
activeKind = AnchorKind.NONE;
activeSubLevelId = null;
activeBlockPos = null;
startNanos = 0L;
lastRefreshNanos = 0L;
releaseNanos = 0L;
rotaryReleasing = false;
}

public static boolean isHandOverridden(boolean isRight, long nowNanos) {
if (activeKind == AnchorKind.NONE || activeUseRightHand != isRight) {
return false;
}
if (activeKind == AnchorKind.ROTARY_HOLD) {
if (!rotaryReleasing) {
return true;
}
return (nowNanos - releaseNanos) < (long) ROTARY_BLEND_OUT_NANOS;
}
double dur = getOneShotDurationNanos(activeKind);
return (nowNanos - startNanos) < (long) dur;
}

public static void onHeldSubLevelInteract(Minecraft mc, BlockHitResult hitResult, InteractionHand hand) {
if (!ImmersiveHandGrabState.isEnabled() || mc == null || mc.player == null || mc.level == null || hitResult == null) {
return;
}
if (!ClientGrabSession.isHoldingGrab || ClientGrabSession.grabbedSubLevelId == null || Sable.HELPER == null) {
return;
}
BlockPos pos = hitResult.getBlockPos();
if (pos == null) {
return;
}
SubLevel subLevel = Sable.HELPER.getContaining(mc.level, pos);
if (subLevel == null && hitResult.getLocation() != null) {
Vec3 loc = hitResult.getLocation();
subLevel = Sable.HELPER.getContaining(mc.level, new Vector3d(loc.x, loc.y, loc.z));
}
if (subLevel == null || !ClientGrabSession.grabbedSubLevelId.equals(subLevel.getUniqueId())) {
return;
}
Level shapeLevel = subLevel.getLevel();
if (shapeLevel == null) {
shapeLevel = mc.level;
}
BlockState state = shapeLevel.getBlockState(pos);
if (state == null || state.isAir()) {
state = mc.level.getBlockState(pos);
}
if (state == null || state.isAir()) {
return;
}
long nowNanos = System.nanoTime();
Pose3dc pose = ImmersiveHandGrabState.getInterpolatedPose(subLevel, 1.0F);
Block block = state.getBlock();
AnchorKind kind = classifyBlock(block);

if (kind == AnchorKind.ROTARY_HOLD
&& activeKind == AnchorKind.ROTARY_HOLD
&& activeSubLevelId != null
&& activeSubLevelId.equals(subLevel.getUniqueId())
&& activeBlockPos != null
&& activeBlockPos.equals(pos)) {
lastRefreshNanos = nowNanos;
rotaryReleasing = false;
rotaryDirection = mc.player.isShiftKeyDown() ? -1.0 : 1.0;
return;
}

Vector3d localTargetRef = computeLocalHitAnchor(shapeLevel, pos, state, pose, hitResult);
boolean chooseRight = chooseHandForAnchor(mc.player, pose, localTargetRef, hand);

activeKind = kind;
activeSubLevelId = subLevel.getUniqueId();
activeBlockPos = pos.immutable();
activeUseRightHand = chooseRight;
startNanos = nowNanos;
lastRefreshNanos = nowNanos;
releaseNanos = 0L;
rotaryReleasing = false;

if (kind == AnchorKind.LEVER) {
configureLever(pos, state);
} else if (kind == AnchorKind.BUTTON) {
configureButton(shapeLevel, pos, state, hitResult);
} else if (kind == AnchorKind.ROTARY_HOLD) {
configureRotary(pos, state, hitResult, mc.player.isShiftKeyDown(), nowNanos);
} else {
configureGeneric(localTargetRef, hitResult.getDirection());
}
}

public static void applyToHandPair(
UUID subLevelId,
Level shapeLevel,
Pose3dc pose,
AbstractClientPlayer player,
float partialTick,
long nowNanos,
Vector3d leftLocalPos,
Vector3d leftLocalNorm,
Vector3d rightLocalPos,
Vector3d rightLocalNorm
) {
if (activeKind == AnchorKind.NONE || activeSubLevelId == null || subLevelId == null || !activeSubLevelId.equals(subLevelId)) {
if (activeKind != AnchorKind.NONE && (subLevelId == null || !subLevelId.equals(activeSubLevelId))) {
reset();
}
return;
}
Vector3d targetLocal = new Vector3d();
Vector3d targetNorm = new Vector3d();
float blendWeight = 0.0F;
float transitionLift = 0.0F;

if (activeKind == AnchorKind.ROTARY_HOLD) {
Minecraft mc = Minecraft.getInstance();
boolean useDown = mc != null && mc.options != null && mc.options.keyUse.isDown();
boolean withinGrace = (nowNanos - lastRefreshNanos) <= ROTARY_HOLD_GRACE_NANOS;
if (!rotaryReleasing && !useDown && !withinGrace) {
rotaryReleasing = true;
releaseNanos = nowNanos;
}
if (rotaryReleasing) {
double outT = (nowNanos - releaseNanos) / ROTARY_BLEND_OUT_NANOS;
if (outT >= 1.0) {
reset();
return;
}
blendWeight = 1.0F - smoothStep((float) Mth.clamp(outT, 0.0, 1.0));
transitionLift = (float) Math.sin(Mth.clamp(outT, 0.0, 1.0) * Math.PI) * 0.05F;
} else {
double inT = Mth.clamp((nowNanos - startNanos) / ROTARY_BLEND_IN_NANOS, 0.0, 1.0);
blendWeight = smoothStep((float) inT);
transitionLift = (float) Math.sin(inT * Math.PI) * 0.05F;
}
evaluateRotaryLocal(shapeLevel, partialTick, nowNanos, targetLocal, targetNorm);
} else {
double dur = getOneShotDurationNanos(activeKind);
double rawT = (nowNanos - startNanos) / dur;
if (!Double.isFinite(rawT) || rawT >= 1.0) {
reset();
return;
}
float t = (float) Mth.clamp(rawT, 0.0, 1.0);
if (activeKind == AnchorKind.LEVER) {
blendWeight = evaluateEnvelope(t, 0.24F, 0.76F);
transitionLift = evaluateTransitionLift(t, 0.24F, 0.76F, 0.055F);
evaluateLeverLocal(t, targetLocal, targetNorm);
} else if (activeKind == AnchorKind.BUTTON) {
blendWeight = evaluateEnvelope(t, 0.25F, 0.72F);
transitionLift = evaluateTransitionLift(t, 0.25F, 0.72F, 0.045F);
evaluatePressLocal(t, 0.045, 0.055, targetLocal, targetNorm);
} else {
blendWeight = evaluateEnvelope(t, 0.26F, 0.72F);
transitionLift = evaluateTransitionLift(t, 0.26F, 0.72F, 0.045F);
evaluatePressLocal(t, 0.040, 0.045, targetLocal, targetNorm);
}
}

if (blendWeight <= 1.0e-4F) {
return;
}
Vector3d handPos = activeUseRightHand ? rightLocalPos : leftLocalPos;
Vector3d handNorm = activeUseRightHand ? rightLocalNorm : leftLocalNorm;
handPos.lerp(targetLocal, blendWeight);
if (transitionLift > 1.0e-4F) {
handPos.fma(transitionLift, targetNorm);
}
handNorm.lerp(targetNorm, blendWeight);
double nLen = handNorm.length();
if (nLen > 1.0e-6) {
handNorm.div(nLen);
} else {
handNorm.set(targetNorm);
}
}

private static AnchorKind classifyBlock(Block block) {
if (block instanceof LeverBlock) {
return AnchorKind.LEVER;
}
if (block instanceof ButtonBlock) {
return AnchorKind.BUTTON;
}
ResourceLocation id = BuiltInRegistries.BLOCK.getKey(block);
if (id != null) {
String path = id.getPath();
if (path.contains("hand_crank") || path.contains("valve_handle") || path.contains("crank")) {
return AnchorKind.ROTARY_HOLD;
}
if (path.contains("lever") || path.contains("switch")) {
return AnchorKind.LEVER;
}
if (path.contains("button")) {
return AnchorKind.BUTTON;
}
}
return AnchorKind.GENERIC;
}

private static void configureLever(BlockPos pos, BlockState state) {
AttachFace face = state.hasProperty(FaceAttachedHorizontalDirectionalBlock.FACE)
? state.getValue(FaceAttachedHorizontalDirectionalBlock.FACE)
: AttachFace.WALL;
Direction facing = state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)
? state.getValue(BlockStateProperties.HORIZONTAL_FACING)
: Direction.NORTH;
boolean wasPowered = state.hasProperty(LeverBlock.POWERED) && state.getValue(LeverBlock.POWERED);

if (face == AttachFace.FLOOR) {
outwardLocal.set(0.0, 1.0, 0.0);
flipAxisLocal.set(facing.getStepX(), 0.0, facing.getStepZ());
pivotLocal.set(pos.getX() + 0.5, pos.getY() + 0.08, pos.getZ() + 0.5);
} else if (face == AttachFace.CEILING) {
outwardLocal.set(0.0, -1.0, 0.0);
flipAxisLocal.set(facing.getStepX(), 0.0, facing.getStepZ());
pivotLocal.set(pos.getX() + 0.5, pos.getY() + 0.92, pos.getZ() + 0.5);
} else {
outwardLocal.set(facing.getStepX(), 0.0, facing.getStepZ());
flipAxisLocal.set(0.0, -1.0, 0.0);
pivotLocal.set(
pos.getX() + 0.5 - facing.getStepX() * 0.42,
pos.getY() + 0.5,
pos.getZ() + 0.5 - facing.getStepZ() * 0.42
);
}
if (outwardLocal.lengthSquared() < 1.0e-6) {
outwardLocal.set(0.0, 1.0, 0.0);
} else {
outwardLocal.normalize();
}
if (flipAxisLocal.lengthSquared() < 1.0e-6) {
flipAxisLocal.set(0.0, 0.0, 1.0);
} else {
flipAxisLocal.normalize();
}
double angleMag = Math.toRadians(45.0);
leverStartAngle = wasPowered ? angleMag : -angleMag;
leverEndAngle = wasPowered ? -angleMag : angleMag;
}

private static void evaluateLeverLocal(float t, Vector3d outPos, Vector3d outNorm) {
float flipT = Mth.clamp((t - 0.22F) / 0.52F, 0.0F, 1.0F);
float smoothFlip = smoothStep(flipT);
double theta = Mth.lerp(smoothFlip, leverStartAngle, leverEndAngle);
double cosT = Math.cos(theta);
double sinT = Math.sin(theta);
outPos.set(pivotLocal)
.fma(cosT * 0.50, outwardLocal)
.fma(sinT * 0.46, flipAxisLocal);
outNorm.set(outwardLocal).mul(cosT).fma(sinT * 0.65, flipAxisLocal);
if (outNorm.lengthSquared() > 1.0e-6) {
outNorm.normalize();
} else {
outNorm.set(outwardLocal);
}
}

private static void configureButton(Level level, BlockPos pos, BlockState state, BlockHitResult hit) {
Direction outDir = hit.getDirection() != null ? hit.getDirection() : Direction.UP;
if (state.hasProperty(FaceAttachedHorizontalDirectionalBlock.FACE)) {
AttachFace face = state.getValue(FaceAttachedHorizontalDirectionalBlock.FACE);
if (face == AttachFace.FLOOR) {
outDir = Direction.UP;
} else if (face == AttachFace.CEILING) {
outDir = Direction.DOWN;
} else if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
outDir = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
}
}
outwardLocal.set(outDir.getStepX(), outDir.getStepY(), outDir.getStepZ());
if (outwardLocal.lengthSquared() < 1.0e-6) {
outwardLocal.set(0.0, 1.0, 0.0);
} else {
outwardLocal.normalize();
}
VoxelShape shape = state.getShape(level, pos);
if (shape != null && !shape.isEmpty()) {
AABB b = shape.bounds();
pivotLocal.set(
pos.getX() + (b.minX + b.maxX) * 0.5,
pos.getY() + (b.minY + b.maxY) * 0.5,
pos.getZ() + (b.minZ + b.maxZ) * 0.5
);
double halfAlong = Math.abs(outwardLocal.x) * (b.maxX - b.minX) * 0.5 +
Math.abs(outwardLocal.y) * (b.maxY - b.minY) * 0.5 +
Math.abs(outwardLocal.z) * (b.maxZ - b.minZ) * 0.5;
pivotLocal.fma(halfAlong, outwardLocal);
} else {
pivotLocal.set(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
}
}

private static void configureRotary(BlockPos pos, BlockState state, BlockHitResult hit, boolean reverse, long nowNanos) {
Direction axisDir = null;
if (state.hasProperty(BlockStateProperties.FACING)) {
axisDir = state.getValue(BlockStateProperties.FACING);
} else if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
axisDir = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
} else if (hit.getDirection() != null) {
axisDir = hit.getDirection();
}
if (axisDir == null) {
axisDir = Direction.UP;
}
outwardLocal.set(axisDir.getStepX(), axisDir.getStepY(), axisDir.getStepZ()).normalize();
ResourceLocation id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
boolean isValve = id != null && id.getPath().contains("valve");
double axisOffset = isValve ? -0.22 : -0.10;
rotaryRadius = isValve ? 0.30 : 0.27;
pivotLocal.set(
pos.getX() + 0.5 + outwardLocal.x * axisOffset,
pos.getY() + 0.5 + outwardLocal.y * axisOffset,
pos.getZ() + 0.5 + outwardLocal.z * axisOffset
);
Vector3d refUp = Math.abs(outwardLocal.y) < 0.9 ? new Vector3d(0.0, 1.0, 0.0) : new Vector3d(1.0, 0.0, 0.0);
basisULocal.set(refUp).cross(outwardLocal).normalize();
basisVLocal.set(outwardLocal).cross(basisULocal).normalize();
rotaryDirection = reverse ? -1.0 : 1.0;
rotaryLastAngleNanos = nowNanos;
}

private static void evaluateRotaryLocal(Level shapeLevel, float partialTick, long nowNanos, Vector3d outPos, Vector3d outNorm) {
double dt = (nowNanos - rotaryLastAngleNanos) * 1.0e-9;
rotaryLastAngleNanos = nowNanos;
if (!Double.isFinite(dt) || dt < 0.0 || dt > 0.25) {
dt = 0.016;
}
Double liveDeg = tryReadLiveCrankAngleDegrees(shapeLevel, activeBlockPos, partialTick);
if (liveDeg != null && Double.isFinite(liveDeg)) {
rotaryAngleRad = Math.toRadians(liveDeg);
} else {
rotaryAngleRad += rotaryDirection * ROTARY_FALLBACK_RAD_PER_SEC * dt;
}
double cosA = Math.cos(rotaryAngleRad);
double sinA = Math.sin(rotaryAngleRad);
outPos.set(pivotLocal)
.fma(cosA * rotaryRadius, basisULocal)
.fma(sinA * rotaryRadius, basisVLocal);
outNorm.set(outwardLocal)
.fma(cosA * 0.25, basisULocal)
.fma(sinA * 0.25, basisVLocal);
if (outNorm.lengthSquared() > 1.0e-6) {
outNorm.normalize();
} else {
outNorm.set(outwardLocal);
}
}

private static Double tryReadLiveCrankAngleDegrees(Level level, BlockPos pos, float partialTick) {
if (level == null || pos == null) {
return null;
}
BlockEntity be = level.getBlockEntity(pos);
if (be == null) {
return null;
}
Class< ? > cls = be.getClass();
if (!CRANK_LOOKUP_DONE.containsKey(cls)) {
CRANK_LOOKUP_DONE.put(cls, MISSING_MEMBER);
try {
Method m = findMethod(cls, "getIndependentAngle", float.class);
if (m != null) {
m.setAccessible(true);
CRANK_ANGLE_METHOD_CACHE.put(cls, m);
} else {
Field f = findField(cls, "independentAngle");
if (f != null) {
f.setAccessible(true);
CRANK_ANGLE_FIELD_CACHE.put(cls, f);
}
}
} catch (Throwable ignored) {
}
}
Method method = CRANK_ANGLE_METHOD_CACHE.get(cls);
if (method != null) {
try {
Object res = method.invoke(be, partialTick);
if (res instanceof Number num) {
return num.doubleValue();
}
} catch (Throwable ignored) {
}
}
Field field = CRANK_ANGLE_FIELD_CACHE.get(cls);
if (field != null) {
try {
Object res = field.get(be);
if (res instanceof Number num) {
return num.doubleValue();
}
} catch (Throwable ignored) {
}
}
return null;
}

private static Method findMethod(Class< ? > cls, String name, Class< ? >... params) {
Class< ? > cur = cls;
while (cur != null && cur != Object.class) {
try {
return cur.getDeclaredMethod(name, params);
} catch (NoSuchMethodException ignored) {
cur = cur.getSuperclass();
}
}
return null;
}

private static Field findField(Class< ? > cls, String name) {
Class< ? > cur = cls;
while (cur != null && cur != Object.class) {
try {
return cur.getDeclaredField(name);
} catch (NoSuchFieldException ignored) {
cur = cur.getSuperclass();
}
}
return null;
}

private static void configureGeneric(Vector3d localAnchor, Direction hitDir) {
pivotLocal.set(localAnchor);
if (hitDir != null) {
outwardLocal.set(hitDir.getStepX(), hitDir.getStepY(), hitDir.getStepZ());
} else {
outwardLocal.set(0.0, 1.0, 0.0);
}
if (outwardLocal.lengthSquared() < 1.0e-6) {
outwardLocal.set(0.0, 1.0, 0.0);
} else {
outwardLocal.normalize();
}
}

private static void evaluatePressLocal(float t, double approachOut, double pressIn, Vector3d outPos, Vector3d outNorm) {
double offset;
if (t < 0.30F) {
float u = smoothStep(t / 0.30F);
offset = Mth.lerp(u, approachOut, 0.0);
} else if (t < 0.56F) {
float u = smoothStep((t - 0.30F) / 0.26F);
offset = Mth.lerp(u, 0.0, -pressIn);
} else {
float u = smoothStep((t - 0.56F) / 0.44F);
offset = Mth.lerp(u, -pressIn, approachOut * 0.5);
}
outPos.set(pivotLocal).fma(offset, outwardLocal);
outNorm.set(outwardLocal);
}

private static Vector3d computeLocalHitAnchor(Level level, BlockPos pos, BlockState state, Pose3dc pose, BlockHitResult hit) {
Vector3d fallback = new Vector3d(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
VoxelShape shape = state.getShape(level, pos);
if (shape != null && !shape.isEmpty()) {
AABB b = shape.bounds();
fallback.set(
pos.getX() + (b.minX + b.maxX) * 0.5,
pos.getY() + (b.minY + b.maxY) * 0.5,
pos.getZ() + (b.minZ + b.maxZ) * 0.5
);
if (hit.getDirection() != null) {
Direction d = hit.getDirection();
fallback.add(
d.getStepX() * (b.maxX - b.minX) * 0.5,
d.getStepY() * (b.maxY - b.minY) * 0.5,
d.getStepZ() * (b.maxZ - b.minZ) * 0.5
);
}
}
if (hit.getLocation() != null && pose != null) {
Vec3 inv = pose.transformPositionInverse(hit.getLocation());
if (inv != null && Double.isFinite(inv.x) && Double.isFinite(inv.y) && Double.isFinite(inv.z)) {
Vector3d localHit = new Vector3d(inv.x, inv.y, inv.z);
if (localHit.distanceSquared(fallback) <= 1.0) {
return localHit.lerp(fallback, 0.35);
}
}
}
return fallback;
}

private static boolean chooseHandForAnchor(AbstractClientPlayer player, Pose3dc pose, Vector3d localAnchor, InteractionHand usedHand) {
HumanoidArm mainArm = player.getMainArm() != null ? player.getMainArm() : HumanoidArm.RIGHT;
boolean defaultRight = (usedHand == InteractionHand.OFF_HAND) ? (mainArm != HumanoidArm.RIGHT) : (mainArm == HumanoidArm.RIGHT);
if (pose == null || localAnchor == null) {
return defaultRight;
}
Vec3 worldAnchor = ImmersiveHandAnchorSolver.localPosToWorld(pose, localAnchor);
if (worldAnchor == null || !Double.isFinite(worldAnchor.x) || !Double.isFinite(worldAnchor.y) || !Double.isFinite(worldAnchor.z)) {
return defaultRight;
}
Vec3 eyePos = player.getEyePosition();
Vec3 look = player.getViewVector(1.0F);
Vec3 right = look.cross(new Vec3(0.0, 1.0, 0.0));
if (right.lengthSqr() < 1.0e-4) {
return defaultRight;
}
right = right.normalize();
Vec3 toAnchor = worldAnchor.subtract(eyePos);
double sideProj = toAnchor.dot(right);
if (sideProj < -0.10) {
return false;
}
if (sideProj > 0.10) {
return true;
}
return defaultRight;
}

private static double getOneShotDurationNanos(AnchorKind kind) {
return switch (kind) {
case LEVER -> LEVER_DURATION_NANOS;
case BUTTON -> BUTTON_DURATION_NANOS;
default -> GENERIC_DURATION_NANOS;
};
}

private static float evaluateEnvelope(float t, float inEnd, float outStart) {
if (t < inEnd) {
return smoothStep(t / inEnd);
}
if (t > outStart) {
return 1.0F - smoothStep((t - outStart) / (1.0F - outStart));
}
return 1.0F;
}

private static float evaluateTransitionLift(float t, float inEnd, float outStart, float maxLift) {
if (t < inEnd) {
return (float) Math.sin((t / inEnd) * Math.PI) * maxLift;
}
if (t > outStart) {
return (float) Math.sin(((t - outStart) / (1.0F - outStart)) * Math.PI) * maxLift;
}
return 0.0F;
}

private static float smoothStep(float x) {
float t = Mth.clamp(x, 0.0F, 1.0F);
return t * t * t * (t * (t * 6.0F - 15.0F) + 10.0F);
}
}