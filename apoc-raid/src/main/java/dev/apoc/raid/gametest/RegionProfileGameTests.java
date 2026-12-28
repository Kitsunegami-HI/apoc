package dev.apoc.raid.gametest;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.director.Director;
import dev.apoc.raid.director.DirectorSettings;
import dev.apoc.raid.loot.ContainerTypes;
import dev.apoc.raid.loot.LootByValue;
import dev.apoc.raid.region.RegionProfile;
import dev.apoc.raid.region.RegionProfiles;
import dev.apoc.raid.region.RegionRules;
import dev.apoc.raid.region.RegionType;
import dev.apoc.raid.region.Regions;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Region types and region profiles: the types are a data-pack registry, the profiles load from data, each region gets
 * the profile its biome matches (or one pinned by hand), and the profile gives it its type, tier bonus, base miasma and
 * safe zone. The GameTest-only profile {@code apoc_raid:gametest/haven} (a biome no overworld has) is only ever pinned.
 */
@GameTestHolder(ApocRaid.MODID)
@PrefixGameTestTemplate(false)
public final class RegionProfileGameTests {
    private static final String EMPTY = "gametest/empty";
    private static final ResourceLocation WILDS = ApocRaid.id("wilds");
    private static final ResourceLocation FROZEN = ApocRaid.id("frozen");
    private static final ResourceLocation HAVEN = ApocRaid.id("gametest/haven");

    private RegionProfileGameTests() {}

    /** raid's region types are in the registry apoc:region_type, and its profiles load with their fields. */
    @GameTest(template = EMPTY)
    public static void typesAndProfilesLoad(GameTestHelper h) {
        Registry<RegionType> types = h.getLevel().registryAccess().registryOrThrow(RegionType.KEY);
        h.assertTrue(RegionType.KEY.location().equals(ResourceLocation.fromNamespaceAndPath("apoc", "region_type")),
                "the registry is " + RegionType.KEY.location());
        h.assertTrue(types.containsKey(WILDS) && types.containsKey(FROZEN) && types.containsKey(HAVEN), "region types missing: " + types.keySet());
        RegionProfile haven = RegionProfiles.LOADER.get(HAVEN).orElse(null);
        h.assertTrue(haven != null, "the GameTest profile did not load: " + RegionProfiles.LOADER.entries().keySet());
        h.assertTrue(haven.regionType().equals(HAVEN) && haven.tierBonus() == -2 && haven.loot() == 2 && haven.baseMiasma() == 30 && haven.safeZone()
                && haven.priority() == 50, "the GameTest profile read as " + haven);
        h.assertTrue(RegionProfiles.LOADER.get(WILDS).map(p -> p.biomes().isEmpty()).orElse(false), "the wilds profile is not a fallback");
        h.succeed();
    }

    /**
     * The best match for a biome: by id or tag, highest priority first, the fallback last; only profiles for the
     * dimension count.
     */
    @GameTest(template = EMPTY)
    public static void profilesMatchByBiome(GameTestHelper h) {
        Registry<Biome> biomes = h.getLevel().registryAccess().registryOrThrow(Registries.BIOME);
        Holder<Biome> plains = biomes.getHolderOrThrow(Biomes.PLAINS);
        Holder<Biome> snowy = biomes.getHolderOrThrow(Biomes.SNOWY_PLAINS);
        Holder<Biome> desert = biomes.getHolderOrThrow(Biomes.DESERT);
        List<Map.Entry<ResourceLocation, RegionProfile>> shipped = RegionProfiles.order(RegionProfiles.LOADER.entries());
        h.assertTrue(RegionProfiles.match(shipped, Level.OVERWORLD, plains, p -> 0, () -> 0).equals(Optional.of(WILDS)), "plains are not the wilds");
        h.assertTrue(RegionProfiles.match(shipped, Level.OVERWORLD, snowy, p -> 0, () -> 0).equals(Optional.of(FROZEN)), "snowy plains are not frozen");

        ResourceLocation hot = ApocRaid.id("test_hot"), any = ApocRaid.id("test_any"), nether = ApocRaid.id("test_nether");
        Map<ResourceLocation, RegionProfile> made = Map.of(
                hot, profile(List.of(new ExtraCodecs.TagOrElementLocation(Biomes.DESERT.location(), false)), List.of(), 5),
                any, profile(List.of(), List.of(), 0),
                nether, profile(List.of(new ExtraCodecs.TagOrElementLocation(ResourceLocation.withDefaultNamespace("is_overworld"), true)),
                        List.of(Level.NETHER.location()), 10));
        List<Map.Entry<ResourceLocation, RegionProfile>> ordered = RegionProfiles.order(made);
        h.assertTrue(ordered.get(0).getKey().equals(nether) && ordered.get(2).getKey().equals(any), "not ordered by priority: " + ordered);
        h.assertTrue(RegionProfiles.match(ordered, Level.OVERWORLD, desert, p -> 0, () -> 0).equals(Optional.of(hot)), "the desert did not get its own profile");
        h.assertTrue(RegionProfiles.match(ordered, Level.OVERWORLD, plains, p -> 0, () -> 0).equals(Optional.of(any)), "plains did not fall back");
        h.assertTrue(RegionProfiles.match(ordered, Level.NETHER, plains, p -> 0, () -> 0).equals(Optional.of(nether)), "a tag did not match in its dimension");
        h.assertTrue(RegionProfiles.match(List.of(), Level.OVERWORLD, plains, p -> 0, () -> 0).isEmpty(), "no profiles still gave one");
        h.succeed();
    }

    /** A region with enough town in it is a city, unless it is a snowy one; one with less, or none, is not. A profile that asks for no town does not look for any. */
    @GameTest(template = EMPTY)
    public static void aRegionThatIsMostlyTownIsACity(GameTestHelper h) {
        ResourceLocation city = ApocRaid.id("city");
        Registry<Biome> biomes = h.getLevel().registryAccess().registryOrThrow(Registries.BIOME);
        Holder<Biome> plains = biomes.getHolderOrThrow(Biomes.PLAINS), snowy = biomes.getHolderOrThrow(Biomes.SNOWY_PLAINS);
        List<Map.Entry<ResourceLocation, RegionProfile>> shipped = RegionProfiles.order(RegionProfiles.LOADER.entries());
        h.assertTrue(RegionProfiles.match(shipped, Level.OVERWORLD, plains, p -> 0, () -> 0.2).equals(Optional.of(city)), "a fifth of it town, it is no city");
        h.assertTrue(RegionProfiles.match(shipped, Level.OVERWORLD, plains, p -> 0, () -> 0.19).equals(Optional.of(WILDS)), "less of it town, it is a city");
        h.assertTrue(RegionProfiles.match(shipped, Level.OVERWORLD, snowy, p -> 0, () -> {
            throw new IllegalStateException("looked for a town");
        }).equals(Optional.of(FROZEN)), "with a town in it, snowy plains are not frozen");

        ServerLevel level = h.getLevel();
        RegionPos region = new RegionPos(9500, -9500);
        int half = new ChunkPos(region.center(0)).x;
        StandInTowns.with(c -> RegionPos.of(c).equals(region) && c.x < half, () -> {
            double share = RegionProfiles.townShare(level, region);
            h.assertTrue(Math.abs(share - 0.5) < 0.01, "half of it town, its share is " + share);
            h.assertTrue(RegionProfiles.townShare(level, region.offset(1, 0)) == 0, "the next region has a town");
            h.assertTrue(level.registryAccess().registryOrThrow(RegionType.KEY).containsKey(city), "no region type " + city);
            if (!RegionProfiles.biomeAt(level, region).is(Tags.Biomes.IS_SNOWY)) h.assertTrue(RegionQuery.get().at(level, region.center(64)).regionType().equals(Optional.of(city)), "a region half town is " + RegionQuery.get().at(level, region.center(64)));
        });
        h.succeed();
    }

    /**
     * A profile may ask for how much of the region is of its biomes, instead of what its centre is: with that much it has
     * it, whatever is in the middle, and with less it does not. A town goes before the land it is in, and a profile that
     * asks for no share has nobody look at the land.
     */
    @GameTest(template = EMPTY)
    public static void landIsWhatMuchOfTheRegionIs(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Registry<Biome> biomes = level.registryAccess().registryOrThrow(Registries.BIOME);
        Holder<Biome> plains = biomes.getHolderOrThrow(Biomes.PLAINS), desert = biomes.getHolderOrThrow(Biomes.DESERT), badlands = biomes.getHolderOrThrow(Biomes.BADLANDS);
        ResourceLocation dry = ApocRaid.id("test_dry"), city = ApocRaid.id("city");
        RegionProfile asks = new RegionProfile(dry, List.of(), List.of(new ExtraCodecs.TagOrElementLocation(Biomes.DESERT.location(), false), new ExtraCodecs.TagOrElementLocation(Biomes.BADLANDS.location(), false)),
                0.35, 0, -20, 1, 1, 20, false);
        h.assertTrue(RegionProfiles.share(List.of(plains, desert, badlands, plains), asks) == 0.5, "half of it dry, its share is " + RegionProfiles.share(List.of(plains, desert, badlands, plains), asks));
        h.assertTrue(RegionProfiles.share(List.of(), asks) == 0, "of no land there is a share");
        Map<ResourceLocation, RegionProfile> all = new HashMap<>(RegionProfiles.LOADER.entries());
        all.put(dry, asks);
        List<Map.Entry<ResourceLocation, RegionProfile>> ordered = RegionProfiles.order(all);
        h.assertTrue(RegionProfiles.match(ordered, Level.OVERWORLD, plains, p -> 0.35, () -> 0).equals(Optional.of(dry)), "enough of it dry, but not its middle, and it is not dry land");
        h.assertTrue(RegionProfiles.match(ordered, Level.OVERWORLD, desert, p -> 0.34, () -> 0).equals(Optional.of(WILDS)), "only its middle dry, and it is dry land");
        h.assertTrue(RegionProfiles.match(ordered, Level.OVERWORLD, desert, p -> 1, () -> 0.2).equals(Optional.of(city)), "a town on dry land is no city");
        h.assertTrue(RegionProfiles.match(RegionProfiles.order(Map.of(dry, profile(asks.biomes(), List.of(), 0))), Level.OVERWORLD, desert, p -> {
            throw new IllegalStateException("looked at the land");
        }, () -> 0).equals(Optional.of(dry)), "asking for no share, it does not go by the middle");

        // The land itself: this level is of one biome, whatever that is, and none of its chunks out there is made for it.
        RegionPos region = new RegionPos(9700, -9700);
        ChunkPos far = new ChunkPos(region.center(0));
        List<Holder<Biome>> land = RegionProfiles.biomes(level, region);
        h.assertTrue(land.size() == 64 && land.stream().allMatch(b -> b.equals(RegionProfiles.biomeAt(level, region))), "the land looked at is " + land);
        h.assertFalse(level.hasChunk(far.x, far.z), "looking at the land loaded it");
        h.succeed();
    }

    /** A region that is half sea is one, whatever is in its middle; half of it of the frozen seas, it is a frozen one, which is not the snow country. A town in it goes before, and so does snow in its middle. */
    @GameTest(template = EMPTY)
    public static void theSeasAreRegionsOfTheirOwn(GameTestHelper h) {
        Registry<Biome> biomes = h.getLevel().registryAccess().registryOrThrow(Registries.BIOME);
        Holder<Biome> plains = biomes.getHolderOrThrow(Biomes.PLAINS), snowy = biomes.getHolderOrThrow(Biomes.SNOWY_PLAINS), warm = biomes.getHolderOrThrow(Biomes.WARM_OCEAN), cold = biomes.getHolderOrThrow(Biomes.DEEP_COLD_OCEAN),
                frozen = biomes.getHolderOrThrow(Biomes.FROZEN_OCEAN), deep = biomes.getHolderOrThrow(Biomes.DEEP_FROZEN_OCEAN);
        ResourceLocation sea = ApocRaid.id("sea"), ice = ApocRaid.id("ice_sea");
        h.assertTrue(h.getLevel().registryAccess().registryOrThrow(RegionType.KEY).keySet().containsAll(List.of(sea, ice)), "a region type is missing");
        h.assertTrue(land(plains, 0, warm, cold, plains, plains).equals(Optional.of(sea)), "half sea, it is " + land(plains, 0, warm, cold, plains, plains));
        h.assertTrue(land(warm, 0, warm, plains, plains, plains).equals(Optional.of(WILDS)), "with sea only in its middle it is " + land(warm, 0, warm, plains, plains, plains));
        h.assertTrue(land(plains, 0, frozen, deep, plains, plains).equals(Optional.of(ice)), "half frozen sea, it is " + land(plains, 0, frozen, deep, plains, plains));
        h.assertTrue(land(frozen, 0, frozen, cold, cold, cold).equals(Optional.of(sea)), "with ice on a quarter of the sea it is " + land(frozen, 0, frozen, cold, cold, cold));
        h.assertTrue(land(frozen, 0.2, frozen, deep, deep, deep).equals(Optional.of(ApocRaid.id("city"))), "with a town by it it is " + land(frozen, 0.2, frozen, deep, deep, deep));
        h.assertTrue(land(snowy, 0, frozen, frozen, frozen, snowy).equals(Optional.of(FROZEN)), "with snow in its middle it is " + land(snowy, 0, frozen, frozen, frozen, snowy));
        h.succeed();
    }

    /** What the profiles raid brings make of a region with that in its middle, so much town, and these biomes all over it. */
    @SafeVarargs
    private static Optional<ResourceLocation> land(Holder<Biome> centre, double town, Holder<Biome>... all) {
        return RegionProfiles.match(RegionProfiles.order(RegionProfiles.LOADER.entries()), Level.OVERWORLD, centre, p -> RegionProfiles.share(List.of(all), p), () -> town);
    }

    /**
     * Pinned by hand, a profile gives a region its type, its tier bonus (tier 5 by distance, -2), its safe zone (the
     * director stays out) and its base miasma (where an empty region drifts to); cleared, the biome decides again.
     */
    @GameTest(template = EMPTY)
    public static void aPinnedProfileShapesTheRegion(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        RegionPos region = new RegionPos(9100, -9100);
        BlockPos centre = region.center(64);
        CommandSourceStack source = level.getServer().createCommandSourceStack().withLevel(level).withPosition(Vec3.atCenterOf(centre))
                .withPermission(2).withSuppressedOutput();
        var commands = level.getServer().getCommands().getDispatcher();
        try {
            Regions.add(level, region, -100, -100);
            h.assertTrue(commands.execute("apoc_raid region profile " + HAVEN, source) == 1, "/apoc_raid region profile failed");
            h.assertTrue(commands.execute("apoc_raid region profile apoc_raid:no_such_profile", source) == 0, "an unknown profile was pinned");
            RegionQuery.Info info = RegionQuery.get().at(level, centre);
            h.assertTrue(info.regionType().equals(Optional.of(HAVEN)), "the pinned profile's type is not the region's: " + info);
            h.assertTrue(info.tier() == 3, "tier 5 with a bonus of -2 came to " + info.tier());
            h.assertTrue(info.safeZone(), "the pinned profile's safe zone is not the region's");
            double there = budget(level, centre);
            DirectorSettings s = DirectorSettings.DEFAULT;
            h.assertTrue(Director.veto(true, s, level, EntityType.ZOMBIE, centre) == Director.Veto.SAFE_ZONE, "the director did not keep out");

            RegionRules rules = RaidConfig.regions();
            long now = Regions.now(level.getServer());
            float oneHour = Regions.stateAt(level, region, now + RegionRules.TICKS_PER_HOUR, rules).miasma();
            float tenHours = Regions.stateAt(level, region, now + 10 * RegionRules.TICKS_PER_HOUR, rules).miasma();
            h.assertTrue(Math.abs(oneHour - Math.min(30, rules.miasmaRecoveryPerHour())) < 0.01, "an hour on, miasma is " + oneHour);
            h.assertTrue(Math.abs(tenHours - 30) < 0.01, "ten hours on, miasma is " + tenHours + ", not the base of 30");

            h.assertTrue(commands.execute("apoc_raid region profile clear", source) == 1, "/apoc_raid region profile clear failed");
            info = RegionQuery.get().at(level, centre);
            h.assertTrue(!info.safeZone() && info.tier() == 5 && !info.regionType().equals(Optional.of(HAVEN)),
                    "with the pin cleared the region kept the profile: " + info);
            // Twice as much to find by the profile, though the region is of a lower tier with it.
            h.assertTrue(Math.abs(there - 2 * budget(level, centre)) < 1e-6 * there, "with twice the loot it is worth " + there + ", without " + budget(level, centre));
        } catch (CommandSyntaxException e) {
            throw new IllegalStateException(e);
        } finally {
            Regions.pin(level, region, Optional.empty());
        }
        h.succeed();
    }

    /** What a plain container is worth at {@code pos} in a region of the first tier. */
    private static double budget(ServerLevel level, BlockPos pos) {
        return LootByValue.budget(level, pos, ContainerTypes.get(ContainerTypes.DEFAULT).orElseThrow(), 1);
    }

    private static RegionProfile profile(List<ExtraCodecs.TagOrElementLocation> biomes, List<ResourceLocation> dimensions, int priority) {
        return new RegionProfile(ApocRaid.id("test"), dimensions, biomes, 0, 0, priority, 0, 1, 0, false);
    }
}
