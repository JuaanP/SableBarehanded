package dev.juaanp.barehanded.compat;

import dev.juaanp.barehanded.Constants;
import dev.juaanp.barehanded.platform.Services;
import net.minecraft.world.entity.player.Player;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;

public final class SimulatedCompatHelper {
    private static final String SIMULATED_MOD_ID = "simulated";

private static volatile Boolean simulatedLoaded;


private static volatile boolean clientReflectionInitialized = false;
private static volatile Method holdIsActiveMethod;
private static volatile Method holdStopMethod;

private static volatile boolean serverReflectionInitialized = false;
private static volatile Field holdingPlayersField;

private SimulatedCompatHelper() {}

public static boolean isSimulatedLoaded() {
    Boolean loaded = simulatedLoaded;
    if (loaded == null) {
        loaded = Services.PLATFORM.isModLoaded(SIMULATED_MOD_ID);
        simulatedLoaded = loaded;
    }
    return loaded;
}

private static void initClientReflection() {
    if (clientReflectionInitialized) return;
    synchronized (SimulatedCompatHelper.class) {
        if (clientReflectionInitialized) return;
        if (isSimulatedLoaded()) {
            try {
                Class<?> managerClass = Class.forName("dev.simulated_team.simulated.util.hold_interaction.HoldInteractionManager");
                holdIsActiveMethod = managerClass.getMethod("isActive");
                holdStopMethod = managerClass.getMethod("stop");
            } catch (Throwable t) {
                Constants.LOG.warn("[Barehanded] Failed to initialize Simulated client hold compat", t);
            }
        }
        clientReflectionInitialized = true;
    }
}

private static void initServerReflection() {
    if (serverReflectionInitialized) return;
    synchronized (SimulatedCompatHelper.class) {
        if (serverReflectionInitialized) return;
        if (isSimulatedLoaded()) {
            try {
                Class<?> handlerClass = Class.forName("dev.simulated_team.simulated.content.blocks.handle.ServerHandleHoldingHandler");
                holdingPlayersField = handlerClass.getField("holdingPlayers");
            } catch (Throwable t) {
                Constants.LOG.warn("[Barehanded] Failed to initialize Simulated server handle compat", t);
            }
        }
        serverReflectionInitialized = true;
    }
}


    public static boolean isClientHoldInteractionActive() {
        if (!isSimulatedLoaded()) return false;
        initClientReflection();
        if (holdIsActiveMethod == null) return false;
        try {
            return Boolean.TRUE.equals(holdIsActiveMethod.invoke(null));
        } catch (Throwable t) {
            return false;
        }
    }

    public static void stopClientHoldInteraction() {
        if (!isSimulatedLoaded()) return;
        initClientReflection();
        if (holdIsActiveMethod == null || holdStopMethod == null) return;
        try {
            if (Boolean.TRUE.equals(holdIsActiveMethod.invoke(null))) {
                holdStopMethod.invoke(null);
            }
        } catch (Throwable ignored) {
        }
    }

    public static boolean isPlayerHoldingHandle(Player player) {
        if (player == null || !isSimulatedLoaded()) return false;
        initServerReflection();
        if (holdingPlayersField == null) return false;
        try {
            Object raw = holdingPlayersField.get(null);
            if (raw instanceof Map<?, ?> map) {
                return map.containsKey(player.getUUID());
            }
        } catch (Throwable ignored) {
        }
        return false;
    }
}
