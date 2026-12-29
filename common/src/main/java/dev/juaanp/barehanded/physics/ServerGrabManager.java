package dev.juaanp.barehanded.physics;

import dev.juaanp.barehanded.Constants;
import dev.juaanp.barehanded.api.BarehandedEvents;
import dev.juaanp.barehanded.config.ServerConfig;
import dev.juaanp.barehanded.platform.Services;
import dev.juaanp.barehanded.util.EncumbranceHelper;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class ServerGrabManager {
private static final ResourceLocation MOVEMENT_PENALTY_ID = ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "grab_movement_penalty");
private static final Map<UUID, GrabSession> ACTIVE_GRABS = new HashMap<>();
private static final Set PENDING_PHYSICS_PLACEMENTS = new HashSet<>();
private static final Map<UUID, Boolean> CLIENT_DISASSEMBLY_ENABLED = new HashMap<>();
private static final Set SUPER_STRENGTH_OVERRIDES = new HashSet<>();

public static Map<UUID, GrabSession> getActiveGrabs() {
return ACTIVE_GRABS;
}

public static void markPendingPhysicsPlacement(Player player) {
PENDING_PHYSICS_PLACEMENTS.add(player.getUUID());
}

public static void clearPendingPhysicsPlacement(Player player) {
PENDING_PHYSICS_PLACEMENTS.remove(player.getUUID());
}

public static boolean hasPendingPhysicsPlacement(Player player) {
return PENDING_PHYSICS_PLACEMENTS.contains(player.getUUID());
}

public static void setClientDisassemblyEnabled(Player player, boolean enabled) {
CLIENT_DISASSEMBLY_ENABLED.put(player.getUUID(), enabled);
}

public static boolean isClientDisassemblyEnabled(Player player) {
return CLIENT_DISASSEMBLY_ENABLED.getOrDefault(player.getUUID(), true);
}

public static void setSuperStrengthOverride(Player player, boolean enabled) {
if (player == null) return;
if (enabled) {
SUPER_STRENGTH_OVERRIDES.add(player.getUUID());
} else {
SUPER_STRENGTH_OVERRIDES.remove(player.getUUID());
}
}

public static boolean hasSuperStrengthOverride(Player player) {
return player != null && SUPER_STRENGTH_OVERRIDES.contains(player.getUUID());
}

public static int getLifterCount(UUID subLevelId) {
if (subLevelId == null) return 0;
int count = 0;
for (GrabSession session : ACTIVE_GRABS.values()) {
if (session != null && session.subLevel != null && !session.subLevel.isRemoved()
&& subLevelId.equals(session.subLevel.getUniqueId())) {
count++;
}
}
return count;
}

public static int getDisassembleBlockLimit(Player player) {
int base = ServerConfig.INSTANCE.disassembleBlockLimit;
if (base <= 0) return 0;
return base + dev.juaanp.barehanded.registry.BarehandedAttributes.getExtraDisassembleBlocks(player);
}

public static boolean canPlayerGrab(Player player) {
if (player.isSpectator() && !ServerConfig.INSTANCE.allowSpectatorGrabbing) return false;
if (ACTIVE_GRABS.containsKey(player.getUUID())) return false;

if (ServerConfig.INSTANCE.preventGrabbingWhilePassenger &&
        player.isPassenger() && player.getVehicle() != null) {
    return false;
}

return true;

}

public static boolean isHoldingSubLevel(Player player, ServerSubLevel subLevel) {
GrabSession grab = ACTIVE_GRABS.get(player.getUUID());
return grab != null && subLevel.equals(grab.subLevel);
}

public static boolean isPlayerGrabbing(Player player) {
return ACTIVE_GRABS.containsKey(player.getUUID());
}

public static ServerSubLevel getGrabbedSubLevel(Player player) {
GrabSession grab = ACTIVE_GRABS.get(player.getUUID());
return grab != null ? grab.subLevel : null;
}

public static GrabSession getGrabSession(Player player) {
return ACTIVE_GRABS.get(player.getUUID());
}

public static void registerGrab(Player player, GrabSession session) {
int priorLifters = session.subLevel != null ? getLifterCount(session.subLevel.getUniqueId()) : 0;
session.syncRelativeOrientation(player, session.targetGlobalOrientation);
ACTIVE_GRABS.put(player.getUUID(), session);
GrabColliderShrinkHelper.onGrabStart(session.subLevel, session.pipeline);
dev.juaanp.barehanded.util.SubLevelMaterialHelper.playMaterialGrabSound(session.subLevel, player, session.localPivot);
if (ServerConfig.INSTANCE.enableCooperativeLifting && priorLifters >= 1 && session.subLevel != null && !session.subLevel.isRemoved()) {
if (ServerConfig.INSTANCE.enableTactileAudioAndParticles && player.level() instanceof net.minecraft.server.level.ServerLevel sl) {
sl.playSound(null, player.blockPosition(), net.minecraft.sounds.SoundEvents.ARMOR_EQUIP_LEATHER.value(),
net.minecraft.sounds.SoundSource.PLAYERS, 0.45f, 1.15f);
Vector3d wp = session.subLevel.logicalPose().transformPosition(new Vector3d(session.localPivot));
sl.sendParticles(net.minecraft.core.particles.ParticleTypes.CLOUD, wp.x, wp.y, wp.z, 5, 0.2, 0.2, 0.2, 0.02);
}
syncCooperativeEffectiveMass(session.subLevel);
}
}

private static void syncCooperativeEffectiveMass(ServerSubLevel subLevel) {
if (!ServerConfig.INSTANCE.enableCooperativeLifting || subLevel == null || subLevel.isRemoved()) return;
UUID subId = subLevel.getUniqueId();
int lifters = getLifterCount(subId);
if (lifters <= 0) return;
double rawMass = subLevel.getMassTracker() != null ? subLevel.getMassTracker().getMass() : 0.0;
double coopDivisor = lifters > 1 ? (1.0 + (lifters - 1) * (1.0 + ServerConfig.INSTANCE.cooperativeForceBonusPerExtraPlayer)) : 1.0;
double effectiveMass = rawMass / Math.max(1.0, coopDivisor);
Level lvl = subLevel.getLevel();
if (lvl == null) return;
for (Map.Entry<UUID, GrabSession> entry : ACTIVE_GRABS.entrySet()) {
GrabSession gs = entry.getValue();
if (gs != null && gs.subLevel != null && subId.equals(gs.subLevel.getUniqueId())) {
Player p = lvl.getPlayerByUUID(entry.getKey());
if (p != null) {
Services.NETWORK.sendSyncGrabState(p, effectiveMass, subId, gs.localPivot, gs.distance);
}
}
}
}

public static void stopGrabbing(UUID playerId) {
GrabSession session = ACTIVE_GRABS.remove(playerId);
GrabPhysicsController.cleanupPlayer(playerId);
if (session != null) {
ImpactDisassembleHandler.cleanup(session.subLevel.getUniqueId());
Level level = session.subLevel.getLevel();
Player player = level != null ? level.getPlayerByUUID(playerId) : null;
if (session.constraintHandle != null && !session.subLevel.isRemoved()) {
session.pipeline.wakeUp(session.subLevel);
session.constraintHandle.remove();
}
clampReleaseVelocity(session, player);
int remainingLifters = getLifterCount(session.subLevel.getUniqueId());
if (remainingLifters == 0) {
GrabColliderShrinkHelper.onGrabEnd(session.subLevel);
ThrownSubLevelTracker.track(session.subLevel, player);
if (player != null && !session.subLevel.isRemoved() && (player.isShiftKeyDown() || session.lastLinearSpeed < 1.8)) {
Vector3d wp = session.subLevel.logicalPose().transformPosition(new Vector3d(session.localPivot));
dev.juaanp.barehanded.util.SubLevelMaterialHelper.playMaterialImpactSound(
session.subLevel, new Vec3(wp.x, wp.y, wp.z), 1.4, session.localPivot, false);
}
} else {
syncCooperativeEffectiveMass(session.subLevel);
}
Services.NETWORK.sendGhostStateSync(session.subLevel, playerId, (byte) 0);
if (player != null) {
clearPlayerMovementPenalty(player);
Services.NETWORK.sendStopGrabbingAnimation(player);
BarehandedEvents.fireOnRelease(player, session.subLevel);
}
}
}

private static void clampReleaseVelocity(GrabSession session, Player player) {
if (session.pipeline == null || session.subLevel.isRemoved()) return;
Vector3d linVel = session.pipeline.getLinearVelocity(session.subLevel, new Vector3d());
Vector3d angVel = session.pipeline.getAngularVelocity(session.subLevel, new Vector3d());
boolean modified = false;
if (!linVel.isFinite()) { linVel.zero(); modified = true; }
if (!angVel.isFinite()) { angVel.zero(); modified = true; }
double maxLin = ServerConfig.INSTANCE.maxReleaseLinearSpeed;
double maxAng = ServerConfig.INSTANCE.maxReleaseAngularSpeed;
if (session.stickyBlockKind != 0 && player != null && !GrabSession.hasSuperStrength(player)) {
linVel.mul(0.22);
angVel.mul(0.30);
maxLin *= 0.30;
maxAng *= 0.35;
modified = true;
if (ServerConfig.INSTANCE.enableTactileAudioAndParticles && player.level() instanceof net.minecraft.server.level.ServerLevel sl) {
boolean isHoney = session.stickyBlockKind == 2;
sl.playSound(null, player.blockPosition(),
isHoney ? net.minecraft.sounds.SoundEvents.HONEY_BLOCK_SLIDE : net.minecraft.sounds.SoundEvents.SLIME_BLOCK_STEP,
net.minecraft.sounds.SoundSource.BLOCKS, 0.32f, 0.85f + sl.random.nextFloat() * 0.25f);
Vector3d wp = session.subLevel.logicalPose().transformPosition(new Vector3d(session.localPivot));
sl.sendParticles(
isHoney ? net.minecraft.core.particles.ParticleTypes.DRIPPING_HONEY : net.minecraft.core.particles.ParticleTypes.ITEM_SLIME,
wp.x, wp.y, wp.z, 4, 0.18, 0.18, 0.18, 0.03);
}
} else if (player != null && player.isShiftKeyDown()) {
linVel.mul(0.25);
angVel.mul(0.25);
maxLin *= 0.35;
maxAng *= 0.35;
modified = true;
} else {
Vector3d latestLin = session.subLevel.latestLinearVelocity;
if (latestLin != null && latestLin.isFinite() && latestLin.lengthSquared() > linVel.lengthSquared()) {
linVel.set(latestLin);
modified = true;
}
boolean hasSuperStrength = player != null && GrabSession.hasSuperStrength(player);
double mass = session.subLevel.getMassTracker().getMass();
double encRatio = (player != null && !hasSuperStrength) ? EncumbranceHelper.getEncumbranceRatio(mass, player) : 0.0;
if (!Double.isFinite(encRatio)) encRatio = 0.0;
encRatio = Mth.clamp(encRatio, 0.0, 1.0);
if (!hasSuperStrength) {
maxLin *= Mth.lerp(encRatio, 1.0, 0.35);
}
double speed = linVel.length();
Vector3d playerVel = session.getPlayerVelocityBlocksPerSec(player);
double playerSpeed = playerVel.length();
boolean playerMoving = playerSpeed > 0.2;
if (speed > 0.35 || playerMoving) {
if (player != null && playerMoving) {
double playerVelTransfer = 0.45 * (1.0 - encRatio * 0.5);
double addY = playerVel.y >= 0.0 ? Math.min(playerVel.y * playerVelTransfer, 10.0) : Math.max(playerVel.y * playerVelTransfer * 0.5, -6.0);
linVel.add(playerVel.x * playerVelTransfer, addY, playerVel.z * playerVelTransfer);
maxLin += Math.min(playerSpeed, 15.0);
}
double throwBoost = hasSuperStrength
? ServerConfig.INSTANCE.throwVelocityMultiplier
: Mth.lerp(encRatio, ServerConfig.INSTANCE.throwVelocityMultiplier, 0.55);
linVel.mul(throwBoost);
modified = true;
}
}
double linSq = linVel.lengthSquared();
if (linSq > maxLin * maxLin) {
linVel.mul(maxLin / Math.sqrt(linSq));
modified = true;
}
double angSq = angVel.lengthSquared();
if (angSq > maxAng * maxAng) {
angVel.mul(maxAng / Math.sqrt(angSq));
modified = true;
}
if (modified) {
session.pipeline.resetVelocity(session.subLevel);
session.pipeline.addLinearAndAngularVelocity(session.subLevel, linVel, angVel);
session.subLevel.latestLinearVelocity.set(linVel);
session.subLevel.latestAngularVelocity.set(angVel);
}
}

public static void clearPlayerMovementPenalty(Player player) {
AttributeInstance moveSpeed = player.getAttribute(Attributes.MOVEMENT_SPEED);
if (moveSpeed != null && moveSpeed.getModifier(MOVEMENT_PENALTY_ID) != null) {
moveSpeed.removeModifier(MOVEMENT_PENALTY_ID);
}
GrabSession grab = ACTIVE_GRABS.get(player.getUUID());
if (grab != null) {
grab.lastAppliedMovementPenalty = 0.0;
}
}

public static ResourceLocation getMovementPenaltyId() {
return MOVEMENT_PENALTY_ID;
}

public static void onPlayerLoggedOut(Player player) {
stopGrabbing(player.getUUID());
clearPendingPhysicsPlacement(player);
CLIENT_DISASSEMBLY_ENABLED.remove(player.getUUID());
}

public static void onPlayerDeath(Player player) {
stopGrabbing(player.getUUID());
clearPendingPhysicsPlacement(player);
}

public static void clearAll() {
for (GrabSession session : ACTIVE_GRABS.values()) {
if (session != null && session.constraintHandle != null && !session.subLevel.isRemoved()) {
session.constraintHandle.remove();
}
}
ACTIVE_GRABS.clear();
PENDING_PHYSICS_PLACEMENTS.clear();
CLIENT_DISASSEMBLY_ENABLED.clear();
SUPER_STRENGTH_OVERRIDES.clear();
ThrownSubLevelTracker.clearAll();
GrabColliderShrinkHelper.clearAll();
GrabPhysicsController.clearAll();
}

}