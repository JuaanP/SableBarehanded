package dev.juaanp.barehanded.network;

import dev.juaanp.barehanded.Constants;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record ClientPreferencesC2SPacket(boolean enableDisassembly) implements CustomPacketPayload {
    public static final Type<ClientPreferencesC2SPacket> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "client_preferences_c2s"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ClientPreferencesC2SPacket> CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, ClientPreferencesC2SPacket::enableDisassembly,
            ClientPreferencesC2SPacket::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
