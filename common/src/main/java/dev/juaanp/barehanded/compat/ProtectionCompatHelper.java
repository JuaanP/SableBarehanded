package dev.juaanp.barehanded.compat;

import dev.juaanp.barehanded.Constants;
import dev.juaanp.barehanded.config.ServerConfig;
import dev.juaanp.barehanded.platform.Services;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;

import java.lang.reflect.Method;

public final class ProtectionCompatHelper {
private static boolean ftbChecked = false;
private static Method ftbApiMethod;
private static Method ftbGetManagerMethod;
private static Method ftbPreventInteractionMethod;



private static boolean flanChecked = false;
private static Method flanCanInteractMethod;
private static Object flanBreakPerm;
private static Object flanPlacePerm;

private static boolean cadmusChecked = false;
private static Object cadmusClaimApi;
private static Method cadmusCanBreakMethod;
private static Method cadmusCanPlaceMethod;

private ProtectionCompatHelper() {}

public static boolean canModifyBlock(ServerPlayer player, ServerLevel level, BlockPos pos, boolean isPlace) {
    if (player == null || level == null || pos == null) return false;
    if (!ServerConfig.INSTANCE.enableLandClaimProtection) return true;
    if (player.hasPermissions(2) && player.isCreative()) return true;

    if (!level.getWorldBorder().isWithinBounds(pos)) {
        return false;
    }
    if (level.getServer() != null && level.getServer().isUnderSpawnProtection(level, pos, player)) {
        return false;
    }
    if (!level.mayInteract(player, pos)) {
        return false;
    }

    if (!checkFtbChunks(player, level, pos)) {
        return false;
    }
    if (!checkFlan(player, level, pos, isPlace)) {
        return false;
    }
    if (!checkCadmus(player, level, pos, isPlace)) {
        return false;
    }

    return Services.PLATFORM.canModifyBlock(player, level, pos, isPlace);
}

private static boolean checkFtbChunks(ServerPlayer player, ServerLevel level, BlockPos pos) {
    if (!Services.PLATFORM.isModLoaded("ftbchunks")) return true;
    try {
        if (!ftbChecked) {
            ftbChecked = true;
            Class<?> apiClass = Class.forName("dev.ftb.mods.ftbchunks.api.FTBChunksAPI");
            ftbApiMethod = apiClass.getMethod("api");
            Object api = ftbApiMethod.invoke(null);
            if (api != null) {
                ftbGetManagerMethod = api.getClass().getMethod("getManager");
                Object manager = ftbGetManagerMethod.invoke(api);
                if (manager != null) {
                    for (Method m : manager.getClass().getMethods()) {
                        if (m.getName().equals("shouldPreventInteraction") && m.getParameterCount() == 4) {
                            ftbPreventInteractionMethod = m;
                            break;
                        }
                    }
                }
            }
        }
        if (ftbApiMethod != null && ftbGetManagerMethod != null && ftbPreventInteractionMethod != null) {
            Object api = ftbApiMethod.invoke(null);
            if (api == null) return true;
            Object manager = ftbGetManagerMethod.invoke(api);
            if (manager == null) return true;
            Class<?>[] params = ftbPreventInteractionMethod.getParameterTypes();
            Object protectionArg = null;
            if (params[3].isEnum()) {
                Object[] constants = params[3].getEnumConstants();
                if (constants != null && constants.length > 0) {
                    for (Object c : constants) {
                        if (c.toString().equalsIgnoreCase("EDIT_BLOCK")) {
                            protectionArg = c;
                            break;
                        }
                    }
                    if (protectionArg == null) protectionArg = constants[0];
                }
            }
            if (protectionArg != null) {
                Object prevented = ftbPreventInteractionMethod.invoke(manager, player, InteractionHand.MAIN_HAND, pos, protectionArg);
                if (prevented instanceof Boolean b && b) {
                    return false;
                }
            }
        }
    } catch (Throwable t) {
        Constants.LOG.debug("[Barehanded] FTB Chunks protection check skipped: {}", t.getMessage());
    }
    return true;
}

private static boolean checkFlan(ServerPlayer player, ServerLevel level, BlockPos pos, boolean isPlace) {
    if (!Services.PLATFORM.isModLoaded("flan")) return true;
    try {
        if (!flanChecked) {
            flanChecked = true;
            Class<?> handlerClass = Class.forName("io.github.flemmli97.flan.api.ClaimHandler");
            Class<?> permClass = Class.forName("io.github.flemmli97.flan.api.permission.BuiltinPermission");
            flanBreakPerm = permClass.getField("BREAK").get(null);
            flanPlacePerm = permClass.getField("PLACE").get(null);
            for (Method m : handlerClass.getMethods()) {
                if (m.getName().equals("canInteract") && m.getParameterCount() == 3) {
                    flanCanInteractMethod = m;
                    break;
                }
            }
        }
        if (flanCanInteractMethod != null) {
            Object perm = isPlace ? flanPlacePerm : flanBreakPerm;
            if (perm != null) {
                Object res = flanCanInteractMethod.invoke(null, player, pos, perm);
                if (res instanceof Boolean b && !b) {
                    return false;
                }
            }
        }
    } catch (Throwable t) {
        Constants.LOG.debug("[Barehanded] Flan protection check skipped: {}", t.getMessage());
    }
    return true;
}

private static boolean checkCadmus(ServerPlayer player, ServerLevel level, BlockPos pos, boolean isPlace) {
    if (!Services.PLATFORM.isModLoaded("cadmus")) return true;
    try {
        if (!cadmusChecked) {
            cadmusChecked = true;
            Class<?> apiClass = Class.forName("earth.terrarium.cadmus.api.protections.ProtectionApi");
            cadmusClaimApi = apiClass.getField("API").get(null);
            if (cadmusClaimApi != null) {
                for (Method m : cadmusClaimApi.getClass().getMethods()) {
                    if (m.getName().equals("canBreakBlock") && m.getParameterCount() == 3) {
                        cadmusCanBreakMethod = m;
                    } else if (m.getName().equals("canPlaceBlock") && m.getParameterCount() == 3) {
                        cadmusCanPlaceMethod = m;
                    }
                }
            }
        }
        if (cadmusClaimApi != null) {
            Method m = isPlace ? cadmusCanPlaceMethod : cadmusCanBreakMethod;
            if (m != null) {
                Object res = m.invoke(cadmusClaimApi, player, level, pos);
                if (res instanceof Boolean b && !b) {
                    return false;
                }
            }
        }
    } catch (Throwable t) {
        Constants.LOG.debug("[Barehanded] Cadmus protection check skipped: {}", t.getMessage());
    }
    return true;
}

}