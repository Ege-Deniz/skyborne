package dev.skyborne;

import com.mojang.brigadier.arguments.StringArgumentType;
import dev.skyborne.entity.DragonEntity;
import dev.skyborne.entity.DragonSpecies;
import dev.skyborne.haven.HavenBuilder;
import dev.skyborne.registry.ModEntities;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * {@code /skyborne haven}: build a dragon village around you, with a tamed dragon of every species.
 * {@code /skyborne dragon <species>}: a tamed, saddled adult of that species, right next to you.
 */
@EventBusSubscriber(modid = Skyborne.MODID)
public final class SkyborneCommands {
    @SubscribeEvent
    static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("skyborne")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(Commands.literal("haven").executes(ctx -> {
                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                    HavenBuilder.build(ctx.getSource().getLevel(), player.blockPosition(), player);
                    return 1;
                }))
                .then(Commands.literal("dragon")
                        .then(Commands.argument("species", StringArgumentType.word())
                                .suggests((ctx, b) -> SharedSuggestionProvider.suggest(
                                        java.util.Arrays.stream(DragonSpecies.values()).map(s -> s.id), b))
                                .executes(ctx -> summon(ctx.getSource(), StringArgumentType.getString(ctx, "species"))))));
    }

    private static int summon(CommandSourceStack source, String id) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        DragonSpecies species = null;
        for (DragonSpecies s : DragonSpecies.values()) if (s.id.equalsIgnoreCase(id)) species = s;
        if (species == null) {
            source.sendFailure(Component.literal("No species called " + id));
            return 0;
        }
        DragonEntity dragon = ModEntities.DRAGON.get().create(source.getLevel(), EntitySpawnReason.COMMAND);
        if (dragon == null) return 0;
        dragon.setSpecies(species);
        dragon.snapTo(player.getX() + player.getLookAngle().x * 3, player.getY(), player.getZ() + player.getLookAngle().z * 3, player.getYRot() + 180F, 0F);
        dragon.tame(player);
        dragon.setTrust(DragonEntity.TRUST_MAX);
        dragon.setDragonSaddled(true);
        dragon.setPersistenceRequired();
        source.getLevel().addFreshEntity(dragon);
        DragonSpecies finalSpecies = species;
        source.sendSuccess(() -> Component.literal("A tamed ").append(finalSpecies.displayName()).append(" is yours."), false);
        return 1;
    }

    private SkyborneCommands() {}
}
