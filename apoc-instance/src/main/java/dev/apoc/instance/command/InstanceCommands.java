package dev.apoc.instance.command;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import dev.apoc.instance.ApocInstance;
import dev.apoc.instance.Instance;
import dev.apoc.instance.InstanceKind;
import dev.apoc.instance.InstanceKinds;
import dev.apoc.instance.Instances;
import dev.apoc.instance.Visits;
import dev.apoc.instance.blueprint.Marker;
import dev.apoc.instance.check.Check;
import dev.apoc.instance.line.GreyStop;
import dev.apoc.instance.line.Station;
import dev.apoc.instance.line.Stops;
import dev.apoc.instance.line.TramStops;
import dev.apoc.instance.story.Telling;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.minecraft.Util;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * {@code /apoc_instance}, for operators (permission level 2):
 *
 * <ul>
 *   <li>{@code check <kind>}: looks its data and its building over ({@link Check}), without putting it up.</li>
 *   <li>{@code open <kind>}: puts one up, and says so once it stands. It closes by itself with nobody in it.</li>
 *   <li>{@code list}: those there are, how far each has got and who is in it.</li>
 *   <li>{@code enter <number> [marker]}: goes in, by the gate or to any marker of the building.</li>
 *   <li>{@code step <number> [step]}: which step of its story one has got to, counted from 1; or goes to that one, which
 *   begins. What would have happened on the way there does not.</li>
 *   <li>{@code close <number>}: ends one: everybody out, everything gone.</li>
 *   <li>{@code stop build [name]}: puts a stop of the last tram under whoever says it, a plain one if no name is said; {@code stop now}: has the one nearby
 *   begin its night at once.</li>
 *   <li>{@code prologue}: puts the prologue up for whoever says it and takes them in, or back into theirs. To try it out: no
 *   new player goes there by themselves yet.</li>
 * </ul>
 */
@EventBusSubscriber(modid = ApocInstance.MODID)
public final class InstanceCommands {
    private static final ResourceLocation PROLOGUE = ApocInstance.id("prologue");
    private static final SuggestionProvider<CommandSourceStack> KINDS = (context, builder) -> SharedSuggestionProvider.suggestResource(InstanceKinds.ids(), builder);
    private static final SuggestionProvider<CommandSourceStack> NUMBERS = (context, builder) ->
            SharedSuggestionProvider.suggest(Instances.of(context.getSource().getServer()).all().stream().map(i -> Integer.toString(i.id())), builder);
    private static final SuggestionProvider<CommandSourceStack> MARKERS = (context, builder) -> SharedSuggestionProvider.suggest(
            Instances.of(context.getSource().getServer()).get(IntegerArgumentType.getInteger(context, "number")).flatMap(Instance::blueprint).stream()
                    .flatMap(b -> b.markers().stream()).map(Marker::name), builder);

    private InstanceCommands() {}

    @SubscribeEvent
    static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal(ApocInstance.MODID).requires(source -> source.hasPermission(2))
                .then(Commands.literal("check").then(Commands.argument("kind", ResourceLocationArgument.id()).suggests(KINDS).executes(InstanceCommands::check)))
                .then(Commands.literal("open").then(Commands.argument("kind", ResourceLocationArgument.id()).suggests(KINDS).executes(InstanceCommands::open)))
                .then(Commands.literal("prologue").executes(InstanceCommands::prologue))
                .then(Commands.literal("list").executes(InstanceCommands::list))
                .then(Commands.literal("stop")
                        .then(Commands.literal("build").executes(InstanceCommands::build)
                                .then(Commands.argument("name", StringArgumentType.word()).suggests((context, builder) -> SharedSuggestionProvider.suggest(Stops.NAMES, builder)).executes(InstanceCommands::buildDrawn)))
                        .then(Commands.literal("now").executes(InstanceCommands::now))
                        .then(Commands.literal("next").then(Commands.argument("station", ResourceLocationArgument.id()).suggests((context, builder) -> SharedSuggestionProvider.suggestResource(Station.All.ids(), builder))
                                .executes(InstanceCommands::next))))
                .then(Commands.literal("enter").then(Commands.argument("number", IntegerArgumentType.integer(1)).suggests(NUMBERS)
                        .executes(context -> enter(context, null))
                        .then(Commands.argument("marker", StringArgumentType.word()).suggests(MARKERS).executes(context -> enter(context, StringArgumentType.getString(context, "marker"))))))
                .then(Commands.literal("step").then(Commands.argument("number", IntegerArgumentType.integer(1)).suggests(NUMBERS)
                        .executes(context -> step(context, 0))
                        .then(Commands.argument("step", IntegerArgumentType.integer(1)).executes(context -> step(context, IntegerArgumentType.getInteger(context, "step"))))))
                .then(Commands.literal("close").then(Commands.argument("number", IntegerArgumentType.integer(1)).suggests(NUMBERS).executes(InstanceCommands::close))));
    }

    private static int check(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        MinecraftServer server = source.getServer();
        ResourceLocation id = ResourceLocationArgument.getId(context, "kind");
        InstanceKind kind = InstanceKinds.of(id).orElse(null);
        if (kind == null) return fail(source, "open.unknown", id.toString());
        ServerLevel level = kind.setting().level(server);
        if (level == null) return fail(source, "open.no_dimension", kind.setting().dimension().location().toString());
        source.sendSuccess(() -> Component.translatable("apoc_instance.check.begun", id.toString()), false);
        CompletableFuture.supplyAsync(() -> Check.of(level, kind), Util.backgroundExecutor()).whenCompleteAsync((lines, failed) -> {
            if (failed != null) source.sendFailure(Component.translatable("apoc_instance.check.unfit", failed.toString()));
            else for (Check.Line line : lines) source.sendSystemMessage(line.text());
        }, server);
        return 1;
    }

    /** Which station of the dream the next tram goes to. */
    private static int next(CommandContext<CommandSourceStack> context) {
        ResourceLocation id = ResourceLocationArgument.getId(context, "station");
        if (!Station.All.ids().contains(id)) return fail(context.getSource(), "stop.no_station", id.toString());
        Station.All.next(id);
        context.getSource().sendSuccess(() -> Component.translatable("apoc_instance.stop.next", id.toString()), true);
        return 1;
    }

    private static int open(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        Instances instances = Instances.of(source.getServer());
        long began = System.nanoTime();
        Instances.Opened opened = instances.open(ResourceLocationArgument.getId(context, "kind"), null);
        Instance instance = opened.instance();
        if (instance == null) {
            source.sendFailure(opened.why());
            return 0;
        }
        source.sendSuccess(opened::why, true);
        instances.whenOpen(instance, () -> source.sendSystemMessage(Component.translatable("apoc_instance.open.stands", instance.id(),
                String.format("%.1f", (System.nanoTime() - began) / 1e9))));
        return instance.id();
    }

    private static int prologue(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = source.getPlayerOrException();
        Instances instances = Instances.of(source.getServer());
        Instance instance = instances.of(player, PROLOGUE).orElse(null);
        if (instance != null && Instances.around(player).filter(instance::equals).isPresent()) return fail(source, "prologue.in_it");
        if (instance == null) {
            Instances.Opened opened = instances.open(PROLOGUE, player);
            instance = opened.instance();
            if (instance == null) {
                source.sendFailure(opened.why());
                return 0;
            }
            source.sendSuccess(() -> Component.translatable("apoc_instance.prologue.begun"), false);
        }
        Instance his = instance;
        instances.whenOpen(his, () -> {
            if (!player.hasDisconnected() && player.isAlive()) Visits.enter(player, his, his.kind().map(InstanceKind::gate).orElse(""));
        });
        return his.id();
    }

    /** The ground before whoever says it is made level, and a stop of the last tram put there, along the way they look. */
    private static int build(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        GreyStop.build(player.serverLevel(), player.getBlockPosBelowThatAffectsMyMovement(), player.getDirection());
        // On the platform, not in it.
        player.teleportTo(player.getX(), player.getY() + 1, player.getZ());
        context.getSource().sendSuccess(() -> Component.translatable("apoc_instance.stop.built"), true);
        return 1;
    }

    /** One of those that are drawn, along the way they look. */
    private static int buildDrawn(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        if (Stops.build(player.serverLevel(), player.getBlockPosBelowThatAffectsMyMovement(), player.getDirection(), StringArgumentType.getString(context, "name")).isEmpty()) return fail(context.getSource(), "stop.unknown");
        player.teleportTo(player.getX(), player.getY() + 1, player.getZ());
        context.getSource().sendSuccess(() -> Component.translatable("apoc_instance.stop.built"), true);
        return 1;
    }

    /** The stop that is near begins at once, as it would at a quarter past eleven. */
    private static int now(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        TramStops.Clock clock = TramStops.nearest(source.getLevel(), BlockPos.containing(source.getPosition()), 128).orElse(null);
        if (clock == null) return fail(source, "stop.none");
        if (!clock.begin()) return fail(source, "stop.already");
        source.sendSuccess(() -> Component.translatable("apoc_instance.stop.begun"), true);
        return 1;
    }

    private static int list(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        Instances instances = Instances.of(source.getServer());
        Collection<Instance> all = instances.all();
        if (all.isEmpty()) source.sendSuccess(() -> Component.translatable("apoc_instance.list.none"), false);
        for (Instance instance : all) {
            List<ServerPlayer> inside = instances.inside(instance);
            source.sendSuccess(() -> Component.translatable("apoc_instance.list.line", instance.id(), instance.name(), instance.setting().label(), instance.plot().toString(),
                    instance.phase().label(), inside.isEmpty()
                            ? Component.translatable("apoc_instance.list.empty", instance.emptyTicks() / 1200, instance.emptyTicks() / 20 % 60)
                            : Component.literal(String.join(", ", inside.stream().map(ServerPlayer::getScoreboardName).toList()))), false);
        }
        return all.size();
    }

    private static int enter(CommandContext<CommandSourceStack> context, String marker) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = source.getPlayerOrException();
        int number = IntegerArgumentType.getInteger(context, "number");
        Optional<Instance> instance = Instances.of(source.getServer()).get(number);
        if (instance.isEmpty()) return fail(source, "no_such", number);
        String at = marker != null ? marker : instance.get().kind().map(InstanceKind::gate).orElse("");
        if (!Visits.enter(player, instance.get(), at)) return fail(source, "enter.not", number, at);
        source.sendSuccess(() -> Component.translatable("apoc_instance.enter.in", number, at), true);
        return 1;
    }

    /** @param to the step to go to, from 1 on; 0 to say only which is on */
    private static int step(CommandContext<CommandSourceStack> context, int to) {
        CommandSourceStack source = context.getSource();
        int number = IntegerArgumentType.getInteger(context, "number");
        Instance instance = Instances.of(source.getServer()).get(number).orElse(null);
        if (instance == null) return fail(source, "no_such", number);
        int steps = instance.story().map(story -> story.steps().size()).orElse(0);
        ServerLevel level = instance.setting().level(source.getServer());
        if (steps == 0 || level == null) return fail(source, "step.none", number);
        if (to > steps) return fail(source, "step.few", number, steps);
        if (to > 0) Telling.go(level, instance, to - 1);
        int at = Telling.at(level, instance);
        source.sendSuccess(() -> at < steps ? Component.translatable("apoc_instance.step.on", number, at + 1, steps) : Component.translatable("apoc_instance.step.over", number, steps), to > 0);
        return at + 1;
    }

    private static int close(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        int number = IntegerArgumentType.getInteger(context, "number");
        Instances instances = Instances.of(source.getServer());
        Optional<Instance> instance = instances.get(number);
        if (instance.isEmpty()) return fail(source, "no_such", number);
        if (!instances.close(instance.get())) return fail(source, "close.already", number);
        source.sendSuccess(() -> Component.translatable("apoc_instance.close.begun", number), true);
        return 1;
    }

    private static int fail(CommandSourceStack source, String what, Object... args) {
        source.sendFailure(Component.translatable("apoc_instance." + what, args));
        return 0;
    }
}
