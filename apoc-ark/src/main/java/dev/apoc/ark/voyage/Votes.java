package dev.apoc.ark.voyage;

import com.mojang.logging.LogUtils;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.landing.Bearing;
import dev.apoc.ark.landing.LandingArea;
import dev.apoc.ark.ship.HullModule;
import dev.apoc.ark.ship.HullModules;
import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.lib.region.RegionPos;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ColumnPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

/**
 * Voting where the ark goes next (design doc: ark, voyages: the vote). Anyone online proposes a region on the chart
 * ({@link #propose}), one vote at a time; it runs {@code [voyage] voteSeconds}, and everyone online is told (on the
 * surface too) with buttons in chat to vote by ({@code /apoc_ark vote yes|no}), as well as on the chart. Counted at its
 * end with whoever is online then, those who have not voted against: it passes with more than half of them for it
 * ({@link VoyageVote#passes}), and the ark is ordered there as an operator's order would ({@link Voyages#start}), its
 * countdown and all, to burn the fuel as it sets off. It ends sooner once everyone online has voted.
 *
 * <p>Not while a voyage is planned or under way, nor for {@code [voyage] minStayMinutes} after mooring, nor to a region
 * the tank cannot pay for, nor further out than the chart shows. An operator's order meanwhile overtakes a vote.
 */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class Votes {
    private static final Logger LOG = LogUtils.getLogger();
    /** Proposing a voyage, and voting on one, for {@link PlayerActionEvent}. */
    public static final ResourceLocation PROPOSE = ApocArk.id("propose_voyage"), VOTE = ApocArk.id("vote");

    private Votes() {}

    /** The vote running, if any. */
    public static Optional<VoyageVote> current(MinecraftServer server) {
        return ArkVoyage.get(server).vote();
    }

    /** Everyone online: who counts. */
    public static List<UUID> online(MinecraftServer server) {
        return server.getPlayerList().getPlayers().stream().map(Entity::getUUID).toList();
    }

    /** Where in {@code region} the ark would moor: its middle, moved in from the world's edge as an anchor is. */
    public static ColumnPos destination(RegionPos region) {
        int half = RegionPos.sizeBlocks() / 2;
        ArkConfig.Ship ship = ArkConfig.ship();
        LandingArea there = LandingArea.around(ship.surface(), region.minBlockX() + half, region.minBlockZ() + half, ship.landingRadius());
        return new ColumnPos(there.centerX(), there.centerZ());
    }

    /** What a voyage from {@code here} to {@code to} burns. */
    public static int cost(LandingArea here, ColumnPos to) {
        return Fuel.cost(Math.hypot(to.x() - here.centerX(), to.z() - here.centerZ()), RegionPos.sizeBlocks(), ArkConfig.chart().fuelPerRegion());
    }

    /**
     * Whether {@code region} is on the chart round {@code home}: within the chart's reach along each axis. Worked out in
     * longs, as a region a client sends may be anywhere an int goes, and the difference must not wrap round to near home.
     */
    static boolean onChart(RegionPos home, RegionPos region) {
        int radius = ArkConfig.chart().radius();
        return Math.abs((long) region.x() - home.x()) <= radius && Math.abs((long) region.z() - home.z()) <= radius;
    }

    /** Why a voyage to {@code region} cannot be proposed now; null if it can. */
    public static @Nullable Component refusal(MinecraftServer server, RegionPos region) {
        LandingArea here = LandingArea.current(server).orElse(null);
        if (here == null) return Component.translatable("apoc_ark.command.landing.none");
        // Before anything works with the region: off the chart, it may be anywhere at all.
        RegionPos home = here.region();
        if (!onChart(home, region)) return Component.translatable("apoc_ark.vote.out_of_range");
        if (Voyages.plan(server).isPresent()) return Component.translatable("apoc_ark.voyage.already");
        if (current(server).isPresent()) return Component.translatable("apoc_ark.vote.running");
        long stay = Voyages.stayLeft(server);
        if (stay > 0) return Component.translatable("apoc_ark.vote.staying", Voyages.duration(stay));
        if (!HullModules.working(server, HullModule.ENGINE)) return Component.translatable("apoc_ark.module.engine_down");
        if (region.equals(home)) return Component.translatable("apoc_ark.voyage.already_there");
        int cost = cost(here, destination(region)), fuel = ArkVoyage.get(server).fuel();
        if (cost > fuel) return Component.translatable("apoc_ark.vote.no_fuel", cost, fuel);
        return null;
    }

    /** {@code player} proposes a voyage to {@code region}: the vote starts, their ballot for it. Null if it did, else why not. */
    public static @Nullable Component propose(ServerPlayer player, RegionPos region) {
        MinecraftServer server = player.server;
        PlayerActionEvent check = PlayerActionEvent.check(player, PROPOSE);
        if (check.isCanceled()) return check.reason() != null ? check.reason() : Component.translatable("apoc_ark.vote.refused");
        Component refusal = refusal(server, region);
        if (refusal != null) return refusal;
        LandingArea here = LandingArea.current(server).orElseThrow();
        ColumnPos to = destination(region);
        int cost = cost(here, to);
        ArkVoyage state = ArkVoyage.get(server);
        VoyageVote vote = VoyageVote.propose(state.nextVoteNumber(), player.getUUID(), player.getGameProfile().getName(), region.x(), region.z(), to.x(),
                to.z(), cost, Voyages.now(server), ArkConfig.chart().voteTicks());
        state.vote(vote);
        LOG.info("{} proposes a voyage to region {} {} ({} {}, {} fuel); the vote runs {} s", vote.proposerName(), region.x(), region.z(), to.x(), to.z(),
                cost, ArkConfig.chart().voteTicks() / 20);
        Bearing bearing = Bearing.of(to.x() - here.centerX(), to.z() - here.centerZ());
        Component proposed = Component.translatable("apoc_ark.vote.proposed", vote.proposerName(), region.x(), region.z(), bearing.text(), cost,
                Voyages.duration(vote.ends() - vote.started()));
        server.getPlayerList().broadcastSystemMessage(Component.empty().append(proposed).append(" ").append(buttons(vote.number())), false);
        settle(server);
        return null;
    }

    /** The buttons in chat: for and against vote {@code number}, which is all they count for. */
    static Component buttons(int number) {
        return Component.empty().append(button("yes", number, ChatFormatting.GREEN)).append(" ").append(button("no", number, ChatFormatting.RED));
    }

    private static MutableComponent button(String which, int number, ChatFormatting colour) {
        String command = "/" + ApocArk.MODID + " vote " + which + " " + number;
        return Component.translatable("apoc_ark.vote.button." + which).withStyle(s -> s.withColor(colour).withBold(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.translatable("apoc_ark.vote.button." + which + ".hover"))));
    }

    /** What came of a ballot: whether it was cast, and what to tell the voter. */
    public record Ballot(boolean cast, Component reply) {}

    /** {@code player} votes for the voyage proposed now, or against; a ballot cast before is replaced. */
    public static Ballot vote(ServerPlayer player, boolean yes) {
        return vote(player, yes, OptionalInt.empty());
    }

    /**
     * {@code player} votes for the voyage proposed, or against: the vote {@code number}, if given (the chat's buttons and
     * the chart give it), which must be the one running; else whichever is. A ballot cast before is replaced.
     */
    public static Ballot vote(ServerPlayer player, boolean yes, OptionalInt number) {
        MinecraftServer server = player.server;
        ArkVoyage state = ArkVoyage.get(server);
        VoyageVote vote = state.vote().orElse(null);
        if (vote == null) return new Ballot(false, Component.translatable("apoc_ark.vote.none"));
        if (number.isPresent() && number.getAsInt() != vote.number()) return new Ballot(false, Component.translatable("apoc_ark.vote.over"));
        PlayerActionEvent check = PlayerActionEvent.check(player, VOTE);
        if (check.isCanceled()) return new Ballot(false, check.reason() != null ? check.reason() : Component.translatable("apoc_ark.vote.refused"));
        vote = vote.with(player.getUUID(), yes);
        state.vote(vote);
        VoyageVote.Tally tally = vote.tally(online(server));
        Component reply = Component.translatable(yes ? "apoc_ark.vote.voted_yes" : "apoc_ark.vote.voted_no", tally.yes(), tally.online(),
                VoyageVote.needed(tally.online()));
        settle(server);
        return new Ballot(true, reply);
    }

    @SubscribeEvent
    static void onTick(ServerTickEvent.Post event) {
        settle(event.getServer());
    }

    /**
     * Ends the vote once its time is up or everyone online has voted, and orders the voyage if it passed. An operator's
     * order meanwhile overtakes it.
     */
    static void settle(MinecraftServer server) {
        ArkVoyage state = ArkVoyage.get(server);
        VoyageVote vote = state.vote().orElse(null);
        if (vote == null) return;
        if (Voyages.plan(server).isPresent()) {
            state.vote(null);
            LOG.info("The vote on a voyage to region {} {} is overtaken by an order", vote.regionX(), vote.regionZ());
            broadcast(server, Component.translatable("apoc_ark.vote.overtaken"));
            return;
        }
        VoyageVote.Tally tally = vote.tally(online(server));
        if (Voyages.now(server) < vote.ends() && !tally.complete()) return;
        state.vote(null);
        LOG.info("The vote on a voyage to region {} {}: {} for, {} against, {} not voting, of {} online: {}", vote.regionX(), vote.regionZ(), tally.yes(),
                tally.no(), tally.abstained(), tally.online(), tally.passes() ? "passed" : "failed");
        if (!tally.passes()) {
            broadcast(server, Component.translatable("apoc_ark.vote.failed", vote.regionX(), vote.regionZ(), tally.yes(), tally.online(),
                    VoyageVote.needed(tally.online())));
            return;
        }
        // Should the tank hold less than it did (only an operator takes fuel out), it still goes: setting off burns what there is.
        broadcast(server, Component.translatable("apoc_ark.vote.passed", vote.regionX(), vote.regionZ(), tally.yes(), tally.online()));
        Voyages.Order order = Voyages.start(server, vote.toX(), vote.toZ(), vote.fuel());
        if (order.plan().isEmpty()) broadcast(server, Component.translatable("apoc_ark.vote.passed_but", tally.yes(), tally.online(), order.refusal()));
    }

    private static void broadcast(MinecraftServer server, Component message) {
        server.getPlayerList().broadcastSystemMessage(message, false);
    }
}
