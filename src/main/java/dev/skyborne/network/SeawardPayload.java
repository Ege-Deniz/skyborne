package dev.skyborne.network;

import java.util.List;

import dev.skyborne.Skyborne;
import dev.skyborne.world.Skerries;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Server to client: everything that stands in the sea round here. The other side can work out the shape of it by itself. */
public record SeawardPayload(List<One> near) implements CustomPacketPayload {
    public record One(boolean valley, long seed, double x, double z, int look, int sea) {
        static final StreamCodec<ByteBuf, One> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, One::valley, ByteBufCodecs.LONG, One::seed, ByteBufCodecs.DOUBLE, One::x,
                ByteBufCodecs.DOUBLE, One::z, ByteBufCodecs.VAR_INT, One::look, ByteBufCodecs.VAR_INT, One::sea, One::new);

        public static One of(Skerries.Place p) {
            return new One(p.kind() == Skerries.Kind.KETTLE, p.seed(), p.x(), p.z(), p.look().ordinal(), p.sea());
        }

        public Skerries.Place place() {
            Skerries.Look[] looks = Skerries.Look.values();
            return Skerries.place(new Skerries.Spot(this.valley ? Skerries.Kind.KETTLE : Skerries.Kind.NEEDLES, this.seed, this.x, this.z), looks[Math.floorMod(this.look, looks.length)], this.sea);
        }
    }

    public static final Type<SeawardPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Skyborne.MODID, "seaward"));
    public static final StreamCodec<ByteBuf, SeawardPayload> CODEC = StreamCodec.composite(One.CODEC.apply(ByteBufCodecs.list(64)), SeawardPayload::near, SeawardPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
