package dev.juaanp.barehanded.platform;

import dev.juaanp.barehanded.network.*;
import dev.juaanp.barehanded.platform.services.INetworkHelper;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.UUID;

public class NeoForgeNetworkHelper implements INetworkHelper {
@Override
public void sendStartGrabbingAnimation(Player player) {
PacketDistributor.sendToPlayersTrackingEntityAndSelf(player, new StartGrabbingAnimationPacket(player.getId()));
}

@Override
public void sendStopGrabbingAnimation(Player player) {
    PacketDistributor.sendToPlayersTrackingEntityAndSelf(player, new StopGrabbingAnimationPacket(player.getId()));
}

@Override
public void sendRequestGrab(BlockPos pos) {
    PacketDistributor.sendToServer(new RequestGrabPacket(pos));
}

@Override
public void sendAssembleGrabRequest(BlockPos pos, boolean unsneakOnTreeBreak) {
    PacketDistributor.sendToServer(new AssembleGrabPacket(pos, unsneakOnTreeBreak));
}

@Override
public void sendStopGrabbingRequest() {
    PacketDistributor.sendToServer(new StopGrabbingPacket());
}

@Override
public void sendRotateGrab(double deltaX, double deltaY, boolean rotateAroundCenter, float snapAngleDegrees) {
    PacketDistributor.sendToServer(new RotateGrabPacket(deltaX, deltaY, rotateAroundCenter, snapAngleDegrees));
}

@Override
public void sendGhostStateSync(ServerSubLevel subLevel, UUID grabberId, byte collisionMask) {
    PacketDistributor.sendToPlayersInDimension(subLevel.getLevel(), new SyncGhostStatePacket(subLevel.getUniqueId(), grabberId, collisionMask));
}

@Override
public void sendSyncGrabState(Player player, double mass, java.util.UUID subLevelId, org.joml.Vector3d localPivot, double distance) {
    if (player instanceof net.minecraft.server.level.ServerPlayer serverPlayer) {
        PacketDistributor.sendToPlayer(serverPlayer, new SyncGrabStatePacket(player.getId(), mass, subLevelId, localPivot, distance));
    }
}

@Override
public void sendDisassembleRequest(boolean isAltDown) {
    PacketDistributor.sendToServer(new DisassembleRequestPacket(isAltDown));
}

@Override
public void sendAltStateToServer(boolean isAltDown) {
    PacketDistributor.sendToServer(new AltStateC2SPacket(isAltDown));
}

@Override
public void sendPhysicsPlaceRequest(BlockPos pos, net.minecraft.core.Direction face, boolean isMainHand) {
    PacketDistributor.sendToServer(new PhysicsPlaceRequestPacket(pos, face, isMainHand));
}

@Override
public void sendUpdateServerConfig(String json) {
    PacketDistributor.sendToServer(new UpdateServerConfigPacket(json));
}

@Override
public void broadcastSyncConfig(net.minecraft.server.MinecraftServer server, String json) {
    PacketDistributor.sendToAllPlayers(new SyncConfigPacket(json));
}

@Override
public void sendAssemblyStateToServer(boolean active, float pullIntensity, float chargeProgress, boolean hasTargetPos, net.minecraft.core.BlockPos targetPos) {
    PacketDistributor.sendToServer(new AssemblyStateC2SPacket(active, pullIntensity, chargeProgress, hasTargetPos, targetPos));
}

@Override
public void broadcastAssemblyStateToTrackers(net.minecraft.server.level.ServerPlayer player, boolean active, float pullIntensity, float chargeProgress, boolean hasTargetPos, net.minecraft.core.BlockPos targetPos) {
    PacketDistributor.sendToPlayersTrackingEntity(player, new AssemblyStateS2CPacket(player.getId(), active, pullIntensity, chargeProgress, hasTargetPos, targetPos));
}

@Override
public void sendAdjustDistance(double amount) {
    PacketDistributor.sendToServer(new AdjustDistancePacket(amount));
}

@Override
public void sendClientPreferences(boolean enableDisassembly) {
    PacketDistributor.sendToServer(new ClientPreferencesC2SPacket(enableDisassembly));
}

@Override
public void sendShoveGrabRequest(float chargeRatio) {
PacketDistributor.sendToServer(new ShoveGrabPacket(chargeRatio));
}

}