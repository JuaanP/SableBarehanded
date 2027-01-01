package dev.juaanp.barehanded.client;

import dev.juaanp.barehanded.config.ClientConfig;
import dev.juaanp.barehanded.config.ServerConfig;

/**
 * Tracks client-side grab toggles, input debounce timers, snap rotation presets, and pending rotation deltas.
 */
public class ClientInputTracker {
    private static final float[] SNAP_ANGLE_PRESETS = {0.0F, 15.0F, 45.0F, 90.0F};
    private static final int PIVOT_TAP_MAX_TICKS = 8;

    public static boolean preventRegrabUntilRelease = false;
    public static boolean wasHoldingGrabLastTick = false;
    public static int keysReleasedTicks = 0;

    public static double pendingYaw = 0.0;
    public static double pendingPitch = 0.0;

    private static boolean placeToggleActive = false;
    private static boolean lastPlaceToggleDown = false;

    private static boolean rotateToggleActive = false;
    private static boolean lastRotateKeyDown = false;
    private static boolean wasRotationModeActive = false;

    private static boolean pivotToggleActive = false;
    private static boolean lastPivotKeyDown = false;
    private static boolean pivotToggleHandledOnPress = false;
    private static boolean pivotKeyUsedAsChord = false;
    private static int pivotKeyHoldTicks = 0;
    private static boolean wasGrabbingAtPivotPress = false;

private static int snapModeIndex = 0;
private static boolean lastSnapToggleDown = false;
private static boolean snapStateDirty = false;
private static boolean lastEffectivePivotCenter = false;
private static boolean pivotModeInitialized = false;
    private static int persistentMessageRefreshTicks = 0;
    private static int briefAlertHoldTicks = 0;
    public static boolean grabToggleActive = false;
    private static boolean lastGrabKeyDown = false;

    public static boolean suppressMiningUntilRelease = false;
    public static boolean suppressUseUntilRelease = false;
    public static boolean awaitingInitialUseRelease = false;
    public static boolean heldThroughMenu = false;

    /**
     * Advances grab toggle and re-grab debounce state for the current client tick.
     *
     * @param eitherDown     whether either attack or use is currently held
     * @param bothDown       whether both attack and use are currently held
     * @param grabKeyPressed whether the dedicated grab key is currently pressed
     */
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

        int debounceTicks = Math.max(0, ClientConfig.INSTANCE.regrabDebounceTicks);
        if (keysReleasedTicks >= debounceTicks) {
            preventRegrabUntilRelease = false;
        }

        if (wasHoldingGrabLastTick && !ClientGrabSession.isHoldingGrab && anyInputActive) {
            preventRegrabUntilRelease = true;
            keysReleasedTicks = 0;
            grabToggleActive = false;
        }

        wasHoldingGrabLastTick = ClientGrabSession.isHoldingGrab;

        tickRotateToggle();
        tickPlaceToggle();
        tickSnapToggle();
        tickPivotToggle();
        tickPersistentStatusMessages();
    }

    private static net.minecraft.network.chat.MutableComponent keyPrefix(net.minecraft.client.KeyMapping mapping) {
        String label = mapping != null ? mapping.getTranslatedKeyMessage().getString() : "?";
        return net.minecraft.network.chat.Component.literal("[" + label + "] ").withStyle(net.minecraft.ChatFormatting.GRAY);
    }

    private static net.minecraft.network.chat.Component buildPlaceToggleMessage(boolean physicsActive) {
        net.minecraft.network.chat.Component stateComp = physicsActive
            ? net.minecraft.network.chat.Component.translatable("message.barehanded.placement_mode.physics").withStyle(net.minecraft.ChatFormatting.AQUA)
            : net.minecraft.network.chat.Component.translatable("message.barehanded.placement_mode.normal").withStyle(net.minecraft.ChatFormatting.WHITE);
        return keyPrefix(KeyBindings.PLACE_TOGGLE_KEY)
            .append(net.minecraft.network.chat.Component.translatable("message.barehanded.placement_mode").withStyle(net.minecraft.ChatFormatting.GRAY))
            .append(stateComp);
    }

    private static net.minecraft.network.chat.Component buildPivotModeMessage(boolean isCenter) {
        net.minecraft.network.chat.Component targetComp = net.minecraft.network.chat.Component.translatable(
            isCenter ? "hud.barehanded.pivot.center_of_mass" : "hud.barehanded.pivot.grab_point"
        ).withStyle(isCenter ? net.minecraft.ChatFormatting.GREEN : net.minecraft.ChatFormatting.GOLD);
        return keyPrefix(KeyBindings.PIVOT_KEY)
            .append(net.minecraft.network.chat.Component.translatable("hud.barehanded.rotation_pivot", targetComp)
                .withStyle(net.minecraft.ChatFormatting.GRAY));
    }

    private static void tickRotateToggle() {
        boolean isGrabbing = ClientGrabSession.isHoldingGrab && !ClientGrabSession.isWaitingForGrabSync;
        boolean canRotate = isGrabbing && ServerConfig.INSTANCE.enableRotation;
        boolean isDown = ClientTickOrchestrator.isActionDown(KeyBindings.ROTATE_KEY);
        if (!ClientConfig.INSTANCE.toggleRotationMode || !canRotate) {
            rotateToggleActive = false;
            lastRotateKeyDown = isDown;
            return;
        }
        if (isDown && !lastRotateKeyDown) {
            rotateToggleActive = !rotateToggleActive;
        }
        lastRotateKeyDown = isDown;
    }

    private static net.minecraft.network.chat.Component buildPersistentStatusMessage() {
        boolean showPlace = placeToggleActive && ClientConfig.INSTANCE.showPhysicsPlacementMessage;
        boolean showPivot = isRotationModeActive() && isPivotToggleActive() && ClientConfig.INSTANCE.showRotationModeMessage;
        if (!showPlace && !showPivot) {
            return null;
        }
        if (showPlace && showPivot) {
            return buildPlaceToggleMessage(true).copy()
                .append(net.minecraft.network.chat.Component.literal(" | ").withStyle(net.minecraft.ChatFormatting.DARK_GRAY))
                .append(buildPivotModeMessage(ClientGrabSession.isEffectiveCenterPivot(false)));
        }
        return showPlace
            ? buildPlaceToggleMessage(true)
            : buildPivotModeMessage(ClientGrabSession.isEffectiveCenterPivot(false));
    }

    private static void tickPlaceToggle() {
        boolean isDown = ClientTickOrchestrator.isActionDown(KeyBindings.PLACE_TOGGLE_KEY);
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        boolean canShow = mc != null && mc.player != null && !ClientConfig.INSTANCE.immersiveMode && ClientConfig.INSTANCE.showPhysicsPlacementMessage;
        if (isDown && !lastPlaceToggleDown) {
            placeToggleActive = !placeToggleActive;
            persistentMessageRefreshTicks = 0;
            if (canShow) {
                if (placeToggleActive) {
                    briefAlertHoldTicks = 0;
                    net.minecraft.network.chat.Component persistent = buildPersistentStatusMessage();
                    if (persistent != null) {
                        mc.player.displayClientMessage(persistent, true);
                    }
                } else {
                    mc.player.displayClientMessage(buildPlaceToggleMessage(false), true);
                    briefAlertHoldTicks = 40;
                }
            }
        }
        lastPlaceToggleDown = isDown;
    }

    private static void togglePivotMode(net.minecraft.client.Minecraft mc) {
        pivotToggleActive = !pivotToggleActive;
        persistentMessageRefreshTicks = 0;
        if (mc != null && mc.player != null && !ClientConfig.INSTANCE.immersiveMode && ClientConfig.INSTANCE.showRotationModeMessage) {
            if (pivotToggleActive && isRotationModeActive()) {
                briefAlertHoldTicks = 0;
                net.minecraft.network.chat.Component persistent = buildPersistentStatusMessage();
                if (persistent != null) {
                    mc.player.displayClientMessage(persistent, true);
                }
            } else {
                mc.player.displayClientMessage(buildPivotModeMessage(ClientGrabSession.isEffectiveCenterPivot(false)), true);
                briefAlertHoldTicks = 40;
            }
        }
    }

    private static void tickPersistentStatusMessages() {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        if (mc == null || mc.player == null || ClientConfig.INSTANCE.immersiveMode) {
            persistentMessageRefreshTicks = 0;
            wasRotationModeActive = false;
            return;
        }
        boolean rotActive = isRotationModeActive();
        if (rotActive && !wasRotationModeActive) {
            if (isPivotToggleActive() && ClientConfig.INSTANCE.showRotationModeMessage && briefAlertHoldTicks == 0) {
                net.minecraft.network.chat.Component persistent = buildPersistentStatusMessage();
                if (persistent != null) {
                    mc.player.displayClientMessage(persistent, true);
                }
                persistentMessageRefreshTicks = 0;
            }
        } else if (!rotActive && wasRotationModeActive) {
            if (isPivotToggleActive() && ClientConfig.INSTANCE.showRotationModeMessage && briefAlertHoldTicks == 0) {
                net.minecraft.network.chat.Component persistent = buildPersistentStatusMessage();
                mc.player.displayClientMessage(persistent != null ? persistent : net.minecraft.network.chat.Component.empty(), true);
                persistentMessageRefreshTicks = 0;
            }
        }
        wasRotationModeActive = rotActive;
        net.minecraft.network.chat.Component persistent = buildPersistentStatusMessage();
        if (persistent != null) {
            if (briefAlertHoldTicks > 0) {
                briefAlertHoldTicks--;
                persistentMessageRefreshTicks = 0;
            } else {
                persistentMessageRefreshTicks++;
                if (persistentMessageRefreshTicks >= 20) {
                    persistentMessageRefreshTicks = 0;
                    mc.player.displayClientMessage(persistent, true);
                }
            }
        } else {
            persistentMessageRefreshTicks = 0;
            if (briefAlertHoldTicks > 0) {
                briefAlertHoldTicks--;
            }
        }
    }

    private static void tickSnapToggle() {
        boolean isDown = ClientTickOrchestrator.isActionDown(KeyBindings.SNAP_TOGGLE_KEY);
        if (isDown && !lastSnapToggleDown) {
            if (ServerConfig.INSTANCE.enableSnapRotation) {
                snapModeIndex = (snapModeIndex + 1) % SNAP_ANGLE_PRESETS.length;
                snapStateDirty = true;
                net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
                if (mc != null && mc.player != null && !ClientConfig.INSTANCE.immersiveMode && ClientConfig.INSTANCE.showSnapCycleMessage) {
                    float angle = getActiveSnapAngleDegrees();
                    net.minecraft.network.chat.Component stateComp = angle > 0.0F
                        ? net.minecraft.network.chat.Component.literal(Math.round(angle) + "°").withStyle(net.minecraft.ChatFormatting.AQUA)
                        : net.minecraft.network.chat.Component.translatable("message.barehanded.snap_mode.off").withStyle(net.minecraft.ChatFormatting.WHITE);
                    mc.player.displayClientMessage(
                        keyPrefix(KeyBindings.SNAP_TOGGLE_KEY)
                            .append(net.minecraft.network.chat.Component.translatable("message.barehanded.snap_mode").withStyle(net.minecraft.ChatFormatting.GRAY))
                            .append(stateComp),
                        true);
                    briefAlertHoldTicks = 40;
                }
            }
        }
        lastSnapToggleDown = isDown;
    }

    private static void tickPivotToggle() {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        if (!ClientConfig.INSTANCE.toggleRotationPivot) {
            pivotToggleActive = false;
            lastPivotKeyDown = false;
            pivotToggleHandledOnPress = false;
            pivotKeyUsedAsChord = false;
            pivotKeyHoldTicks = 0;
            wasGrabbingAtPivotPress = false;
            if (!ClientGrabSession.isHoldingGrab || ClientGrabSession.isWaitingForGrabSync || !ServerConfig.INSTANCE.enableRotation) {
                pivotModeInitialized = false;
                return;
            }
            boolean isRotating = isRotationModeActive();
            if (!isRotating) {
                pivotModeInitialized = false;
                return;
            }
            boolean isPivotDown = ClientTickOrchestrator.isActionDown(KeyBindings.PIVOT_KEY);
            boolean isCenter = ClientGrabSession.isEffectiveCenterPivot(isPivotDown);
            if (pivotModeInitialized && isCenter != lastEffectivePivotCenter) {
                if (mc != null && mc.player != null && !ClientConfig.INSTANCE.immersiveMode && ClientConfig.INSTANCE.showRotationModeMessage) {
                    mc.player.displayClientMessage(buildPivotModeMessage(isCenter), true);
                    briefAlertHoldTicks = 40;
                }
            }
            lastEffectivePivotCenter = isCenter;
            pivotModeInitialized = true;
            return;
        }

        pivotModeInitialized = false;
        boolean isDown = ClientTickOrchestrator.isActionDown(KeyBindings.PIVOT_KEY);
        boolean isGrabbing = ClientGrabSession.isHoldingGrab && !ClientGrabSession.isWaitingForGrabSync;
        boolean isRotating = isRotationModeActive();
        boolean windowFocused = mc != null && mc.isWindowActive() && mc.screen == null;

        if (isDown && !lastPivotKeyDown) {
            pivotKeyHoldTicks = 0;
            pivotKeyUsedAsChord = false;
            pivotToggleHandledOnPress = false;
            wasGrabbingAtPivotPress = isGrabbing;
            if (isRotating && windowFocused) {
                togglePivotMode(mc);
                pivotToggleHandledOnPress = true;
            }
        } else if (isDown) {
            pivotKeyHoldTicks++;
            if (!windowFocused) {
                pivotKeyUsedAsChord = true;
            }
            if (!pivotToggleHandledOnPress) {
                boolean chordDetected = ClientTickOrchestrator.isActionDown(KeyBindings.DISASSEMBLE_KEY)
                    || ClientTickOrchestrator.isActionDown(KeyBindings.PLACE_TOGGLE_KEY)
                    || ClientTickOrchestrator.isActionDown(KeyBindings.SNAP_TOGGLE_KEY)
                    || ClientTickOrchestrator.isActionDown(KeyBindings.SHOVE_KEY)
                    || (wasGrabbingAtPivotPress != isGrabbing);
                if (!chordDetected) {
                    if (wasGrabbingAtPivotPress) {
                        chordDetected = ClientTickOrchestrator.isActionDown(KeyBindings.ROTATE_KEY);
                    } else {
                        chordDetected = ClientTickOrchestrator.isActionDown(KeyBindings.GRAB_KEY)
                            || (mc != null && mc.options != null && (ClientTickOrchestrator.isActionDown(mc.options.keyAttack)
                                || ClientTickOrchestrator.isActionDown(mc.options.keyUse)))
                            || ClientAssemblyTracker.isActive();
                    }
                }
                if (chordDetected) {
                    pivotKeyUsedAsChord = true;
                }
            }
        } else if (lastPivotKeyDown) {
            if (!pivotToggleHandledOnPress && !pivotKeyUsedAsChord && windowFocused
                    && ServerConfig.INSTANCE.enableRotation && pivotKeyHoldTicks <= PIVOT_TAP_MAX_TICKS) {
                togglePivotMode(mc);
            }
            pivotToggleHandledOnPress = false;
            pivotKeyUsedAsChord = false;
            pivotKeyHoldTicks = 0;
        }
        lastPivotKeyDown = isDown;
    }

    /**
     * Resets all client input tracking flags, toggles, debounce counters, and pending rotation deltas.
     */
    public static void reset() {
        preventRegrabUntilRelease = false;
        wasHoldingGrabLastTick = false;
        keysReleasedTicks = 0;
        pendingYaw = 0.0;
        pendingPitch = 0.0;
        placeToggleActive = false;
        lastPlaceToggleDown = false;
        rotateToggleActive = false;
        lastRotateKeyDown = false;
        wasRotationModeActive = false;
        pivotToggleActive = false;
        lastPivotKeyDown = false;
        pivotToggleHandledOnPress = false;
        pivotKeyUsedAsChord = false;
        pivotKeyHoldTicks = 0;
        wasGrabbingAtPivotPress = false;
        snapModeIndex = 0;
        lastSnapToggleDown = false;
        snapStateDirty = false;
        lastEffectivePivotCenter = false;
        pivotModeInitialized = false;
        persistentMessageRefreshTicks = 0;
        briefAlertHoldTicks = 0;
        grabToggleActive = false;
        lastGrabKeyDown = false;
        suppressMiningUntilRelease = false;
        suppressUseUntilRelease = false;
        awaitingInitialUseRelease = false;
        heldThroughMenu = false;
    }

    /**
     * Returns whether physics placement mode is currently toggled on.
     *
     * @return {@code true} if physics placement mode is active
     */
    public static boolean isPlaceToggleActive() {
        return placeToggleActive;
    }

    /**
     * Returns whether the rotation pivot toggle is currently inverted from the configured default.
     *
     * @return {@code true} if pivot toggle mode is enabled and currently toggled on
     */
    public static boolean isPivotToggleActive() {
        return ClientConfig.INSTANCE.toggleRotationPivot && pivotToggleActive;
    }

    /**
     * Returns whether rotation mode is currently active (respecting hold vs. toggle config).
     *
     * @return {@code true} if grabbing and actively in rotation mode
     */
    public static boolean isRotationModeActive() {
        if (!ClientGrabSession.isHoldingGrab || ClientGrabSession.isWaitingForGrabSync || !ServerConfig.INSTANCE.enableRotation) {
            return false;
        }
        if (ClientConfig.INSTANCE.toggleRotationMode) {
            return rotateToggleActive;
        }
        return ClientTickOrchestrator.isActionDown(KeyBindings.ROTATE_KEY);
    }

    /**
     * Clears the rotation-mode toggle state (e.g. when opening a screen).
     */
    public static void clearRotateToggle() {
        rotateToggleActive = false;
    }

    /**
     * Cancels any pending tap-toggle on the pivot modifier key (e.g. on screen open or focus loss).
     */
    public static void cancelPendingPivotTap() {
        pivotKeyUsedAsChord = true;
        pivotToggleHandledOnPress = false;
    }

    /**
     * Returns whether snap rotation is both enabled by the server and set to a non-zero preset angle.
     *
     * @return {@code true} if snap rotation is currently active
     */
    public static boolean isSnapRotationActive() {
        return ServerConfig.INSTANCE.enableSnapRotation && getActiveSnapAngleDegrees() > 0.0F;
    }

    /**
     * Returns the currently selected snap rotation angle in degrees, or {@code 0.0F} if disabled.
     *
     * @return active snap angle in degrees
     */
    public static float getActiveSnapAngleDegrees() {
        if (!ServerConfig.INSTANCE.enableSnapRotation) {
            return 0.0F;
        }
        if (snapModeIndex < 0 || snapModeIndex >= SNAP_ANGLE_PRESETS.length) {
            snapModeIndex = 0;
        }
        return SNAP_ANGLE_PRESETS[snapModeIndex];
    }

    /**
     * Consumes and clears the dirty flag indicating the snap rotation preset changed since last sync.
     *
     * @return {@code true} if the snap state changed and must be sent to the server
     */
    public static boolean consumeSnapStateDirty() {
        if (snapStateDirty) {
            snapStateDirty = false;
            return true;
        }
        return false;
    }

    /**
     * Checks whether the debounce guard currently allows initiating a new grab.
     *
     * @return {@code true} if a new grab may start
     */
    public static boolean canInitiateGrab() {
        return !preventRegrabUntilRelease;
    }
}
