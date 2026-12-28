package dev.juaanp.barehanded.platform.services;

import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import org.joml.Vector3d;
import java.util.UUID;

public interface INetworkHelper {
void sendStartGrabbingAnimation(Player player);
void sendStopGrabbingAnimation(Player player);
void sendRequestGrab(BlockPos pos);
void sendAssembleGrabRequest(BlockPos pos, boolean unsneakOnTreeBreak);
void sendStopGrabbingRequest();
void sendRotateGrab(double deltaX, double deltaY, boolean rotateAroundCenter, float snapAngleDegrees);
void sendGhostStateSync(ServerSubLevel subLevel, UUID grabberId, byte collisionMask);
void sendSyncGrabState(Player player, double mass, UUID subLevelId, Vector3d localPivot, double distance);
void sendPhysicsPlaceRequest(BlockPos pos, net.minecraft.core.Direction face, boolean isMainHand);
void sendUpdateServerConfig(String json);
void broadcastSyncConfig(net.minecraft.server.MinecraftServer server, String json);
default void sendAssemblyStateToServer(boolean active) { sendAssemblyStateToServer(active, 0.0F, 0.0F, false, net.minecraft.core.BlockPos.ZERO); }
    default void sendAssemblyStateToServer(boolean active, float pullIntensity, float chargeProgress) { sendAssemblyStateToServer(active, pullIntensity, chargeProgress, false, net.minecraft.core.BlockPos.ZERO); }
    void sendAssemblyStateToServer(boolean active, float pullIntensity, float chargeProgress, boolean hasTargetPos, net.minecraft.core.BlockPos targetPos);
void broadcastAssemblyStateToTrackers(net.minecraft.server.level.ServerPlayer player, boolean active, float pullIntensity, float chargeProgress, boolean hasTargetPos, net.minecraft.core.BlockPos targetPos);
void sendAdjustDistance(double amount);
void sendAltStateToServer(boolean isAltDown);
void sendDisassembleRequest(boolean isAltDown);
void sendClientPreferences(boolean enableDisassembly);
void sendShoveGrabRequest(float chargeRatio);
}