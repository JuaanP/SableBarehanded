package dev.juaanp.barehanded.client.handler;

import dev.juaanp.barehanded.client.ClientInputTracker;
import dev.juaanp.barehanded.config.ClientConfig;

public class MovementInputHandler {

public static boolean shouldPreventMovement() {
    return ClientInputTracker.isRotationModeActive() &&
           ClientConfig.INSTANCE.preventMovementWhileRotating;
}

}