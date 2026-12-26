package dev.skyborne;

import com.mojang.brigadier.arguments.StringArgumentType;
import dev.skyborne.entity.DragonEntity;
import dev.skyborne.entity.DragonSpecies;
import dev.skyborne.world.HavenSite;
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
 * {@code /underwing haven}: build a dragon village around you, with a tamed dragon of every species.
 * {@code /underwing dragon <species> [coat 1-5]}: a tamed, saddled adult of that species, right next to you.
 * {@code /underwing isle}: where the nearest sky isle is. {@code /underwing starfall}: three minutes of falling stars.
 * {@code /underwing elder}: the Elder comes by. {@code /underwing snare|camp|ship}: something the trappers built, in front of you.
 * {@code /underwing goatrun}: a goat run, if there's a gold basket near. {@code /underwing crossing}: the Great Crossing.
 * {@code /underwing hollow}: straight to the Hollow, or straight back.
 * {@code /underwing name}: the nearest dragon says your name. {@code name night}: from the dark. {@code name forget}: so that the next one you cut loose makes it up.
 * {@code /underwing nest [1-3]}: somebody comes to sleep in the nearest empty nest, for the first, second or third time.
 * {@code /underwing hill}: the big one is asleep near you. {@code hill over}: it goes over instead. {@code hill tomorrow}: it's there when you next wake up at home.
 * {@code /underwing names cage|home|all|reset}: the four from the lanterns. The next of them in a camp in front of you, everybody
 * you've cut loose home now, all four home, or all four missing again.
 * {@code /underwing draw [what]}: one of Pip's, of your nearest dragon. {@code /underwing supper}: a dragon rings the bell on you.
 * {@code /underwing whistle}: Oren, if he's near.
 */
@EventBusSubscriber(modid = Skyborne.MODID)
public final class SkyborneCommands {
    /** The mod used to be called Skyborne Dragons, and people have the old one in their fingers and their command blocks. */
    public static final String[] NAMES = {"underwing", "skyborne"};

    @SubscribeEvent
    static void register(RegisterCommandsEvent event) {
        for (String name : NAMES) register(event, name);
    }

    private static void register(RegisterCommandsEvent event, String name) {
        event.getDispatcher().register(Commands.literal(name)
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(Commands.literal("haven").executes(ctx -> {
                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                    return HavenSite.raise(ctx.getSource().getLevel(), player) ? 1 : 0;
                }))
                .then(Commands.literal("isle").executes(ctx -> {
                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                    var c = dev.skyborne.world.Isles.nearest(ctx.getSource().getLevel().getSeed(), player.getX(), player.getZ());
                    if (c == null) {
                        ctx.getSource().sendFailure(Component.translatable("command.skyborne.no_isle"));
                        return 0;
                    }
                    int x = (int) c.main().x(), y = c.main().y() + 40, z = (int) c.main().z();
                    ctx.getSource().sendSuccess(() -> Component.translatable("command.skyborne.isle", c.kind().name().toLowerCase(java.util.Locale.ROOT), x, y - 40, z)
                            .withStyle(st -> st.withUnderlined(true).withClickEvent(new net.minecraft.network.chat.ClickEvent.SuggestCommand("/tp @s " + x + " " + y + " " + z))), false);
                    return 1;
                }))
                .then(Commands.literal("needles").executes(ctx -> seaward(ctx.getSource(), dev.skyborne.world.Skerries.Kind.NEEDLES)))
                .then(Commands.literal("valley").executes(ctx -> seaward(ctx.getSource(), dev.skyborne.world.Skerries.Kind.KETTLE)))
                .then(Commands.literal("starfall").executes(ctx -> {
                    dev.skyborne.world.Starfall.force(ctx.getSource().getLevel(), 20 * 180);
                    ctx.getSource().sendSuccess(() -> Component.translatable("command.skyborne.starfall"), false);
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
                .then(Commands.literal("name").executes(ctx -> done(ctx.getSource(), dev.skyborne.entity.YourName.show(ctx.getSource().getLevel(), ctx.getSource().getPlayerOrException()), "no_name"))
                        .then(Commands.literal("night").executes(ctx -> done(ctx.getSource(), dev.skyborne.entity.YourName.showNight(ctx.getSource().getLevel(), ctx.getSource().getPlayerOrException()), "no_name")))
                        .then(Commands.literal("forget").executes(ctx -> {
                            dev.skyborne.entity.YourName.startOver(ctx.getSource().getPlayerOrException());
                            ctx.getSource().sendSuccess(() -> Component.translatable("command.skyborne.name_forgotten"), false);
                            return 1;
                        })))
                .then(Commands.literal("nest").executes(ctx -> nest(ctx.getSource(), 1))
                        .then(Commands.argument("time", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 3))
                                .executes(ctx -> nest(ctx.getSource(), com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "time")))))
                .then(Commands.literal("hill").executes(ctx -> done(ctx.getSource(), dev.skyborne.world.HillBehindTheHouse.show(ctx.getSource().getLevel(), ctx.getSource().getPlayerOrException()), "no_hill"))
                        .then(Commands.literal("over").executes(ctx -> done(ctx.getSource(), dev.skyborne.world.HillBehindTheHouse.showOver(ctx.getSource().getLevel(), ctx.getSource().getPlayerOrException()), "no_hill")))
                        .then(Commands.literal("tomorrow").executes(ctx -> {
                            dev.skyborne.world.HillBehindTheHouse.expect(ctx.getSource().getPlayerOrException());
                            ctx.getSource().sendSuccess(() -> Component.translatable("command.skyborne.hill_tomorrow"), false);
                            return 1;
                        })))
                .then(Commands.literal("names").then(word("what", () -> java.util.stream.Stream.of("cage", "home", "all", "reset"))
                        .executes(ctx -> tried(ctx.getSource(), "names", dev.skyborne.world.FourNames.tryOut(ctx.getSource().getLevel(), ctx.getSource().getPlayerOrException(), StringArgumentType.getString(ctx, "what"))))))
                .then(Commands.literal("draw").then(word("what", () -> java.util.stream.Stream.concat(java.util.stream.Stream.of("all"), java.util.Arrays.stream(dev.skyborne.haven.Crayons.Scene.values()).map(s -> s.id)))
                        .executes(ctx -> tried(ctx.getSource(), "draw", dev.skyborne.haven.PipDraws.tryOut(ctx.getSource().getLevel(), ctx.getSource().getPlayerOrException(), StringArgumentType.getString(ctx, "what"))))))
                .then(Commands.literal("supper").executes(ctx -> tried(ctx.getSource(), "supper", dev.skyborne.entity.Supper.tryOut(ctx.getSource().getLevel(), ctx.getSource().getPlayerOrException()))))
                .then(Commands.literal("whistle").executes(ctx -> tried(ctx.getSource(), "whistle", dev.skyborne.entity.Whistling.tryOut(ctx.getSource().getLevel(), ctx.getSource().getPlayerOrException()))))
                .then(Commands.literal("dragon")
                        .then(Commands.argument("species", StringArgumentType.word())
                                .suggests((ctx, b) -> SharedSuggestionProvider.suggest(
                                        java.util.Arrays.stream(DragonSpecies.values()).map(s -> s.id), b))
                                .executes(ctx -> summon(ctx.getSource(), StringArgumentType.getString(ctx, "species"), -1, -1, 0))
                                .then(Commands.argument("coat", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, dev.skyborne.entity.Coat.COUNT))
                                        .executes(ctx -> summon(ctx.getSource(), StringArgumentType.getString(ctx, "species"),
                                                com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "coat") - 1, 0, 0))
                                        .then(Commands.argument("marking", com.mojang.brigadier.arguments.IntegerArgumentType.integer(0, MARKINGS))
                                                .executes(ctx -> summon(ctx.getSource(), StringArgumentType.getString(ctx, "species"),
                                                        com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "coat") - 1,
                                                        com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "marking"), 0))
                                                .then(Commands.argument("other", com.mojang.brigadier.arguments.IntegerArgumentType.integer(0, MARKINGS))
                                                        .executes(ctx -> summon(ctx.getSource(), StringArgumentType.getString(ctx, "species"),
                                                                com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "coat") - 1,
                                                                com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "marking"),
                                                                com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "other")))))))));
    }

    /** The nearest one there is, and a way to get there without flying. */
    private static int seaward(CommandSourceStack source, dev.skyborne.world.Skerries.Kind kind) {
        var at = source.getPosition();
        var found = dev.skyborne.world.Seaward.around(source.getLevel(), at.x, at.z, 4000).stream().filter(p -> p.kind() == kind)
                .min(java.util.Comparator.comparingDouble(p -> Math.hypot(p.x() - at.x, p.z() - at.z))).orElse(null);
        String what = kind == dev.skyborne.world.Skerries.Kind.NEEDLES ? "needles" : "valley";
        if (found == null) {
            source.sendFailure(Component.translatable("command.skyborne.no_" + what));
            return 0;
        }
        int x = (int) found.x(), y = found.sea() + 70, z = (int) found.z();
        source.sendSuccess(() -> Component.translatable("command.skyborne." + what, x, z)
                .withStyle(st -> st.withUnderlined(true).withClickEvent(new net.minecraft.network.chat.ClickEvent.SuggestCommand("/tp @s " + x + " " + y + " " + z))), false);
        return 1;
    }

    private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, String> word(String name, java.util.function.Supplier<java.util.stream.Stream<String>> what) {
        return Commands.argument(name, StringArgumentType.word()).suggests((ctx, b) -> SharedSuggestionProvider.suggest(what.get(), b));
    }

    /** If it couldn't, it says what's missing. */
    private static int tried(CommandSourceStack source, String what, boolean worked) {
        if (!worked) source.sendFailure(Component.translatable("command.skyborne.no_" + what));
        return worked ? 1 : 0;
    }

    private static int nest(CommandSourceStack source, int time) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        return done(source, dev.skyborne.entity.SpareNest.show(source.getLevel(), source.getPlayerOrException(), time), "no_nest");
    }

    private static int done(CommandSourceStack source, boolean done, String otherwise) {
        if (!done) source.sendFailure(Component.translatable("command.skyborne." + otherwise));
        return done ? 1 : 0;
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

    /** Every marking there is, in every shade: 1 to 36, the way {@link dev.skyborne.entity.Coat#marked} counts them. */
    private static final int MARKINGS = dev.skyborne.entity.Coat.KINDS * dev.skyborne.entity.Coat.SHADES;

    private static int summon(CommandSourceStack source, String id, int coat, int one, int other) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        DragonSpecies species = null;
        for (DragonSpecies s : DragonSpecies.values()) if (s.id.equalsIgnoreCase(id)) species = s;
        if (species == null) {
            source.sendFailure(Component.translatable("command.skyborne.no_species", id));
            return 0;
        }
        DragonEntity dragon = ModEntities.DRAGON.get().create(source.getLevel(), EntitySpawnReason.COMMAND);
        if (dragon == null) return 0;
        dragon.setSpecies(species);
        var random = source.getLevel().getRandom();
        dragon.setGenes(coat >= 0 ? dev.skyborne.entity.Coat.pack(coat, coat) : dev.skyborne.entity.Coat.wild(random));
        if (one >= 0) dragon.setGenes(dev.skyborne.entity.Coat.marked(dragon.getGenes(), one, other));
        dragon.snapTo(player.getX() + player.getLookAngle().x * 3, player.getY(), player.getZ() + player.getLookAngle().z * 3, player.getYRot() + 180F, 0F);
        dragon.tame(player);
        dragon.setTrust(DragonEntity.TRUST_MAX);
        dragon.setDragonSaddled(true);
        dragon.setPersistenceRequired();
        source.getLevel().addFreshEntity(dragon);
        DragonSpecies finalSpecies = species;
        source.sendSuccess(() -> Component.translatable("command.skyborne.dragon", finalSpecies.displayName()), false);
        return 1;
    }

    private SkyborneCommands() {}
}
