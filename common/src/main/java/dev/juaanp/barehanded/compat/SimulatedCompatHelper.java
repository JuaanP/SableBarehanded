package dev.juaanp.barehanded.compat;

import dev.juaanp.barehanded.Constants;
import dev.juaanp.barehanded.platform.Services;
import net.minecraft.world.entity.player.Player;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;

/**
 * Reflection-based compatibility helper for the optional Simulated mod.
 * All lookups are lazily cached and degrade safely when the mod is absent or its API changes.
 */
public final class SimulatedCompatHelper {
    private static final String SIMULATED_MOD_ID = "simulated";

    private static volatile Boolean simulatedLoaded;

    private static volatile boolean clientReflectionInitialized = false;
    private static volatile Method holdIsActiveMethod;
    private static volatile Method holdStopMethod;
    private static volatile boolean clientInvokeErrorLogged = false;

    private static volatile boolean serverReflectionInitialized = false;
    private static volatile Field holdingPlayersField;
    private static volatile boolean serverAccessErrorLogged = false;

    private SimulatedCompatHelper() {}

    /**
     * Returns whether the optional Simulated mod is loaded.
     * Returns {@code false} without caching if called before platform services are initialized.
     */
    public static boolean isSimulatedLoaded() {
        Boolean loaded = simulatedLoaded;
        if (loaded == null) {
            if (Services.PLATFORM == null) return false;
            try {
                loaded = Services.PLATFORM.isModLoaded(SIMULATED_MOD_ID);
            } catch (Throwable t) {
                Constants.LOG.warn("[Barehanded] Failed to check whether Simulated is loaded", t);
                loaded = Boolean.FALSE;
            }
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

    /**
     * Checks whether Simulated's client-side hold interaction is currently active.
     */
    public static boolean isClientHoldInteractionActive() {
        if (!isSimulatedLoaded()) return false;
        initClientReflection();
        Method method = holdIsActiveMethod;
        if (method == null) return false;
        try {
            return Boolean.TRUE.equals(method.invoke(null));
        } catch (Throwable t) {
            if (!clientInvokeErrorLogged) {
                clientInvokeErrorLogged = true;
                Constants.LOG.warn("[Barehanded] Failed to query Simulated client hold state", t);
            }
            return false;
        }
    }

    /**
     * Stops Simulated's client-side hold interaction if it is currently active.
     */
    public static void stopClientHoldInteraction() {
        if (!isSimulatedLoaded()) return;
        initClientReflection();
        Method isActive = holdIsActiveMethod;
        Method stop = holdStopMethod;
        if (isActive == null || stop == null) return;
        try {
            if (Boolean.TRUE.equals(isActive.invoke(null))) {
                stop.invoke(null);
            }
        } catch (Throwable t) {
            if (!clientInvokeErrorLogged) {
                clientInvokeErrorLogged = true;
                Constants.LOG.warn("[Barehanded] Failed to stop Simulated client hold interaction", t);
            }
        }
    }

    /**
     * Returns whether the given player is currently holding a Simulated handle on the server.
     */
    public static boolean isPlayerHoldingHandle(Player player) {
        if (player == null || player.getUUID() == null || !isSimulatedLoaded()) return false;
        initServerReflection();
        Field field = holdingPlayersField;
        if (field == null) return false;
        try {
            Object raw = field.get(null);
            if (raw instanceof Map<?, ?> map) {
                return map.containsKey(player.getUUID());
            }
        } catch (Throwable t) {
            if (!serverAccessErrorLogged) {
                serverAccessErrorLogged = true;
                Constants.LOG.warn("[Barehanded] Failed to read Simulated server holdingPlayers map", t);
            }
        }
        return false;
    }
}
