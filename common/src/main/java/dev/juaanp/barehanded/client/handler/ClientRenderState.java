package dev.juaanp.barehanded.client.handler;

import dev.juaanp.barehanded.client.ClientAssemblyTracker;
import dev.juaanp.barehanded.client.ClientGrabSession;
import dev.juaanp.barehanded.config.ClientConfig;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;

/**
 * Tracks transient client-side rendering flags for custom grab arm rendering.
 */
public class ClientRenderState {
    public static boolean isRenderingCustomArm = false;
    private static boolean pendingArmTransitionReset = false;

    /**
     * Resets transient arm rendering state and queues a transition reset on the next frame.
     */
    public static void reset() {
        isRenderingCustomArm = false;
        pendingArmTransitionReset = true;
    }

    /**
     * Consumes the pending arm transition reset flag, returning true once per reset.
     */
    public static boolean consumeArmTransitionReset() {
        if (pendingArmTransitionReset) {
            pendingArmTransitionReset = false;
            return true;
        }
        return false;
    }

    /**
     * Determines whether the first-person player body should be hidden while grabbing or assembling.
     */
    public static boolean shouldHideFirstPersonBody(Entity entity) {
        if (entity == null || isRenderingCustomArm) {
            return false;
        }
        if (ClientConfig.INSTANCE == null) {
            return false;
        }
        if (ClientConfig.INSTANCE.hideFirstPersonArms && !ClientConfig.INSTANCE.hideHandsWhileGrabbing) {
            return false;
        }

        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.options == null || mc.gameRenderer == null || mc.options.getCameraType() == null) {
            return false;
        }
        if (entity == mc.player && mc.options.getCameraType().isFirstPerson()) {
            Camera camera = mc.gameRenderer.getMainCamera();
            if (camera != null && camera.getEntity() == entity && !camera.isDetached()) {
                return (ClientGrabSession.isHoldingGrab && !ClientGrabSession.isWaitingForGrabSync)
                        || ClientAssemblyTracker.isActive();
            }
        }
        return false;
    }
}
