package dev.juaanp.barehanded.client.handler;

import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;

// Prevents grabbed sublevel blocks overlapping the camera/head from blacking out first-person hands
// while preserving real cave and nighttime world lighting with zero per-frame allocations.
public final class FirstPersonHandLightHelper {

private static final BlockPos.MutableBlockPos MUTABLE_POS = new BlockPos.MutableBlockPos();
private static final long OCCLUSION_HOLD_NANOS = 600_000_000L;

private static long cachedGameTime = Long.MIN_VALUE;
private static int cachedVanillaInput = -1;
private static int cachedResolvedLight = LightTexture.FULL_BRIGHT;
private static int lastNonZeroLight = -1;
private static long lastNonZeroNanos = 0L;

private FirstPersonHandLightHelper() {
}

public static int resolve(AbstractClientPlayer player, int vanillaCombinedLight) {
if (player == null) {
return vanillaCombinedLight;
}
Level level = player.level();
if (level == null) {
return vanillaCombinedLight;
}
long gameTime = level.getGameTime();
if (gameTime == cachedGameTime && vanillaCombinedLight == cachedVanillaInput) {
return cachedResolvedLight;
}
int bestBlock = LightTexture.block(vanillaCombinedLight);
int bestSky = LightTexture.sky(vanillaCombinedLight);

Vec3 eye = player.getEyePosition();
Vec3 look = player.getLookAngle();
double ex = eye.x;
double ey = eye.y;
double ez = eye.z;
double py = player.getY();
int packedBest = LightTexture.pack(bestBlock, bestSky);
packedBest = sampleOpen(level, ex, ey, ez, packedBest);
packedBest = sampleOpen(level, ex - look.x * 0.55, ey, ez - look.z * 0.55, packedBest);
packedBest = sampleOpen(level, ex, ey + 0.45, ez, packedBest);
packedBest = sampleOpen(level, ex, py + 0.9, ez, packedBest);

int resolved = packedBest;
long nowNanos = System.nanoTime();
if (LightTexture.block(resolved) > 0 || LightTexture.sky(resolved) > 0) {
lastNonZeroLight = resolved;
lastNonZeroNanos = nowNanos;
} else if (lastNonZeroLight >= 0 && (nowNanos - lastNonZeroNanos) < OCCLUSION_HOLD_NANOS) {
resolved = lastNonZeroLight;
}

cachedGameTime = gameTime;
cachedVanillaInput = vanillaCombinedLight;
cachedResolvedLight = resolved;
return resolved;
}

private static int sampleOpen(Level level, double x, double y, double z, int currentPacked) {
int bx = Mth.floor(x);
int by = Mth.floor(y);
int bz = Mth.floor(z);
MUTABLE_POS.set(bx, by, bz);
if (!level.isLoaded(MUTABLE_POS)) {
return currentPacked;
}
if (level.getBlockState(MUTABLE_POS).isSolidRender(level, MUTABLE_POS)) {
return currentPacked;
}
int b = Math.max(LightTexture.block(currentPacked), level.getBrightness(LightLayer.BLOCK, MUTABLE_POS));
int s = Math.max(LightTexture.sky(currentPacked), level.getBrightness(LightLayer.SKY, MUTABLE_POS));
return LightTexture.pack(b, s);
}
}