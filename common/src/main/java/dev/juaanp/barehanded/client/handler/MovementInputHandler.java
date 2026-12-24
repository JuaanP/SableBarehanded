package dev.juaanp.barehanded.client.handler;

import dev.juaanp.barehanded.client.ClientGrabSession;
import dev.juaanp.barehanded.client.ClientTickOrchestrator;
import dev.juaanp.barehanded.client.KeyBindings;
import dev.juaanp.barehanded.config.ClientConfig;
import dev.juaanp.barehanded.config.ServerConfig;

public class MovementInputHandler {

public static boolean shouldPreventMovement() {
    return ClientGrabSession.isHoldingGrab &&
           ServerConfig.INSTANCE.enableRotation &&
           ClientTickOrchestrator.isActionDown(KeyBindings.ROTATE_KEY) &&
           ClientConfig.INSTANCE.preventMovementWhileRotating;
}

}