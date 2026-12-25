package dev.juaanp.barehanded.compat;

import dev.juaanp.barehanded.Constants;

/**
 * Service locator for the platform-specific {@link IRagdollCompat} implementation.
 * Defaults to {@link IRagdollCompat#NOOP} when no ragdoll integration is registered.
 */
public final class RagdollCompatService {

    private static volatile IRagdollCompat instance = IRagdollCompat.NOOP;

    private RagdollCompatService() {}

    /**
     * Returns the currently registered ragdoll compatibility implementation (never {@code null}).
     */
    public static IRagdollCompat get() {
        return instance;
    }

    /**
     * Registers the active ragdoll compatibility implementation.
     * Passing {@code null} resets the service to {@link IRagdollCompat#NOOP}.
     */
    public static void register(IRagdollCompat impl) {
        IRagdollCompat resolved = impl != null ? impl : IRagdollCompat.NOOP;
        instance = resolved;
        boolean active = false;
        try {
            active = resolved.isLoaded();
        } catch (Throwable t) {
            Constants.LOG.warn("[Barehanded] Ragdoll compat threw while reporting loaded state during registration", t);
        }
        Constants.LOG.info("[Barehanded] Ragdoll compat registered: {}", active ? "active" : "noop");
    }
}
