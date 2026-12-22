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
 * {@code /skyborne dragon <species> [coat 1-5]}: a tamed, saddled adult of that species, right next to you.
 * {@code /skyborne isle}: where the nearest sky isle is. {@code /skyborne starfall}: three minutes of falling stars.
 * {@code /skyborne elder}: the Elder comes by. {@code /skyborne snare|camp|ship}: something the trappers built, in front of you.
 * {@code /skyborne goatrun}: a goat run, if there's a gold basket near. {@code /skyborne crossing}: the Great Crossing.
 * {@code /skyborne hollow}: straight to the Hollow, or straight back.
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
                .then(Commands.literal("isle").executes(ctx -> {
                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                    var c = dev.skyborne.world.Isles.nearest(ctx.getSource().getLevel().getSeed(), player.getX(), player.getZ());
                    if (c == null) {
                        ctx.getSource().sendFailure(Component.literal("No sky isle near here."));
                        return 0;
                    }
                    int x = (int) c.main().x(), y = c.main().y() + 40, z = (int) c.main().z();
                    ctx.getSource().sendSuccess(() -> Component.literal("The nearest sky isle (" + c.kind().name().toLowerCase(java.util.Locale.ROOT) + ") is at " + x + " " + (y - 40) + " " + z)
                            .withStyle(st -> st.withUnderlined(true).withClickEvent(new net.minecraft.network.chat.ClickEvent.SuggestCommand("/tp @s " + x + " " + y + " " + z))), false);
                    return 1;
                }))
                .then(Commands.literal("starfall").executes(ctx -> {
                    dev.skyborne.world.Starfall.force(ctx.getSource().getLevel(), 20 * 180);
                    ctx.getSource().sendSuccess(() -> Component.literal("Look up."), false);
                    return 1;
                }))
                .then(Commands.literal("lanterns").executes(ctx -> {
                    if (dev.skyborne.world.LanternNight.begin(ctx.getSource().getLevel(), ctx.getSource().getPlayerOrException())) return 1;
                    ctx.getSource().sendFailure(Component.translatable("lanterns.skyborne.nobody"));
                    return 0;
                }))
                .then(Commands.literal("elder").executes(ctx ->
                        dev.skyborne.world.ElderSightings.summon(ctx.getSource().getLevel(), ctx.getSource().getPlayerOrException()) ? 1 : 0))
                .then(Commands.literal("crossing").executes(ctx -> dev.skyborne.world.GreatCrossing.summon(ctx.getSource().getLevel(), ctx.getSource().getPlayerOrException()) ? 1 : 0))
                .then(Commands.literal("goatrun").executes(ctx -> {
                    if (dev.skyborne.goatrun.GoatRun.start(ctx.getSource().getLevel(), ctx.getSource().getPlayerOrException())) return 1;
                    ctx.getSource().sendFailure(Component.translatable("run.skyborne.no_basket"));
                    return 0;
                }))
                .then(Commands.literal("snare").executes(ctx -> trappings(ctx.getSource(), "snare")))
                .then(Commands.literal("camp").executes(ctx -> trappings(ctx.getSource(), "camp")))
                .then(Commands.literal("ship").executes(ctx -> trappings(ctx.getSource(), "ship")))
                .then(Commands.literal("hollow").executes(ctx -> {
                    dev.skyborne.world.HollowRealm.travel(ctx.getSource().getPlayerOrException());
                    return 1;
                }))
                .then(Commands.literal("dragon")
                        .then(Commands.argument("species", StringArgumentType.word())
                                .suggests((ctx, b) -> SharedSuggestionProvider.suggest(
                                        java.util.Arrays.stream(DragonSpecies.values()).map(s -> s.id), b))
                                .executes(ctx -> summon(ctx.getSource(), StringArgumentType.getString(ctx, "species"), -1))
                                .then(Commands.argument("coat", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, dev.skyborne.entity.Coat.COUNT))
                                        .executes(ctx -> summon(ctx.getSource(), StringArgumentType.getString(ctx, "species"),
                                                com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "coat") - 1))))));
    }

    /** One of the trappers' works, a little way in front of you; a ship goes up where a ship would be. */
    private static int trappings(CommandSourceStack source, String what) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        net.minecraft.world.phys.Vec3 dir = net.minecraft.world.phys.Vec3.directionFromRotation(0, player.getYRot());
        int far = what.equals("snare") ? 10 : what.equals("camp") ? 22 : 40;
        int x = player.getBlockX() + (int) (dir.x * far), z = player.getBlockZ() + (int) (dir.z * far);
        int y = dev.skyborne.world.TrappingsFeature.ground(source.getLevel(), x, z);
        dev.skyborne.world.TrappingsFeature.build(source.getLevel(), source.getLevel().getRandom(), new net.minecraft.core.BlockPos(x, what.equals("ship") ? y + 46 : y, z), what, null);
        return 1;
    }

    private static int summon(CommandSourceStack source, String id, int coat) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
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
        if (coat >= 0) dragon.setGenes(dev.skyborne.entity.Coat.pack(coat, coat));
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
