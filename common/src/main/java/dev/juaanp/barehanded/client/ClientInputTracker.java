package dev.juaanp.barehanded.client;

import dev.juaanp.barehanded.config.ClientConfig;
import dev.juaanp.barehanded.config.ServerConfig;

public class ClientInputTracker {
private static final float[] SNAP_ANGLE_PRESETS = {0.0F, 15.0F, 45.0F, 90.0F};

public static boolean preventRegrabUntilRelease = false;
public static boolean wasHoldingGrabLastTick = false;
public static int keysReleasedTicks = 0;

public static double pendingYaw = 0.0;
public static double pendingPitch = 0.0;

private static boolean placeToggleActive = false;
private static boolean lastPlaceToggleDown = false;

private static int snapModeIndex = 0;
private static boolean lastSnapToggleDown = false;
private static boolean snapStateDirty = false;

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
tickSnapToggle();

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

private static void tickSnapToggle() {
boolean isDown = ClientTickOrchestrator.isActionDown(KeyBindings.SNAP_TOGGLE_KEY);
if (isDown && !lastSnapToggleDown) {
if (ServerConfig.INSTANCE.enableSnapRotation) {
snapModeIndex = (snapModeIndex + 1) % SNAP_ANGLE_PRESETS.length;
snapStateDirty = true;
}
}
lastSnapToggleDown = isDown;
}

public static void reset() {
preventRegrabUntilRelease = false;
wasHoldingGrabLastTick = false;
keysReleasedTicks = 0;
pendingYaw = 0.0;
pendingPitch = 0.0;
placeToggleActive = false;
lastPlaceToggleDown = false;
snapModeIndex = 0;
lastSnapToggleDown = false;
snapStateDirty = false;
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

public static boolean isSnapRotationActive() {
return ServerConfig.INSTANCE.enableSnapRotation && getActiveSnapAngleDegrees() > 0.0F;
}

public static float getActiveSnapAngleDegrees() {
if (!ServerConfig.INSTANCE.enableSnapRotation) {
return 0.0F;
}
return SNAP_ANGLE_PRESETS[snapModeIndex];
}

public static boolean consumeSnapStateDirty() {
if (snapStateDirty) {
snapStateDirty = false;
return true;
}
return false;
}

public static boolean canInitiateGrab() {
return !preventRegrabUntilRelease;
}

}