package dev.juaanp.barehanded.mixin;

import dev.juaanp.barehanded.handler.CollisionFilterHandler;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Player.class)
public class MixinPlayer {

    @Inject(method = "canPlayerFitWithinBlocksAndEntitiesWhen", at = @At("HEAD"))
    private void barehanded$onCanFitHead(Pose pose, CallbackInfoReturnable<Boolean> cir) {
        CollisionFilterHandler.pushProcessingEntity((Entity) (Object) this);
    }

    @Inject(method = "canPlayerFitWithinBlocksAndEntitiesWhen", at = @At("RETURN"))
    private void barehanded$onCanFitReturn(Pose pose, CallbackInfoReturnable<Boolean> cir) {
        CollisionFilterHandler.popProcessingEntity();
    }

    @Inject(method = "maybeBackOffFromEdge", at = @At("HEAD"))
    private void barehanded$onBackOffHead(Vec3 movement, MoverType type, CallbackInfoReturnable<Vec3> cir) {
        CollisionFilterHandler.pushProcessingEntity((Entity) (Object) this);
    }

    @Inject(method = "maybeBackOffFromEdge", at = @At("RETURN"))
    private void barehanded$onBackOffReturn(Vec3 movement, MoverType type, CallbackInfoReturnable<Vec3> cir) {
        CollisionFilterHandler.popProcessingEntity();
    }

    @Inject(method = "isAboveGround", at = @At("HEAD"))
    private void barehanded$onIsAboveGroundHead(float maxUpStep, CallbackInfoReturnable<Boolean> cir) {
        CollisionFilterHandler.pushProcessingEntity((Entity) (Object) this);
    }

    @Inject(method = "isAboveGround", at = @At("RETURN"))
    private void barehanded$onIsAboveGroundReturn(float maxUpStep, CallbackInfoReturnable<Boolean> cir) {
        CollisionFilterHandler.popProcessingEntity();
    }

    @Inject(method = "canFallAtLeast", at = @At("HEAD"))
    private void barehanded$onCanFallAtLeastHead(double x, double z, float distance, CallbackInfoReturnable<Boolean> cir) {
        CollisionFilterHandler.pushProcessingEntity((Entity) (Object) this);
    }

@Inject(method = "canFallAtLeast", at = @At("RETURN"))
private void barehanded$onCanFallAtLeastReturn(double x, double z, float distance, CallbackInfoReturnable cir) {
CollisionFilterHandler.popProcessingEntity();
}



@Inject(method = "createAttributes", at = @At("RETURN"))
private static void barehanded$addAttributes(CallbackInfoReturnable<net.minecraft.world.entity.ai.attributes.AttributeSupplier.Builder> cir) {
    net.minecraft.world.entity.ai.attributes.AttributeSupplier.Builder builder = cir.getReturnValue();
    if (builder == null) return;
    if (dev.juaanp.barehanded.registry.BarehandedAttributes.GRAB_STRENGTH != null) {
        builder.add(dev.juaanp.barehanded.registry.BarehandedAttributes.GRAB_STRENGTH);
    }
    if (dev.juaanp.barehanded.registry.BarehandedAttributes.GRAB_REACH != null) {
        builder.add(dev.juaanp.barehanded.registry.BarehandedAttributes.GRAB_REACH);
    }
    if (dev.juaanp.barehanded.registry.BarehandedAttributes.MAX_DISASSEMBLE_BLOCKS != null) {
        builder.add(dev.juaanp.barehanded.registry.BarehandedAttributes.MAX_DISASSEMBLE_BLOCKS);
    }
}

}