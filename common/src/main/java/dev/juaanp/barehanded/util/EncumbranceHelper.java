package dev.juaanp.barehanded.util;

import dev.juaanp.barehanded.config.ServerConfig;
import dev.juaanp.barehanded.physics.GrabSession;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;

/**
 * Utility methods for calculating player lifting strength, capacity, and encumbrance ratios.
 */
public class EncumbranceHelper {

    /**
     * Computes the effective strength multiplier for the given player, factoring in
     * Strength potion effects and optional health/hunger vitality scaling.
     * @param player the player to evaluate (returns 1.0 if null)
     * @return finite strength multiplier
     */
    public static double getStrengthMultiplier(Player player) {
        if (player == null) return 1.0;

        double multiplier = 1.0;
MobEffectInstance effect = player.getEffect(MobEffects.DAMAGE_BOOST);
if (effect != null) {
int amplifier = Math.max(0, effect.getAmplifier());
double perLevel = ServerConfig.INSTANCE.strengthLevelMultiplier;
if (Double.isFinite(perLevel) && perLevel > 0.0) {
multiplier = 1.0 + ((amplifier + 1) * perLevel);
}
}
MobEffectInstance weakness = player.getEffect(MobEffects.WEAKNESS);
if (weakness != null && !GrabSession.hasSuperStrength(player)) {
int amplifier = Math.max(0, weakness.getAmplifier());
multiplier *= Math.max(0.25, 1.0 - ((amplifier + 1) * 0.25));
}

        if (ServerConfig.INSTANCE.enableHealthHungerStrengthScaling && !GrabSession.hasSuperStrength(player)) {
            float maxHealth = player.getMaxHealth();
            double healthRatio = (Float.isFinite(maxHealth) && maxHealth > 0.0F && Float.isFinite(player.getHealth()))
                    ? Mth.clamp(player.getHealth() / Math.max(1.0F, maxHealth), 0.0F, 1.0F)
                    : 1.0;
            double hungerRatio = player.getFoodData() != null
                    ? Mth.clamp(player.getFoodData().getFoodLevel() / 20.0F, 0.0F, 1.0F)
                    : 1.0;
            double vitality = (healthRatio + hungerRatio) * 0.5;
            double rawMin = ServerConfig.INSTANCE.minHealthHungerStrengthFactor;
            double minFactor = Double.isFinite(rawMin) ? Mth.clamp(rawMin, 0.05, 1.0) : 0.25;
            multiplier *= Mth.lerp(vitality, minFactor, 1.0);
        }

        multiplier *= dev.juaanp.barehanded.registry.BarehandedAttributes.getGrabStrengthMultiplier(player);
return Double.isFinite(multiplier) && multiplier > 0.0 ? multiplier : 1.0;
    }

    /**
     * Returns the player maximum lifting force capacity in Newtons.
     * @param player the player to evaluate (returns 0.0 if null)
     * @return finite non-negative capacity
     */
    public static double getMaxCapacity(Player player) {
        if (player == null) return 0.0;
        double maxForce = ServerConfig.INSTANCE.maxForce;
        if (!Double.isFinite(maxForce) || maxForce <= 0.0) return 0.0;
        double cap = maxForce * getStrengthMultiplier(player);
        return Double.isFinite(cap) && cap > 0.0 ? cap : 0.0;
    }

    /**
     * Alias for {@link #getMaxCapacity(Player)}.
     * @param player the player to evaluate (returns 0.0 if null)
     * @return finite non-negative maximum force
     */
    public static double getActualMaxForce(Player player) {
        return getMaxCapacity(player);
    }

    /**
     * Calculates the squared, clamped encumbrance ratio [0.0, 1.0] for an object of the given mass.
     * @param mass object mass in kilograms (values at or below 0 or non-finite return 0.0)
     * @param player the player carrying the object (returns 1.0 if null)
     * @return encumbrance ratio in [0.0, 1.0]
     */
    public static double getEncumbranceRatio(double mass, Player player) {
        if (!Double.isFinite(mass) || mass <= 0.0) return 0.0;
        if (player == null) return 1.0;

        double maxCapacity = getMaxCapacity(player);
        if (!Double.isFinite(maxCapacity) || maxCapacity <= 0.0) return 1.0;

        double gravity = ServerConfig.INSTANCE.physicsGravity;
        if (!Double.isFinite(gravity) || gravity <= 0.0) gravity = 9.81;

        double objectWeight = mass * gravity;
        double rawRatio = objectWeight / maxCapacity;
        if (!Double.isFinite(rawRatio) || rawRatio < 0.0) return 1.0;

        return Math.min(rawRatio * rawRatio, 1.0);
    }

    /**
     * Calculates the effective encumbrance ratio, returning 0.0 when encumbrance is disabled
     * or the player is in Creative or Spectator mode.
     * @param mass object mass
     * @param player the player carrying the object
     * @param enableEncumbrance whether encumbrance penalties are enabled
     * @return effective encumbrance ratio in [0.0, 1.0]
     */
    public static double getEffectiveEncumbranceRatio(double mass, Player player, boolean enableEncumbrance) {
        if (!enableEncumbrance || player == null) return 0.0;
        if (player.isCreative() || player.isSpectator()) return 0.0;

        return getEncumbranceRatio(mass, player);
    }
}
