package dev.juaanp.barehanded.mixin.accesor;

import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(GameRenderer.class)
public interface GameRendererAccessor {
@Invoker("getFov")
double barehandedGetFov(Camera camera, float partialTicks, boolean useFOVSetting);
}