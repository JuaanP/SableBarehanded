package dev.juaanp.barehanded.platform.services;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

public interface IPlatformHelper {
    String getPlatformName();
    boolean isModLoaded(String modId);
    boolean isDevelopmentEnvironment();

    default String getEnvironmentName() {
        return isDevelopmentEnvironment() ? "development" : "production";
    }

    boolean fireBlockBreakEvent(ServerPlayer player, ServerLevel level, BlockPos pos);



default boolean canModifyBlock(ServerPlayer player, ServerLevel level, BlockPos pos, boolean isPlace) {
    return true;
}

}