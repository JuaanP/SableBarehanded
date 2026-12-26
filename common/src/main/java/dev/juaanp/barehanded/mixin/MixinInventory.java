package dev.juaanp.barehanded.mixin;

import dev.juaanp.barehanded.config.ServerConfig;
import dev.juaanp.barehanded.physics.ServerGrabManager;
import net.minecraft.world.entity.player.Inventory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Inventory.class)
public class MixinInventory {
@Inject(method = "getFreeSlot", at = @At("HEAD"), cancellable = true)
private void barehanded$skipGrabbingHandSlot(CallbackInfoReturnable cir) {
if (!ServerConfig.INSTANCE.preventItemPickupInGrabbingHand) return;
Inventory self = (Inventory) (Object) this;
if (self.player == null || self.player.level().isClientSide()) return;
if (!ServerGrabManager.isPlayerGrabbing(self.player)) return;
for (int i = 0; i < self.items.size(); i++) {
if (i == self.selected) continue;
if (self.items.get(i).isEmpty()) {
cir.setReturnValue(i);
return;
}
}
cir.setReturnValue(-1);
}
}