package dev.juaanp.barehanded.client;

import dev.juaanp.barehanded.config.ClientConfig;

public class ClientInputTracker {
public static boolean preventRegrabUntilRelease = false;
public static boolean wasHoldingGrabLastTick = false;
public static int keysReleasedTicks = 0;


public static double pendingYaw = 0.0;
public static double pendingPitch = 0.0;

private static boolean placeToggleActive = false;
private static boolean lastPlaceToggleDown = false;

public static boolean grabToggleActive = false;
private static boolean lastGrabKeyDown = false;

public static boolean suppressMiningUntilRelease = false;
public static boolean suppressUseUntilRelease = false;
public static boolean awaitingInitialUseRelease = false;
public static boolean heldThroughMenu = false;

public static void tickDebounce(boolean eitherDown, boolean bothDown, boolean grabKeyPressed) {
    if (grabKeyPressed && !lastGrabKeyDown) {
        grabToggleActive = !grabToggleActive;
    }
    lastGrabKeyDown = grabKeyPressed;

    boolean anyInputActive = eitherDown || grabToggleActive;

    if (!anyInputActive) {
        if (keysReleasedTicks < Integer.MAX_VALUE) {
            keysReleasedTicks++;
        }
    } else {
        keysReleasedTicks = 0;
    }

    if (keysReleasedTicks >= Math.max(0, ClientConfig.INSTANCE.regrabDebounceTicks)) {
        preventRegrabUntilRelease = false;
    }

    if (wasHoldingGrabLastTick && !ClientGrabSession.isHoldingGrab && anyInputActive) {
        preventRegrabUntilRelease = true;
        keysReleasedTicks = 0;
        grabToggleActive = false;
    }

    wasHoldingGrabLastTick = ClientGrabSession.isHoldingGrab;

    tickPlaceToggle();
}

private static void tickPlaceToggle() {
    boolean isDown = ClientTickOrchestrator.isActionDown(KeyBindings.PLACE_TOGGLE_KEY);
    if (isDown && !lastPlaceToggleDown) {
        placeToggleActive = !placeToggleActive;
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        if (mc.player != null && ClientConfig.INSTANCE.showPhysicsPlacementMessage) {
            net.minecraft.network.chat.Component stateComp = placeToggleActive
                    ? net.minecraft.network.chat.Component.translatable("message.barehanded.placement_mode.physics").withStyle(net.minecraft.ChatFormatting.AQUA)
                    : net.minecraft.network.chat.Component.translatable("message.barehanded.placement_mode.normal").withStyle(net.minecraft.ChatFormatting.WHITE);
            mc.player.displayClientMessage(
                    net.minecraft.network.chat.Component.translatable("message.barehanded.placement_mode")
                            .withStyle(net.minecraft.ChatFormatting.GRAY)
                            .append(stateComp),
                    true);
        }
    }
    lastPlaceToggleDown = isDown;
}

public static void reset() {
    preventRegrabUntilRelease = false;
    wasHoldingGrabLastTick = false;
    keysReleasedTicks = 0;
    pendingYaw = 0.0;
    pendingPitch = 0.0;
    placeToggleActive = false;
    lastPlaceToggleDown = false;
    grabToggleActive = false;
    lastGrabKeyDown = false;
    suppressMiningUntilRelease = false;
    suppressUseUntilRelease = false;
    awaitingInitialUseRelease = false;
    heldThroughMenu = false;
}

public static boolean isPlaceToggleActive() {
    return placeToggleActive;
}

public static boolean canInitiateGrab() {
    return !preventRegrabUntilRelease;
}

}
