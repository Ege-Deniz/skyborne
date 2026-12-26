package dev.skyborne.network;

import java.util.Set;

import dev.skyborne.Skyborne;
import dev.skyborne.entity.DragonEntity;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * One word about the sky, either way. From the rider's computer: this has just happened to the two of us, for the diary. To it:
 * an operator would like to see something at once ({@code /underwing sky}).
 */
public record SkyPayload(String what) implements CustomPacketPayload {
    public static final String QUIET_TOP = "quiet_top", OVER_WEATHER = "over_weather", CLOUD_LIGHT = "cloud_light";
    private static final Set<String> MOMENTS = Set.of(QUIET_TOP, OVER_WEATHER, CLOUD_LIGHT);

    public static final Type<SkyPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Skyborne.MODID, "sky"));
    public static final StreamCodec<ByteBuf, SkyPayload> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, SkyPayload::what, SkyPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    private static void handle(SkyPayload msg, IPayloadContext context) {
        if (MOMENTS.contains(msg.what()) && context.player().getVehicle() instanceof DragonEntity dragon && dragon.isFlyingNow()) dragon.remember(msg.what());
    }

    @EventBusSubscriber(modid = Skyborne.MODID)
    public static final class Setup {
        @SubscribeEvent
        static void register(RegisterPayloadHandlersEvent event) {
            event.registrar("1").playBidirectional(TYPE, CODEC, SkyPayload::handle);
        }
    }
}
