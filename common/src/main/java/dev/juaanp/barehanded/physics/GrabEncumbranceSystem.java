package dev.juaanp.barehanded.physics;

import dev.juaanp.barehanded.config.ServerConfig;
import dev.juaanp.barehanded.util.EncumbranceHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;

public class GrabEncumbranceSystem {
private static final double PENALTY_UPDATE_EPSILON = 0.005;

public static void applyMovementPenalty(Player player, GrabSession grab, double tension, double actualMaxForce) {
if (!ServerConfig.INSTANCE.enableEncumbrance || player.isCreative() || player.isSpectator()) {
grab.lastAppliedMovementPenalty = 0.0;
ServerGrabManager.clearPlayerMovementPenalty(player);
return;
}

double mass = grab.subLevel.getMassTracker().getMass();
if (ServerConfig.INSTANCE.enableCooperativeLifting && grab.subLevel != null) {
int lifters = ServerGrabManager.getLifterCount(grab.subLevel.getUniqueId());
if (lifters > 1) {
mass /= lifters;
}
}
if (!Double.isFinite(mass) || mass < 0.0) {
    mass = 0.0;
}

double weightRatio = EncumbranceHelper.getEncumbranceRatio(mass, player);
if (!Double.isFinite(weightRatio)) weightRatio = 0.0;
double weightPenalty = weightRatio * ServerConfig.INSTANCE.weightPenaltyMultiplier;
if (Double.isFinite(actualMaxForce) && actualMaxForce > 0.0
        && mass * ServerConfig.INSTANCE.physicsGravity > actualMaxForce) {
    weightPenalty += 0.10;
}

double tensionPenalty = 0.0;
double maxTensionDist = ServerConfig.INSTANCE.tensionPenaltyMaxDistance;
if (Double.isFinite(tension) && Double.isFinite(maxTensionDist) && maxTensionDist > 1.0E-6
        && tension > grab.distance + ServerConfig.INSTANCE.tensionPenaltyStartOffset) {
    double tensionRatio = Mth.clamp((tension - grab.distance) / maxTensionDist, 0.0, 1.0);
    tensionPenalty = tensionRatio * ServerConfig.INSTANCE.tensionPenaltyMultiplier;
}

double blockSpeed = grab.subLevel.latestLinearVelocity.length();
double refSpeed = ServerConfig.INSTANCE.kineticPenaltyReferenceSpeed;
double kineticRatio = (Double.isFinite(blockSpeed) && Double.isFinite(refSpeed) && refSpeed > 1.0E-6)
        ? Mth.clamp(blockSpeed / refSpeed, 0.0, 1.0)
        : 0.0;
double kineticPenalty = kineticRatio * ServerConfig.INSTANCE.kineticPenaltyMultiplier;

double totalPenalty = ServerConfig.INSTANCE.baseMovementPenalty + weightPenalty + tensionPenalty + kineticPenalty;
if (!Double.isFinite(totalPenalty)) {
    totalPenalty = 0.0;
}
totalPenalty = Mth.clamp(totalPenalty, 0.0, ServerConfig.INSTANCE.maxMovementPenalty);
totalPenalty = Math.min(totalPenalty, Math.max(0.0, 1.0 - ServerConfig.INSTANCE.minSpeedWhileGrabbing));

AttributeInstance moveSpeed = player.getAttribute(Attributes.MOVEMENT_SPEED);
if (moveSpeed != null) {
    ResourceLocation penaltyId = ServerGrabManager.getMovementPenaltyId();
    double effectivePenalty = totalPenalty > 0.01 ? totalPenalty : 0.0;
    if (effectivePenalty <= 0.0) {
        if (grab.lastAppliedMovementPenalty > 0.0 || moveSpeed.getModifier(penaltyId) != null) {
            moveSpeed.removeModifier(penaltyId);
            grab.lastAppliedMovementPenalty = 0.0;
        }
        return;
    }

    if (Math.abs(effectivePenalty - grab.lastAppliedMovementPenalty) > PENALTY_UPDATE_EPSILON
            || moveSpeed.getModifier(penaltyId) == null) {
        moveSpeed.removeModifier(penaltyId);
        AttributeModifier penaltyModifier = new AttributeModifier(
                penaltyId,
                -effectivePenalty,
                AttributeModifier.Operation.ADD_MULTIPLIED_BASE
        );
        moveSpeed.addTransientModifier(penaltyModifier);
        grab.lastAppliedMovementPenalty = effectivePenalty;
    }
}

}

}