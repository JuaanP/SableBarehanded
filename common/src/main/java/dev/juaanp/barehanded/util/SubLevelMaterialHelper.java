package dev.juaanp.barehanded.util;

import dev.juaanp.barehanded.config.ServerConfig;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

public final class SubLevelMaterialHelper {
private SubLevelMaterialHelper() {}


public static BlockState getSampleBlockState(ServerSubLevel subLevel, Vector3d localPivot) {
    if (subLevel == null || subLevel.isRemoved()) return null;
    ServerLevel subLevelWorld = subLevel.getLevel();
    if (subLevelWorld == null) return null;
    if (localPivot != null && localPivot.isFinite()) {
        BlockPos pivotPos = BlockPos.containing(localPivot.x, localPivot.y, localPivot.z);
        BlockState pivotState = subLevelWorld.getBlockState(pivotPos);
        if (!pivotState.isAir()) return pivotState;
    }
    if (subLevel.getPlot() == null) return null;
    BlockPos.MutableBlockPos iter = new BlockPos.MutableBlockPos();
    int checked = 0;
    for (PlotChunkHolder chunk : subLevel.getPlot().getLoadedChunks()) {
        if (chunk == null || chunk.getBoundingBox() == null) continue;
        BoundingBox3ic b = chunk.getBoundingBox();
        int minChunkX = chunk.getPos().getMinBlockX();
        int minChunkZ = chunk.getPos().getMinBlockZ();
        for (int x = b.minX(); x <= b.maxX(); x++) {
            for (int y = b.minY(); y <= b.maxY(); y++) {
                for (int z = b.minZ(); z <= b.maxZ(); z++) {
                    iter.set(x + minChunkX, y, z + minChunkZ);
                    BlockState state = subLevelWorld.getBlockState(iter);
                    if (!state.isAir()) return state;
                    if (++checked >= 64) return null;
                }
            }
        }
    }
    return null;
}

public static void playMaterialGrabSound(ServerSubLevel subLevel, Player player, Vector3d localPivot) {
    if (!ServerConfig.INSTANCE.enableTactileAudioAndParticles || subLevel == null || player == null) return;
    if (!(player.level() instanceof ServerLevel level)) return;
    BlockState state = getSampleBlockState(subLevel, localPivot);
    if (state == null) return;
    SoundType soundType = state.getSoundType();
    var rand = level.random;
    double mass = subLevel.getMassTracker() != null ? subLevel.getMassTracker().getMass() : 10.0;
    float massNorm = (float) Mth.clamp(Math.log1p(Math.max(0.0, mass)) / 6.0, 0.0, 1.0);
    float vol = Mth.lerp(massNorm, 0.18f, 0.36f) * (0.85f + rand.nextFloat() * 0.28f);
    float pitch = Mth.lerp(massNorm, 1.06f, 0.72f) * soundType.getPitch() * (0.88f + rand.nextFloat() * 0.24f);
    SoundEvent sound = rand.nextBoolean() ? soundType.getStepSound() : soundType.getHitSound();
    level.playSound(null, player.blockPosition(), sound, SoundSource.BLOCKS, vol, Mth.clamp(pitch, 0.45f, 1.5f));
}

public static void playMaterialImpactSound(ServerSubLevel subLevel, Vec3 worldPos, double impactSpeed, Vector3d localPivot, boolean spawnParticles) {
    if (!ServerConfig.INSTANCE.enableTactileAudioAndParticles || subLevel == null || worldPos == null) return;
    ServerLevel level = subLevel.getLevel();
    if (level == null) return;
    BlockState state = getSampleBlockState(subLevel, localPivot);
    if (state == null) return;
    SoundType soundType = state.getSoundType();
    var rand = level.random;
    double mass = subLevel.getMassTracker() != null ? subLevel.getMassTracker().getMass() : 10.0;
    float speedNorm = (float) Mth.clamp((impactSpeed - 1.2) / 8.5, 0.0, 1.0);
    float massNorm = (float) Mth.clamp(Math.log1p(Math.max(0.0, mass)) / 6.0, 0.0, 1.0);
    boolean hardImpact = impactSpeed >= 3.8;
    SoundEvent sound;
    if (hardImpact) {
        sound = rand.nextInt(3) == 0 ? soundType.getHitSound() : soundType.getFallSound();
    } else {
        sound = rand.nextBoolean() ? soundType.getPlaceSound() : soundType.getStepSound();
    }
    float vol = Mth.lerp(speedNorm, 0.14f, 0.56f) * Mth.lerp(massNorm, 0.75f, 1.12f) * (0.82f + rand.nextFloat() * 0.32f);
    float pitch = Mth.lerp(massNorm, 1.02f, 0.65f) * soundType.getPitch() * (0.84f + rand.nextFloat() * 0.30f);
    level.playSound(null, worldPos.x, worldPos.y, worldPos.z, sound, SoundSource.BLOCKS,
            Mth.clamp(vol, 0.10f, 0.78f), Mth.clamp(pitch, 0.42f, 1.48f));
    if (spawnParticles && hardImpact) {
        int count = (int) Mth.clamp(3 + speedNorm * 5 + massNorm * 3 + rand.nextInt(3) - 1, 3, 11);
        double spread = 0.22 + rand.nextDouble() * 0.16;
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state),
                worldPos.x, worldPos.y, worldPos.z, count, spread, 0.14 + rand.nextDouble() * 0.08, spread, 0.05 + rand.nextDouble() * 0.04);
    }
}

public static int getFluidState(ServerSubLevel subLevel) {
    if (subLevel == null || subLevel.isRemoved() || subLevel.boundingBox() == null) return 0;
    ServerLevel level = subLevel.getLevel();
    if (level == null) return 0;
    var bb = subLevel.boundingBox();
    double cx = (bb.minX() + bb.maxX()) * 0.5;
    double cy = Mth.lerp(0.25, bb.minY(), bb.maxY());
    double cz = (bb.minZ() + bb.maxZ()) * 0.5;
    var fluid = level.getFluidState(BlockPos.containing(cx, cy, cz));
    if (fluid.is(net.minecraft.tags.FluidTags.LAVA)) return 2;
    if (fluid.is(net.minecraft.tags.FluidTags.WATER)) return 1;
    return 0;
}

public static void playFluidEntryFeedback(ServerSubLevel subLevel, Vec3 worldPos, int fluidKind, double speed) {
    if (!ServerConfig.INSTANCE.enableTactileAudioAndParticles || subLevel == null || worldPos == null || fluidKind == 0) return;
    ServerLevel level = subLevel.getLevel();
    if (level == null) return;
    double mass = subLevel.getMassTracker() != null ? subLevel.getMassTracker().getMass() : 10.0;
    float speedNorm = (float) Mth.clamp((speed - 0.5) / 7.0, 0.0, 1.0);
    float massNorm = (float) Mth.clamp(Math.log1p(Math.max(0.0, mass)) / 6.0, 0.0, 1.0);
    float intensity = Mth.clamp(0.35f + speedNorm * 0.45f + massNorm * 0.25f, 0.2f, 1.0f);
    if (fluidKind == 1) {
        level.playSound(null, worldPos.x, worldPos.y, worldPos.z,
                net.minecraft.sounds.SoundEvents.GENERIC_SPLASH, SoundSource.BLOCKS,
                Mth.lerp(intensity, 0.25f, 0.78f), Mth.lerp(massNorm, 1.15f, 0.68f));
        int count = (int) Mth.clamp(6 + intensity * 14, 6, 20);
        level.sendParticles(ParticleTypes.SPLASH, worldPos.x, worldPos.y + 0.15, worldPos.z, count, 0.35, 0.15, 0.35, 0.12);
    } else if (fluidKind == 2) {
        level.playSound(null, worldPos.x, worldPos.y, worldPos.z,
                net.minecraft.sounds.SoundEvents.LAVA_EXTINGUISH, SoundSource.BLOCKS,
                Mth.lerp(intensity, 0.30f, 0.72f), Mth.lerp(massNorm, 1.15f, 0.78f));
        int count = (int) Mth.clamp(4 + intensity * 8, 4, 12);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, worldPos.x, worldPos.y + 0.2, worldPos.z, count, 0.28, 0.15, 0.28, 0.04);
    }
}

private static boolean isFragileBlock(BlockState state) {
    if (state == null || state.isAir()) return false;
    var blk = state.getBlock();
    return blk == net.minecraft.world.level.block.Blocks.GLASS
            || blk == net.minecraft.world.level.block.Blocks.GLASS_PANE
            || blk == net.minecraft.world.level.block.Blocks.ICE
            || blk == net.minecraft.world.level.block.Blocks.FROSTED_ICE
            || blk instanceof net.minecraft.world.level.block.StainedGlassBlock
|| blk instanceof net.minecraft.world.level.block.StainedGlassPaneBlock
|| blk instanceof net.minecraft.world.level.block.TintedGlassBlock
|| isPotBlock(state);
}

private static boolean isPotBlock(BlockState state) {
if (state == null || state.isAir()) return false;
var blk = state.getBlock();
return blk instanceof net.minecraft.world.level.block.DecoratedPotBlock
|| blk instanceof net.minecraft.world.level.block.FlowerPotBlock;
}

private static void shatterBlockAt(ServerSubLevel subLevel, ServerLevel sl, BlockPos targetPos, BlockState state) {
Vector3d wp = subLevel.logicalPose().transformPosition(new Vector3d(targetPos.getX() + 0.5, targetPos.getY() + 0.5, targetPos.getZ() + 0.5));
sl.setBlock(targetPos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
var rand = sl.random;
SoundEvent shatterSound = isPotBlock(state)
? net.minecraft.sounds.SoundEvents.DECORATED_POT_SHATTER
: net.minecraft.sounds.SoundEvents.GLASS_BREAK;
sl.levelEvent(2001, BlockPos.containing(wp.x, wp.y, wp.z), net.minecraft.world.level.block.Block.getId(state));
sl.playSound(null, wp.x, wp.y, wp.z, shatterSound, SoundSource.BLOCKS, 1.4f, 0.88f + rand.nextFloat() * 0.24f);
sl.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state), wp.x, wp.y, wp.z, 36, 0.38, 0.38, 0.38, 0.24);
sl.sendParticles(ParticleTypes.POOF, wp.x, wp.y, wp.z, 6, 0.22, 0.22, 0.22, 0.06);
}

public static int tryShatterPotsOnSlam(ServerSubLevel subLevel) {
if (!ServerConfig.INSTANCE.enableFragileThrowShatter || subLevel == null || subLevel.isRemoved()) return 0;
if (subLevel.getPlot() == null) return 0;
ServerLevel sl = subLevel.getLevel();
if (sl == null) return 0;
int checked = 0;
int shattered = 0;
int remainingNonAir = 0;
BlockPos.MutableBlockPos iter = new BlockPos.MutableBlockPos();
for (PlotChunkHolder chunk : subLevel.getPlot().getLoadedChunks()) {
if (chunk == null || chunk.getBoundingBox() == null) continue;
BoundingBox3ic b = chunk.getBoundingBox();
int bx = chunk.getPos().getMinBlockX();
int bz = chunk.getPos().getMinBlockZ();
for (int x = b.minX(); x <= b.maxX(); x++) {
for (int y = b.minY(); y <= b.maxY(); y++) {
for (int z = b.minZ(); z <= b.maxZ(); z++) {
if (++checked > 128) break;
iter.set(bx + x, y, bz + z);
BlockState state = sl.getBlockState(iter);
if (state.isAir()) continue;
if (shattered < 8 && isPotBlock(state)) {
shatterBlockAt(subLevel, sl, iter.immutable(), state);
shattered++;
} else {
remainingNonAir++;
}
}
}
}
}
if (shattered == 0) return 0;
return remainingNonAir == 0 ? 2 : 1;
}

public static void tryShatterFragileBlocks(ServerSubLevel subLevel, double impactSpeed) {
if (!ServerConfig.INSTANCE.enableFragileThrowShatter || impactSpeed < 5.0 || subLevel == null || subLevel.isRemoved()) return;
if (subLevel.getPlot() == null) return;
ServerLevel sl = subLevel.getLevel();
if (sl == null) return;
int checked = 0;
int shattered = 0;
BlockPos.MutableBlockPos iter = new BlockPos.MutableBlockPos();
for (PlotChunkHolder chunk : subLevel.getPlot().getLoadedChunks()) {
if (chunk == null || chunk.getBoundingBox() == null) continue;
BoundingBox3ic b = chunk.getBoundingBox();
int bx = chunk.getPos().getMinBlockX();
int bz = chunk.getPos().getMinBlockZ();
for (int x = b.minX(); x <= b.maxX(); x++) {
for (int y = b.minY(); y <= b.maxY(); y++) {
for (int z = b.minZ(); z <= b.maxZ(); z++) {
if (++checked > 128) break;
iter.set(bx + x, y, bz + z);
BlockState state = sl.getBlockState(iter);
if (state.isAir()) continue;
if (shattered < 8 && isFragileBlock(state)) {
shatterBlockAt(subLevel, sl, iter.immutable(), state);
shattered++;
}
}
}
}
}
}

}