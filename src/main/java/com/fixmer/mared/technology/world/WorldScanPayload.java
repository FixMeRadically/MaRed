package com.fixmer.mared.technology.world;

import com.fixmer.mared.Mared;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

public record WorldScanPayload(String dimension, int x, int z, int radius, int chunks, byte[] png,
                               List<SavedWorldScanner.Marker> markers) implements CustomPacketPayload {
    static final Type<WorldScanPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Mared.MOD_ID, "world_scan"));
    private static final int PNG_LIMIT = 650_000;
    private static volatile Consumer<WorldScanPayload> viewer = result -> {};
    private static final StreamCodec<FriendlyByteBuf, WorldScanPayload> CODEC = new StreamCodec<>() {
        @Override
        public WorldScanPayload decode(FriendlyByteBuf buffer) {
            String dimension = buffer.readUtf(256);
            int x = buffer.readInt(), z = buffer.readInt();
            int radius = buffer.readVarInt(), chunks = buffer.readVarInt();
            byte[] png = buffer.readByteArray(PNG_LIMIT);
            int count = buffer.readVarInt();
            if (radius < 64 || radius > SavedWorldScanner.MAX_RADIUS || count < 0 || count > 512 || chunks < 0) {
                throw new IllegalArgumentException("Invalid world scan");
            }
            var markers = new ArrayList<SavedWorldScanner.Marker>(count);
            for (int i = 0; i < count; i++) {
                markers.add(new SavedWorldScanner.Marker(buffer.readUtf(256), buffer.readInt(), buffer.readInt(), buffer.readUtf(256)));
            }
            return new WorldScanPayload(dimension, x, z, radius, chunks, png, List.copyOf(markers));
        }

        @Override
        public void encode(FriendlyByteBuf buffer, WorldScanPayload value) {
            buffer.writeUtf(value.dimension(), 256);
            buffer.writeInt(value.x());
            buffer.writeInt(value.z());
            buffer.writeVarInt(value.radius());
            buffer.writeVarInt(value.chunks());
            buffer.writeByteArray(value.png());
            buffer.writeVarInt(value.markers().size());
            for (var marker : value.markers()) {
                buffer.writeUtf(marker.id(), 256);
                buffer.writeInt(marker.x());
                buffer.writeInt(marker.z());
                buffer.writeUtf(marker.status(), 256);
            }
        }
    };

    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("world_scan_1").optional()
            .playToClient(TYPE, CODEC, (result, context) -> viewer.accept(result));
    }

    public static void setViewer(Consumer<WorldScanPayload> viewer) {
        WorldScanPayload.viewer = viewer;
    }

    public static ResourceLocation channelId() {
        return TYPE.id();
    }

    @Override
    public Type<WorldScanPayload> type() {
        return TYPE;
    }
}
