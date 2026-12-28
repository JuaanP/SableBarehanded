package dev.juaanp.barehanded.network;

import dev.juaanp.barehanded.Constants;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record ShoveGrabPacket(float chargeRatio) implements CustomPacketPayload {
public static final Type TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "shove_grab"));

public static final StreamCodec<RegistryFriendlyByteBuf, ShoveGrabPacket> CODEC = StreamCodec.composite(
        ByteBufCodecs.FLOAT,
        ShoveGrabPacket::chargeRatio,
        ShoveGrabPacket::new
);

@Override
public Type<? extends CustomPacketPayload> type() {
    return TYPE;
}

}