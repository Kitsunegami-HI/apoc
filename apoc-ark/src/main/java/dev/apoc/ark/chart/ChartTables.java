package dev.apoc.ark.chart;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.block.ArkBlocks;
import dev.apoc.ark.landing.LandingArea;
import dev.apoc.ark.landing.PodScreens;
import dev.apoc.ark.voyage.ArkVoyage;
import dev.apoc.ark.voyage.Votes;
import dev.apoc.ark.voyage.VoyageVote;
import dev.apoc.ark.voyage.Voyages;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.CorpseQuery;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.lib.service.TownQuery;
import dev.apoc.map.TerrainSummary;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The chart table (design doc: ark, voyages: the chart): using one opens the chart, the regions round the ark with
 * their biome, how much of each has been surveyed, the structures on the surveyed ground and the towns ({@link
 * TownQuery}), and with apoc-raid each one's tier and miasma; beside them the tank, the vote running, how long the ark still stays, and who is on the surface and
 * where corpses lie. There a player proposes where the ark goes next and votes ({@link Votes}). Fuel goes in by using it
 * on the table ({@code Fuel#refuel}). Anyone may use one, builder or not; the screen does what the server allows.
 */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class ChartTables {
    /** The biome in the middle of each region, as worked out once (it never changes): dimension, region size, region. */
    private static final Map<String, ResourceLocation> BIOMES = new HashMap<>();
    /** A chart worked out is used again for this many ticks: however often it is asked for, the work is done once. */
    static final int REUSE_TICKS = 100;
    /** A player gets a whole chart again at most this often when their screen asks for one. */
    public static final int WHOLE_EVERY = 20;

    /** The regions worked out for one chart, and the tick they were. */
    private record Worked(String key, long tick, List<ChartPayloads.Region> regions) {}

    private static @Nullable Worked worked;

    /** The whole chart a player was last sent: at which table, drawn round which anchor, and when. */
    private record Sent(BlockPos table, ResourceKey<Level> surface, int anchorX, int anchorZ, long tick) {}

    private static final Map<UUID, Sent> SENT = new HashMap<>();
    /** For the GameTests: how many whole charts have gone out. */
    private static int wholeCharts;
    /** For the GameTests: corpses from this instead of the lib's query (there is no apoc-raid there); null for the query. */
    private static volatile @Nullable CorpseQuery testCorpses;

    private ChartTables() {}

    /** For the GameTests: corpses come from {@code corpses} as if apoc-raid provided them; null to go back to the lib's query. */
    public static void corpsesForTests(@Nullable CorpseQuery corpses) {
        testCorpses = corpses;
    }

    /** {@code player} used the table at {@code table}: opens the chart on their client, if it has apoc-ark to show it. */
    public static void open(ServerPlayer player, BlockPos table) {
        if (LandingArea.current(player.server).isEmpty()) {
            player.displayClientMessage(Component.translatable("apoc_ark.command.landing.none"), true);
            return;
        }
        sendWhole(player, table, false);
    }

    /**
     * Sends {@code player} the whole chart at {@code table} and how things stand; {@code redraw}: in answer to their open
     * screen, which their client drops if that screen has been closed meanwhile.
     */
    private static void sendWhole(ServerPlayer player, BlockPos table, boolean redraw) {
        MinecraftServer server = player.server;
        LandingArea here = LandingArea.current(server).orElse(null);
        ServerLevel surface = here == null ? null : server.getLevel(here.surface());
        if (here == null || surface == null) return;
        wholeCharts++;
        SENT.put(player.getUUID(), new Sent(table, here.surface(), here.centerX(), here.centerZ(), server.getTickCount()));
        if (player.connection == null || !player.connection.hasChannel(ChartPayloads.OpenChart.TYPE)) return;
        int radius = ArkConfig.chart().radius();
        PacketDistributor.sendToPlayer(player, new ChartPayloads.OpenChart(table, here.surface(), here.centerX(), here.centerZ(), RegionPos.sizeBlocks(),
                radius, ApocServices.present(RegionQuery.KEY), redraw, chart(server, surface, here.region(), radius)));
        PacketDistributor.sendToPlayer(player, status(player, table));
    }

    /**
     * Whether a screen at {@code table} asking for the whole chart gets it: only when what {@code player} was last sent is
     * drawn round another anchor (or another table's, or none), and not again within {@value #WHOLE_EVERY} ticks. The
     * server decides; a client asking over and over gets how things stand.
     */
    static boolean wholeDue(ServerPlayer player, BlockPos table) {
        LandingArea here = LandingArea.current(player.server).orElse(null);
        if (here == null) return false;
        Sent sent = SENT.get(player.getUUID());
        if (sent == null) return true;
        boolean current = sent.table().equals(table) && sent.surface().equals(here.surface()) && sent.anchorX() == here.centerX()
                && sent.anchorZ() == here.centerZ();
        return !current && player.server.getTickCount() - sent.tick() >= WHOLE_EVERY;
    }

    /** The regions of the chart round {@code home}: worked out again only once {@value #REUSE_TICKS} ticks have passed. */
    private static List<ChartPayloads.Region> chart(MinecraftServer server, ServerLevel surface, RegionPos home, int radius) {
        String key = surface.dimension().location() + " " + home.asLong() + " " + radius + " " + RegionPos.sizeBlocks() + " " + ApocServices.present(RegionQuery.KEY);
        Worked w = worked;
        if (w != null && w.key().equals(key) && server.getTickCount() - w.tick() < REUSE_TICKS) return w.regions();
        List<ChartPayloads.Region> regions = regions(surface, home, radius);
        worked = new Worked(key, server.getTickCount(), regions);
        return regions;
    }

    /** For the GameTests: how many whole charts have gone out so far (to clients able to show them or not). */
    public static int wholeChartsForTests() {
        return wholeCharts;
    }

    /** Whether {@code player} stands at a chart table at {@code table}; told so if not. */
    private static boolean at(ServerPlayer player, BlockPos table) {
        Level level = player.level();
        if (table.getCenter().closerThan(player.position(), PodScreens.REACH) && level.isLoaded(table)
                && level.getBlockState(table).is(ArkBlocks.CHART_TABLE.get())) return true;
        player.displayClientMessage(Component.translatable("apoc_ark.chart.too_far"), true);
        return false;
    }

    /**
     * The screen at {@code table} asks how things stand ({@code whole}: the chart too, drawn afresh round where the ark is
     * now); answered while the player still stands there.
     */
    public static void ask(ServerPlayer player, BlockPos table, boolean whole) {
        Level level = player.level();
        if (!table.getCenter().closerThan(player.position(), PodScreens.REACH) || !level.isLoaded(table)
                || !level.getBlockState(table).is(ArkBlocks.CHART_TABLE.get())) return;
        if (whole && wholeDue(player, table)) {
            sendWhole(player, table, true);
            return;
        }
        if (player.connection != null && player.connection.hasChannel(ChartPayloads.ChartStatus.TYPE)) PacketDistributor.sendToPlayer(player, status(player, table));
    }

    /** {@code player}, at {@code table}, proposes a voyage to the region {@code x, z}. */
    public static void propose(ServerPlayer player, BlockPos table, int x, int z) {
        if (!at(player, table)) return;
        Component refusal = Votes.propose(player, new RegionPos(x, z));
        if (refusal != null) player.displayClientMessage(refusal, true);
        ask(player, table, false);
    }

    /** {@code player}, at the chart, votes in vote {@code number}; the ballot counts wherever they are, as one in chat would. */
    public static void ballot(ServerPlayer player, int number, boolean yes) {
        player.displayClientMessage(Votes.vote(player, yes, OptionalInt.of(number)).reply(), true);
    }

    // ---- What the chart shows.

    /** The regions {@code radius} out each way from {@code home}, row by row. */
    public static List<ChartPayloads.Region> regions(ServerLevel surface, RegionPos home, int radius) {
        boolean raid = ApocServices.present(RegionQuery.KEY);
        int chunks = RegionPos.sizeChunks();
        ChartStructures structures = ChartStructures.of(surface);
        Map<RegionPos, List<ChartPayloads.Town>> towns = towns(surface, home, radius);
        List<ChartPayloads.Region> out = new ArrayList<>();
        for (int dz = -radius; dz <= radius; dz++) {
            for (int dx = -radius; dx <= radius; dx++) {
                RegionPos region = home.offset(dx, dz);
                ChunkPos from = new ChunkPos(region.x() * chunks, region.z() * chunks);
                ChunkPos to = new ChunkPos(from.x + chunks - 1, from.z + chunks - 1);
                float coverage = TerrainSummary.coverage(surface, from, to);
                // Any of it surveyed counts, however little: it shows as at least 1%, and its structures show.
                int surveyed = coverage > 0 ? Math.max(1, Math.round(coverage * 100)) : 0;
                BlockPos middle = region.center(surface.getSeaLevel());
                RegionQuery.Info info = raid ? RegionQuery.get().at(surface, middle) : RegionQuery.Info.NEUTRAL;
                out.add(new ChartPayloads.Region(region.x(), region.z(), biome(surface, region), surveyed, raid ? info.tier() : 0, raid ? info.miasma() : 0,
                        coverage > 0 ? structures.in(region) : List.of(), towns.getOrDefault(region, List.of())));
            }
        }
        return out;
    }

    /** The towns {@code radius} regions out each way from {@code home}, by the region each has its middle in: those surveyed in part, near enough to it to know it for a town. */
    private static Map<RegionPos, List<ChartPayloads.Town>> towns(ServerLevel surface, RegionPos home, int radius) {
        Map<RegionPos, List<ChartPayloads.Town>> out = new HashMap<>();
        for (TownQuery.Town town : TownQuery.get().towns(surface, new ChunkPos(home.center(0)), (2 * radius + 1) * RegionPos.sizeChunks() / 2)) {
            ChunkPos c = town.centre();
            int half = town.radius() / 32;
            if (TerrainSummary.coverage(surface, new ChunkPos(c.x - half, c.z - half), new ChunkPos(c.x + half, c.z + half)) == 0) continue;
            BlockPos middle = town.middle(0);
            out.computeIfAbsent(RegionPos.of(c), r -> new ArrayList<>()).add(new ChartPayloads.Town(town.name(), middle.getX(), middle.getZ()));
        }
        return out;
    }

    /**
     * The biome in the middle of {@code region}, at the height the world generator puts the ground there: worked out
     * from the generator, so nothing is generated or loaded for it.
     */
    static ResourceLocation biome(ServerLevel surface, RegionPos region) {
        String key = surface.dimension().location() + " " + RegionPos.sizeBlocks() + " " + region.asLong();
        return BIOMES.computeIfAbsent(key, k -> {
            BlockPos middle = region.center(0);
            int y = surface.getChunkSource().getGenerator().getBaseHeight(middle.getX(), middle.getZ(), Heightmap.Types.WORLD_SURFACE_WG, surface,
                    surface.getChunkSource().randomState());
            return surface.getBiome(middle.atY(Math.max(surface.getMinBuildHeight(), Math.min(surface.getMaxBuildHeight() - 1, y))))
                    .unwrapKey().map(ResourceKey::location).orElse(ResourceLocation.withDefaultNamespace("plains"));
        });
    }

    /** How things stand, for {@code player} at {@code table}. */
    public static ChartPayloads.ChartStatus status(ServerPlayer player, BlockPos table) {
        MinecraftServer server = player.server;
        ArkConfig.Voyage voyage = ArkConfig.voyage();
        ResourceKey<Level> surface = ArkConfig.ship().surface();
        LandingArea here = LandingArea.current(server).orElse(null);
        return new ChartPayloads.ChartStatus(table, surface, here == null ? 0 : here.centerX(), here == null ? 0 : here.centerZ(), ArkVoyage.get(server).fuel(), ArkConfig.chart().fuelPerRegion(),
                (int) Math.min(Integer.MAX_VALUE, Voyages.stayLeft(server)), Votes.current(server).map(v -> view(server, v, player.getUUID())),
                Voyages.plan(server).isPresent(), onSurface(server, surface), corpses(server, surface), voyage.departTicks(), voyage.speed(),
                voyage.minFlightTicks(), voyage.holdRadius());
    }

    private static ChartPayloads.VoteView view(MinecraftServer server, VoyageVote vote, UUID viewer) {
        List<String> yes = new ArrayList<>(), no = new ArrayList<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            Boolean ballot = vote.ballot(p.getUUID());
            if (ballot != null) (ballot ? yes : no).add(p.getGameProfile().getName());
        }
        Boolean mine = vote.ballot(viewer);
        return new ChartPayloads.VoteView(vote.number(), vote.proposerName(), vote.regionX(), vote.regionZ(), vote.toX(), vote.toZ(), vote.fuel(),
                (int) Math.max(0, Math.min(Integer.MAX_VALUE, vote.ends() - Voyages.now(server))), mine == null ? 0 : mine ? 1 : -1, yes, no,
                server.getPlayerList().getPlayerCount());
    }

    /** Who is down on {@code surface}, and where. */
    public static List<ChartPayloads.Person> onSurface(MinecraftServer server, ResourceKey<Level> surface) {
        ServerLevel level = server.getLevel(surface);
        if (level == null) return List.of();
        List<ChartPayloads.Person> out = new ArrayList<>();
        for (ServerPlayer p : level.players()) {
            if (!p.isSpectator()) out.add(new ChartPayloads.Person(p.getGameProfile().getName(), p.getBlockX(), p.getBlockZ()));
        }
        return out;
    }

    /** Whose corpses lie on {@code surface}, and where: apoc-raid's, through the lib; none without it. */
    public static List<ChartPayloads.Person> corpses(MinecraftServer server, ResourceKey<Level> surface) {
        CorpseQuery query = Optional.ofNullable(testCorpses).orElseGet(CorpseQuery::get);
        List<ChartPayloads.Person> out = new ArrayList<>();
        for (CorpseQuery.Corpse c : query.lying(server)) {
            GlobalPos at = c.pos();
            if (at.dimension().equals(surface)) out.add(new ChartPayloads.Person(c.ownerName(), at.pos().getX(), at.pos().getZ()));
        }
        return out;
    }

    @SubscribeEvent
    static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        SENT.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    static void onStopped(ServerStoppedEvent event) {
        BIOMES.clear();
        SENT.clear();
        worked = null;
    }
}
