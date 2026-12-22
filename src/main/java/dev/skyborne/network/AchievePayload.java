package dev.skyborne.network;

import dev.skyborne.Skyborne;
import dev.skyborne.entity.DragonEntity;
import dev.skyborne.progress.Achievements;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Rider's client to server: "that just happened" (broke through the clouds, breached the sea...). */
public record AchievePayload(String id) implements CustomPacketPayload {
    public static final Type<AchievePayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Skyborne.MODID, "achieve"));
    public static final StreamCodec<ByteBuf, AchievePayload> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, AchievePayload::id, AchievePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(AchievePayload msg, IPayloadContext context) {
        var player = context.player();
        if (Achievements.FROM_CLIENT.contains(msg.id()) && player.getVehicle() instanceof DragonEntity dragon) {
            Achievements.grant(player, msg.id());
            dragon.remember(msg.id());
        }
    }
}
