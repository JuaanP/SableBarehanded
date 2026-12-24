package dev.juaanp.barehanded.compat;

import dev.juaanp.barehanded.Constants;

public final class RagdollCompatService {


private static volatile IRagdollCompat instance = IRagdollCompat.NOOP;

private RagdollCompatService() {}

public static IRagdollCompat get() {
    return instance;
}

public static void register(IRagdollCompat impl) {
    IRagdollCompat resolved = impl != null ? impl : IRagdollCompat.NOOP;
    instance = resolved;
    Constants.LOG.info("[Barehanded] Ragdoll compat registered: {}", resolved.isLoaded() ? "active" : "noop");
}

}
