package dev.apoc.ark.command;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.boat.Boats;
import dev.apoc.ark.boat.CabinBoat;
import dev.apoc.ark.cabin.CabinState;
import dev.apoc.ark.cabin.CabinTier;
import dev.apoc.ark.cabin.Cabins;
import dev.apoc.ark.camp.Camps;
import dev.apoc.ark.landing.LandingArea;
import dev.apoc.ark.landing.LandingPregen;
import dev.apoc.ark.landing.PodLaunches;
import dev.apoc.ark.moving.MovingJobs;
import dev.apoc.ark.moving.MovingKinds;
import dev.apoc.ark.moving.MovingState;
import dev.apoc.ark.protect.ArkBuilders;
import dev.apoc.ark.raid.ArkRaids;
import dev.apoc.ark.ship.ArkHull;
import dev.apoc.ark.ship.ArkPoint;
import dev.apoc.ark.ship.ArkQueryImpl;
import dev.apoc.ark.ship.ArkState;
import dev.apoc.ark.ship.ArkTravel;
import dev.apoc.ark.ship.HullModule;
import dev.apoc.ark.ship.HullModules;
import dev.apoc.ark.voyage.ArkVoyage;
import dev.apoc.ark.voyage.Votes;
import dev.apoc.ark.voyage.VoyagePlan;
import dev.apoc.ark.voyage.Voyages;
import dev.apoc.lib.attach.TravelPermit;
import dev.apoc.lib.service.ArkQuery;
import dev.apoc.map.Silhouette;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.stream.Collectors;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.DimensionArgument;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.GameProfileArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.commands.arguments.coordinates.ColumnPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ColumnPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * {@code /apoc_ark}: {@code vote} is everyone's, the rest for operators (permission level 2).
 *
 * <ul>
 *   <li>{@code vote yes|no [vote]}: for or against the voyage proposed at the chart table ({@link Votes}). The buttons
 *   in chat run it with the vote's number, so a button from a vote that is over counts for no other; without one it is
 *   the vote running.</li>
 *   <li>{@code fuel}: what the ark's tank holds; {@code fuel set <amount>} fills or empties it.</li>
 *   <li>{@code raid}: where the air raids stand ({@link ArkRaids}): the pressure, how fast it builds here, the warning or
 *   raid under way. {@code raid warn} fills the pressure and gives the shortest warning; {@code raid start} brings a raid
 *   at once; {@code raid stop} ends a warning or raid (raiders fly off) and empties the pressure; {@code raid pressure
 *   <minutes>} sets it.</li>
 *   <li>{@code module}: the condition of each of the ark's modules ({@link HullModules}); {@code module set <module>
 *   <condition>} sets one, {@code module damage <module> <amount>} takes that much off it (for trying out what an air
 *   raid would do).</li>
 *   <li>{@code permit <targets> <dimension> [seconds]}: grants a travel permit, as a landing pod would. The way for an
 *   operator to cross the gate on purpose, then {@code /execute in <dimension> run tp ...}.</li>
 *   <li>{@code enter [players]}: takes players aboard, to the arrivals hall (as the beacon does).</li>
 *   <li>{@code pod camp [players]}: sends them down to the camp, as the pod screen does; they must be aboard.</li>
 *   <li>{@code pod standard <x> <z> [players]}: launches their standard pods for that point, as the pod screen does (it
 *   uses up a drop pod).</li>
 *   <li>{@code landing}: where the landing area is and how far its preparation (generating and surveying it) has
 *   got.</li>
 *   <li>{@code landing prepare}: prepares the landing area again from the start, ready or not.</li>
 *   <li>{@code camp place}: puts a camp under the ark again, over what is there.</li>
 *   <li>{@code stall place}: moves the stall ({@link MovingKinds#STALL}) into the landing area now, as when the ark moves: the old
 *   one goes, wherever it is, and a new one comes. {@code stall remove} takes it away, and none comes in this landing
 *   area by itself; {@code stall where} says where it stands.</li>
 *   <li>{@code sniper_nest place}: moves the high-ground sniper nest ({@link MovingKinds#SNIPER_NEST}) into the landing area now;
 *   {@code sniper_nest remove} takes it away; {@code sniper_nest where} says where it stands.</li>
 *   <li>{@code voyage to <x> <z>}: sails the ark there ({@link Voyages}): it sets off after the countdown. The captain's
 *   order: no vote, no wait after mooring, no fuel burnt.</li>
 *   <li>{@code voyage status}: where it is bound, how far it has got, and how far the landing area there has been
 *   prepared.</li>
 *   <li>{@code voyage cancel}: calls the voyage off, while it has not set off yet.</li>
 *   <li>{@code boat place}: puts a boat ({@link CabinBoat}) on the nearest water the way one looks, its bow away from them;
 *   {@code boat wreck} puts a derelict there. {@code boat hull} sets the nearest one's hull, {@code boat remove} takes her away.</li>
 *   <li>{@code hull place}: places the hull template again, over what is there, and rereads its points.</li>
 *   <li>{@code hull silhouette}: takes the hull's silhouette again, after building on it (it is also taken when the hull
 *   is placed and every time the server starts).</li>
 *   <li>{@code builder add|remove <players>}: who may build on the ark's hull; works for players who are offline.</li>
 *   <li>{@code builder list}</li>
 *   <li>{@code cabin <player>}: the player's cabin: its plot, tier and guests.</li>
 *   <li>{@code cabin <player> tier <tier>}: grows it to that tier for free (gives one first if they have none); it never
 *   shrinks.</li>
 * </ul>
 */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class ArkCommands {
    static final int DEFAULT_PERMIT_SECONDS = 60;

    private ArkCommands() {}

    @SubscribeEvent
    static void register(RegisterCommandsEvent event) {
        register(event.getDispatcher());
    }

    static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        // Each branch for operators says so itself: the vote is everyone's.
        dispatcher.register(Commands.literal(ApocArk.MODID)
                .then(Commands.literal("vote")
                        .then(Commands.literal("yes")
                                .executes(c -> vote(c.getSource(), true, OptionalInt.empty()))
                                .then(Commands.argument("vote", IntegerArgumentType.integer(1))
                                        .executes(c -> vote(c.getSource(), true, OptionalInt.of(IntegerArgumentType.getInteger(c, "vote"))))))
                        .then(Commands.literal("no")
                                .executes(c -> vote(c.getSource(), false, OptionalInt.empty()))
                                .then(Commands.argument("vote", IntegerArgumentType.integer(1))
                                        .executes(c -> vote(c.getSource(), false, OptionalInt.of(IntegerArgumentType.getInteger(c, "vote")))))))
                .then(Commands.literal("fuel").requires(ArkCommands::op)
                        .executes(c -> fuel(c.getSource()))
                        .then(Commands.literal("set")
                                .then(Commands.argument("amount", IntegerArgumentType.integer(0))
                                        .executes(c -> setFuel(c.getSource(), IntegerArgumentType.getInteger(c, "amount"))))))
                .then(Commands.literal("module").requires(ArkCommands::op)
                        .executes(c -> modules(c.getSource()))
                        .then(Commands.literal("set")
                                .then(Commands.argument("module", StringArgumentType.word()).suggests(ArkCommands::suggestModules)
                                        .then(Commands.argument("condition", IntegerArgumentType.integer(0, HullModules.FULL))
                                                .executes(c -> setModule(c.getSource(), StringArgumentType.getString(c, "module"),
                                                        IntegerArgumentType.getInteger(c, "condition"), false)))))
                        .then(Commands.literal("damage")
                                .then(Commands.argument("module", StringArgumentType.word()).suggests(ArkCommands::suggestModules)
                                        .then(Commands.argument("amount", IntegerArgumentType.integer(0, HullModules.FULL))
                                                .executes(c -> setModule(c.getSource(), StringArgumentType.getString(c, "module"),
                                                        IntegerArgumentType.getInteger(c, "amount"), true))))))
                .then(Commands.literal("raid").requires(ArkCommands::op)
                        .executes(c -> raid(c.getSource()))
                        .then(Commands.literal("warn").executes(c -> raidWarn(c.getSource())))
                        .then(Commands.literal("start").executes(c -> raidStart(c.getSource())))
                        .then(Commands.literal("stop").executes(c -> raidStop(c.getSource())))
                        .then(Commands.literal("pressure")
                                .then(Commands.argument("minutes", IntegerArgumentType.integer(0))
                                        .executes(c -> raidPressure(c.getSource(), IntegerArgumentType.getInteger(c, "minutes"))))))
                .then(Commands.literal("permit").requires(ArkCommands::op)
                        .then(Commands.argument("targets", EntityArgument.entities())
                                .then(Commands.argument("dimension", DimensionArgument.dimension())
                                        .executes(c -> permit(c.getSource(), EntityArgument.getEntities(c, "targets"),
                                                DimensionArgument.getDimension(c, "dimension"), DEFAULT_PERMIT_SECONDS))
                                        .then(Commands.argument("seconds", IntegerArgumentType.integer(1, 3600))
                                                .executes(c -> permit(c.getSource(), EntityArgument.getEntities(c, "targets"),
                                                        DimensionArgument.getDimension(c, "dimension"),
                                                        IntegerArgumentType.getInteger(c, "seconds")))))))
                .then(Commands.literal("enter").requires(ArkCommands::op)
                        .executes(c -> enter(c.getSource(), List.of(c.getSource().getPlayerOrException())))
                        .then(Commands.argument("targets", EntityArgument.players())
                                .executes(c -> enter(c.getSource(), EntityArgument.getPlayers(c, "targets")))))
                .then(Commands.literal("pod").requires(ArkCommands::op)
                        .then(Commands.literal("camp")
                                .executes(c -> launch(c.getSource(), List.of(c.getSource().getPlayerOrException())))
                                .then(Commands.argument("targets", EntityArgument.players())
                                        .executes(c -> launch(c.getSource(), EntityArgument.getPlayers(c, "targets")))))
                        .then(Commands.literal("standard")
                                .then(Commands.argument("site", ColumnPosArgument.columnPos())
                                        .executes(c -> launchStandard(c.getSource(), List.of(c.getSource().getPlayerOrException()), ColumnPosArgument.getColumnPos(c, "site")))
                                        .then(Commands.argument("targets", EntityArgument.players())
                                                .executes(c -> launchStandard(c.getSource(), EntityArgument.getPlayers(c, "targets"), ColumnPosArgument.getColumnPos(c, "site")))))))
                .then(Commands.literal("landing").requires(ArkCommands::op)
                        .executes(c -> landing(c.getSource()))
                        .then(Commands.literal("prepare")
                                .executes(c -> prepareLanding(c.getSource()))))
                .then(Commands.literal("camp").requires(ArkCommands::op)
                        .then(Commands.literal("place")
                                .executes(c -> placeCamp(c.getSource()))))
                .then(moving(Commands.literal("stall"), c -> MovingKinds.STALL))
                .then(moving(Commands.literal("sniper_nest"), c -> MovingKinds.SNIPER_NEST))
                .then(Commands.literal("moving").requires(ArkCommands::op)
                        .executes(c -> listMoving(c.getSource()))
                        .then(moving(Commands.argument("kind", ResourceLocationArgument.id())
                                        .suggests((c, builder) -> SharedSuggestionProvider.suggestResource(
                                                MovingKinds.all(c.getSource().getServer()).stream().map(MovingKinds.Named::id), builder)),
                                c -> ResourceLocationArgument.getId(c, "kind"))))
                .then(Commands.literal("voyage").requires(ArkCommands::op)
                        .then(Commands.literal("to")
                                .then(Commands.argument("destination", ColumnPosArgument.columnPos())
                                        .executes(c -> voyageTo(c.getSource(), ColumnPosArgument.getColumnPos(c, "destination")))))
                        .then(Commands.literal("status")
                                .executes(c -> voyageStatus(c.getSource())))
                        .then(Commands.literal("cancel")
                                .executes(c -> voyageCancel(c.getSource()))))
                .then(Commands.literal("boat").requires(ArkCommands::op)
                        .then(Commands.literal("place").executes(c -> placeBoat(c.getSource(), false)))
                        .then(Commands.literal("wreck").executes(c -> placeBoat(c.getSource(), true)))
                        .then(Commands.literal("hull")
                                .then(Commands.argument("percent", IntegerArgumentType.integer(0, 100))
                                        .executes(c -> boatHull(c.getSource(), IntegerArgumentType.getInteger(c, "percent")))))
                        .then(Commands.literal("remove").executes(c -> removeBoat(c.getSource()))))
                .then(Commands.literal("hull").requires(ArkCommands::op)
                        .then(Commands.literal("place")
                                .executes(c -> placeHull(c.getSource())))
                        .then(Commands.literal("silhouette")
                                .executes(c -> sampleSilhouette(c.getSource()))))
                .then(Commands.literal("builder").requires(ArkCommands::op)
                        .then(Commands.literal("add")
                                .then(Commands.argument("players", GameProfileArgument.gameProfile())
                                        .executes(c -> addBuilders(c.getSource(), GameProfileArgument.getGameProfiles(c, "players")))))
                        .then(Commands.literal("remove")
                                .then(Commands.argument("players", GameProfileArgument.gameProfile())
                                        .executes(c -> removeBuilders(c.getSource(), GameProfileArgument.getGameProfiles(c, "players")))))
                        .then(Commands.literal("list")
                                .executes(c -> listBuilders(c.getSource()))))
                .then(Commands.literal("cabin").requires(ArkCommands::op)
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(c -> cabin(c.getSource(), EntityArgument.getPlayer(c, "player")))
                                .then(Commands.literal("tier")
                                        .then(Commands.argument("tier", IntegerArgumentType.integer(1, CabinTier.TOP.number()))
                                                .executes(c -> cabinTier(c.getSource(), EntityArgument.getPlayer(c, "player"),
                                                        IntegerArgumentType.getInteger(c, "tier"))))))));
    }

    private static int cabin(CommandSourceStack source, ServerPlayer player) {
        Optional<CabinState.Cabin> found = CabinState.get(source.getServer()).of(player.getUUID());
        if (found.isEmpty()) {
            source.sendFailure(Component.translatable("apoc_ark.command.cabin.none", player.getDisplayName()));
            return 0;
        }
        CabinState.Cabin cabin = found.get();
        BlockPos at = cabin.plot().centre();
        String guests = cabin.guests().values().stream().sorted().collect(Collectors.joining(", "));
        source.sendSuccess(() -> Component.translatable("apoc_ark.command.cabin", player.getDisplayName(), cabin.plot().index(),
                at.getX() + " " + at.getY() + " " + at.getZ(), cabin.tier().number(), cabin.guests().size(), guests), false);
        return cabin.tier().number();
    }

    private static int cabinTier(CommandSourceStack source, ServerPlayer player, int tier) {
        if (!Cabins.grow(player, CabinTier.of(tier).orElseThrow())) {
            source.sendFailure(Component.translatable("apoc_ark.command.cabin.shrink"));
            return 0;
        }
        source.sendSuccess(() -> Component.translatable("apoc_ark.command.cabin.tier", player.getDisplayName(), tier), true);
        return tier;
    }

    private static boolean op(CommandSourceStack source) {
        return source.hasPermission(Commands.LEVEL_GAMEMASTERS);
    }

    private static int vote(CommandSourceStack source, boolean yes, OptionalInt number) throws CommandSyntaxException {
        Votes.Ballot ballot = Votes.vote(source.getPlayerOrException(), yes, number);
        if (!ballot.cast()) {
            source.sendFailure(ballot.reply());
            return 0;
        }
        source.sendSuccess(ballot::reply, false);
        return 1;
    }

    private static int fuel(CommandSourceStack source) {
        int fuel = ArkVoyage.get(source.getServer()).fuel();
        source.sendSuccess(() -> Component.translatable("apoc_ark.command.fuel", fuel, ArkConfig.chart().fuelPerRegion()), false);
        return fuel;
    }

    private static int setFuel(CommandSourceStack source, int amount) {
        ArkVoyage.get(source.getServer()).setFuel(amount);
        source.sendSuccess(() -> Component.translatable("apoc_ark.command.fuel.set", amount), true);
        return amount;
    }

    private static CompletableFuture<Suggestions> suggestModules(CommandContext<CommandSourceStack> context, SuggestionsBuilder builder) {
        return SharedSuggestionProvider.suggest(Arrays.stream(HullModule.values()).map(HullModule::serializedName), builder);
    }

    private static int modules(CommandSourceStack source) {
        HullModules modules = HullModules.get(source.getServer());
        for (HullModule m : HullModule.values()) {
            source.sendSuccess(() -> Component.translatable("apoc_ark.command.module", m.displayName(), modules.condition(m), modules.state(m).describe()),
                    false);
        }
        return HullModule.values().length;
    }

    /** Sets a module's condition, or ({@code damage}) takes {@code value} off it. */
    private static int setModule(CommandSourceStack source, String name, int value, boolean damage) {
        HullModule module = HullModule.byName(name).orElse(null);
        if (module == null) {
            source.sendFailure(Component.translatable("apoc_ark.command.module.unknown", name));
            return 0;
        }
        int now = damage ? HullModules.change(source.getServer(), module, -value, null) : HullModules.set(source.getServer(), module, value);
        source.sendSuccess(() -> Component.translatable("apoc_ark.command.module.set", module.displayName(), now), true);
        return now;
    }

    private static int raid(CommandSourceStack source) {
        MinecraftServer server = source.getServer();
        ArkRaids raids = ArkRaids.get(server);
        ArkConfig.Raids config = ArkConfig.raids();
        int percent = (int) Math.floor(100 * raids.pressure() / Math.max(1, config.pressureTicks()));
        source.sendSuccess(() -> Component.translatable("apoc_ark.command.raid." + raids.phase().name().toLowerCase(java.util.Locale.ROOT), percent,
                String.format(java.util.Locale.ROOT, "%.2f", ArkRaids.rate(server)), (raids.left(server) + 19) / 20, raids.number()), false);
        return percent;
    }

    private static int raidWarn(CommandSourceStack source) {
        if (!ArkConfig.raids().enabled()) {
            source.sendFailure(Component.translatable("apoc_ark.command.raid.disabled"));
            return 0;
        }
        ArkRaids raids = ArkRaids.get(source.getServer());
        if (raids.phase() != ArkRaids.Phase.CALM) {
            source.sendFailure(Component.translatable("apoc_ark.command.raid.busy"));
            return 0;
        }
        raids.setPressure(ArkConfig.raids().pressureTicks());
        raids.warn(source.getServer(), ArkConfig.raids().warningTicksMin());
        return 1;
    }

    private static int raidStart(CommandSourceStack source) {
        if (!ArkConfig.raids().enabled()) {
            source.sendFailure(Component.translatable("apoc_ark.command.raid.disabled"));
            return 0;
        }
        ArkRaids raids = ArkRaids.get(source.getServer());
        if (raids.phase() == ArkRaids.Phase.RAID) {
            source.sendFailure(Component.translatable("apoc_ark.command.raid.busy"));
            return 0;
        }
        if (ArkRaids.over(source.getServer()).isEmpty()) {
            source.sendFailure(Component.translatable("apoc_ark.command.raid.no_hull"));
            return 0;
        }
        raids.start(source.getServer());
        return 1;
    }

    private static int raidStop(CommandSourceStack source) {
        ArkRaids raids = ArkRaids.get(source.getServer());
        raids.end(source.getServer(), Component.translatable("apoc_ark.raid.called_off"));
        raids.setPressure(0);
        return 1;
    }

    private static int raidPressure(CommandSourceStack source, int minutes) {
        ArkRaids raids = ArkRaids.get(source.getServer());
        raids.setPressure(minutes * 60.0 * 20);
        source.sendSuccess(() -> Component.translatable("apoc_ark.command.raid.pressure", minutes, ArkConfig.raids().pressureTicks() / 1200), true);
        return minutes;
    }

    private static int permit(CommandSourceStack source, Collection<? extends Entity> targets, ServerLevel dimension, int seconds) {
        for (Entity target : targets) {
            TravelPermit.grant(target, dimension.dimension(), seconds * 20, ApocArk.id("command"));
        }
        String where = dimension.dimension().location().toString();
        Component who = targets.size() == 1 ? targets.iterator().next().getDisplayName() : Component.literal(String.valueOf(targets.size()));
        source.sendSuccess(() -> Component.translatable("apoc_ark.command.permit.granted", who, where, seconds), true);
        return targets.size();
    }

    private static int enter(CommandSourceStack source, Collection<ServerPlayer> targets) {
        Optional<ArkState.Spot> arrivals = ArkQueryImpl.spot(source.getServer(), ArkQuery.Return.EXTRACTED);
        if (arrivals.isEmpty()) {
            source.sendFailure(Component.translatable("apoc_ark.beacon.no_ark"));
            return 0;
        }
        int moved = 0;
        for (ServerPlayer player : targets) {
            if (ArkTravel.bringAboard(player, arrivals.get(), ApocArk.id("command"))) moved++;
        }
        int count = moved;
        source.sendSuccess(() -> Component.translatable("apoc_ark.command.enter", count), true);
        return moved;
    }

    private static int launchStandard(CommandSourceStack source, Collection<ServerPlayer> targets, ColumnPos site) {
        int launched = 0;
        for (ServerPlayer player : targets) {
            if (PodLaunches.launchStandard(player, site.x(), site.z())) launched++;
        }
        int count = launched;
        source.sendSuccess(() -> Component.translatable("apoc_ark.command.pod.launched", count), true);
        return launched;
    }

    private static int launch(CommandSourceStack source, Collection<ServerPlayer> targets) {
        int launched = 0;
        for (ServerPlayer player : targets) {
            if (PodLaunches.launchToCamp(player)) launched++;
        }
        int count = launched;
        source.sendSuccess(() -> Component.translatable("apoc_ark.command.pod.launched", count), true);
        return launched;
    }

    private static int landing(CommandSourceStack source) {
        Optional<LandingArea> found = LandingPregen.target(source.getServer());
        if (found.isEmpty()) {
            source.sendFailure(Component.translatable("apoc_ark.command.landing.none"));
            return 0;
        }
        LandingArea area = found.get();
        String surface = area.surface().location().toString();
        Optional<LandingPregen.Progress> progress = LandingPregen.progress().filter(p -> p.area().equals(area));
        if (progress.isEmpty()) {
            boolean ready = LandingPregen.ready(source.getServer(), area);
            source.sendSuccess(() -> Component.translatable(ready ? "apoc_ark.command.landing.ready" : "apoc_ark.command.landing.pending",
                    area.centerX(), area.centerZ(), area.radius(), surface), false);
            return ready ? 100 : 0;
        }
        LandingPregen.Progress p = progress.get();
        if (p.phase() == LandingPregen.Phase.READY && p.generating()) {
            source.sendSuccess(() -> Component.translatable("apoc_ark.command.landing.ready", area.centerX(), area.centerZ(), area.radius(), surface), false);
            sendPastBorder(source, p);
            return 100;
        }
        String phase = switch (p.phase()) {
            case SURVEYING -> "surveying";
            case GENERATING -> !p.generating() ? "off" : p.paused() ? "paused" : "generating";
            case RESURVEYING -> "resurveying";
            case READY -> p.generating() ? "ready" : "off";
        };
        source.sendSuccess(() -> Component.translatable("apoc_ark.command.landing.progress", area.centerX(), area.centerZ(), area.radius(), surface,
                Component.translatable("apoc_ark.command.landing.phase." + phase), p.percent(), p.existing() + p.generated(), p.total(),
                p.existing(), p.generated(), p.waiting(), p.millis() / 1000), false);
        sendPastBorder(source, p);
        return p.percent();
    }

    /** Says how many of the landing area's chunks the preparation left out past the world border, if any. */
    private static void sendPastBorder(CommandSourceStack source, LandingPregen.Progress p) {
        if (p.pastBorder() > 0) source.sendSuccess(() -> Component.translatable("apoc_ark.command.landing.past_border", p.pastBorder()), false);
    }

    private static int prepareLanding(CommandSourceStack source) {
        Optional<LandingArea> area = LandingPregen.target(source.getServer());
        if (area.isEmpty() || !LandingPregen.prepareAgain(source.getServer())) {
            source.sendFailure(Component.translatable("apoc_ark.command.landing.none"));
            return 0;
        }
        source.sendSuccess(() -> Component.translatable("apoc_ark.command.landing.prepare", area.get().centerX(), area.get().centerZ()), true);
        return 1;
    }

    private static int voyageTo(CommandSourceStack source, ColumnPos destination) {
        Voyages.Order order = Voyages.start(source.getServer(), destination.x(), destination.z());
        if (order.plan().isEmpty()) {
            source.sendFailure(order.refusal());
            return 0;
        }
        VoyagePlan plan = order.plan().get();
        source.sendSuccess(() -> Component.translatable("apoc_ark.command.voyage.ordered", plan.toX(), plan.toZ(), Math.round(plan.length()),
                Voyages.duration(plan.departs() - plan.ordered()), Voyages.duration((long) Math.ceil(plan.holdFrom()) - plan.departs() + plan.spiralTicks())), true);
        return 1;
    }

    private static int voyageStatus(CommandSourceStack source) {
        MinecraftServer server = source.getServer();
        Optional<VoyagePlan> found = Voyages.plan(server);
        if (found.isEmpty()) {
            Optional<LandingArea> here = LandingArea.current(server);
            if (here.isEmpty()) {
                source.sendFailure(Component.translatable("apoc_ark.command.landing.none"));
                return 0;
            }
            source.sendSuccess(() -> Component.translatable("apoc_ark.command.voyage.moored", here.get().centerX(), here.get().centerZ()), false);
            return 0;
        }
        VoyagePlan plan = found.get();
        long now = Voyages.now(server);
        long holds = (long) Math.ceil(plan.holdFrom());
        Component line = switch (plan.phase(now)) {
            case DEPARTING -> Component.translatable("apoc_ark.command.voyage.departing", plan.toX(), plan.toZ(), Math.round(plan.length()),
                    Voyages.duration(plan.departs() - now));
            case FLYING -> Component.translatable("apoc_ark.command.voyage.flying", plan.toX(), plan.toZ(), Math.round(plan.remaining(now)),
                    Voyages.duration((plan.arrives() >= 0 ? plan.arrives() : holds + plan.spiralTicks()) - now));
            case HOLDING -> Component.translatable("apoc_ark.command.voyage.holding", plan.toX(), plan.toZ(), Voyages.duration(now - holds));
            case ARRIVING, ARRIVED -> Component.translatable("apoc_ark.command.voyage.arriving", plan.toX(), plan.toZ(),
                    Voyages.duration(Math.max(0, plan.arrives() - now)));
        };
        source.sendSuccess(() -> line, false);
        LandingArea there = Voyages.destinationOf(plan, ArkConfig.ship());
        int percent = Voyages.percent(server, there);
        Optional<LandingPregen.Progress> progress = LandingPregen.progress().filter(p -> p.area().equals(there) && p.phase() != LandingPregen.Phase.READY);
        source.sendSuccess(() -> progress.map(p -> Component.translatable("apoc_ark.command.voyage.preparing", percent,
                        p.existing() + p.generated() + p.pastBorder(), p.total(), p.paused() ? Component.translatable("apoc_ark.command.voyage.busy") : Component.empty()))
                .orElseGet(() -> Component.translatable(percent >= 100 ? "apoc_ark.command.voyage.prepared" : "apoc_ark.command.voyage.preparing_soon")), false);
        return percent;
    }

    private static int voyageCancel(CommandSourceStack source) {
        if (!Voyages.cancel(source.getServer())) {
            source.sendFailure(Component.translatable("apoc_ark.command.voyage.cannot_cancel"));
            return 0;
        }
        source.sendSuccess(() -> Component.translatable("apoc_ark.command.voyage.cancelled"), true);
        return 1;
    }

    private static int placeCamp(CommandSourceStack source) {
        Optional<ColumnPos> camp = Camps.place(source.getServer());
        if (camp.isEmpty()) {
            source.sendFailure(Component.translatable("apoc_ark.command.camp.failed"));
            return 0;
        }
        source.sendSuccess(() -> Component.translatable("apoc_ark.command.camp.placed", camp.get().x(), camp.get().z()), true);
        return 1;
    }

    private static int placeBoat(CommandSourceStack source, boolean wreck) {
        float yaw = source.getRotation().y;
        Vec3 way = Vec3.directionFromRotation(0, yaw), from = source.getPosition();
        for (int off = 7; off <= 40; off++) {
            Vec3 at = from.add(way.scale(off));
            Optional<CabinBoat> boat = wreck ? Boats.launch(source.getLevel(), at, yaw, 10, 0, true) : Boats.launch(source.getLevel(), at, yaw);
            if (boat.isEmpty()) continue;
            source.sendSuccess(() -> Component.translatable(wreck ? "apoc_ark.command.boat.wreck" : "apoc_ark.command.boat.placed", Mth.floor(at.x), Mth.floor(at.z)), true);
            return 1;
        }
        source.sendFailure(Component.translatable("apoc_ark.command.boat.no_water"));
        return 0;
    }

    private static int boatHull(CommandSourceStack source, int percent) {
        CabinBoat boat = Boats.nearest(source.getLevel(), source.getPosition(), 64).orElse(null);
        if (boat == null || boat.sinking()) {
            source.sendFailure(Component.translatable(boat == null ? "apoc_ark.command.boat.none" : "apoc_ark.command.boat.sinking"));
            return 0;
        }
        boat.hull(percent * 2);
        source.sendSuccess(() -> Component.translatable("apoc_ark.command.boat.hull", percent), true);
        return 1;
    }

    private static int removeBoat(CommandSourceStack source) {
        Optional<CabinBoat> boat = Boats.nearest(source.getLevel(), source.getPosition(), 64);
        if (boat.isEmpty()) {
            source.sendFailure(Component.translatable("apoc_ark.command.boat.none"));
            return 0;
        }
        boat.get().discard();
        source.sendSuccess(() -> Component.translatable("apoc_ark.command.boat.removed"), true);
        return 1;
    }

    /** The commands for one kind of structure that changes place, under {@code node}. */
    private static <T extends ArgumentBuilder<CommandSourceStack, T>> T moving(T node, Function<CommandContext<CommandSourceStack>, ResourceLocation> kind) {
        return node.requires(ArkCommands::op)
                .then(Commands.literal("place").executes(c -> placeMoving(c.getSource(), kind.apply(c))))
                .then(Commands.literal("remove").executes(c -> removeMoving(c.getSource(), kind.apply(c))))
                .then(Commands.literal("where").executes(c -> whereMoving(c.getSource(), kind.apply(c))));
    }

    /** What a kind of structure that changes place is called, or its id. */
    private static Component movingName(ResourceLocation kind) {
        return Component.translatableWithFallback("apoc_ark.moving." + kind.toLanguageKey(), kind.toString());
    }

    private static int placeMoving(CommandSourceStack source, ResourceLocation kind) {
        MinecraftServer server = source.getServer();
        Optional<LandingArea> area = LandingArea.current(server);
        String wrong = area.isEmpty() ? "no_area" : MovingKinds.byId(server, kind).isEmpty() ? "unknown" : MovingJobs.place(server, kind) ? null : "busy";
        if (wrong != null) {
            source.sendFailure(Component.translatable("apoc_ark.command.moving." + wrong, movingName(kind)));
            return 0;
        }
        source.sendSuccess(() -> Component.translatable("apoc_ark.command.moving.placing", movingName(kind), area.get().centerX(), area.get().centerZ()), true);
        return 1;
    }

    private static int removeMoving(CommandSourceStack source, ResourceLocation kind) {
        MinecraftServer server = source.getServer();
        String wrong = MovingState.get(server).standing(kind).isEmpty() ? "none" : MovingJobs.remove(server, kind) ? null : "busy";
        if (wrong != null) {
            source.sendFailure(Component.translatable("apoc_ark.command.moving." + wrong, movingName(kind)));
            return 0;
        }
        source.sendSuccess(() -> Component.translatable("apoc_ark.command.moving.removing", movingName(kind)), true);
        return 1;
    }

    private static int whereMoving(CommandSourceStack source, ResourceLocation kind) {
        List<MovingState.Standing> standing = MovingState.get(source.getServer()).standing(kind);
        if (standing.isEmpty()) {
            source.sendFailure(Component.translatable("apoc_ark.command.moving." + (MovingJobs.busy() ? "busy" : "none"), movingName(kind)));
            return 0;
        }
        for (MovingState.Standing s : standing) source.sendSuccess(() -> describe(s), false);
        return standing.size();
    }

    private static int listMoving(CommandSourceStack source) {
        List<MovingState.Standing> standing = MovingState.get(source.getServer()).standing();
        if (standing.isEmpty()) {
            source.sendFailure(Component.translatable("apoc_ark.command.moving.none_at_all"));
            return 0;
        }
        for (MovingState.Standing s : standing) source.sendSuccess(() -> describe(s), false);
        return standing.size();
    }

    private static Component describe(MovingState.Standing s) {
        BlockPos at = s.origin();
        return Component.translatable("apoc_ark.command.moving.where", movingName(s.kind()), s.dimension().location().toString(), at.getX(), at.getY(), at.getZ(),
                s.rotation().getSerializedName(), s.occupants().size(), s.cycle());
    }

    private static int placeHull(CommandSourceStack source) {
        if (!ArkHull.place(source.getServer())) {
            source.sendFailure(Component.translatable("apoc_ark.command.hull.failed"));
            return 0;
        }
        ArkState state = ArkState.get(source.getServer());
        // The berths as one entry, with how many there are.
        int berths = state.berths().size();
        String points = Arrays.stream(ArkPoint.values())
                .filter(p -> p == ArkPoint.BERTH ? berths > 0 : state.points().containsKey(p))
                .map(p -> p == ArkPoint.BERTH ? p.serializedName() + " ×" + berths : p.serializedName()).collect(Collectors.joining(", "));
        source.sendSuccess(() -> Component.translatable("apoc_ark.command.hull.placed", state.hull().map(Object::toString).orElse("?"), points), true);
        return state.points().size() + berths;
    }

    private static int sampleSilhouette(CommandSourceStack source) {
        var sampling = ArkHull.sampleSilhouette(source.getServer());
        if (sampling.isEmpty()) {
            source.sendFailure(Component.translatable("apoc_ark.command.hull.silhouette_failed"));
            return 0;
        }
        sampling.get().whenCompleteAsync((s, e) -> {
            if (e != null) source.sendFailure(Component.translatable("apoc_ark.command.hull.silhouette_failed"));
            else source.sendSuccess(() -> Component.translatable("apoc_ark.command.hull.silhouette", s.filled() * Silhouette.CELL * Silhouette.CELL), true);
        }, source.getServer());
        return 1;
    }

    private static int addBuilders(CommandSourceStack source, Collection<GameProfile> players) {
        ArkBuilders builders = ArkBuilders.get(source.getServer());
        int changed = 0;
        for (GameProfile profile : players) {
            if (builders.add(profile)) changed++;
        }
        String names = players.stream().map(GameProfile::getName).collect(Collectors.joining(", "));
        source.sendSuccess(() -> Component.translatable("apoc_ark.command.builder.added", names), true);
        return changed;
    }

    private static int removeBuilders(CommandSourceStack source, Collection<GameProfile> players) {
        ArkBuilders builders = ArkBuilders.get(source.getServer());
        int changed = 0;
        for (GameProfile profile : players) {
            if (builders.remove(profile.getId())) changed++;
        }
        String names = players.stream().map(GameProfile::getName).collect(Collectors.joining(", "));
        source.sendSuccess(() -> Component.translatable("apoc_ark.command.builder.removed", names), true);
        return changed;
    }

    private static int listBuilders(CommandSourceStack source) {
        Map<UUID, String> all = ArkBuilders.get(source.getServer()).all();
        if (all.isEmpty()) {
            source.sendSuccess(() -> Component.translatable("apoc_ark.command.builder.none"), false);
        } else {
            String names = String.join(", ", all.values());
            source.sendSuccess(() -> Component.translatable("apoc_ark.command.builder.list", all.size(), names), false);
        }
        return all.size();
    }
}
