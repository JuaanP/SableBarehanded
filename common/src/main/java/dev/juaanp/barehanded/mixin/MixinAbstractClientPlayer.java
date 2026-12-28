package dev.juaanp.barehanded.mixin;

import dev.juaanp.barehanded.client.ClientGrabSession;
import dev.juaanp.barehanded.physics.ServerGrabManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.Holder;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(AbstractClientPlayer.class)
public abstract class MixinAbstractClientPlayer {


@Redirect(
        method = "getFieldOfViewModifier",
        at = @At(
                value = "INVOKE",
                target = "Lnet/minecraft/client/player/AbstractClientPlayer;getAttributeValue(Lnet/minecraft/core/Holder;)D"
        )
)
private double barehanded$smoothGrabFovSpeed(AbstractClientPlayer player, Holder<Attribute> attribute) {
    double actualValue = player.getAttributeValue(attribute);
    if (!Attributes.MOVEMENT_SPEED.equals(attribute)) {
        return actualValue;
    }
    Minecraft mc = Minecraft.getInstance();
    if (mc == null || mc.player != player) {
        return actualValue;
    }
    AttributeInstance moveSpeed = player.getAttribute(Attributes.MOVEMENT_SPEED);
    if (moveSpeed == null) {
        return actualValue;
    }
    AttributeModifier grabMod = moveSpeed.getModifier(ServerGrabManager.getMovementPenaltyId());
    if (grabMod == null || grabMod.amount() >= 0.0) {
        return actualValue;
    }

    double multBaseSum = 1.0;
    for (AttributeModifier mod : moveSpeed.getModifiers()) {
        if (mod.operation() == AttributeModifier.Operation.ADD_MULTIPLIED_BASE) {
            multBaseSum += mod.amount();
        }
    }
    double unpenalizedMultBase = multBaseSum - grabMod.amount();
    double unpenalizedValue;
    if (multBaseSum > 1.0E-4 && Double.isFinite(unpenalizedMultBase)) {
        unpenalizedValue = actualValue * (unpenalizedMultBase / multBaseSum);
    } else {
        unpenalizedValue = moveSpeed.getBaseValue();
    }
    if (!Double.isFinite(unpenalizedValue)) {
        return actualValue;
    }

    double effort = ClientGrabSession.getSmoothFovEffort();
    return Mth.lerp(effort, unpenalizedValue, actualValue);
}

}
