package dev.juaanp.barehanded.physics;

import dev.ryanhcode.sable.api.physics.PhysicsPipeline;
import dev.ryanhcode.sable.api.physics.constraint.PhysicsConstraintHandle;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import net.minecraft.util.Mth;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;

public class GrabSession {
public final ServerSubLevel subLevel;
public float distance;
public float targetDistance;
public final PhysicsPipeline pipeline;
public PhysicsConstraintHandle constraintHandle;

public final Vector3d localPivot;
public final Vector3d localCenterOfMass;

public boolean isRotating = false;
public int rotationTicksLeft = 0;
public boolean rotateAroundCenter = false;
public boolean usingComConstraint = false;
public float comDistance = 0.0f;
public final Vector3d comAnchorOffset = new Vector3d();
public int regripCooldownTicks = 0;
public int rotationSettleTicks = 0;
public int rotationOverlapGraceTicks = 0;
public boolean isActivelyRotationSlewing = false;
public double snapYawAccum = 0.0;
public double snapPitchAccum = 0.0;
public boolean wasSnapRotating = false;
public double lastSnapAngleDegrees = 0.0;
public boolean snapLockedToGrid = false;
public final Quaterniond lastOrientationForSwoosh = new Quaterniond();
public boolean hasLastOrientationForSwoosh = false;
public int rotationSwooshCooldownTicks = 0;
public double smoothedAngularSpeed = 0.0;
public double lastLinearSpeed = 0.0;
public int slamSoundCooldownTicks = 0;
public int ambientParticleTicker = 0;
public int lastFluidState = 0;
public int fluidSplashCooldownTicks = 0;
public int containerRattleCooldownTicks = 0;
public final int containerKind;
public final int stickyBlockKind;
public final AmbientEmitter[] ambientEmitters;

public record AmbientEmitter(double localX, double localY, double localZ, int kind) {}

public int suspendTicksLeft = 0;
public boolean isAltDown = false;

public byte lastCollisionMask = -1;
public boolean hasSyncedGhostState = false;

public final Vector3d anchorGlobalOrigin = new Vector3d();
public final Vector3d smoothedTargetAnchor = new Vector3d();
public boolean hasSmoothedTarget = false;
public final Vector3d lastPlayerEyePos = new Vector3d();
public final Vector3d smoothedPlayerEyeDelta = new Vector3d();
public boolean hasLastPlayerEyePos = false;
public final Vector3d lastPlayerPos = new Vector3d();
public final Vector3d smoothedPlayerDelta = new Vector3d();
public boolean hasLastPlayerPos = false;
public final Quaterniond baseOrientation = new Quaterniond();
public final Quaterniond targetGlobalOrientation = new Quaterniond();
public final Quaterniond desiredGridOrientation = new Quaterniond();
public boolean hasDesiredGridOrientation = false;
public final double approxRadius;
public final Quaterniond relativeOrientation = new Quaterniond();
public boolean hasSyncedRelativeOrientation = false;

public double lastAppliedMovementPenalty = 0.0;

public final Vector3d accumulatedPivotOffset = new Vector3d();

public int impactTicks = 0;

public final boolean containsSurfMechanicalBlocks;

public GrabSession(ServerSubLevel subLevel, float distance, Vector3d localPivot, Vector3d localCenterOfMass,
                   Vector3d initialTarget, Quaterniond initialOrient, PhysicsPipeline pipeline,
                   boolean containsSurfMechanicalBlocks) {
    this.subLevel = subLevel;
    this.distance = distance;
    this.targetDistance = distance;
    this.localPivot = localPivot;
    this.localCenterOfMass = localCenterOfMass;
    this.pipeline = pipeline;
    this.containsSurfMechanicalBlocks = containsSurfMechanicalBlocks;

    this.anchorGlobalOrigin.set(initialTarget);
    this.smoothedTargetAnchor.set(initialTarget);
    this.hasSmoothedTarget = true;
    this.baseOrientation.set(initialOrient);
    this.targetGlobalOrientation.set(initialOrient);
    this.desiredGridOrientation.set(initialOrient);
    this.approxRadius = computeApproxRadius(subLevel);
this.ambientEmitters = collectAmbientEmitters(subLevel);
int[] traits = detectSubLevelTraits(subLevel);
this.containerKind = traits[0];
this.stickyBlockKind = traits[1];
}

private static int[] detectSubLevelTraits(ServerSubLevel subLevel) {
int container = 0;
int sticky = 0;
if (subLevel == null || subLevel.getPlot() == null || subLevel.getLevel() == null) return new int[]{0, 0};
net.minecraft.server.level.ServerLevel sl = subLevel.getLevel();
net.minecraft.core.BlockPos.MutableBlockPos pos = new net.minecraft.core.BlockPos.MutableBlockPos();
int checked = 0;
for (PlotChunkHolder chunk : subLevel.getPlot().getLoadedChunks()) {
if (chunk == null || chunk.getBoundingBox() == null) continue;
var b = chunk.getBoundingBox();
int bx = chunk.getPos().getMinBlockX();
int bz = chunk.getPos().getMinBlockZ();
for (int x = b.minX(); x <= b.maxX(); x++) {
for (int y = b.minY(); y <= b.maxY(); y++) {
for (int z = b.minZ(); z <= b.maxZ(); z++) {
if (++checked > 128) return new int[]{container, sticky};
pos.set(bx + x, y, bz + z);
var blk = sl.getBlockState(pos).getBlock();
if (blk instanceof net.minecraft.world.level.block.ShulkerBoxBlock) {
if (hasContainerItems(sl, pos)) container = 2;
} else if (container == 0 && (blk instanceof net.minecraft.world.level.block.ChestBlock
|| blk instanceof net.minecraft.world.level.block.BarrelBlock)) {
if (hasContainerItems(sl, pos)) container = 1;
}
if (blk instanceof net.minecraft.world.level.block.HoneyBlock) {
sticky = 2;
} else if (sticky == 0 && blk instanceof net.minecraft.world.level.block.SlimeBlock) {
sticky = 1;
}
}
}
}
}
return new int[]{container, sticky};
}

private static boolean hasContainerItems(net.minecraft.server.level.ServerLevel sl, net.minecraft.core.BlockPos pos) {
net.minecraft.world.level.block.entity.BlockEntity be = sl.getBlockEntity(pos);
if (be instanceof net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity r && r.getLootTable() != null) {
return true;
}
if (be instanceof net.minecraft.world.Container c) {
int size = c.getContainerSize();
for (int i = 0; i < size; i++) {
if (!c.getItem(i).isEmpty()) return true;
}
}
return false;
}

private static AmbientEmitter[] collectAmbientEmitters(ServerSubLevel subLevel) {
java.util.ArrayList list = new java.util.ArrayList();
if (subLevel == null || subLevel.getPlot() == null || subLevel.getLevel() == null) return new AmbientEmitter[0];
net.minecraft.server.level.ServerLevel sl = subLevel.getLevel();
net.minecraft.core.BlockPos.MutableBlockPos pos = new net.minecraft.core.BlockPos.MutableBlockPos();
int checked = 0;
for (PlotChunkHolder chunk : subLevel.getPlot().getLoadedChunks()) {
if (chunk == null || chunk.getBoundingBox() == null) continue;
var b = chunk.getBoundingBox();
int bx = chunk.getPos().getMinBlockX();
int bz = chunk.getPos().getMinBlockZ();
for (int x = b.minX(); x <= b.maxX(); x++) {
for (int y = b.minY(); y <= b.maxY(); y++) {
for (int z = b.minZ(); z <= b.maxZ(); z++) {
if (++checked > 256) return (AmbientEmitter[]) list.toArray(new AmbientEmitter[0]);
pos.set(bx + x, y, bz + z);
net.minecraft.world.level.block.state.BlockState st = sl.getBlockState(pos);
if (st.isAir()) continue;
net.minecraft.world.level.block.Block blk = st.getBlock();
int kind = 0;
if (blk instanceof net.minecraft.world.level.block.CampfireBlock && st.hasProperty(net.minecraft.world.level.block.CampfireBlock.LIT) && st.getValue(net.minecraft.world.level.block.CampfireBlock.LIT)) {
kind = 1;
} else if (blk == net.minecraft.world.level.block.Blocks.SOUL_TORCH || blk == net.minecraft.world.level.block.Blocks.SOUL_WALL_TORCH || blk == net.minecraft.world.level.block.Blocks.SOUL_LANTERN) {
kind = 3;
} else if (blk instanceof net.minecraft.world.level.block.TorchBlock || blk instanceof net.minecraft.world.level.block.LanternBlock) {
kind = 2;
} else if ((blk instanceof net.minecraft.world.level.block.CandleBlock || blk instanceof net.minecraft.world.level.block.AbstractFurnaceBlock)
&& st.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT)
&& st.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT)) {
kind = 2;
} else if (blk == net.minecraft.world.level.block.Blocks.CRYING_OBSIDIAN) {
kind = 4;
}
if (kind != 0) {
list.add(new AmbientEmitter(pos.getX() + 0.5, pos.getY() + 0.72, pos.getZ() + 0.5, kind));
if (list.size() >= 6) return (AmbientEmitter[]) list.toArray(new AmbientEmitter[0]);
}
}
}
}
}
return (AmbientEmitter[]) list.toArray(new AmbientEmitter[0]);
}

private static double computeApproxRadius(ServerSubLevel subLevel) {
    if (subLevel == null || subLevel.getPlot() == null) return 0.866;
    try {
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        boolean found = false;
        for (PlotChunkHolder chunk : subLevel.getPlot().getLoadedChunks()) {
            if (chunk == null || chunk.getBoundingBox() == null) continue;
            var b = chunk.getBoundingBox();
            if (b.minX() > b.maxX() || b.minY() > b.maxY() || b.minZ() > b.maxZ()) continue;
            int bx = chunk.getPos().getMinBlockX();
            int bz = chunk.getPos().getMinBlockZ();
            minX = Math.min(minX, bx + b.minX());
            maxX = Math.max(maxX, bx + b.maxX());
            minY = Math.min(minY, b.minY());
            maxY = Math.max(maxY, b.maxY());
            minZ = Math.min(minZ, bz + b.minZ());
            maxZ = Math.max(maxZ, bz + b.maxZ());
            found = true;
        }
        if (!found) return 0.866;
        double dx = (maxX - minX) + 1.0;
        double dy = (maxY - minY) + 1.0;
        double dz = (maxZ - minZ) + 1.0;
        double halfDiag = 0.5 * Math.sqrt(dx * dx + dy * dy + dz * dz);
        return Mth.clamp(halfDiag, 0.5, 12.0);
    } catch (Exception e) {
        return 0.866;
    }
}

public void syncRelativeOrientation(net.minecraft.world.entity.player.Player player, Quaterniondc worldOrientation) {
    Quaterniond playerYaw = new Quaterniond().rotateY(Math.toRadians(-player.getYRot()));
    this.relativeOrientation.set(playerYaw).invert().mul(worldOrientation).normalize();
    this.hasSyncedRelativeOrientation = true;
}

public Vector3d getPlayerVelocityBlocksPerSec(net.minecraft.world.entity.player.Player player) {
Vector3d vel = new Vector3d();
if (this.hasLastPlayerPos && this.smoothedPlayerDelta.isFinite()) {
vel.set(this.smoothedPlayerDelta);
if (player != null) {
double dx = player.getX() - this.lastPlayerPos.x;
double dy = player.getY() - this.lastPlayerPos.y;
double dz = player.getZ() - this.lastPlayerPos.z;
double dSq = dx * dx + dy * dy + dz * dz;
if (Double.isFinite(dSq) && dSq <= 25.0) {
vel.lerp(new Vector3d(dx, dy, dz), 0.45);
}
}
vel.mul(20.0);
} else if (player != null) {
double dx = player.getX() - player.xo;
double dy = player.getY() - player.yo;
double dz = player.getZ() - player.zo;
double dSq = dx * dx + dy * dy + dz * dz;
if (Double.isFinite(dSq) && dSq > 1.0e-6 && dSq <= 25.0) {
vel.set(dx * 20.0, dy * 20.0, dz * 20.0);
} else {
net.minecraft.world.phys.Vec3 dm = player.getDeltaMovement();
if (Double.isFinite(dm.x) && Double.isFinite(dm.y) && Double.isFinite(dm.z)) {
vel.set(dm.x * 20.0, dm.y * 20.0, dm.z * 20.0);
}
}
}
if (player != null && vel.lengthSquared() < 1.0e-4) {
net.minecraft.world.phys.Vec3 dm = player.getDeltaMovement();
if (Double.isFinite(dm.x) && Double.isFinite(dm.y) && Double.isFinite(dm.z)) {
vel.set(dm.x * 20.0, dm.y * 20.0, dm.z * 20.0);
}
}
if (!vel.isFinite()) {
vel.zero();
} else {
double lenSq = vel.lengthSquared();
if (lenSq > 30.0 * 30.0) {
vel.mul(30.0 / Math.sqrt(lenSq));
}
}
return vel;
}

public boolean isRotationProtectionActive() {
    return isRotating || isActivelyRotationSlewing || rotationSettleTicks > 0;
}

public static boolean hasSuperStrength(net.minecraft.world.entity.player.Player player) {
    return (player.isCreative() && dev.juaanp.barehanded.config.ServerConfig.INSTANCE.creativeSuperStrength) ||
            (player.isSpectator() && dev.juaanp.barehanded.config.ServerConfig.INSTANCE.spectatorSuperStrength) ||
ServerGrabManager.hasSuperStrengthOverride(player);
}

}