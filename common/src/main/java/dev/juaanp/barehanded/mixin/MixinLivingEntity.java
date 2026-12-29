package dev.juaanp.barehanded.mixin;

import dev.juaanp.barehanded.client.ClientAssemblyTracker;
import dev.juaanp.barehanded.client.ClientGrabSession;
import dev.juaanp.barehanded.config.ServerConfig;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(LivingEntity.class)
public abstract class MixinLivingEntity {

@ModifyVariable(method = "travel", at = @At("HEAD"), argsOnly = true, ordinal = 0)
private Vec3 barehanded$modifyTravelInput(Vec3 movementInput) {
    if ((Object) this instanceof LocalPlayer player) {
        if (ClientAssemblyTracker.isActive() && !ClientGrabSession.isHoldingGrab && !player.isSpectator()) {
            movementInput = ClientAssemblyTracker.constrainMovementInput(player, movementInput);
            if (!ServerConfig.INSTANCE.enableEncumbrance || player.isCreative()) {
                return movementInput;
            }
            double movementScale = 1.0 - ServerConfig.INSTANCE.maxMovementPenalty;
            movementScale = Mth.clamp(movementScale, ServerConfig.INSTANCE.minSpeedWhileGrabbing, 1.0);

            return new Vec3(
                    movementInput.x * movementScale,
                    movementInput.y,
                    movementInput.z * movementScale
            );
        }
    if (ClientGrabSession.isHoldingGrab && !player.isSpectator()) {
return ClientGrabSession.constrainGrabTetherInput(player, movementInput);
}
}
    return movementInput;
}

}