package dev.juaanp.barehanded.client.handler;

import dev.juaanp.barehanded.client.ClientAssemblyTracker;
import dev.juaanp.barehanded.client.ClientGrabSession;
import dev.juaanp.barehanded.config.ClientConfig;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.Collections;
import java.util.List;
import java.util.UUID;

// Tracks dynamic local-space hand surface anchors and action impulses for experimental immersive hand grabbing.
public final class ImmersiveHandGrabState {

private static final double REGRIP_ARC_HEIGHT = 0.065;
private static final double REGRIP_DURATION_NANOS = 240_000_000.0;
private static final double REGRIP_INTERRUPT_PROGRESS = 0.55;
private static final int BOX_CACHE_REFRESH_TICKS = 5;
private static final double TP_ROT_SMOOTH_RATE = 18.0;
private static final long SLAM_COOLDOWN_NANOS = 260_000_000L;
private static final long MANUAL_ACTION_GRACE_NANOS = 180_000_000L;
private static final long PEAK_SPEED_WINDOW_NANOS = 180_000_000L;

public enum ActionType {
NONE,
THROW,
SLAM,
DISASSEMBLE,
DETACH_POP,
PULL_PUSH
}

public record ResolvedHand(Vec3 worldPos, Vec3 worldNormal, float regripLift) {
}

public record ResolvedHandPair(ResolvedHand left, ResolvedHand right, Vec3 pivotWorldPos) {
}

public record ViewImpulse(Vec3 originOffset, Vec3 targetOffset, float rollRad, float pitchRad) {
public static final ViewImpulse ZERO = new ViewImpulse(Vec3.ZERO, Vec3.ZERO, 0.0F, 0.0F);
}

public record ThirdPersonImpulse(float xRotOffset, float yRotOffset, float zRotOffset) {
public static final ThirdPersonImpulse ZERO = new ThirdPersonImpulse(0.0F, 0.0F, 0.0F);
}

private static final class HandTrack {
ImmersiveHandAnchorSolver.SurfaceAnchor targetAnchor = null;
final Vector3d startLocalPos = new Vector3d();
final Vector3d startLocalNormal = new Vector3d(0, 1, 0);
final Vector3d currentLocalPos = new Vector3d();
final Vector3d currentLocalNormal = new Vector3d(0, 1, 0);
long transitionStartNanos = 0L;
boolean initialized = false;
void reset() {
targetAnchor = null;
initialized = false;
transitionStartNanos = 0L;
}
void seedFromLocal(Vector3d localPos, Vector3d localNormal, long nowNanos) {
if (localPos == null || localNormal == null) {
reset();
return;
}
startLocalPos.set(localPos);
startLocalNormal.set(localNormal);
if (startLocalNormal.lengthSquared() > 1.0e-6) {
startLocalNormal.normalize();
} else {
startLocalNormal.set(0, 1, 0);
}
currentLocalPos.set(startLocalPos);
currentLocalNormal.set(startLocalNormal);
targetAnchor = null;
transitionStartNanos = nowNanos;
initialized = true;
}
void setTarget(ImmersiveHandAnchorSolver.SurfaceAnchor next, long nowNanos) {
if (next == null) return;
if (!initialized) {
targetAnchor = next;
startLocalPos.set(next.localPos());
startLocalNormal.set(next.localNormal());
currentLocalPos.set(next.localPos());
currentLocalNormal.set(next.localNormal());
transitionStartNanos = nowNanos;
initialized = true;
return;
}
if (targetAnchor == null) {
startLocalPos.set(currentLocalPos);
startLocalNormal.set(currentLocalNormal);
targetAnchor = next;
transitionStartNanos = nowNanos;
return;
}
double targetMoveSq = targetAnchor.localPos().distanceSquared(next.localPos());
if (targetMoveSq < 1.0e-4) {
targetAnchor = next;
return;
}
double progress = (nowNanos - transitionStartNanos) / REGRIP_DURATION_NANOS;
if (progress < REGRIP_INTERRUPT_PROGRESS && targetMoveSq < 0.36) {
return;
}
startLocalPos.set(currentLocalPos);
startLocalNormal.set(currentLocalNormal);
targetAnchor = next;
transitionStartNanos = nowNanos;
}
float evaluateLocal(long nowNanos, Vector3d outPos, Vector3d outNormal) {
if (!initialized || targetAnchor == null) {
return 0.0F;
}
double rawT = (nowNanos - transitionStartNanos) / REGRIP_DURATION_NANOS;
float t = (float) Mth.clamp(rawT, 0.0, 1.0);
float smooth = t * t * t * (t * (t * 6.0F - 15.0F) + 10.0F);
currentLocalPos.set(startLocalPos).lerp(targetAnchor.localPos(), smooth);
currentLocalNormal.set(startLocalNormal).lerp(targetAnchor.localNormal(), smooth);
double nLen = currentLocalNormal.length();
if (nLen > 1.0e-6) {
currentLocalNormal.div(nLen);
} else {
currentLocalNormal.set(targetAnchor.localNormal());
}
double travelDist = startLocalPos.distance(targetAnchor.localPos());
float liftScale = (float) Mth.clamp((travelDist - 0.04) / 0.24, 0.0, 1.0);
float lift = (t < 1.0F && liftScale > 0.0F)
? (float) (Math.sin(t * Math.PI) * REGRIP_ARC_HEIGHT * liftScale)
: 0.0F;
outPos.set(currentLocalPos).fma(lift, currentLocalNormal);
outNormal.set(currentLocalNormal);
return lift;
}
}

private static final class SmoothedThirdPersonArm {
float xRot = 0.0F;
float yRot = 0.0F;
float zRot = 0.0F;
long lastNanos = 0L;
boolean initialized = false;
void reset() {
initialized = false;
lastNanos = 0L;
}
void updateAndApply(ModelPart arm, float targetX, float targetY, float targetZ, float progress, long nowNanos) {
if (!initialized) {
xRot = arm.xRot;
yRot = arm.yRot;
zRot = arm.zRot;
lastNanos = nowNanos;
initialized = true;
}
double dt = (nowNanos - lastNanos) * 1.0e-9;
lastNanos = nowNanos;
if (!Double.isFinite(dt) || dt < 0.0 || dt > 0.25) {
dt = 0.016;
}
float alpha = (float) (1.0 - Math.exp(-dt * TP_ROT_SMOOTH_RATE));
float goalX = Mth.lerp(progress, arm.xRot, targetX);
float goalY = Mth.lerp(progress, arm.yRot, targetY);
float goalZ = Mth.lerp(progress, arm.zRot, targetZ);
xRot = Mth.lerp(alpha, xRot, goalX);
yRot = Mth.lerp(alpha, yRot, goalY);
zRot = Mth.lerp(alpha, zRot, goalZ);
arm.xRot = xRot;
arm.yRot = yRot;
arm.zRot = zRot;
}
}

private static final HandTrack LEFT_TRACK = new HandTrack();
private static final HandTrack RIGHT_TRACK = new HandTrack();
private static final SmoothedThirdPersonArm LEFT_TP_SMOOTH = new SmoothedThirdPersonArm();
private static final SmoothedThirdPersonArm RIGHT_TP_SMOOTH = new SmoothedThirdPersonArm();

private static UUID cachedSubLevelId = null;
private static BlockPos cachedAnchorCenterBlock = null;
private static boolean cachedIsAssembly = false;
private static long cachedGameTime = Long.MIN_VALUE;
private static List< AABB > cachedBoxes = Collections.emptyList();
private static ResolvedHandPair lastResolvedPair = null;

private static Vec3 lastPivotWorldPos = null;
private static Vec3 smoothedPivotVel = Vec3.ZERO;
private static Vec3 lastRelVel = Vec3.ZERO;
private static Vec3 recentPeakRelVel = Vec3.ZERO;
private static double recentPeakRelSpeed = 0.0;
private static long recentPeakNanos = 0L;
private static long lastPivotSampleNanos = 0L;
private static long lastSlamNanos = 0L;
private static long lastManualActionNanos = 0L;

private static ActionType activeAction = ActionType.NONE;
private static long actionStartNanos = 0L;
private static double actionDurationNanos = 250_000_000.0;
private static float actionIntensity = 0.0F;
private static Vec3 actionWorldDir = new Vec3(0.0, 0.0, -1.0);
private static float actionScalar = 0.0F;

private ImmersiveHandGrabState() {
}

public static boolean isEnabled() {
return ClientConfig.INSTANCE == null || !ClientConfig.INSTANCE.legacyHandAnimations;
}

public static boolean hasCachedReleasePair() {
return lastResolvedPair != null && ClientRenderState.lastFirstPersonEase > 0.001F;
}

public static ResolvedHandPair getLastResolvedPair() {
return lastResolvedPair;
}

public static void reset() {
LEFT_TRACK.reset();
RIGHT_TRACK.reset();
LEFT_TP_SMOOTH.reset();
RIGHT_TP_SMOOTH.reset();
cachedSubLevelId = null;
cachedAnchorCenterBlock = null;
cachedIsAssembly = false;
cachedGameTime = Long.MIN_VALUE;
cachedBoxes = Collections.emptyList();
lastResolvedPair = null;
resetVelocityTracking();
activeAction = ActionType.NONE;
actionIntensity = 0.0F;
actionScalar = 0.0F;
ImmersiveInteractionAnchorTracker.reset();
ImmersiveFirstPersonHandRenderer.resetSmoothing();
}
private static void resetVelocityTracking() {
lastPivotWorldPos = null;
smoothedPivotVel = Vec3.ZERO;
lastRelVel = Vec3.ZERO;
recentPeakRelVel = Vec3.ZERO;
recentPeakRelSpeed = 0.0;
recentPeakNanos = 0L;
lastPivotSampleNanos = 0L;
}

private static void startAction(ActionType type, double durationMs, float intensity, Vec3 worldDir, float scalar, long nowNanos) {
activeAction = type;
actionStartNanos = nowNanos;
actionDurationNanos = Math.max(60.0, durationMs) * 1_000_000.0;
actionIntensity = Mth.clamp(intensity, 0.0F, 1.0F);
actionWorldDir = (worldDir != null && worldDir.lengthSqr() > 1.0e-6) ? worldDir.normalize() : Vec3.ZERO;
actionScalar = scalar;
}

public static void triggerDisassembleImpulse() {
if (!isEnabled()) return;
long now = System.nanoTime();
lastManualActionNanos = now;
startAction(ActionType.DISASSEMBLE, 320.0, 1.0F, Vec3.ZERO, 0.0F, now);
}

public static void triggerReleaseOrThrowImpulse(Player player) {
if (!isEnabled()) return;
long now = System.nanoTime();
if (now - lastManualActionNanos < MANUAL_ACTION_GRACE_NANOS && activeAction == ActionType.DISASSEMBLE) {
return;
}
Vec3 playerVel = player != null ? player.getDeltaMovement().scale(20.0) : Vec3.ZERO;
Vec3 throwVel = smoothedPivotVel.subtract(playerVel.scale(0.35));
double speed = throwVel.length();
if (now - recentPeakNanos < PEAK_SPEED_WINDOW_NANOS && recentPeakRelSpeed > speed) {
throwVel = recentPeakRelVel;
speed = recentPeakRelSpeed;
}
if (speed >= 1.35) {
float intensity = (float) Mth.clamp((speed - 1.35) / 5.2, 0.50, 1.0);
lastManualActionNanos = now;
startAction(ActionType.THROW, 320.0, intensity, throwVel, 0.0F, now);
}
}

public static void triggerChargedThrowImpulse(Player player, float chargeRatio) {
if (!isEnabled()) return;
long now = System.nanoTime();
float c = Mth.clamp(chargeRatio, 0.0F, 1.0F);
float intensity = 0.55F + 0.70F * c;
Vec3 lookDir = player != null ? player.getLookAngle() : new Vec3(0.0, 0.1, -1.0);
lastManualActionNanos = now;
startAction(ActionType.THROW, 280.0 + 110.0 * c, intensity, lookDir, 0.0F, now);
}

public static void triggerServerStopOrSlamImpulse() {
if (!isEnabled()) return;
long now = System.nanoTime();
if (now - lastManualActionNanos < MANUAL_ACTION_GRACE_NANOS) {
return;
}
if (now - recentPeakNanos < PEAK_SPEED_WINDOW_NANOS && recentPeakRelSpeed >= 1.8) {
float intensity = (float) Mth.clamp((recentPeakRelSpeed - 1.6) / 4.8, 0.55, 1.0);
lastSlamNanos = now;
startAction(ActionType.SLAM, 340.0, intensity, recentPeakRelVel, 0.0F, now);
} else if (lastResolvedPair != null) {
startAction(ActionType.DETACH_POP, 250.0, 0.78F, Vec3.ZERO, 0.0F, now);
}
}

public static void triggerPullPushImpulse(double distanceDelta) {
if (!isEnabled() || Math.abs(distanceDelta) < 1.0e-5) return;
long now = System.nanoTime();
if (activeAction != ActionType.NONE && activeAction != ActionType.PULL_PUSH) {
double rawT = (now - actionStartNanos) / actionDurationNanos;
if (rawT < 0.85) {
return;
}
}
float sign = distanceDelta > 0.0 ? 1.0F : -1.0F;
float intensity = (float) Mth.clamp(Math.abs(distanceDelta) * 3.0, 0.42, 1.0);
startAction(ActionType.PULL_PUSH, 170.0, intensity, Vec3.ZERO, sign, now);
}

private static void updatePivotVelocityAndDetectSlam(Vec3 pivotWorld, Player player, long nowNanos) {
if (!isFinite(pivotWorld)) {
return;
}
if (lastPivotWorldPos == null || lastPivotSampleNanos == 0L) {
lastPivotWorldPos = pivotWorld;
lastPivotSampleNanos = nowNanos;
return;
}
double dt = (nowNanos - lastPivotSampleNanos) * 1.0e-9;
if (dt < 0.004) {
return;
}
lastPivotSampleNanos = nowNanos;
if (dt > 0.15) {
lastPivotWorldPos = pivotWorld;
smoothedPivotVel = Vec3.ZERO;
lastRelVel = Vec3.ZERO;
return;
}
Vec3 instVel = pivotWorld.subtract(lastPivotWorldPos).scale(1.0 / dt);
lastPivotWorldPos = pivotWorld;
if (!isFinite(instVel)) {
return;
}
double ema = 1.0 - Math.exp(-dt * 24.0);
smoothedPivotVel = smoothedPivotVel.lerp(instVel, ema);
Vec3 playerVel = player != null ? player.getDeltaMovement().scale(20.0) : Vec3.ZERO;
Vec3 relVel = smoothedPivotVel.subtract(playerVel.scale(0.5));
double relSpeed = relVel.length();
double prevSpeed = lastRelVel.length();
if (relSpeed > recentPeakRelSpeed || nowNanos - recentPeakNanos > PEAK_SPEED_WINDOW_NANOS) {
recentPeakRelSpeed = relSpeed;
recentPeakRelVel = relVel;
recentPeakNanos = nowNanos;
}
if (prevSpeed >= 2.2 && (nowNanos - lastSlamNanos > SLAM_COOLDOWN_NANOS)) {
Vec3 prevDir = lastRelVel.scale(1.0 / prevSpeed);
double forwardComponent = relVel.dot(prevDir);
double deltaV = lastRelVel.subtract(relVel).length();
if ((prevSpeed - relSpeed >= 1.5) || (forwardComponent < prevSpeed * 0.40 && deltaV >= 1.8)) {
float intensity = (float) Mth.clamp((Math.max(prevSpeed - relSpeed, deltaV) - 1.4) / 4.8, 0.50, 1.0);
lastSlamNanos = nowNanos;
startAction(ActionType.SLAM, 340.0, intensity, prevDir, 0.0F, nowNanos);
}
}
lastRelVel = relVel;
}

public static ViewImpulse evaluateFirstPersonImpulse(Vec3 camForward, Vec3 camRight, Vec3 camUp, float side, long nowNanos) {
ViewImpulse continuous = evaluateContinuousHandCues(side, nowNanos);
ViewImpulse action = evaluateFirstPersonActionImpulse(camForward, camRight, camUp, side, nowNanos);
if (continuous == ViewImpulse.ZERO) {
return action;
}
if (action == ViewImpulse.ZERO) {
return continuous;
}
return new ViewImpulse(
action.originOffset().add(continuous.originOffset()),
action.targetOffset().add(continuous.targetOffset()),
action.rollRad() + continuous.rollRad(),
action.pitchRad() + continuous.pitchRad()
);
}

private static ViewImpulse evaluateContinuousHandCues(float side, long nowNanos) {
if (!dev.juaanp.barehanded.client.ClientGrabSession.isHoldingGrab) {
return ViewImpulse.ZERO;
}
double ox = 0.0, oy = 0.0, oz = 0.0;
double tx = 0.0, ty = 0.0, tz = 0.0;
float roll = 0.0F;
float pitch = 0.0F;
boolean hasAny = false;
double sec = (nowNanos & 0xFFFFFFFFFL) * 1.0e-9;

if (dev.juaanp.barehanded.client.ClientGrabSession.isChargingThrow) {
float c = Mth.clamp(dev.juaanp.barehanded.client.ClientGrabSession.throwChargeProgress, 0.0F, 1.0F);
double pull = Math.pow(c, 0.85);
tx += -side * 0.05 * pull;
ty += 0.06 * pull;
tz += 0.28 * pull;
ox += -side * 0.018 * pull;
oy += 0.025 * pull;
oz += 0.11 * pull;
roll += (float) (-side * 0.14 * pull);
pitch += (float) (0.22 * pull);
if (c > 0.20F) {
double tension = (c - 0.20) / 0.80;
double amp = 0.014 * tension * tension;
double jx = Math.sin(sec * 47.0 + side * 1.9) * amp;
double jy = Math.cos(sec * 53.0 + side * 1.1) * amp;
tx += jx;
ty += jy;
ox += jx * 0.4;
oy += jy * 0.4;
roll += (float) (Math.sin(sec * 41.0 + side) * 0.028 * tension);
}
hasAny = true;
}

net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
if (mc.player != null && !mc.player.isCreative() && !mc.player.isSpectator()) {
double load = Math.max(
dev.juaanp.barehanded.client.ClientGrabSession.getEncumbranceRatio(mc.player),
dev.juaanp.barehanded.client.ClientGrabSession.currentTetherStrain
);
double threshold = Math.max(0.15, dev.juaanp.barehanded.config.ClientConfig.INSTANCE.visualShakeThreshold);
if (load > threshold) {
double strainFactor = Mth.clamp((load - threshold) / Math.max(0.1, 1.0 - threshold), 0.0, 1.0);
double amp = 0.018 * strainFactor * strainFactor;
double sx = Math.sin(sec * 37.0 + side * 1.7) * amp;
double sy = Math.cos(sec * 43.0 + side * 0.9) * amp * 1.15;
double sz = Math.sin(sec * 29.0 - side * 1.3) * amp * 0.6;
tx += sx;
ty += sy - 0.04 * strainFactor;
tz += sz;
ox += sx * 0.45;
oy += sy * 0.45 - 0.015 * strainFactor;
oz += sz * 0.45;
roll += (float) (Math.sin(sec * 33.0 + side) * 0.035 * strainFactor);
hasAny = true;
}
}

return hasAny ? new ViewImpulse(new Vec3(ox, oy, oz), new Vec3(tx, ty, tz), roll, pitch) : ViewImpulse.ZERO;
}

private static ViewImpulse evaluateFirstPersonActionImpulse(Vec3 camForward, Vec3 camRight, Vec3 camUp, float side, long nowNanos) {
if (activeAction == ActionType.NONE || actionIntensity <= 0.001F) {
return ViewImpulse.ZERO;
}
double rawT = (nowNanos - actionStartNanos) / actionDurationNanos;
if (!Double.isFinite(rawT) || rawT < 0.0 || rawT >= 1.0) {
if (rawT >= 1.0) {
activeAction = ActionType.NONE;
}
return ViewImpulse.ZERO;
}
float t = (float) rawT;
float k = actionIntensity;
switch (activeAction) {
case THROW -> {
Vec3 dirView = projectDirToView(actionWorldDir, camForward, camRight, camUp, new Vec3(0.0, 0.08, -1.0));
double pushSin = Math.sin(Math.PI * Math.pow(t, 0.58));
double pushEnv = pushSin * pushSin;
double splayEnv = Math.sin(Math.PI * t);
Vec3 tgt = dirView.scale(0.42 * k * pushEnv)
.add(side * 0.24 * k * splayEnv, 0.09 * k * pushEnv, -0.24 * k * pushEnv);
Vec3 org = dirView.scale(0.14 * k * pushEnv)
.add(side * 0.07 * k * splayEnv, 0.035 * k * pushEnv, -0.09 * k * pushEnv);
float roll = (float) (side * 0.38 * k * splayEnv);
float pitch = (float) (-0.25 * k * pushEnv);
return new ViewImpulse(org, tgt, roll, pitch);
}
case DISASSEMBLE -> {
double p1 = 0.0;
if (t < 0.45F) {
double s1 = Math.sin(Math.PI * (t / 0.45));
p1 = s1 * s1;
}
double p2 = 0.0;
if (t > 0.28F) {
double u2 = Mth.clamp((t - 0.28) / 0.72, 0.0, 1.0);
double s2 = Math.sin(Math.PI * u2);
p2 = s2 * s2;
}
Vec3 tgt = new Vec3(
side * (-0.12 * p1 + 0.23 * p2) * k,
(-0.08 * p1 + 0.11 * p2) * k,
(-0.28 * p1 + 0.15 * p2) * k
);
Vec3 org = new Vec3(
side * (-0.045 * p1 + 0.08 * p2) * k,
(-0.025 * p1 + 0.045 * p2) * k,
(-0.11 * p1 + 0.06 * p2) * k
);
float roll = (float) (side * (-0.28 * p1 + 0.38 * p2) * k);
float pitch = (float) ((-0.20 * p1 + 0.18 * p2) * k);
return new ViewImpulse(org, tgt, roll, pitch);
}
case SLAM -> {
Vec3 dirView = projectDirToView(actionWorldDir, camForward, camRight, camUp, new Vec3(0.0, -0.7, -0.7));
double joltSin = Math.sin(Math.PI * Math.pow(t, 0.52));
double joltEnv = joltSin * joltSin;
double bounceEnv = 0.0;
if (t > 0.22F) {
double u = Mth.clamp((t - 0.22) / 0.78, 0.0, 1.0);
double sb = Math.sin(Math.PI * u);
bounceEnv = sb * sb;
}
double decay = (1.0 - t) * (1.0 - t);
double shock = Math.sin(t * 28.0) * decay * 0.055 * k;
Vec3 tgt = dirView.scale((0.25 * joltEnv - 0.23 * bounceEnv) * k)
.add(side * shock, shock * 0.9, 0.085 * k * bounceEnv);
Vec3 org = dirView.scale((-0.09 * joltEnv) * k)
.add(side * shock * 0.6, shock * 0.6, 0.08 * k * joltEnv);
float roll = (float) (side * (0.30 * k * joltEnv + shock * 3.4));
float pitch = (float) (0.24 * k * joltEnv - 0.14 * k * bounceEnv);
return new ViewImpulse(org, tgt, roll, pitch);
}
case DETACH_POP -> {
double s = Math.sin(Math.PI * Math.pow(t, 0.58));
double env = s * s;
Vec3 tgt = new Vec3(side * 0.11 * k * env, 0.14 * k * env, 0.26 * k * env);
Vec3 org = new Vec3(side * 0.04 * k * env, 0.05 * k * env, 0.09 * k * env);
float roll = (float) (side * 0.24 * k * env);
float pitch = (float) (0.20 * k * env);
return new ViewImpulse(org, tgt, roll, pitch);
}
case PULL_PUSH -> {
double s = Math.sin(Math.PI * t);
double env = s * s;
float sign = actionScalar;
Vec3 tgt = new Vec3(0.0, -0.035 * sign * k * env, -0.17 * sign * k * env);
Vec3 org = new Vec3(0.0, 0.0, -0.065 * sign * k * env);
float roll = (float) (-side * 0.09 * sign * k * env);
float pitch = (float) (-0.08 * sign * k * env);
return new ViewImpulse(org, tgt, roll, pitch);
}
default -> {
return ViewImpulse.ZERO;
}
}
}

private static Vec3 projectDirToView(Vec3 worldDir, Vec3 camForward, Vec3 camRight, Vec3 camUp, Vec3 fallback) {
if (worldDir == null || worldDir.lengthSqr() < 1.0e-6) {
return fallback.normalize();
}
Vec3 v = new Vec3(worldDir.dot(camRight), worldDir.dot(camUp), -worldDir.dot(camForward));
if (v.lengthSqr() < 1.0e-6) {
return fallback.normalize();
}
return v.normalize();
}

private static ThirdPersonImpulse evaluateThirdPersonImpulse(float side, long nowNanos) {
ThirdPersonImpulse continuous = evaluateThirdPersonContinuousCues(side, nowNanos);
ThirdPersonImpulse action = evaluateThirdPersonActionImpulse(side, nowNanos);
if (continuous == ThirdPersonImpulse.ZERO) {
return action;
}
if (action == ThirdPersonImpulse.ZERO) {
return continuous;
}
return new ThirdPersonImpulse(
action.xRotOffset() + continuous.xRotOffset(),
action.yRotOffset() + continuous.yRotOffset(),
action.zRotOffset() + continuous.zRotOffset()
);
}

public static void applyThirdPersonContinuousOffsets(ModelPart rightArm, ModelPart leftArm) {
long now = System.nanoTime();
ThirdPersonImpulse r = evaluateThirdPersonContinuousCues(1.0F, now);
ThirdPersonImpulse l = evaluateThirdPersonContinuousCues(-1.0F, now);
if (r != ThirdPersonImpulse.ZERO) {
rightArm.xRot += r.xRotOffset();
rightArm.yRot += r.yRotOffset();
rightArm.zRot += r.zRotOffset();
}
if (l != ThirdPersonImpulse.ZERO) {
leftArm.xRot += l.xRotOffset();
leftArm.yRot += l.yRotOffset();
leftArm.zRot += l.zRotOffset();
}
}

private static ThirdPersonImpulse evaluateThirdPersonContinuousCues(float side, long nowNanos) {
if (!ClientGrabSession.isHoldingGrab) {
return ThirdPersonImpulse.ZERO;
}
float dx = 0.0F, dy = 0.0F, dz = 0.0F;
boolean hasAny = false;
double sec = (nowNanos & 0xFFFFFFFFFL) * 1.0e-9;

if (ClientGrabSession.isChargingThrow) {
float c = Mth.clamp(ClientGrabSession.throwChargeProgress, 0.0F, 1.0F);
double pull = Math.pow(c, 0.85);
dx -= (float) (0.42 * pull);
dy -= (float) (side * 0.14 * pull);
dz += (float) (side * 0.12 * pull);
if (c > 0.20F) {
double tension = (c - 0.20) / 0.80;
dx += (float) (Math.sin(sec * 47.0 + side * 1.9) * 0.045 * tension * tension);
dz += (float) (Math.cos(sec * 53.0 + side * 1.1) * 0.040 * tension * tension);
}
hasAny = true;
}

Minecraft mc = Minecraft.getInstance();
if (mc != null && mc.player != null && !mc.player.isCreative() && !mc.player.isSpectator()) {
double load = Math.max(ClientGrabSession.getEncumbranceRatio(mc.player), ClientGrabSession.currentTetherStrain);
double threshold = Math.max(0.15, ClientConfig.INSTANCE.visualShakeThreshold);
if (load > threshold) {
double strainFactor = Mth.clamp((load - threshold) / Math.max(0.1, 1.0 - threshold), 0.0, 1.0);
double amp = 0.055 * strainFactor * strainFactor;
dx += (float) (0.14 * strainFactor + Math.sin(sec * 37.0 + side * 1.7) * amp);
dz += (float) (Math.cos(sec * 43.0 + side * 0.9) * amp);
hasAny = true;
}
}

return hasAny ? new ThirdPersonImpulse(dx, dy, dz) : ThirdPersonImpulse.ZERO;
}

private static ThirdPersonImpulse evaluateThirdPersonActionImpulse(float side, long nowNanos) {
if (activeAction == ActionType.NONE || actionIntensity <= 0.001F) {
return ThirdPersonImpulse.ZERO;
}
double rawT = (nowNanos - actionStartNanos) / actionDurationNanos;
if (!Double.isFinite(rawT) || rawT < 0.0 || rawT >= 1.0) {
return ThirdPersonImpulse.ZERO;
}
float t = (float) rawT;
float k = actionIntensity;
switch (activeAction) {
case THROW -> {
double s = Math.sin(Math.PI * Math.pow(t, 0.58));
double env = s * s;
double splay = Math.sin(Math.PI * t);
return new ThirdPersonImpulse(
(float) (-0.52 * k * env),
(float) (side * 0.38 * k * splay),
(float) (side * 0.32 * k * splay)
);
}
case DISASSEMBLE -> {
double p1 = t < 0.45F ? Math.pow(Math.sin(Math.PI * (t / 0.45)), 2.0) : 0.0;
double p2 = t > 0.28F ? Math.pow(Math.sin(Math.PI * Mth.clamp((t - 0.28) / 0.72, 0.0, 1.0)), 2.0) : 0.0;
return new ThirdPersonImpulse(
(float) ((-0.40 * p1 + 0.26 * p2) * k),
(float) (side * (-0.25 * p1 + 0.38 * p2) * k),
(float) (side * (-0.20 * p1 + 0.30 * p2) * k)
);
}
case SLAM -> {
double env = Math.pow(Math.sin(Math.PI * Math.pow(t, 0.52)), 2.0);
double shock = Math.sin(t * 28.0) * (1.0 - t) * (1.0 - t) * 0.26 * k;
return new ThirdPersonImpulse(
(float) (0.42 * k * env + shock),
(float) (side * 0.24 * k * env),
(float) (side * (0.28 * k * env + shock))
);
}
case DETACH_POP -> {
double env = Math.pow(Math.sin(Math.PI * Math.pow(t, 0.58)), 2.0);
return new ThirdPersonImpulse(
(float) (0.35 * k * env),
(float) (side * 0.20 * k * env),
(float) (side * 0.18 * k * env)
);
}
case PULL_PUSH -> {
double env = Math.pow(Math.sin(Math.PI * t), 2.0);
return new ThirdPersonImpulse(
(float) (-0.20 * actionScalar * k * env),
0.0F,
0.0F
);
}
default -> {
return ThirdPersonImpulse.ZERO;
}
}
}

public static ResolvedHandPair resolveLocalPlayerHands(AbstractClientPlayer player, float partialTick) {
if (!isEnabled() || player == null) {
return null;
}
Minecraft mc = Minecraft.getInstance();
if (mc == null || mc.level == null) {
return null;
}
boolean isGrab = ClientGrabSession.isHoldingGrab
&& !ClientGrabSession.isWaitingForGrabSync
&& ClientGrabSession.grabbedSubLevelId != null
&& ClientGrabSession.localGrabPivot != null;
boolean isAssembly = !isGrab && ClientAssemblyTracker.isActive() && ClientAssemblyTracker.assemblyTargetPos != null;
if (!isGrab && !isAssembly) {
if (ClientRenderState.lastFirstPersonEase > 0.001F && lastResolvedPair != null) {
return lastResolvedPair;
}
if (LEFT_TRACK.initialized || RIGHT_TRACK.initialized || lastResolvedPair != null) {
reset();
}
return null;
}
SubLevel targetSubLevel = null;
Level shapeLevel;
Vector3d localPivot;
UUID sessionKey;
if (isGrab) {
SubLevelContainer container = SubLevelContainer.getContainer(mc.level);
if (container == null) return lastResolvedPair;
targetSubLevel = container.getSubLevel(ClientGrabSession.grabbedSubLevelId);
if (targetSubLevel == null || targetSubLevel.isRemoved()) return lastResolvedPair;
shapeLevel = targetSubLevel.getLevel();
if (shapeLevel == null) return lastResolvedPair;
localPivot = new Vector3d(ClientGrabSession.localGrabPivot);
sessionKey = targetSubLevel.getUniqueId();
} else {
targetSubLevel = ClientAssemblyTracker.assemblySubLevel;
if (targetSubLevel != null && targetSubLevel.isRemoved()) return lastResolvedPair;
shapeLevel = targetSubLevel != null ? targetSubLevel.getLevel() : mc.level;
if (shapeLevel == null) return lastResolvedPair;
BlockPos bp = ClientAssemblyTracker.assemblyTargetPos;
localPivot = new Vector3d(bp.getX() + 0.5, bp.getY() + 0.5, bp.getZ() + 0.5);
sessionKey = targetSubLevel != null ? targetSubLevel.getUniqueId() : null;
}
Pose3dc pose = getInterpolatedPose(targetSubLevel, partialTick);
if (targetSubLevel != null && pose == null) {
return lastResolvedPair;
}
long nowNanos = System.nanoTime();
BlockPos pivotBlock = isAssembly ? ClientAssemblyTracker.assemblyTargetPos : ImmersiveHandAnchorSolver.resolveGrabbedBlockPos(shapeLevel, localPivot);
long gameTime = mc.level.getGameTime();
boolean sessionChanged = (sessionKey == null ? cachedSubLevelId != null : !sessionKey.equals(cachedSubLevelId))
|| (isAssembly != cachedIsAssembly);
boolean targetChanged = sessionChanged
|| (cachedAnchorCenterBlock == null || !cachedAnchorCenterBlock.equals(pivotBlock));
if (targetChanged) {
if (sessionChanged) {
if (cachedIsAssembly && !isAssembly && isGrab) {
startAction(ActionType.DETACH_POP, 230.0, 0.85F, Vec3.ZERO, 0.0F, nowNanos);
}
resetVelocityTracking();
if (lastResolvedPair != null) {
seedTrackFromWorld(LEFT_TRACK, lastResolvedPair.left(), pose, nowNanos);
seedTrackFromWorld(RIGHT_TRACK, lastResolvedPair.right(), pose, nowNanos);
} else {
LEFT_TRACK.reset();
RIGHT_TRACK.reset();
}
}
cachedSubLevelId = sessionKey;
cachedAnchorCenterBlock = pivotBlock;
cachedIsAssembly = isAssembly;
cachedGameTime = gameTime;
cachedBoxes = isAssembly
? ImmersiveHandAnchorSolver.collectWorldBlockSurfaceBoxes(shapeLevel, pivotBlock)
: ImmersiveHandAnchorSolver.collectSubLevelSurfaceBoxes(targetSubLevel, localPivot);
} else if (gameTime - cachedGameTime >= BOX_CACHE_REFRESH_TICKS || gameTime < cachedGameTime) {
cachedGameTime = gameTime;
cachedBoxes = isAssembly
? ImmersiveHandAnchorSolver.collectWorldBlockSurfaceBoxes(shapeLevel, pivotBlock)
: ImmersiveHandAnchorSolver.collectSubLevelSurfaceBoxes(targetSubLevel, localPivot);
}
if (cachedBoxes.isEmpty()) {
return lastResolvedPair;
}
Vec3 eyePos = player.getEyePosition(partialTick);
Vec3 lookDir = player.getViewVector(partialTick);
Vec3 worldUpRef = new Vec3(0.0, 1.0, 0.0);
if (mc.options != null && mc.options.getCameraType().isFirstPerson() && mc.gameRenderer != null) {
Camera cam = mc.gameRenderer.getMainCamera();
if (cam != null && !cam.isDetached()) {
eyePos = cam.getPosition();
lookDir = new Vec3(cam.getLookVector().x(), cam.getLookVector().y(), cam.getLookVector().z());
worldUpRef = new Vec3(cam.getUpVector().x(), cam.getUpVector().y(), cam.getUpVector().z());
}
}
Vec3 pivotWorld = ImmersiveHandAnchorSolver.localPosToWorld(pose, localPivot);
if (!isFinite(eyePos) || !isFinite(pivotWorld)) {
return lastResolvedPair;
}
if (isGrab) {
updatePivotVelocityAndDetectSlam(pivotWorld, player, nowNanos);
}
Vec3 toPivot = pivotWorld.subtract(eyePos);
Vec3 forward = toPivot.lengthSqr() > 1.0e-6 ? toPivot.normalize() : lookDir.normalize();
Vec3 right = forward.cross(worldUpRef);
if (right.lengthSqr() < 1.0e-4) {
float yawRad = (float) Math.toRadians(player.getViewYRot(partialTick));
right = new Vec3(-Math.cos(yawRad), 0.0, -Math.sin(yawRad));
} else {
right = right.normalize();
}
Vec3 up = right.cross(forward).normalize();
double scale = Math.max(0.1, player.getScale());
Vec3 leftShoulder = eyePos.add(right.scale(-0.34 * scale)).add(up.scale(-0.36 * scale)).add(forward.scale(-0.14 * scale));
Vec3 rightShoulder = eyePos.add(right.scale(0.34 * scale)).add(up.scale(-0.36 * scale)).add(forward.scale(-0.14 * scale));
Vector3d anchorSolvePivot = ImmersiveHandAnchorSolver.computeBoxesCenter(cachedBoxes, localPivot);
boolean leftValid = LEFT_TRACK.initialized && LEFT_TRACK.targetAnchor != null
&& ImmersiveHandAnchorSolver.isAnchorStillComfortable(
LEFT_TRACK.targetAnchor, shapeLevel, pivotBlock, anchorSolvePivot, pose, -1.0, forward, right
);
boolean rightValid = RIGHT_TRACK.initialized && RIGHT_TRACK.targetAnchor != null
&& ImmersiveHandAnchorSolver.isAnchorStillComfortable(
RIGHT_TRACK.targetAnchor, shapeLevel, pivotBlock, anchorSolvePivot, pose, 1.0, forward, right
);
if (!leftValid || !rightValid) {
ImmersiveHandAnchorSolver.SolvedPair solved = ImmersiveHandAnchorSolver.solveAnchors(
cachedBoxes, anchorSolvePivot, pose, shapeLevel, pivotBlock, forward, right, up, leftShoulder, rightShoulder
);
if (solved != null) {
if (!leftValid) {
LEFT_TRACK.setTarget(solved.left(), nowNanos);
}
if (!rightValid) {
RIGHT_TRACK.setTarget(solved.right(), nowNanos);
}
}
}
if (!LEFT_TRACK.initialized || !RIGHT_TRACK.initialized || LEFT_TRACK.targetAnchor == null || RIGHT_TRACK.targetAnchor == null) {
return lastResolvedPair;
}
Vector3d leftLocalPos = new Vector3d();
Vector3d leftLocalNorm = new Vector3d();
float leftLift = LEFT_TRACK.evaluateLocal(nowNanos, leftLocalPos, leftLocalNorm);
Vector3d rightLocalPos = new Vector3d();
Vector3d rightLocalNorm = new Vector3d();
float rightLift = RIGHT_TRACK.evaluateLocal(nowNanos, rightLocalPos, rightLocalNorm);
if (isGrab && targetSubLevel != null) {
ImmersiveInteractionAnchorTracker.applyToHandPair(
sessionKey, shapeLevel, pose, player, partialTick, nowNanos,
leftLocalPos, leftLocalNorm, rightLocalPos, rightLocalNorm
);
}
Vec3 leftWorldPos = ImmersiveHandAnchorSolver.localPosToWorld(pose, leftLocalPos);
Vec3 leftWorldNorm = ImmersiveHandAnchorSolver.localDirToWorld(pose, leftLocalNorm);
Vec3 rightWorldPos = ImmersiveHandAnchorSolver.localPosToWorld(pose, rightLocalPos);
Vec3 rightWorldNorm = ImmersiveHandAnchorSolver.localDirToWorld(pose, rightLocalNorm);
if (!isFinite(leftWorldPos) || !isFinite(rightWorldPos)) {
return lastResolvedPair;
}
ResolvedHandPair pair = new ResolvedHandPair(
new ResolvedHand(leftWorldPos, leftWorldNorm, leftLift),
new ResolvedHand(rightWorldPos, rightWorldNorm, rightLift),
pivotWorld
);
lastResolvedPair = pair;
return pair;
}

private static void seedTrackFromWorld(HandTrack track, ResolvedHand prevHand, Pose3dc newPose, long nowNanos) {
if (prevHand == null || !isFinite(prevHand.worldPos())) {
track.reset();
return;
}
Vector3d localPos;
Vector3d localNorm;
if (newPose != null) {
Vec3 inv = newPose.transformPositionInverse(prevHand.worldPos());
localPos = new Vector3d(inv.x, inv.y, inv.z);
Quaterniond invRot = new Quaterniond(newPose.orientation()).invert();
localNorm = new Vector3d(prevHand.worldNormal().x, prevHand.worldNormal().y, prevHand.worldNormal().z);
invRot.transform(localNorm);
} else {
localPos = new Vector3d(prevHand.worldPos().x, prevHand.worldPos().y, prevHand.worldPos().z);
localNorm = new Vector3d(prevHand.worldNormal().x, prevHand.worldNormal().y, prevHand.worldNormal().z);
}
track.seedFromLocal(localPos, localNorm, nowNanos);
}

public static boolean applyThirdPersonArmAim(
Player player,
ModelPart rightArm,
ModelPart leftArm,
float progress,
float swimAmount,
float partialTick
) {
if (!isEnabled() || !(player instanceof AbstractClientPlayer clientPlayer)) {
LEFT_TP_SMOOTH.reset();
RIGHT_TP_SMOOTH.reset();
return false;
}
ResolvedHandPair pair = resolveLocalPlayerHands(clientPlayer, partialTick);
if (pair == null) {
LEFT_TP_SMOOTH.reset();
RIGHT_TP_SMOOTH.reset();
return false;
}
double px = Mth.lerp(partialTick, player.xo, player.getX());
double py = Mth.lerp(partialTick, player.yo, player.getY());
double pz = Mth.lerp(partialTick, player.zo, player.getZ());
float bodyYawDeg = Mth.rotLerp(partialTick, player.yBodyRotO, player.yBodyRot);
double bodyYawRad = Math.toRadians(bodyYawDeg);
double fwdX = -Math.sin(bodyYawRad);
double fwdZ = Math.cos(bodyYawRad);
double rightX = -Math.cos(bodyYawRad);
double rightZ = -Math.sin(bodyYawRad);
double entityScale = Math.max(0.1, player.getScale());
double shoulderHeight = Math.max(0.2 * entityScale, player.getEyeHeight() - 0.245 * entityScale);
double shoulderOffset = 0.3125 * entityScale;
Vec3 rightShoulderWorld = new Vec3(
px + rightX * shoulderOffset,
py + shoulderHeight,
pz + rightZ * shoulderOffset
);
Vec3 leftShoulderWorld = new Vec3(
px - rightX * shoulderOffset,
py + shoulderHeight,
pz - rightZ * shoulderOffset
);
long nowNanos = System.nanoTime();
aimSingleThirdPersonArm(rightArm, RIGHT_TP_SMOOTH, rightShoulderWorld, pair.right().worldPos(), fwdX, fwdZ, rightX, rightZ, progress, swimAmount, 1.0F, nowNanos);
aimSingleThirdPersonArm(leftArm, LEFT_TP_SMOOTH, leftShoulderWorld, pair.left().worldPos(), fwdX, fwdZ, rightX, rightZ, progress, swimAmount, -1.0F, nowNanos);
return true;
}

private static void aimSingleThirdPersonArm(
ModelPart arm,
SmoothedThirdPersonArm smoother,
Vec3 shoulderWorld,
Vec3 targetWorld,
double fwdX,
double fwdZ,
double rightX,
double rightZ,
float progress,
float swimAmount,
float side,
long nowNanos
) {
Vec3 diff = targetWorld.subtract(shoulderWorld);
double len = diff.length();
if (len < 1.0e-5) {
return;
}
Vec3 dir = diff.scale(1.0 / len);
double localForward = dir.x * fwdX + dir.z * fwdZ;
double localRight = dir.x * rightX + dir.z * rightZ;
double localUp = dir.y;
float my = (float) Mth.clamp(-localUp, -1.0, 1.0);
float targetXRot = -(float) Math.acos(my);
float targetYRot = (float) Math.atan2(localRight, Math.max(0.05, localForward));
float minY = side > 0 ? (float) Math.toRadians(-65.0) : (float) Math.toRadians(-75.0);
float maxY = side > 0 ? (float) Math.toRadians(75.0) : (float) Math.toRadians(65.0);
targetYRot = Mth.clamp(targetYRot, minY, maxY);
if (swimAmount > 0.0F) {
targetXRot += swimAmount * ((float) Math.PI / 2.0F);
}
ThirdPersonImpulse tpImpulse = evaluateThirdPersonImpulse(side, nowNanos);
targetXRot += tpImpulse.xRotOffset();
targetYRot += tpImpulse.yRotOffset();
float targetZRot = tpImpulse.zRotOffset();
smoother.updateAndApply(arm, targetXRot, targetYRot, targetZRot, progress, nowNanos);
}

public static Pose3dc getInterpolatedPose(SubLevel subLevel, float partialTick) {
if (subLevel == null) {
return null;
}
if (subLevel instanceof ClientSubLevel clientSubLevel) {
Pose3dc renderPose = clientSubLevel.renderPose(partialTick);
if (renderPose != null) {
return renderPose;
}
}
return subLevel.logicalPose();
}

private static boolean isFinite(Vec3 v) {
return v != null && Double.isFinite(v.x) && Double.isFinite(v.y) && Double.isFinite(v.z);
}
}