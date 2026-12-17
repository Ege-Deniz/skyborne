package dev.skyborne.network;

import dev.skyborne.Skyborne;
import dev.skyborne.entity.DragonEntity;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Rider's client to server: "use your species skill". The server checks trust and the cooldown. */
public record SkillPayload() implements CustomPacketPayload {
    public static final SkillPayload INSTANCE = new SkillPayload();
    public static final Type<SkillPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Skyborne.MODID, "skill"));
    public static final StreamCodec<ByteBuf, SkillPayload> CODEC = StreamCodec.unit(INSTANCE);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(SkillPayload msg, IPayloadContext context) {
        var player = context.player();
        if (player.getVehicle() instanceof DragonEntity dragon && dragon.getControllingPassenger() == player
                && dragon.isOwnedBy(player) && player.level() instanceof ServerLevel level) {
            dragon.riderSkill(level, player);
        }
    }
}
