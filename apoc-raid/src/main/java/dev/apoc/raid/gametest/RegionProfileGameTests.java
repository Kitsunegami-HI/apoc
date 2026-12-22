package dev.apoc.raid.gametest;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.director.Director;
import dev.apoc.raid.director.DirectorSettings;
import dev.apoc.raid.region.RegionProfile;
import dev.apoc.raid.region.RegionProfiles;
import dev.apoc.raid.region.RegionRules;
import dev.apoc.raid.region.RegionType;
import dev.apoc.raid.region.Regions;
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
        h.assertTrue(haven.regionType().equals(HAVEN) && haven.tierBonus() == -2 && haven.baseMiasma() == 30 && haven.safeZone()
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
        h.assertTrue(RegionProfiles.match(shipped, Level.OVERWORLD, plains, () -> 0).equals(Optional.of(WILDS)), "plains are not the wilds");
        h.assertTrue(RegionProfiles.match(shipped, Level.OVERWORLD, snowy, () -> 0).equals(Optional.of(FROZEN)), "snowy plains are not frozen");

        ResourceLocation hot = ApocRaid.id("test_hot"), any = ApocRaid.id("test_any"), nether = ApocRaid.id("test_nether");
        Map<ResourceLocation, RegionProfile> made = Map.of(
                hot, profile(List.of(new ExtraCodecs.TagOrElementLocation(Biomes.DESERT.location(), false)), List.of(), 5),
                any, profile(List.of(), List.of(), 0),
                nether, profile(List.of(new ExtraCodecs.TagOrElementLocation(ResourceLocation.withDefaultNamespace("is_overworld"), true)),
                        List.of(Level.NETHER.location()), 10));
        List<Map.Entry<ResourceLocation, RegionProfile>> ordered = RegionProfiles.order(made);
        h.assertTrue(ordered.get(0).getKey().equals(nether) && ordered.get(2).getKey().equals(any), "not ordered by priority: " + ordered);
        h.assertTrue(RegionProfiles.match(ordered, Level.OVERWORLD, desert, () -> 0).equals(Optional.of(hot)), "the desert did not get its own profile");
        h.assertTrue(RegionProfiles.match(ordered, Level.OVERWORLD, plains, () -> 0).equals(Optional.of(any)), "plains did not fall back");
        h.assertTrue(RegionProfiles.match(ordered, Level.NETHER, plains, () -> 0).equals(Optional.of(nether)), "a tag did not match in its dimension");
        h.assertTrue(RegionProfiles.match(List.of(), Level.OVERWORLD, plains, () -> 0).isEmpty(), "no profiles still gave one");
        h.succeed();
    }

    /** A region with enough town in it is a city, unless it is a snowy one; one with less, or none, is not. A profile that asks for no town does not look for any. */
    @GameTest(template = EMPTY)
    public static void aRegionThatIsMostlyTownIsACity(GameTestHelper h) {
        ResourceLocation city = ApocRaid.id("city");
        Registry<Biome> biomes = h.getLevel().registryAccess().registryOrThrow(Registries.BIOME);
        Holder<Biome> plains = biomes.getHolderOrThrow(Biomes.PLAINS), snowy = biomes.getHolderOrThrow(Biomes.SNOWY_PLAINS);
        List<Map.Entry<ResourceLocation, RegionProfile>> shipped = RegionProfiles.order(RegionProfiles.LOADER.entries());
        h.assertTrue(RegionProfiles.match(shipped, Level.OVERWORLD, plains, () -> 0.2).equals(Optional.of(city)), "a fifth of it town, it is no city");
        h.assertTrue(RegionProfiles.match(shipped, Level.OVERWORLD, plains, () -> 0.19).equals(Optional.of(WILDS)), "less of it town, it is a city");
        h.assertTrue(RegionProfiles.match(shipped, Level.OVERWORLD, snowy, () -> {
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
        } catch (CommandSyntaxException e) {
            throw new IllegalStateException(e);
        } finally {
            Regions.pin(level, region, Optional.empty());
        }
        h.succeed();
    }

    private static RegionProfile profile(List<ExtraCodecs.TagOrElementLocation> biomes, List<ResourceLocation> dimensions, int priority) {
        return new RegionProfile(ApocRaid.id("test"), dimensions, biomes, 0, priority, 0, 0, false);
    }
}
