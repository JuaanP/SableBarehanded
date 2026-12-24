package dev.juaanp.barehanded.client.handler;

import dev.juaanp.barehanded.client.ClientAssemblyTracker;
import dev.juaanp.barehanded.client.ClientGrabSession;
import dev.juaanp.barehanded.config.ClientConfig;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;

public class ClientRenderState {
public static boolean isRenderingCustomArm = false;
private static boolean pendingArmTransitionReset = false;

public static void reset() {
    isRenderingCustomArm = false;
    pendingArmTransitionReset = true;
}

public static boolean consumeArmTransitionReset() {
    if (pendingArmTransitionReset) {
        pendingArmTransitionReset = false;
        return true;
    }
    return false;
}

public static boolean shouldHideFirstPersonBody(Entity entity) {
    if (entity == null || isRenderingCustomArm) {
        return false;
    }
    if (ClientConfig.INSTANCE.hideFirstPersonArms && !ClientConfig.INSTANCE.hideHandsWhileGrabbing) {
        return false;
    }

    Minecraft mc = Minecraft.getInstance();
    if (entity == mc.player && mc.options.getCameraType().isFirstPerson()) {
        Camera camera = mc.gameRenderer.getMainCamera();
        if (camera.getEntity() == entity && !camera.isDetached()) {
            return (ClientGrabSession.isHoldingGrab && !ClientGrabSession.isWaitingForGrabSync)
                    || ClientAssemblyTracker.isActive();
        }
    }
    return false;
}

}