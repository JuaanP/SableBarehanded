package dev.juaanp.barehanded.network;

import dev.juaanp.barehanded.Constants;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record UpdateServerConfigPacket(String json) implements CustomPacketPayload {
public static final Type<UpdateServerConfigPacket> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "update_server_config"));


public static final StreamCodec<ByteBuf, UpdateServerConfigPacket> CODEC = StreamCodec.composite(
        ByteBufCodecs.stringUtf8(262144), UpdateServerConfigPacket::json,
        UpdateServerConfigPacket::new
);

@Override
public Type<? extends CustomPacketPayload> type() {
    return TYPE;
}

}
