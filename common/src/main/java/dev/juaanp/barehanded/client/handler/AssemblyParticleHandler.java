package dev.juaanp.barehanded.client.handler;

import dev.juaanp.barehanded.client.ClientPayloadHandler;
import dev.juaanp.barehanded.config.ClientConfig;
import dev.juaanp.barehanded.config.ServerConfig;
import net.minecraft.util.Mth;
import dev.juaanp.barehanded.util.AssemblyBehaviorHelper;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

// Spawns subtle grab-point and attached-seam block particles during barehanded assembly pulling.
public final class AssemblyParticleHandler {
private static final int MAX_SCANNED_BLOCKS = 32;
private static final double REMOTE_PARTICLE_RANGE_SQ = 32.0 * 32.0;


public record AttachedSeam(
        BlockPos pulledPos,
        Direction attachedFace,
        BlockState pulledState,
        BlockState neighborState,
        Direction[] exposedEdges
) {}

private record CachedRemoteSeams(BlockPos targetPos, List<AttachedSeam> seams) {}

private static final Map<UUID, CachedRemoteSeams> REMOTE_SEAM_CACHE = new ConcurrentHashMap<>();

private AssemblyParticleHandler() {}

public static void clearRemoteCache() {
    REMOTE_SEAM_CACHE.clear();
}

public static List<AttachedSeam> collectAttachedSeams(Level level, BlockPos anchorPos, List<BlockPos> pulledBlocks) {
    if (level == null || anchorPos == null || pulledBlocks == null || pulledBlocks.isEmpty()) {
        return Collections.emptyList();
    }

    Set<BlockPos> pulledSet = new HashSet<>(pulledBlocks);
    List<BlockPos> toScan = pulledBlocks;
    if (pulledBlocks.size() > MAX_SCANNED_BLOCKS) {
        toScan = new ArrayList<>(pulledBlocks);
        toScan.sort(Comparator.comparingDouble(p -> p.distSqr(anchorPos)));
        toScan = toScan.subList(0, MAX_SCANNED_BLOCKS);
    }

    List<AttachedSeam> seams = new ArrayList<>();
    for (BlockPos pos : toScan) {
        BlockState pulledState = level.getBlockState(pos);
        if (pulledState.isAir()) continue;

        for (Direction face : Direction.values()) {
            BlockPos neighborPos = pos.relative(face);
            if (pulledSet.contains(neighborPos)) continue;

            BlockState neighborState = level.getBlockState(neighborPos);
            if (neighborState.isAir()
                    || !neighborState.getFluidState().isEmpty()
                    || neighborState.canBeReplaced()
                    || neighborState.getCollisionShape(level, neighborPos).isEmpty()) {
                continue;
            }

            List<Direction> exposed = new ArrayList<>(4);
            for (Direction edgeDir : Direction.values()) {
                if (edgeDir.getAxis() == face.getAxis()) continue;
                BlockPos edgeBesidePulled = pos.relative(edgeDir);
                BlockPos edgeBesideNeighbor = neighborPos.relative(edgeDir);
                boolean pulledSideOpen = !level.getBlockState(edgeBesidePulled).isSolidRender(level, edgeBesidePulled);
                boolean neighborSideOpen = !level.getBlockState(edgeBesideNeighbor).isSolidRender(level, edgeBesideNeighbor);
                if (pulledSideOpen || neighborSideOpen) {
                    exposed.add(edgeDir);
                }
            }

            if (!exposed.isEmpty()) {
                seams.add(new AttachedSeam(pos, face, pulledState, neighborState, exposed.toArray(new Direction[0])));
            }
        }
    }
    return seams;
}

public static void tickLocalAssemblyParticles(
        Minecraft mc,
        BlockPos targetPos,
        SubLevel subLevel,
        List<AttachedSeam> seams,
        float pullIntensity,
        float chargeProgress
) {
    if (!ServerConfig.INSTANCE.enableTactileAudioAndParticles) return;
    if (mc == null || mc.level == null || mc.player == null || targetPos == null) return;
    float clampedPull = Math.max(0.0F, Math.min(1.0F, pullIntensity));
    float clampedCharge = Math.max(0.0F, Math.min(1.0F, chargeProgress));
    float shakeThreshold = getShakeThreshold();
    if (clampedPull < 0.45F || clampedCharge < shakeThreshold) return;

    Level shapeLevel = subLevel != null && !subLevel.isRemoved() ? subLevel.getLevel() : mc.level;
    if (shapeLevel == null) return;
    BlockState targetState = shapeLevel.getBlockState(targetPos);
    if (targetState.isAir()) return;

    RandomSource rng = mc.level.random;
    float forceFactor = Mth.clamp((clampedPull - 0.45F) / 0.55F, 0.0F, 1.0F);
    float shakeProgress = Mth.clamp((clampedCharge - shakeThreshold) / Math.max(0.05F, 1.0F - shakeThreshold), 0.0F, 1.0F);

    spawnGrabPointParticles(mc.level, mc.player, targetPos, subLevel, targetState, forceFactor, shakeProgress, true, rng);
    spawnSeamParticles(mc.level, subLevel, seams, forceFactor, shakeProgress, rng);
}

public static void spawnLocalDetachBurst(
        Minecraft mc,
        BlockPos targetPos,
        SubLevel subLevel,
        List<AttachedSeam> seams
) {
    if (!ServerConfig.INSTANCE.enableTactileAudioAndParticles) return;
    if (mc == null || mc.level == null || mc.player == null || targetPos == null) return;

    Level shapeLevel = subLevel != null && !subLevel.isRemoved() ? subLevel.getLevel() : mc.level;
    if (shapeLevel == null) return;
    BlockState targetState = shapeLevel.getBlockState(targetPos);
    RandomSource rng = mc.level.random;

    if (!targetState.isAir()) {
        Vec3[] grips = resolveGripPoints(mc.player, targetPos, subLevel, true);
        if (grips != null) {
            spawnSingleChip(mc.level, targetState, grips[0], grips[2], 0.045, 0.03, rng);
            spawnSingleChip(mc.level, targetState, grips[1], grips[3], 0.045, 0.03, rng);
        }
    }

    if (seams != null && !seams.isEmpty()) {
        int burstCount = Math.min(8, Math.max(2, seams.size() * 2));
        for (int i = 0; i < burstCount; i++) {
            AttachedSeam seam = seams.get(i % seams.size());
            spawnSingleSeamChip(mc.level, subLevel, seam, 1.35, rng);
        }
    }
}

public static void tickRemoteAssemblyParticles(Minecraft mc) {
    if (!ServerConfig.INSTANCE.enableTactileAudioAndParticles) return;
    if (mc == null || mc.level == null || mc.player == null) return;

    if (ClientPayloadHandler.ASSEMBLING_STATES.isEmpty()) {
        if (!REMOTE_SEAM_CACHE.isEmpty()) {
            REMOTE_SEAM_CACHE.clear();
        }
        return;
    }

    UUID localId = mc.player.getUUID();
    RandomSource rng = mc.level.random;

    for (UUID uuid : ClientPayloadHandler.ASSEMBLING_STATES.keySet()) {
        if (localId.equals(uuid)) continue;
        ClientPayloadHandler.RemoteAssemblyState state = ClientPayloadHandler.getRemoteAssemblyState(uuid);
        if (state == null || state.targetPos() == null) {
            REMOTE_SEAM_CACHE.remove(uuid);
            continue;
        }
        float pull = Math.max(0.0F, Math.min(1.0F, state.pullIntensity()));
        float charge = Math.max(0.0F, Math.min(1.0F, state.chargeProgress()));
        float shakeThreshold = getShakeThreshold();
        if (pull < 0.45F || charge < shakeThreshold) {
            continue;
        }
        Player remote = mc.level.getPlayerByUUID(uuid);
        if (remote == null || remote.isRemoved() || remote.distanceToSqr(mc.player) > REMOTE_PARTICLE_RANGE_SQ) {
            continue;
        }
        BlockPos targetPos = state.targetPos();
        BlockState targetState = mc.level.getBlockState(targetPos);
        if (targetState.isAir()) continue;

        CachedRemoteSeams cached = REMOTE_SEAM_CACHE.get(uuid);
        if (cached == null || !targetPos.equals(cached.targetPos())) {
            List<BlockPos> connected = AssemblyBehaviorHelper.getConnectedBlocks(mc.level, targetPos);
            List<AttachedSeam> seams = collectAttachedSeams(mc.level, targetPos, connected);
            cached = new CachedRemoteSeams(targetPos, seams);
            REMOTE_SEAM_CACHE.put(uuid, cached);
        }

        float forceFactor = Mth.clamp((pull - 0.45F) / 0.55F, 0.0F, 1.0F);
        float shakeProgress = Mth.clamp((charge - shakeThreshold) / Math.max(0.05F, 1.0F - shakeThreshold), 0.0F, 1.0F);
        spawnGrabPointParticles(mc.level, remote, targetPos, null, targetState, forceFactor, shakeProgress, false, rng);
        spawnSeamParticles(mc.level, null, cached.seams(), forceFactor, shakeProgress, rng);
    }

    REMOTE_SEAM_CACHE.keySet().removeIf(id -> !ClientPayloadHandler.ASSEMBLING_STATES.containsKey(id));
}

private static void spawnGrabPointParticles(
        Level clientLevel,
        Player player,
        BlockPos targetPos,
        SubLevel subLevel,
        BlockState targetState,
        float pullIntensity,
        float chargeProgress,
        boolean isLocalPlayer,
        RandomSource rng
) {
    float intensity = pullIntensity * (0.35F + 0.65F * chargeProgress);
    double chance = 0.10 + 0.45 * intensity;
    if (rng.nextDouble() > chance) return;

    Vec3[] grips = resolveGripPoints(player, targetPos, subLevel, isLocalPlayer);
    if (grips == null) return;

    boolean both = chargeProgress > 0.72F && rng.nextFloat() < 0.30F;
    if (both) {
        spawnSingleChip(clientLevel, targetState, grips[0], grips[2], 0.032, 0.022, rng);
        spawnSingleChip(clientLevel, targetState, grips[1], grips[3], 0.032, 0.022, rng);
    } else if (rng.nextBoolean()) {
        spawnSingleChip(clientLevel, targetState, grips[0], grips[2], 0.032, 0.022, rng);
    } else {
        spawnSingleChip(clientLevel, targetState, grips[1], grips[3], 0.032, 0.022, rng);
    }
}

private static Vec3[] resolveGripPoints(Player player, BlockPos targetPos, SubLevel subLevel, boolean isLocalPlayer) {
    if (isLocalPlayer) {
        ImmersiveHandGrabState.ResolvedHandPair pair = ImmersiveHandGrabState.getLastResolvedPair();
        if (pair != null && pair.left() != null && pair.right() != null) {
            Vec3 leftN = normalizeOrDefault(pair.left().worldNormal(), new Vec3(0.0, 1.0, 0.0));
            Vec3 rightN = normalizeOrDefault(pair.right().worldNormal(), new Vec3(0.0, 1.0, 0.0));
            Vec3 leftPos = pair.left().worldPos().add(leftN.scale(0.025));
            Vec3 rightPos = pair.right().worldPos().add(rightN.scale(0.025));
            return new Vec3[]{leftPos, rightPos, leftN, rightN};
        }
    }

    Vec3 center = toWorldPoint(subLevel, targetPos.getX() + 0.5, targetPos.getY() + 0.5, targetPos.getZ() + 0.5);
    if (center == null) return null;

    Vec3 toPlayer = normalizeOrDefault(player.getEyePosition().subtract(center), new Vec3(0.0, 0.0, 1.0));
    Vec3 right = normalizeOrDefault(toPlayer.cross(new Vec3(0.0, 1.0, 0.0)), new Vec3(1.0, 0.0, 0.0));
    Vec3 facePoint = center.add(toPlayer.scale(0.52));
    Vec3 leftPos = facePoint.subtract(right.scale(0.24)).add(0.0, -0.04, 0.0);
    Vec3 rightPos = facePoint.add(right.scale(0.24)).add(0.0, -0.04, 0.0);
    return new Vec3[]{leftPos, rightPos, toPlayer, toPlayer};
}

private static void spawnSeamParticles(
        Level clientLevel,
        SubLevel subLevel,
        List<AttachedSeam> seams,
        float pullIntensity,
        float chargeProgress,
        RandomSource rng
) {
    if (seams == null || seams.isEmpty()) return;

    float intensity = pullIntensity * (0.35F + 0.65F * chargeProgress);
    double buildUp = 0.35 + 1.45 * chargeProgress * chargeProgress;
    double baseRate = (0.14 + 0.52 * intensity) * buildUp;
    double seamScale = Math.min(1.75, 0.85 + seams.size() * 0.12);
    double rate = Math.min(3.0, baseRate * seamScale);

    int count = (int) rate;
    if (rng.nextDouble() < (rate - count)) {
        count++;
    }
    if (count <= 0) return;

    for (int i = 0; i < count; i++) {
        AttachedSeam seam = seams.get(rng.nextInt(seams.size()));
        spawnSingleSeamChip(clientLevel, subLevel, seam, 0.85 + 0.45 * chargeProgress, rng);
    }
}

private static void spawnSingleSeamChip(
        Level clientLevel,
        SubLevel subLevel,
        AttachedSeam seam,
        double speedScale,
        RandomSource rng
) {
    Direction[] edges = seam.exposedEdges();
    if (edges == null || edges.length == 0) return;

    Direction face = seam.attachedFace();
    Direction edgeDir = edges[rng.nextInt(edges.length)];

    double along = (rng.nextDouble() - 0.5) * 0.86;
    double seamJitter = (rng.nextDouble() - 0.5) * 0.04;
    double lx = seam.pulledPos().getX() + 0.5 + face.getStepX() * (0.50 + seamJitter) + edgeDir.getStepX() * 0.535;
    double ly = seam.pulledPos().getY() + 0.5 + face.getStepY() * (0.50 + seamJitter) + edgeDir.getStepY() * 0.535;
    double lz = seam.pulledPos().getZ() + 0.5 + face.getStepZ() * (0.50 + seamJitter) + edgeDir.getStepZ() * 0.535;

    if (face.getAxis() != Direction.Axis.X && edgeDir.getAxis() != Direction.Axis.X) lx += along;
    if (face.getAxis() != Direction.Axis.Y && edgeDir.getAxis() != Direction.Axis.Y) ly += along;
    if (face.getAxis() != Direction.Axis.Z && edgeDir.getAxis() != Direction.Axis.Z) lz += along;

    Vec3 worldPos = toWorldPoint(subLevel, lx, ly, lz);
    if (worldPos == null) return;

    double outSpeed = (0.024 + rng.nextDouble() * 0.022) * speedScale;
    double sepSpeed = 0.012 * speedScale;
    double lvx = edgeDir.getStepX() * outSpeed - face.getStepX() * sepSpeed + (rng.nextDouble() - 0.5) * 0.014;
    double lvy = edgeDir.getStepY() * outSpeed - face.getStepY() * sepSpeed - 0.008 + (rng.nextDouble() - 0.5) * 0.014;
    double lvz = edgeDir.getStepZ() * outSpeed - face.getStepZ() * sepSpeed + (rng.nextDouble() - 0.5) * 0.014;

    Vec3 worldVel = toWorldVector(subLevel, lvx, lvy, lvz);
    BlockState chipState = rng.nextFloat() < 0.75F ? seam.pulledState() : seam.neighborState();
    if (chipState == null || chipState.isAir()) return;

    addBlockChip(clientLevel, chipState, worldPos.x, worldPos.y, worldPos.z, worldVel.x, worldVel.y, worldVel.z);
}

private static void spawnSingleChip(
        Level clientLevel,
        BlockState state,
        Vec3 pos,
        Vec3 normal,
        double outSpeed,
        double jitter,
        RandomSource rng
) {
    if (pos == null || state == null || state.isAir()) return;
    double px = pos.x + (rng.nextDouble() - 0.5) * jitter * 2.0;
    double py = pos.y + (rng.nextDouble() - 0.5) * jitter * 2.0;
    double pz = pos.z + (rng.nextDouble() - 0.5) * jitter * 2.0;
    double vx = normal.x * outSpeed + (rng.nextDouble() - 0.5) * 0.022;
    double vy = normal.y * outSpeed + (rng.nextDouble() - 0.35) * 0.022;
    double vz = normal.z * outSpeed + (rng.nextDouble() - 0.5) * 0.022;
    addBlockChip(clientLevel, state, px, py, pz, vx, vy, vz);
}

private static void addBlockChip(Level level, BlockState state, double x, double y, double z, double vx, double vy, double vz) {
    if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) return;
    if (!Double.isFinite(vx) || !Double.isFinite(vy) || !Double.isFinite(vz)) return;
    level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, state), x, y, z, vx, vy, vz);
}

private static Vec3 toWorldPoint(SubLevel subLevel, double lx, double ly, double lz) {
    if (subLevel != null && !subLevel.isRemoved()) {
        Vector3d world = subLevel.logicalPose().transformPosition(new Vector3d(lx, ly, lz));
        if (!Double.isFinite(world.x) || !Double.isFinite(world.y) || !Double.isFinite(world.z)) return null;
        return new Vec3(world.x, world.y, world.z);
    }
    return new Vec3(lx, ly, lz);
}

private static Vec3 toWorldVector(SubLevel subLevel, double lx, double ly, double lz) {
    if (subLevel != null && !subLevel.isRemoved()) {
        Vector3d world = subLevel.logicalPose().orientation().transform(new Vector3d(lx, ly, lz));
        if (Double.isFinite(world.x) && Double.isFinite(world.y) && Double.isFinite(world.z)) {
            return new Vec3(world.x, world.y, world.z);
        }
    }
    return new Vec3(lx, ly, lz);
}

private static float getShakeThreshold() {
    double configured = ClientConfig.INSTANCE != null ? ClientConfig.INSTANCE.visualShakeThreshold : 0.3;
    return (float) Mth.clamp(configured, 0.25, 0.85);
}

private static Vec3 normalizeOrDefault(Vec3 v, Vec3 fallback) {
    if (v == null || v.lengthSqr() < 1.0e-6) return fallback;
    return v.normalize();
}

}
