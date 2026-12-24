package dev.juaanp.barehanded.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import dev.juaanp.barehanded.client.ClientAssemblyTracker;
import dev.juaanp.barehanded.client.ClientGrabSession;
import dev.juaanp.barehanded.client.KeyBindings;
import dev.juaanp.barehanded.config.ClientConfig;
import dev.juaanp.barehanded.config.ServerConfig;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardHandler.class)
public class MixinKeyboardHandler {

@Inject(method = "keyPress", at = @At("HEAD"), cancellable = true)
private void barehanded$onKeyPress(long windowPointer, int key, int scanCode, int action, int modifiers, CallbackInfo ci) {
    if (action == GLFW.GLFW_RELEASE) return;
    if (Minecraft.getInstance().screen != null) return;

    boolean isGrabbing = ClientGrabSession.isHoldingGrab || ClientAssemblyTracker.isActive();
    if (!isGrabbing) return;

    if (matchesKey(KeyBindings.PIVOT_KEY, key)
            || matchesKey(KeyBindings.PLACE_TOGGLE_KEY, key)
            || matchesKey(KeyBindings.GRAB_KEY, key)
            || (ServerConfig.INSTANCE.enableRotation && matchesKey(KeyBindings.ROTATE_KEY, key))
            || (ClientConfig.INSTANCE.enableClientDisassembly && ServerConfig.INSTANCE.enableKeybindDisassemble
                    && matchesKey(KeyBindings.DISASSEMBLE_KEY, key))
            || (ServerConfig.INSTANCE.enableDistanceScroll
                    && (matchesKey(KeyBindings.PULL_KEY, key) || matchesKey(KeyBindings.PUSH_KEY, key)))) {
        ci.cancel();
    }
}

private static boolean matchesKey(KeyMapping mapping, int key) {
    if (mapping.isUnbound()) return false;
    InputConstants.Key boundKey = InputConstants.getKey(mapping.saveString());
    return boundKey.getType() == InputConstants.Type.KEYSYM && boundKey.getValue() == key;
}

}