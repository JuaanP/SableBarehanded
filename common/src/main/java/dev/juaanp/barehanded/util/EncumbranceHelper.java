package dev.juaanp.barehanded.util;

import dev.juaanp.barehanded.config.ServerConfig;
import dev.juaanp.barehanded.physics.GrabSession;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;

public class EncumbranceHelper {

    public static double getStrengthMultiplier(Player player) {
        double multiplier = 1.0;
        if (player.hasEffect(MobEffects.DAMAGE_BOOST)) {
            int amplifier = player.getEffect(MobEffects.DAMAGE_BOOST).getAmplifier();
            multiplier = 1.0 + ((amplifier + 1) * ServerConfig.INSTANCE.strengthLevelMultiplier);
        }

        if (ServerConfig.INSTANCE.enableHealthHungerStrengthScaling && !GrabSession.hasSuperStrength(player)) {
            double healthRatio = Mth.clamp(player.getHealth() / Math.max(1.0F, player.getMaxHealth()), 0.0F, 1.0F);
            double hungerRatio = Mth.clamp(player.getFoodData().getFoodLevel() / 20.0F, 0.0F, 1.0F);
            double vitality = (healthRatio + hungerRatio) * 0.5;
            double minFactor = Mth.clamp(ServerConfig.INSTANCE.minHealthHungerStrengthFactor, 0.05, 1.0);
            multiplier *= Mth.lerp(vitality, minFactor, 1.0);
        }

        return multiplier;
    }

    public static double getMaxCapacity(Player player) {
        return ServerConfig.INSTANCE.maxForce * getStrengthMultiplier(player);
    }

    public static double getActualMaxForce(Player player) {
        return ServerConfig.INSTANCE.maxForce * getStrengthMultiplier(player);
    }

    public static double getEncumbranceRatio(double mass, Player player) {
        if (mass <= 0.0) return 0.0;

        double maxCapacity = getMaxCapacity(player);
        if (maxCapacity <= 0.0) return 1.0;

        double objectWeight = mass * ServerConfig.INSTANCE.physicsGravity;
        double rawRatio = objectWeight / maxCapacity;

        return Math.min(Math.pow(rawRatio, 2.0), 1.0);
    }

    public static double getEffectiveEncumbranceRatio(double mass, Player player, boolean enableEncumbrance) {
        if (!enableEncumbrance) return 0.0;
        if (player.isCreative() || player.isSpectator()) return 0.0;

        return getEncumbranceRatio(mass, player);
    }
}