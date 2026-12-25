package dev.juaanp.barehanded.network;

import dev.juaanp.barehanded.Constants;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Client-to-server payload carrying a serialized {@code ServerConfig} JSON update.
 *
 * @param json the serialized server configuration JSON string
 */
public record UpdateServerConfigPacket(String json) implements CustomPacketPayload {
    /**
     * Maximum permitted length (in characters) for a serialized server config payload.
     */
    public static final int MAX_JSON_LENGTH = 262144;

    /**
     * Registered payload type identifier for {@link UpdateServerConfigPacket}.
     */
    public static final Type<UpdateServerConfigPacket> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "update_server_config"));

    /**
     * Network stream codec enforcing {@link #MAX_JSON_LENGTH}.
     */
    public static final StreamCodec<ByteBuf, UpdateServerConfigPacket> CODEC = StreamCodec.composite(
        ByteBufCodecs.stringUtf8(MAX_JSON_LENGTH), UpdateServerConfigPacket::json,
        UpdateServerConfigPacket::new
    );

    /**
     * {@inheritDoc}
     */
    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
