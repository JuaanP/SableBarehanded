package dev.juaanp.barehanded.network;

import dev.juaanp.barehanded.Constants;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record AssemblyStateS2CPacket(int entityId, boolean active, float pullIntensity, float chargeProgress, boolean hasTargetPos, BlockPos targetPos) implements CustomPacketPayload {
public static final Type<AssemblyStateS2CPacket> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "assembly_state_s2c"));


public static final StreamCodec<FriendlyByteBuf, AssemblyStateS2CPacket> CODEC = StreamCodec.of(
        (buf, packet) -> {
            buf.writeInt(packet.entityId);
            buf.writeBoolean(packet.active);
            buf.writeFloat(packet.pullIntensity);
            buf.writeFloat(packet.chargeProgress);
            boolean hasPos = packet.active && packet.hasTargetPos && packet.targetPos != null;
            buf.writeBoolean(hasPos);
            if (hasPos) {
                buf.writeBlockPos(packet.targetPos);
            }
        },
        buf -> {
            int entityId = buf.readInt();
            boolean active = buf.readBoolean();
            float pull = buf.readFloat();
            float charge = buf.readFloat();
            boolean hasPos = buf.readBoolean();
            BlockPos pos = hasPos ? buf.readBlockPos() : BlockPos.ZERO;
            return new AssemblyStateS2CPacket(entityId, active, pull, charge, hasPos, pos);
        }
);

@Override
public Type<? extends CustomPacketPayload> type() {
    return TYPE;
}

}
