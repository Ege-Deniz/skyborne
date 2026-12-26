package dev.skyborne.network;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

import dev.skyborne.Skyborne;
import dev.skyborne.entity.Memory;
import dev.skyborne.world.Chart;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Server to client: the sheets of your map that have changed, and, in the last of these ({@code whole}), everything that's written on it. */
public record ChartPayload(List<Sheet> sheets, List<Chart.Place> places, List<Chart.Mark> marks, List<Integer> trail, boolean whole) implements CustomPacketPayload {
    public record Sheet(long at, int version, byte[] points) {
        static final StreamCodec<ByteBuf, Sheet> CODEC = StreamCodec.composite(ByteBufCodecs.LONG, Sheet::at, ByteBufCodecs.VAR_INT, Sheet::version, ByteBufCodecs.byteArray(Chart.SIDE * Chart.SIDE + 64), Sheet::points, Sheet::new);
    }

    private static final StreamCodec<ByteBuf, Chart.Place> PLACE = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Chart.Place::kind, ByteBufCodecs.STRING_UTF8, Chart.Place::name, ByteBufCodecs.INT, Chart.Place::x,
            ByteBufCodecs.INT, Chart.Place::z, ByteBufCodecs.BOOL, Chart.Place::heard, Chart.Place::new);
    private static final StreamCodec<ByteBuf, Chart.Mark> MARK = StreamCodec.composite(ByteBufCodecs.INT, Chart.Mark::x, ByteBufCodecs.INT, Chart.Mark::z, ByteBufCodecs.STRING_UTF8, Chart.Mark::who,
            Memory.STREAM_CODEC, Chart.Mark::what, Chart.Mark::new);

    public static final Type<ChartPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Skyborne.MODID, "chart"));
    public static final StreamCodec<ByteBuf, ChartPayload> CODEC = StreamCodec.composite(Sheet.CODEC.apply(ByteBufCodecs.list()), ChartPayload::sheets, PLACE.apply(ByteBufCodecs.list()), ChartPayload::places,
            MARK.apply(ByteBufCodecs.list()), ChartPayload::marks, ByteBufCodecs.INT.apply(ByteBufCodecs.list()), ChartPayload::trail, ByteBufCodecs.BOOL, ChartPayload::whole, ChartPayload::new);

    public static byte[] pack(byte[] points) {
        Deflater z = new Deflater(Deflater.BEST_SPEED);
        z.setInput(points);
        z.finish();
        byte[] out = new byte[points.length + 64];
        int n = z.deflate(out);
        z.end();
        return java.util.Arrays.copyOf(out, n);
    }

    public static byte[] unpack(byte[] packed) {
        byte[] out = new byte[Chart.SIDE * Chart.SIDE];
        Inflater z = new Inflater();
        z.setInput(packed);
        try {
            z.inflate(out);
        } catch (DataFormatException e) {
            Skyborne.LOGGER.warn("A sheet of the map couldn't be read", e);
        }
        z.end();
        return out;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    /** Client to server: the book is open at the map. These are the sheets I've got. */
    public record Ask(Map<Long, Integer> have) implements CustomPacketPayload {
        public static final Type<Ask> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Skyborne.MODID, "chart_ask"));
        public static final StreamCodec<ByteBuf, Ask> CODEC = StreamCodec.composite(ByteBufCodecs.map(HashMap::new, ByteBufCodecs.LONG, ByteBufCodecs.VAR_INT, 65536), Ask::have, Ask::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }

        static void handle(Ask msg, IPayloadContext context) {
            if (context.player() instanceof ServerPlayer p) Chart.show(p, msg.have());
        }
    }
}
