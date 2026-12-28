package dev.juaanp.barehanded.physics;

import dev.juaanp.barehanded.config.ServerConfig;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class ThrownSubLevelTracker {
private static final Map<UUID, ThrownEntry> TRACKED = new HashMap<>();
private static final class ThrownEntry {
final ServerSubLevel subLevel;
final UUID throwerId;
int ticksRemaining;
double prevSpeed = 0.0;
int impactSoundCooldown = 0;
int lastFluidState = 0;
final Map<UUID, Integer> hitCooldowns = new HashMap<>();


    ThrownEntry(ServerSubLevel subLevel, UUID throwerId, int ticksRemaining) {
        this.subLevel = subLevel;
        this.throwerId = throwerId;
        this.ticksRemaining = ticksRemaining;
    }
}


private ThrownSubLevelTracker() {}

public static void track(ServerSubLevel subLevel, Player thrower) {
    if (!ServerConfig.INSTANCE.enableThrowDamage || subLevel == null || subLevel.isRemoved()) return;
    Vector3d vel = subLevel.latestLinearVelocity;
    if (vel == null || !vel.isFinite()) return;
    if (vel.length() < ServerConfig.INSTANCE.throwDamageMinSpeed) return;
    UUID throwerId = thrower != null ? thrower.getUUID() : null;
    TRACKED.put(subLevel.getUniqueId(), new ThrownEntry(subLevel, throwerId, ServerConfig.INSTANCE.throwDamageWindowTicks));
}

public static void untrack(UUID subLevelId) {
    if (subLevelId != null) {
        TRACKED.remove(subLevelId);
    }
}

public static void clearAll() {
    TRACKED.clear();
}

public static void tick(MinecraftServer server) {
    if (TRACKED.isEmpty()) return;
    if (!ServerConfig.INSTANCE.enableThrowDamage) {
        TRACKED.clear();
        return;
    }

    var it = TRACKED.entrySet().iterator();
while (it.hasNext()) {
ThrownEntry entry = it.next().getValue();
ServerSubLevel subLevel = entry.subLevel;
if (subLevel == null || subLevel.isRemoved() || entry.ticksRemaining <= 0) {
it.remove();
continue;
}
if (ServerGrabManager.getLifterCount(subLevel.getUniqueId()) > 0) {
it.remove();
continue;
}


    entry.ticksRemaining--;
    if (entry.impactSoundCooldown > 0) entry.impactSoundCooldown--;
    entry.hitCooldowns.entrySet().removeIf(e -> e.getValue() <= 1);
    entry.hitCooldowns.replaceAll((k, v) -> v - 1);

    Vector3d vel = subLevel.latestLinearVelocity;
    if (vel == null || !vel.isFinite()) {
        it.remove();
        continue;
    }
    double speed = vel.length();
int curFluid = dev.juaanp.barehanded.util.SubLevelMaterialHelper.getFluidState(subLevel);
if (curFluid != 0 && entry.lastFluidState == 0) {
BoundingBox3dc fluidBb = subLevel.boundingBox();
if (fluidBb != null) {
Vec3 fCenter = new Vec3((fluidBb.minX() + fluidBb.maxX()) * 0.5, fluidBb.minY(), (fluidBb.minZ() + fluidBb.maxZ()) * 0.5);
dev.juaanp.barehanded.util.SubLevelMaterialHelper.playFluidEntryFeedback(subLevel, fCenter, curFluid, speed);
}
}
entry.lastFluidState = curFluid;
if (entry.prevSpeed >= 3.2 && (entry.prevSpeed - speed) >= 2.4 && entry.impactSoundCooldown <= 0) {
BoundingBox3dc impactBb = subLevel.boundingBox();
if (impactBb != null) {
Vec3 center = new Vec3((impactBb.minX() + impactBb.maxX()) * 0.5, impactBb.minY(), (impactBb.minZ() + impactBb.maxZ()) * 0.5);
dev.juaanp.barehanded.util.SubLevelMaterialHelper.playMaterialImpactSound(subLevel, center, entry.prevSpeed, null, true);
dev.juaanp.barehanded.util.SubLevelMaterialHelper.tryShatterFragileBlocks(subLevel, entry.prevSpeed);
entry.impactSoundCooldown = 6;
if (subLevel.isRemoved()) {
it.remove();
continue;
}
}
}
entry.prevSpeed = speed;
if (speed < ServerConfig.INSTANCE.throwDamageMinSpeed) {
if (speed < 0.4) {
it.remove();
}
continue;
}

        ServerLevel level = subLevel.getLevel();
        if (level == null) {
            it.remove();
            continue;
        }

        BoundingBox3dc bb = subLevel.boundingBox();
        if (bb == null) continue;
        AABB worldBox = new AABB(bb.minX(), bb.minY(), bb.minZ(), bb.maxX(), bb.maxY(), bb.maxZ()).inflate(0.25);

        double mass = subLevel.getMassTracker() != null ? subLevel.getMassTracker().getMass() : 0.0;
        if (!Double.isFinite(mass) || mass <= 0.0) continue;

        Player thrower = entry.throwerId != null ? level.getPlayerByUUID(entry.throwerId) : null;
        boolean pvpAllowed = server == null || server.isPvpAllowed();

        List<LivingEntity> victims = level.getEntitiesOfClass(LivingEntity.class, worldBox, entity -> {
            if (!entity.isAlive() || entity.isSpectator()) return false;
            if (entry.throwerId != null && entry.throwerId.equals(entity.getUUID())) return false;
            if (entry.hitCooldowns.containsKey(entity.getUUID())) return false;
            if (entity instanceof Player && !pvpAllowed) return false;
            return true;
        });

        if (victims.isEmpty()) continue;

        double rawDamage = Math.sqrt(Math.max(1.0, mass)) * (speed - ServerConfig.INSTANCE.throwDamageMinSpeed * 0.5) * ServerConfig.INSTANCE.throwDamageScale;
        float damage = (float) Mth.clamp(rawDamage, 1.0, ServerConfig.INSTANCE.throwDamageMax);
        Vec3 knockDir = new Vec3(vel.x, Math.max(0.2, vel.y), vel.z).normalize();
        double knockStrength = Mth.clamp(speed * 0.14 * Math.min(2.0, Math.sqrt(mass / 20.0)), 0.25, 1.6);

        for (LivingEntity victim : victims) {
            DamageSource src = thrower != null
                    ? level.damageSources().thrown(victim, thrower)
                    : level.damageSources().fallingBlock(victim);
            if (victim.hurt(src, damage)) {
                victim.push(knockDir.x * knockStrength, knockDir.y * knockStrength * 0.65, knockDir.z * knockStrength);
                victim.hurtMarked = true;
                entry.hitCooldowns.put(victim.getUUID(), 12);

                if (ServerConfig.INSTANCE.enableTactileAudioAndParticles) {
                    level.playSound(null, victim.blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.BLOCKS,
                            (float) Mth.clamp(0.25 + damage * 0.04, 0.25, 0.85),
                            (float) Mth.clamp(1.25 - Math.min(0.5, mass / 200.0), 0.65, 1.3));
                    level.sendParticles(ParticleTypes.CRIT, victim.getX(), victim.getY() + victim.getBbHeight() * 0.5, victim.getZ(),
                            8, 0.25, 0.25, 0.25, 0.15);
                }
            }
        }
    }
}

}