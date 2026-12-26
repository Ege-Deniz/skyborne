package dev.skyborne.world;

import dev.skyborne.Skyborne;
import dev.skyborne.entity.DragonEntity;
import dev.skyborne.entity.UnderTheWater;
import dev.skyborne.network.SkyPayload;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.clock.WorldClocks;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * {@code /underwing sky top|wyrm|storm|light|elder}: the things that only happen now and then up there, now. For operators, while
 * trying things out. {@code storm} changes the weather and {@code light} the weather and the time, for everybody.
 */
@EventBusSubscriber(modid = Skyborne.MODID)
public final class SkyMoments {
    private static final long DAY = 24000L;

    private SkyMoments() {}

    @SubscribeEvent
    static void register(RegisterCommandsEvent event) {
        // the game puts this together with the rest of /underwing
        for (String name : dev.skyborne.SkyborneCommands.NAMES) event.getDispatcher().register(Commands.literal(name)
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(Commands.literal("sky")
                        .then(Commands.literal("top").executes(ctx -> top(ctx.getSource())))
                        .then(Commands.literal("wyrm").executes(ctx -> say(ctx.getSource(), UnderTheWater.summon(ctx.getSource().getLevel(), ctx.getSource().getPlayerOrException()), "wyrm")))
                        .then(Commands.literal("storm").executes(ctx -> storm(ctx.getSource())))
                        .then(Commands.literal("light").executes(ctx -> light(ctx.getSource())))
                        .then(Commands.literal("elder").executes(ctx -> elder(ctx.getSource())))));
    }

    private static int say(CommandSourceStack source, boolean worked, String what) {
        if (worked) source.sendSuccess(() -> Component.translatable("command.skyborne.sky." + what), false);
        else source.sendFailure(Component.translatable("command.skyborne.sky." + what + ".no"));
        return worked ? 1 : 0;
    }

    private static int top(CommandSourceStack source) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = source.getPlayerOrException();
        boolean up = p.getVehicle() instanceof DragonEntity d && d.isFlyingNow();
        if (up) PacketDistributor.sendToPlayer(p, new SkyPayload(SkyPayload.QUIET_TOP));
        return say(source, up, "top");
    }

    private static int storm(CommandSourceStack source) {
        ServerLevel level = source.getLevel();
        boolean here = level.dimension() == Level.OVERWORLD;
        if (here) level.getServer().setWeatherParameters(0, 20 * 60 * 10, true, true);
        return say(source, here, "storm");
    }

    /** The next night without a moon. */
    private static int light(CommandSourceStack source) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = source.getPlayerOrException();
        ServerLevel level = source.getLevel();
        boolean here = level.dimension() == Level.OVERWORLD;
        if (here) {
            level.getServer().setWeatherParameters(20 * 60 * 20, 0, false, false);
            if (!CloudNight.is(level, p.position())) {
                long now = level.getOverworldClockTime(), then = Math.floorDiv(now, DAY * 8) * DAY * 8 + DAY * 4 + 16000;
                level.getServer().clockManager().setTotalTicks(level.registryAccess().getOrThrow(WorldClocks.OVERWORLD), then > now ? then : then + DAY * 8);
            }
            PacketDistributor.sendToPlayer(p, new SkyPayload(SkyPayload.CLOUD_LIGHT));
        }
        return say(source, here, "light");
    }

    private static int elder(CommandSourceStack source) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = source.getPlayerOrException();
        ServerLevel level = source.getLevel();
        boolean over = level.dimension() == Level.OVERWORLD && p.getY() > WeatherTop.deck(level, p.position()) && CloudNight.pass(level, p);
        if (over) PacketDistributor.sendToPlayer(p, new SkyPayload(SkyPayload.CLOUD_LIGHT));
        return say(source, over, "elder");
    }
}
