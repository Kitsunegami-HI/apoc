package dev.apoc.ark.gametest;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.item.ArkItems;
import dev.apoc.ark.protect.FreeBuildZone;
import dev.apoc.ark.ship.ArkDimension;
import dev.apoc.ark.ship.ArkHull;
import dev.apoc.ark.ship.ArkPoint;
import dev.apoc.ark.ship.ArkQueryImpl;
import dev.apoc.ark.ship.ArkState;
import dev.apoc.lib.attach.TravelPermit;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.ArkQuery;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.dimension.LevelStem;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The ark's dimension. The GameTest server makes only the vanilla dimensions (it bakes its world from an empty set of
 * data-pack dimensions), so {@code apoc_ark:ark} is checked as data: its dimension type, biome and level stem as the
 * registries hold them, and the default config pointing at it. Batch {@value #SHIP} then stands the nether in for the
 * ark ({@code [ark] dimension} and {@code arkDimensions}), places the placeholder hull there and checks what runs on it:
 * the hull's points, {@link ArkQuery}, fire and lava, respawn points, the beacon, explosions. The GameTest server turns
 * {@code doFireTick} off; that batch turns it on. Tests that change blocks aboard work far from the hull, each at its
 * own spot, and clear up after themselves; each "nothing happens aboard" test has a twin showing the same setup does
 * burn in the overworld.
 */
@GameTestHolder(ApocArk.MODID)
@PrefixGameTestTemplate(false)
public final class ArkDimensionTests {
    private static final String ROOM = "gametest/room";
    static final String SHIP = "apoc_ark.ship";
    /**
     * Where the stand-in ark is anchored over the flat test overworld, and its landing area's half side: x and z from 0
     * to 512, the region the pod tests were written for. Pre-generation is off in the batch, so nothing is generated
     * behind the tests' backs; each test generates what it needs.
     */
    static final int ANCHOR = 256, LANDING_RADIUS = 256;
    /** Far out in the stand-in ark's sky (above the nether's roof), away from the hull: fire and lava tests build here. */
    private static final BlockPos FIRE_SPOT = new BlockPos(3000, 210, 3000);
    private static final BlockPos LAVA_SPOT = new BlockPos(3100, 210, 3000);
    private static final int FIRE_TICKS = 400;
    private static final int LAVA_TICKS = 300;

    private ArkDimensionTests() {}

    @BeforeBatch(batch = SHIP)
    public static void netherIsTheArk(ServerLevel level) {
        MinecraftServer server = level.getServer();
        ArkConfig.override(new ArkConfig.Rules(Set.of(Level.NETHER), false, true,
                List.of(new FreeBuildZone(Level.NETHER, 0, 0, 20))));
        ArkConfig.overrideShip(ArkConfig.Ship.DEFAULT.inDimension(Level.NETHER).over(Level.OVERWORLD, ANCHOR, ANCHOR, LANDING_RADIUS));
        ArkConfig.overridePregen(ArkConfig.Pregen.OFF);
        server.getGameRules().getRule(GameRules.RULE_DOFIRETICK).set(true, server);
        if (!ArkHull.place(server)) throw new IllegalStateException("could not place the hull in the stand-in ark");
    }

    @AfterBatch(batch = SHIP)
    public static void afterShip(ServerLevel level) {
        level.getServer().getGameRules().getRule(GameRules.RULE_DOFIRETICK).set(false, level.getServer());
        ArkConfig.overridePregen(null);
        ArkConfig.overrideShip(null);
        ArkConfig.override(null);
    }

    private static ServerLevel ark(GameTestHelper h) {
        ServerLevel ark = ArkDimension.level(h.getLevel().getServer());
        if (ark == null) throw new IllegalStateException("no ark dimension");
        return ark;
    }

    private static ArkState.Spot spot(GameTestHelper h, ArkPoint point) {
        return ArkState.get(h.getLevel().getServer()).spot(point).orElseThrow(() -> new IllegalStateException("no " + point.id()));
    }

    // ---- apoc_ark:ark itself, as data and default config.

    /**
     * Whatever the server config says (a run directory keeps its file from run to run, an M0 one with an empty
     * {@code arkDimensions}), the hull's dimension is an ark dimension. The defaults themselves are a unit test
     * ({@code ArkConfigTest}): this server may not be using them.
     */
    @GameTest(template = ROOM)
    public static void hullDimensionIsAlwaysTheArk(GameTestHelper h) {
        h.assertTrue(ArkConfig.rules().isArk(ArkConfig.ship().dimension()), "the hull's dimension is not an ark dimension");
        h.succeed();
    }

    @GameTest(template = ROOM)
    public static void arkDimensionIsWarmOpenSky(GameTestHelper h) {
        RegistryAccess registries = h.getLevel().registryAccess();
        DimensionType type = registries.registryOrThrow(Registries.DIMENSION_TYPE).get(ApocArk.id("ark"));
        h.assertTrue(type != null, "no dimension type apoc_ark:ark");
        h.assertTrue(type.hasSkyLight() && !type.hasCeiling(), "the ark has no open sky, so it cannot rain");
        h.assertTrue(type.bedWorks(), "beds explode on the ark (the infirmary's must work)");
        Biome biome = registries.registryOrThrow(Registries.BIOME).get(ApocArk.id("sky"));
        h.assertTrue(biome != null, "no biome apoc_ark:sky");
        BlockPos deck = ArkConfig.Ship.DEFAULT.hullCenter().above();
        h.assertTrue(biome.getPrecipitationAt(deck) == Biome.Precipitation.RAIN, "it does not rain on the ark");
        h.assertFalse(biome.coldEnoughToSnow(deck), "it snows on the ark");
        h.assertFalse(biome.shouldFreeze(h.getLevel(), deck), "water freezes on the ark");
        h.assertTrue(biome.getMobSettings().getMobs(MobCategory.MONSTER).isEmpty(), "monsters spawn on the ark");

        // The level stem: what a real server makes the dimension from.
        LevelStem stem = h.getLevel().getServer().getResourceManager().getResource(ApocArk.id("dimension/ark.json")).map(r -> {
            try (Reader reader = r.openAsReader()) {
                return LevelStem.CODEC.parse(RegistryOps.create(JsonOps.INSTANCE, registries), JsonParser.parseReader(reader)).getOrThrow();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }).orElse(null);
        h.assertTrue(stem != null, "no level stem data/apoc_ark/dimension/ark.json");
        h.assertTrue(stem.type().is(ApocArk.id("ark")), "the ark's level stem is not of type apoc_ark:ark");
        h.assertTrue(stem.generator().getBiomeSource().possibleBiomes().stream().allMatch(b -> b.is(ApocArk.id("sky"))),
                "the ark has biomes other than apoc_ark:sky");
        h.succeed();
    }

    // ---- The hull, in the stand-in ark.

    @GameTest(template = ROOM, batch = SHIP)
    public static void hullIsPlacedWithItsPoints(GameTestHelper h) {
        ServerLevel ark = ark(h);
        ArkState state = ArkState.get(h.getLevel().getServer());
        h.assertTrue(state.placedIn(Level.NETHER), "the hull was not placed in the stand-in ark");
        h.assertTrue(state.berths().size() == 2, "the hull has " + state.berths().size() + " ferry berths, not 2");
        for (ArkPoint point : ArkPoint.values()) {
            for (ArkState.Spot s : point == ArkPoint.BERTH ? state.berths() : List.of(spot(h, point))) {
                h.assertTrue(ark.getBlockState(s.pos()).isAir() && ark.getBlockState(s.pos().above()).isAir(),
                        point.id() + " at " + s.pos() + " is not somewhere to stand (its marker was left, or it is in a wall)");
                h.assertTrue(ark.getBlockState(s.pos().below()).isFaceSturdy(ark, s.pos().below(), Direction.UP),
                        point.id() + " at " + s.pos() + " has no floor");
            }
        }
        h.assertTrue(state.infirmary().isPresent(), "the hull has no infirmary bounds");
        BlockPos infirmary = spot(h, ArkPoint.INFIRMARY).pos();
        h.assertTrue(state.inInfirmary(Level.NETHER, infirmary), "the infirmary's point is outside its bounds");
        h.assertFalse(state.inInfirmary(Level.OVERWORLD, infirmary), "the infirmary's bounds hold in another dimension");
        h.assertFalse(state.inInfirmary(Level.NETHER, spot(h, ArkPoint.ARRIVALS).pos()), "the arrivals hall counts as the infirmary");
        h.assertTrue(bedIn(ark, state).isPresent(), "there is no bed in the infirmary");
        h.succeed();
    }

    @GameTest(template = ROOM, batch = SHIP)
    public static void arkQueryAnswersFromTheHull(GameTestHelper h) {
        h.assertTrue(ApocServices.present(ArkQuery.KEY), "apoc-ark does not provide ArkQuery");
        ArkQuery query = ArkQuery.get();
        var server = h.getLevel().getServer();
        h.assertTrue(query.arkRegion(server).equals(Optional.of(RegionPos.of(new BlockPos(ANCHOR, 0, ANCHOR)))),
                "the ark's region is not the one its anchor is in: " + query.arkRegion(server));
        Optional<GlobalPos> anchorage = query.anchorage(server);
        h.assertTrue(anchorage.isPresent() && anchorage.get().dimension() == ArkConfig.ship().surface()
                        && anchorage.get().pos().getX() == ANCHOR && anchorage.get().pos().getZ() == ANCHOR,
                "the anchorage is not the anchor on the surface: " + anchorage);
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        h.assertTrue(query.returnPoint(player, ArkQuery.Return.EXTRACTED).equals(Optional.of(GlobalPos.of(ArkDimension.key(), spot(h, ArkPoint.ARRIVALS).pos()))),
                "an extraction does not come back to the arrivals hall");
        h.assertTrue(query.returnPoint(player, ArkQuery.Return.INFECTED).equals(Optional.of(GlobalPos.of(ArkDimension.key(), spot(h, ArkPoint.QUARANTINE).pos()))),
                "the infected do not come back to the quarantine deck");
        h.assertTrue(query.returnPoint(player, ArkQuery.Return.CASUALTY).equals(Optional.of(GlobalPos.of(ArkDimension.key(), spot(h, ArkPoint.INFIRMARY).pos()))),
                "casualties do not come back to the infirmary");
        // With no player to ask for (lib 1.27.0: a companion brought aboard on her own), the same points.
        for (ArkQuery.Return reason : ArkQuery.Return.values()) {
            h.assertTrue(query.returnPoint(server, reason).equals(query.returnPoint(player, reason)),
                    "with no player, " + reason.getSerializedName() + " comes back to " + query.returnPoint(server, reason) + ", a player to " + query.returnPoint(player, reason));
        }
        h.assertTrue(query.moduleAvailable(server, ArkQueryImpl.POD_BAY), "the pod bay is not available");
        h.assertTrue(query.moduleAvailable(server, ArkQueryImpl.INFIRMARY), "the infirmary is not available");
        h.assertFalse(query.moduleAvailable(server, ApocArk.id("no_such_module")), "an unknown module is available");
        // lib 1.30.0: the ark's dimensions are aboard (here the nether stands in), the surface is not.
        h.assertTrue(query.aboard(server.getLevel(Level.NETHER)), "the stand-in ark is not aboard");
        h.assertFalse(query.aboard(h.getLevel()), "the overworld is aboard");
        h.succeed();
    }

    // ---- Fire and lava.

    /** Fire on a plank, planks all round it: aboard, nothing burns away, nothing else catches, and the fire goes out. */
    @GameTest(template = ROOM, batch = SHIP)
    public static void fireDoesNotSpreadAboard(GameTestHelper h) {
        ServerLevel ark = ark(h);
        BlockPos fire = FIRE_SPOT;
        try {
            buildPyre(ark, fire);
            burn(ark, fire, FIRE_TICKS);
            h.assertTrue(planksLeft(ark, fire) == PYRE_PLANKS, "fire burned planks away aboard");
            h.assertTrue(firesAround(ark, fire) == 0, "fire spread aboard, or never went out");
        } finally {
            clear(ark, fire);
        }
        h.succeed();
    }

    /** The same pyre in the overworld burns: the test above would catch fire spreading. */
    @GameTest(template = ROOM, batch = SHIP)
    public static void fireSpreadsOffTheArk(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos fire = h.absolutePos(new BlockPos(3, 2, 3));
        buildPyre(level, fire);
        burn(level, fire, FIRE_TICKS);
        h.assertTrue(planksLeft(level, fire) < PYRE_PLANKS || firesAround(level, fire) > 1, "the pyre did not burn in the overworld");
        clear(level, fire);
        h.succeed();
    }

    @GameTest(template = ROOM, batch = SHIP)
    public static void lavaLightsNothingAboard(GameTestHelper h) {
        ServerLevel ark = ark(h);
        BlockPos lava = LAVA_SPOT;
        try {
            buildLavaPit(ark, lava);
            int fires = heat(ark, lava, LAVA_TICKS);
            h.assertTrue(fires == 0, "lava lit " + fires + " fires aboard");
        } finally {
            clear(ark, lava);
        }
        h.succeed();
    }

    @GameTest(template = ROOM, batch = SHIP)
    public static void lavaLightsPlanksOffTheArk(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos lava = h.absolutePos(new BlockPos(3, 2, 3));
        buildLavaPit(level, lava);
        int fires = heat(level, lava, LAVA_TICKS);
        clear(level, lava);
        h.assertTrue(fires > 0, "lava lit nothing in the overworld");
        h.succeed();
    }

    // ---- Respawn points and the beacon.

    @GameTest(template = ROOM, batch = SHIP)
    public static void onlyInfirmaryBedsSetSpawn(GameTestHelper h) {
        ServerLevel ark = ark(h);
        ArkState state = ArkState.get(h.getLevel().getServer());
        BlockPos bed = bedIn(ark, state).orElseThrow(() -> new IllegalStateException("no bed in the infirmary"));
        BlockPos hall = spot(h, ArkPoint.ARRIVALS).pos();
        ServerPlayer player = h.makeMockServerPlayerInLevel();

        player.setRespawnPosition(ArkDimension.key(), hall, 0, false, false);
        h.assertTrue(player.getRespawnPosition() == null, "a bed outside the infirmary set a respawn point aboard");
        player.setRespawnPosition(ArkDimension.key(), bed, 0, false, false);
        h.assertTrue(bed.equals(player.getRespawnPosition()) && player.getRespawnDimension() == ArkDimension.key(),
                "the infirmary's bed did not set the respawn point");
        player.setRespawnPosition(ArkDimension.key(), hall, 0, true, false);
        h.assertTrue(hall.equals(player.getRespawnPosition()), "a forced respawn point (/spawnpoint) was refused aboard");
        BlockPos below = h.absolutePos(new BlockPos(3, 1, 3));
        player.setRespawnPosition(Level.OVERWORLD, below, 0, false, false);
        h.assertTrue(below.equals(player.getRespawnPosition()), "a bed off the ark was refused");
        h.succeed();
    }

    @GameTest(template = ROOM, batch = SHIP)
    public static void beaconTakesPlayerAboard(GameTestHelper h) {
        ServerLevel ark = ark(h);
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ArkItems.ARK_BEACON.get()));
        player.getMainHandItem().use(h.getLevel(), player, InteractionHand.MAIN_HAND);
        BlockPos hall = spot(h, ArkPoint.ARRIVALS).pos();
        h.assertTrue(player.level() == ark, "the beacon did not take the player aboard");
        h.assertTrue(player.blockPosition().equals(hall), "the beacon did not bring the player to the arrivals hall but " + player.blockPosition());
        h.assertFalse(TravelPermit.holds(player, ArkDimension.key()), "the beacon's permit outlived the trip");
        h.assertTrue(player.getCooldowns().isOnCooldown(ArkItems.ARK_BEACON.get()), "the beacon has no cooldown");
        h.succeed();
    }

    /** Explosions on the hull break nothing (block protection, here in the real ark rather than a stand-in). */
    @GameTest(template = ROOM, batch = SHIP)
    public static void explosionOnTheHullBreaksNothing(GameTestHelper h) {
        ServerLevel ark = ark(h);
        BlockPos center = ArkConfig.ship().hullCenter();
        BlockPos deck = center.offset(24, 0, 0);
        BlockState before = ark.getBlockState(deck);
        h.assertFalse(before.isAir(), "no deck 24 blocks east of the hull's centre");
        ark.explode(null, deck.getX() + 0.5, deck.getY() + 1, deck.getZ() + 0.5, 4, Level.ExplosionInteraction.TNT);
        h.assertTrue(ark.getBlockState(deck) == before, "an explosion broke the hull's deck");
        h.succeed();
    }

    // ---- Helpers.

    private static final int PYRE_PLANKS = 9 + 4 + 4;

    /** Fire on the middle of a 3 by 3 plank floor, with a plank pillar beside it and a stone roof against rain. */
    private static void buildPyre(ServerLevel level, BlockPos fire) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) level.setBlock(fire.offset(dx, -1, dz), Blocks.OAK_PLANKS.defaultBlockState(), 3);
        }
        for (int dy = 0; dy < 4; dy++) {
            level.setBlock(fire.offset(1, dy, 0), Blocks.OAK_PLANKS.defaultBlockState(), 3);
            level.setBlock(fire.offset(-1, dy, 0), Blocks.OAK_PLANKS.defaultBlockState(), 3);
        }
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) level.setBlock(fire.offset(dx, 5, dz), Blocks.STONE.defaultBlockState(), 3);
        }
        level.setBlock(fire, Blocks.FIRE.defaultBlockState(), 3);
    }

    /** Ticks the fire at {@code fire} and any fire it spreads to, {@code ticks} times, with a fixed seed. */
    private static void burn(ServerLevel level, BlockPos fire, int ticks) {
        RandomSource random = RandomSource.create(42);
        for (int t = 0; t < ticks; t++) {
            for (BlockPos p : BlockPos.betweenClosed(fire.offset(-2, -1, -2), fire.offset(2, 4, 2))) {
                BlockState s = level.getBlockState(p);
                if (s.is(Blocks.FIRE)) s.tick(level, p.immutable(), random);
            }
        }
    }

    private static int planksLeft(ServerLevel level, BlockPos fire) {
        int n = 0;
        for (BlockPos p : BlockPos.betweenClosed(fire.offset(-2, -1, -2), fire.offset(2, 4, 2))) {
            if (level.getBlockState(p).is(Blocks.OAK_PLANKS)) n++;
        }
        return n;
    }

    private static int firesAround(ServerLevel level, BlockPos fire) {
        int n = 0;
        for (BlockPos p : BlockPos.betweenClosed(fire.offset(-2, -1, -2), fire.offset(2, 4, 2))) {
            if (level.getBlockState(p).is(Blocks.FIRE)) n++;
        }
        return n;
    }

    /** A lava source sunk in stone, ringed by planks level with it and open to the air above. */
    private static void buildLavaPit(ServerLevel level, BlockPos lava) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                level.setBlock(lava.offset(dx, -1, dz), Blocks.STONE.defaultBlockState(), 3);
                if (dx != 0 || dz != 0) level.setBlock(lava.offset(dx, 0, dz), Blocks.OAK_PLANKS.defaultBlockState(), 3);
            }
        }
        level.setBlock(lava, Blocks.LAVA.defaultBlockState(), 3);
    }

    /** Random-ticks the lava {@code ticks} times with a fixed seed; counts the fires it lit (and puts them out). */
    private static int heat(ServerLevel level, BlockPos lava, int ticks) {
        RandomSource random = RandomSource.create(7);
        int fires = 0;
        for (int t = 0; t < ticks; t++) {
            level.getFluidState(lava).randomTick(level, lava, random);
            for (BlockPos p : BlockPos.betweenClosed(lava.offset(-2, 0, -2), lava.offset(2, 3, 2))) {
                if (level.getBlockState(p).is(Blocks.FIRE)) {
                    fires++;
                    level.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
                }
            }
        }
        return fires;
    }

    private static void clear(ServerLevel level, BlockPos at) {
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-2, -1, -2), at.offset(2, 5, 2))) {
            level.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
        }
    }

    /** The head of a bed inside the infirmary. */
    private static Optional<BlockPos> bedIn(ServerLevel ark, ArkState state) {
        return state.infirmary().flatMap(box -> {
            for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
                BlockState s = ark.getBlockState(p);
                if (s.getBlock() instanceof BedBlock && s.getValue(BedBlock.PART) == BedPart.HEAD) return Optional.of(p.immutable());
            }
            return Optional.empty();
        });
    }
}
