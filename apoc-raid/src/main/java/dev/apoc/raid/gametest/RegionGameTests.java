package dev.apoc.raid.gametest;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.event.RegionImpactEvent;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.lib.region.SurgePhase;
import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.region.RegionProfile;
import dev.apoc.raid.region.RegionProfiles;
import dev.apoc.raid.region.RegionRules;
import dev.apoc.raid.region.RegionState;
import dev.apoc.raid.region.RegionStore;
import dev.apoc.raid.region.Regions;
import java.util.Optional;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Region state, through what other mods see ({@link RegionQuery}, {@link RegionImpactEvent}, {@link NoiseEvent}) and the
 * once-a-second look at where players stand. Each test works on regions of its own, far out where no test structure
 * stands, and first takes them back to nothing, so what earlier tests or runs left there does not count.
 */
@GameTestHolder(ApocRaid.MODID)
@PrefixGameTestTemplate(false)
public final class RegionGameTests {
    private static final String EMPTY = "gametest/empty";

    private RegionGameTests() {}

    /** A region far from 0,0 (tier 5) that only one test uses. */
    private static RegionPos farRegion(int n) {
        return new RegionPos(9000 + n, -9000);
    }

    private static void clear(ServerLevel level, RegionPos region) {
        Regions.add(level, region, -100, -100);
    }

    /** raid provides RegionQuery: what it reports is the region's state; other dimensions are neutral. */
    @GameTest(template = EMPTY)
    public static void raidAnswersRegionQuery(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        h.assertTrue(ApocServices.present(RegionQuery.KEY), "raid does not provide RegionQuery");
        RegionPos region = farRegion(0);
        clear(level, region);
        Regions.add(level, region, 20, 30);
        RegionQuery.Info info = RegionQuery.get().at(level, region.center(64));
        RegionRules rules = RaidConfig.regions();
        float miasma = (float) (20 + 30 * rules.miasmaPerDepletion());
        h.assertTrue(Math.abs(info.miasma() - miasma) < 0.01, "miasma " + info.miasma() + ", expected " + miasma);
        h.assertTrue(Math.abs(info.depletion() - 30) < 0.01, "depletion " + info.depletion() + ", expected 30");
        h.assertTrue(info.tier() == 5, "a region " + region.center(0).toShortString() + " away from 0,0 is tier " + info.tier());
        h.assertTrue(info.surge() == SurgePhase.CALM && !info.safeZone(), "unexpected " + info);
        // Worked out here from the profiles and the biome, not through the code under test.
        Optional<ResourceLocation> expected = RegionProfiles.match(RegionProfiles.order(RegionProfiles.LOADER.entries()), level.dimension(),
                RegionProfiles.biomeAt(level, region), p -> 0, () -> 0);
        h.assertTrue(expected.isPresent() && RegionProfiles.idOf(level, region).equals(expected),
                "the region's profile is " + RegionProfiles.idOf(level, region) + ", its biome matches " + expected);
        h.assertTrue(info.regionType().equals(expected.flatMap(RegionProfiles.LOADER::get).map(RegionProfile::regionType)),
                "the region type is not its profile's: " + info);
        h.assertFalse(RegionProfiles.biomeAt(level, region).is(Tags.Biomes.IS_CAVE), "a region was sampled in a cave biome");
        RegionState stored = Regions.store(level).get(region);
        h.assertTrue(stored != null && info.epoch() == Regions.epoch(level.getServer(), stored.at(Regions.now(level.getServer()),
                rules, 0)), "epoch " + info.epoch() + " is not the region's");
        // The same block in a dimension that is not cut into regions.
        ServerLevel nether = level.getServer().getLevel(Level.NETHER);
        h.assertTrue(nether != null && RegionQuery.get().at(nether, region.center(64)).equals(RegionQuery.Info.NEUTRAL),
                "the nether is not neutral");
        h.succeed();
    }

    /** RegionImpactEvent adds depletion and miasma (depletion bringing miasma with it), kept within 0-100. */
    @GameTest(template = EMPTY)
    public static void impactsChangeTheRegion(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        RegionPos region = farRegion(1);
        clear(level, region);
        RegionImpactEvent.post(level, region, 10, 4, ApocRaid.id("gametest"));
        RegionQuery.Info info = RegionQuery.get().at(level, region.center(64));
        float miasma = (float) (4 + 10 * RaidConfig.regions().miasmaPerDepletion());
        h.assertTrue(Math.abs(info.depletion() - 10) < 0.01 && Math.abs(info.miasma() - miasma) < 0.01,
                "after the impact: depletion " + info.depletion() + ", miasma " + info.miasma());
        RegionImpactEvent.post(level, region, 500, 500, ApocRaid.id("gametest"));
        info = RegionQuery.get().at(level, region.center(64));
        h.assertTrue(info.depletion() == 100 && info.miasma() == 100, "not capped at 100: " + info);
        RegionImpactEvent.post(level, region, -500, -500, ApocRaid.id("gametest"));
        info = RegionQuery.get().at(level, region.center(64));
        h.assertTrue(info.depletion() == 0 && info.miasma() == 0, "not floored at 0: " + info);
        // Nothing is kept for a dimension that is not cut into regions.
        ServerLevel nether = level.getServer().getLevel(Level.NETHER);
        RegionImpactEvent.post(nether, region, 10, 10, ApocRaid.id("gametest"));
        h.assertTrue(Regions.store(nether).get(region) == null, "the nether kept a region state");
        h.succeed();
    }

    /** A player-side noise raises the miasma of the region it is made in by its loudness. */
    @GameTest(template = EMPTY)
    public static void noiseRaisesMiasma(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        RegionPos region = farRegion(2);
        clear(level, region);
        NoiseEvent.post(level, Vec3.atCenterOf(region.center(64)), 1000, ApocRaid.id("gametest"), null);
        float expected = (float) (1000 * RaidConfig.regions().miasmaPerNoise());
        float miasma = RegionQuery.get().at(level, region.center(64)).miasma();
        h.assertTrue(Math.abs(miasma - expected) < 0.01, "a noise of 1000 left miasma at " + miasma + ", expected " + expected);
        h.succeed();
    }

    /**
     * Once a second the regions players stand in are marked occupied, and active time runs while anyone is online. (That
     * the region empties again when they leave is a unit test: other tests' players may stand in the same region.)
     */
    @GameTest(template = EMPTY, timeoutTicks = 60)
    public static void playersOccupyTheirRegion(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer player = RaidTestPlayers.neutral(h.makeMockServerPlayerInLevel());
        Vec3 at = h.absoluteVec(new Vec3(1, 1, 1));
        player.moveTo(at.x, at.y, at.z);
        long region = RegionPos.of(player.blockPosition()).asLong();
        long started = Regions.now(level.getServer());
        h.succeedWhen(() -> {
            h.assertTrue(Regions.store(level).occupied().contains(region), "the player's region is not marked occupied");
            h.assertTrue(Regions.now(level.getServer()) > started, "active time stood still with a player online");
            level.getServer().getPlayerList().remove(player);
        });
    }

    /** Only the players' side raises miasma with noise: a zombie's noise does not, a player's does. */
    @GameTest(template = EMPTY)
    public static void monstersNoiseLeavesMiasmaAlone(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        RegionPos region = farRegion(6);
        clear(level, region);
        Zombie zombie = h.spawn(EntityType.ZOMBIE, new BlockPos(1, 1, 1));
        ServerPlayer player = RaidTestPlayers.neutral(h.makeMockServerPlayerInLevel());
        try {
            Vec3 at = Vec3.atCenterOf(region.center(64));
            NoiseEvent.post(level, at, 1000, ApocRaid.id("gametest"), zombie);
            h.assertTrue(RegionQuery.get().at(level, region.center(64)).miasma() == 0, "a zombie's noise raised miasma");
            NoiseEvent.post(level, at, 1000, ApocRaid.id("gametest"), player);
            h.assertTrue(RegionQuery.get().at(level, region.center(64)).miasma() > 0, "a player's noise did not raise miasma");
        } finally {
            zombie.discard();
            level.getServer().getPlayerList().remove(player);
        }
        h.succeed();
    }

    /** A noise or an impact that is not a finite number changes nothing, and the dimension's states still save. */
    @GameTest(template = EMPTY)
    public static void notANumberChangesNothing(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        RegionPos region = farRegion(5);
        clear(level, region);
        Regions.add(level, region, 7, 3);
        RegionQuery.Info before = RegionQuery.get().at(level, region.center(64));
        NoiseEvent.post(level, Vec3.atCenterOf(region.center(64)), Float.NaN, ApocRaid.id("gametest"), null);
        NoiseEvent.post(level, Vec3.atCenterOf(region.center(64)), Float.POSITIVE_INFINITY, ApocRaid.id("gametest"), null);
        RegionImpactEvent.post(level, region, Float.NaN, Float.NaN, ApocRaid.id("gametest"));
        RegionImpactEvent.post(level, region, 1, Float.NaN, ApocRaid.id("gametest"));
        RegionQuery.Info after = RegionQuery.get().at(level, region.center(64));
        h.assertTrue(after.miasma() == before.miasma() && after.depletion() == before.depletion(),
                "a value that is not a number changed the region: " + before + " -> " + after);
        h.assertTrue(Regions.store(level).save(new CompoundTag(), level.registryAccess()).getList("regions", 10).size() == Regions.store(level).size(),
                "not every region state was written");
        h.succeed();
    }

    /** The states are the dimension's saved data, so they are kept with the world. */
    @GameTest(template = EMPTY)
    public static void statesAreKeptWithTheWorld(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        RegionPos region = farRegion(3);
        Regions.add(level, region, 1, 1);
        RegionStore saved = level.getDataStorage().computeIfAbsent(RegionStore.factory(), RegionStore.ID);
        h.assertTrue(saved == Regions.store(level), "the region states are not the level's saved data");
        h.assertTrue(saved.isDirty() && saved.get(region) != null, "a changed region is not marked to be saved");
        h.succeed();
    }

    /** {@code /apoc_raid region} shows a region and {@code region add} changes it; outside region dimensions both refuse. */
    @GameTest(template = EMPTY)
    public static void regionCommand(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        RegionPos region = farRegion(4);
        clear(level, region);
        BlockPos centre = region.center(64);
        CommandSourceStack source = level.getServer().createCommandSourceStack().withLevel(level).withPosition(Vec3.atCenterOf(centre))
                .withPermission(2).withSuppressedOutput();
        try {
            var commands = level.getServer().getCommands().getDispatcher();
            h.assertTrue(commands.execute("apoc_raid region", source) == 1, "/apoc_raid region failed");
            h.assertTrue(commands.execute("apoc_raid region add depletion 8", source) == 1, "/apoc_raid region add failed");
            h.assertTrue(Math.abs(RegionQuery.get().at(level, centre).depletion() - 8) < 0.01, "/apoc_raid region add did not add 8 depletion");
            ServerLevel nether = level.getServer().getLevel(Level.NETHER);
            h.assertTrue(commands.execute("apoc_raid region", source.withLevel(nether)) == 0, "/apoc_raid region worked in the nether");
        } catch (CommandSyntaxException e) {
            throw new IllegalStateException(e);
        }
        h.succeed();
    }
}
