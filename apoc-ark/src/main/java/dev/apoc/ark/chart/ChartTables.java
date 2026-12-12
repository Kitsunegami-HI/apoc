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
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The chart table (design doc: ark, voyages: the chart): using one opens the chart, the regions round the ark with
 * their biome, how much of each has been surveyed, the structures on the surveyed ground, and with apoc-raid each one's
 * tier and miasma; beside them the tank, the vote running, how long the ark still stays, and who is on the surface and
 * where corpses lie. There a player proposes where the ark goes next and votes ({@link Votes}). Fuel goes in by using it
 * on the table ({@code Fuel#refuel}). Anyone may use one, builder or not; the screen does what the server allows.
 */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class ChartTables {
    /** The biome in the middle of each region, as worked out once (it never changes): dimension, region size, region. */
    private static final Map<String, ResourceLocation> BIOMES = new HashMap<>();
    /** For the GameTests: corpses from this instead of the lib's query (there is no apoc-raid there); null for the query. */
    private static volatile @Nullable CorpseQuery testCorpses;

    private ChartTables() {}

    /** For the GameTests: corpses come from {@code corpses} as if apoc-raid provided them; null to go back to the lib's query. */
    public static void corpsesForTests(@Nullable CorpseQuery corpses) {
        testCorpses = corpses;
    }

    /** {@code player} used the table at {@code table}: opens the chart on their client, if it has apoc-ark to show it. */
    public static void open(ServerPlayer player, BlockPos table) {
        MinecraftServer server = player.server;
        LandingArea here = LandingArea.current(server).orElse(null);
        ServerLevel surface = here == null ? null : server.getLevel(here.surface());
        if (here == null || surface == null) {
            player.displayClientMessage(Component.translatable("apoc_ark.command.landing.none"), true);
            return;
        }
        if (player.connection == null || !player.connection.hasChannel(ChartPayloads.OpenChart.TYPE)) return;
        int radius = ArkConfig.chart().radius();
        PacketDistributor.sendToPlayer(player, new ChartPayloads.OpenChart(table, here.surface(), here.centerX(), here.centerZ(), RegionPos.sizeBlocks(),
                radius, ApocServices.present(RegionQuery.KEY), regions(surface, here.region(), radius)));
        PacketDistributor.sendToPlayer(player, status(player, table));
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
        if (whole) {
            open(player, table);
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
                        coverage > 0 ? structures.in(region) : List.of()));
            }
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
    static void onStopped(ServerStoppedEvent event) {
        BIOMES.clear();
    }
}
