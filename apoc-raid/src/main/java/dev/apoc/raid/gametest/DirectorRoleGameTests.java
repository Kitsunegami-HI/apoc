package dev.apoc.raid.gametest;

import dev.apoc.lib.region.RegionPos;
import dev.apoc.lib.region.SurgePhase;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.director.Director;
import dev.apoc.raid.director.DirectorIndex;
import dev.apoc.raid.director.DirectorRoles;
import dev.apoc.raid.director.DirectorSettings;
import dev.apoc.raid.director.SpawnPool;
import dev.apoc.raid.region.Regions;
import dev.apoc.raid.surge.Surges;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The director's M1 rules: entries by surge phase and by indoors or outdoors, roles drawn by share with a cap per
 * region on elites, and pools chosen by the region's profile (through its type). Distances are shrunk to the arena (3-7
 * blocks), as in {@link DirectorGameTests}; each test has a batch of its own.
 */
@GameTestHolder(ApocRaid.MODID)
@PrefixGameTestTemplate(false)
public final class DirectorRoleGameTests {
    private static final String ARENA = "gametest/arena";
    private static final double CENTRE = 8.5;
    private static final ResourceLocation SKELETON = ResourceLocation.withDefaultNamespace("skeleton");
    private static final ResourceLocation ZOMBIE = ResourceLocation.withDefaultNamespace("zombie");
    /** In {@code #apoc:elite} for the GameTests, through {@code #apoc_raid:gametest/elite}. */
    private static final ResourceLocation STRAY = ResourceLocation.withDefaultNamespace("stray");

    private DirectorRoleGameTests() {}

    private static List<SpawnPool> pool(SpawnPool.Entry entry) {
        return List.of(new SpawnPool(List.of(), List.of(), 1, 5, List.of(entry)));
    }

    /** Looks at the player's cluster {@code looks} times with a big budget, gathering what came. */
    private static List<Mob> looks(GameTestHelper h, ServerPlayer player, List<SpawnPool> pools, int looks, DirectorRoles roles) {
        ServerLevel level = h.getLevel();
        DirectorSettings s = settings();
        List<Mob> spawned = new ArrayList<>();
        for (int i = 0; i < looks; i++) {
            spawned.addAll(Director.evaluate(level, List.of(player), s, pools, level.getRandom(), s.maxSpawnsPerEvaluation(), 0, roles));
        }
        return spawned;
    }

    /** No more elites in a region than its cap, however big the budget; plain monsters are not held back by it. */
    @GameTest(template = ARENA, batch = "director_elites")
    public static void elitesStopAtTheirCap(GameTestHelper h) {
        ServerPlayer player = playerAt(h);
        List<Mob> spawned = new ArrayList<>();
        try {
            DirectorRoles roles = DirectorRoles.DEFAULT;
            List<Mob> elites = looks(h, player, pool(SpawnPool.Entry.of(SKELETON, 1).withRole(SpawnPool.Role.ELITE)), 6, roles);
            spawned.addAll(elites);
            Map<RegionPos, Integer> byRegion = new HashMap<>();
            for (Mob m : elites) {
                h.assertTrue(DirectorIndex.is(m, SpawnPool.Role.ELITE), "an elite entry's monster is not marked elite");
                byRegion.merge(RegionPos.of(m.blockPosition()), 1, Integer::sum);
            }
            h.assertTrue(!elites.isEmpty(), "no elite came at all");
            h.assertTrue(byRegion.values().stream().allMatch(n -> n <= roles.elitesPerRegion()),
                    "more elites in a region than its cap of " + roles.elitesPerRegion() + ": " + byRegion);
            List<Mob> plain = looks(h, player, pool(SpawnPool.Entry.of(SKELETON, 1)), 2, roles);
            spawned.addAll(plain);
            h.assertTrue(!plain.isEmpty(), "the elites' cap held back plain monsters too");
            for (Mob m : plain) h.assertFalse(DirectorIndex.is(m, SpawnPool.Role.ELITE), "a main entry's monster is marked elite");
        } finally {
            cleanUp(h, player, spawned);
        }
        h.succeed();
    }

    /** An entry for the waves comes only while the surge's waves are on. */
    @GameTest(template = ARENA, batch = "director_surge_entries")
    public static void waveEntriesComeOnlyInTheWaves(GameTestHelper h) {
        ServerPlayer player = playerAt(h);
        List<Mob> spawned = new ArrayList<>();
        List<SpawnPool> waves = pool(SpawnPool.Entry.of(SKELETON, 1).when(List.of(SurgePhase.WAVE), SpawnPool.Indoor.ANY));
        try {
            Surges.force(h.getLevel().getServer(), SurgePhase.CALM);
            spawned.addAll(looks(h, player, waves, 2, DirectorRoles.DEFAULT));
            h.assertTrue(spawned.isEmpty(), "an entry for the waves came in the calm");
            Surges.force(h.getLevel().getServer(), SurgePhase.WAVE);
            spawned.addAll(looks(h, player, waves, 3, DirectorRoles.DEFAULT));
            h.assertTrue(!spawned.isEmpty(), "an entry for the waves did not come in the waves");
        } finally {
            Surges.force(h.getLevel().getServer(), SurgePhase.CALM);
            cleanUp(h, player, spawned);
        }
        h.succeed();
    }

    /**
     * Under a roof over the whole arena (higher than the director looks, so nothing stands on it), an outdoors entry finds
     * no spot and an indoors one does; with the roof gone, the outdoors one comes.
     */
    @GameTest(template = ARENA, batch = "director_indoor", skyAccess = true)
    public static void indoorEntriesKeepToTheirPlace(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer player = playerAt(h);
        int roof = 14;
        for (int x = 0; x <= 16; x++) for (int z = 0; z <= 16; z++) h.setBlock(x, roof, z, Blocks.STONE);
        List<Mob> spawned = new ArrayList<>();
        List<SpawnPool> outdoors = pool(SpawnPool.Entry.of(SKELETON, 1).when(List.of(), SpawnPool.Indoor.OUTDOORS));
        List<SpawnPool> indoors = pool(SpawnPool.Entry.of(SKELETON, 1).when(List.of(), SpawnPool.Indoor.INDOORS));
        try {
            h.assertTrue(Director.indoors(level, player.blockPosition()), "under the roof does not count as indoors");
            spawned.addAll(looks(h, player, outdoors, 2, DirectorRoles.DEFAULT));
            h.assertTrue(spawned.isEmpty(), "an outdoors entry came under a roof");
            spawned.addAll(looks(h, player, indoors, 3, DirectorRoles.DEFAULT));
            h.assertTrue(!spawned.isEmpty(), "an indoors entry found no spot under the roof");
            for (Mob m : spawned) h.assertTrue(Director.indoors(level, m.blockPosition()), "an indoors entry came outdoors");

            for (int x = 0; x <= 16; x++) for (int z = 0; z <= 16; z++) h.setBlock(x, roof, z, Blocks.AIR);
            h.assertFalse(Director.indoors(level, player.blockPosition()), "with the roof gone it still counts as indoors");
            List<Mob> outside = looks(h, player, outdoors, 3, DirectorRoles.DEFAULT);
            spawned.addAll(outside);
            h.assertTrue(!outside.isEmpty(), "an outdoors entry found no spot under the open sky");
        } finally {
            for (int x = 0; x <= 16; x++) for (int z = 0; z <= 16; z++) h.setBlock(x, roof, z, Blocks.AIR);
            cleanUp(h, player, spawned);
        }
        h.succeed();
    }

    /**
     * Pools follow the region's profile: a pool for the GameTest region type {@code apoc_raid:gametest/outpost} gives
     * nothing until the region's profile (pinned by hand) gives it that type.
     */
    @GameTest(template = ARENA, batch = "director_profile_pools")
    public static void profilesChooseThePools(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer player = playerAt(h);
        RegionPos region = RegionPos.of(player.blockPosition());
        ResourceLocation outpost = ApocRaid.id("gametest/outpost");
        List<SpawnPool> outpostPool = List.of(new SpawnPool(List.of(), List.of(outpost), 1, 5, List.of(SpawnPool.Entry.of(SKELETON, 1))));
        List<Mob> spawned = new ArrayList<>();
        try {
            spawned.addAll(looks(h, player, outpostPool, 2, DirectorRoles.DEFAULT));
            h.assertTrue(spawned.isEmpty(), "an outpost's pool spawned in a region of another type");
            Regions.pin(level, region, Optional.of(outpost));
            spawned.addAll(looks(h, player, outpostPool, 3, DirectorRoles.DEFAULT));
            h.assertTrue(!spawned.isEmpty(), "an outpost's pool spawned nothing in an outpost region");
        } finally {
            Regions.pin(level, region, Optional.empty());
            cleanUp(h, player, spawned);
        }
        h.succeed();
    }

    /**
     * Under a low roof (within the director's vertical reach, so the roof's top is a spot it could stand on), an indoors
     * entry still finds the floor beneath: the search goes on down past a spot that is the wrong side of the roof.
     */
    @GameTest(template = ARENA, batch = "director_low_roof", skyAccess = true)
    public static void indoorEntriesLookBelowALowRoof(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer player = playerAt(h);
        int roof = 4;
        for (int x = 0; x <= 16; x++) for (int z = 0; z <= 16; z++) h.setBlock(x, roof, z, Blocks.STONE);
        List<Mob> spawned = new ArrayList<>();
        List<SpawnPool> indoors = pool(SpawnPool.Entry.of(SKELETON, 1).when(List.of(), SpawnPool.Indoor.INDOORS));
        List<SpawnPool> outdoors = pool(SpawnPool.Entry.of(SKELETON, 1).when(List.of(), SpawnPool.Indoor.OUTDOORS));
        try {
            spawned.addAll(looks(h, player, indoors, 3, DirectorRoles.DEFAULT));
            h.assertTrue(!spawned.isEmpty(), "an indoors entry found no spot under a roof " + roof + " blocks up");
            for (Mob m : spawned) h.assertTrue(Director.indoors(level, m.blockPosition()), "an indoors entry came out on the roof");
            List<Mob> onTop = looks(h, player, outdoors, 3, DirectorRoles.DEFAULT);
            spawned.addAll(onTop);
            for (Mob m : onTop) h.assertFalse(Director.indoors(level, m.blockPosition()), "an outdoors entry came under the roof");
        } finally {
            for (int x = 0; x <= 16; x++) for (int z = 0; z <= 16; z++) h.setBlock(x, roof, z, Blocks.AIR);
            cleanUp(h, player, spawned);
        }
        h.succeed();
    }

    /**
     * A monster whose type is tagged {@code #apoc:elite} counts towards the elites' cap however it came: from a main
     * entry too (the GameTest data tags the stray, through {@code #apoc_raid:gametest/elite}).
     */
    @GameTest(template = ARENA, batch = "director_tagged_elites")
    public static void taggedElitesKeepToTheCapFromAnyEntry(GameTestHelper h) {
        ServerPlayer player = playerAt(h);
        List<Mob> spawned = new ArrayList<>();
        try {
            DirectorRoles roles = DirectorRoles.DEFAULT;
            spawned.addAll(looks(h, player, pool(SpawnPool.Entry.of(STRAY, 1)), 6, roles));
            h.assertTrue(!spawned.isEmpty(), "no stray came at all");
            Map<RegionPos, Integer> byRegion = new HashMap<>();
            for (Mob m : spawned) {
                h.assertTrue(DirectorIndex.is(m, SpawnPool.Role.ELITE), "a stray does not count as an elite; is the GameTest tag loaded?");
                byRegion.merge(RegionPos.of(m.blockPosition()), 1, Integer::sum);
            }
            h.assertTrue(byRegion.values().stream().allMatch(n -> n <= roles.elitesPerRegion()),
                    "tagged elites from a main entry went past the cap of " + roles.elitesPerRegion() + ": " + byRegion);
        } finally {
            cleanUp(h, player, spawned);
        }
        h.succeed();
    }

    /**
     * A role at its cap where the cluster is sits out the draw: with elites drawn 95% of the time and the region already
     * holding its one elite, a look's picks go to the main entry instead of being spent on elites that cannot come.
     */
    @GameTest(template = ARENA, batch = "director_full_roles")
    public static void rolesAtTheirCapSitOutTheDraw(GameTestHelper h) {
        ServerPlayer player = playerAt(h);
        List<Mob> spawned = new ArrayList<>();
        try {
            DirectorRoles roles = new DirectorRoles(Map.of(SpawnPool.Role.ELITE, 0.95, SpawnPool.Role.MAIN, 0.05), 1, 1, 1);
            List<SpawnPool> mixed = List.of(new SpawnPool(List.of(), List.of(), 1, 5,
                    List.of(SpawnPool.Entry.of(SKELETON, 1).withRole(SpawnPool.Role.ELITE), SpawnPool.Entry.of(ZOMBIE, 1))));
            List<SpawnPool> elitesOnly = pool(SpawnPool.Entry.of(SKELETON, 1).withRole(SpawnPool.Role.ELITE));
            // The cap is each region's, and a region's edge may run through the arena (the GameTest server picks a place
            // at random): a neighbour may get its one elite first. The draw goes by the region the player stands in.
            RegionPos home = RegionPos.of(player.blockPosition());
            for (int i = 0; i < 20 && elitesIn(spawned, home) == 0; i++) spawned.addAll(looks(h, player, elitesOnly, 1, roles));
            h.assertTrue(elitesIn(spawned, home) == 1, elitesIn(spawned, home) + " elites in the player's region, not its one");
            // Three looks of 4 picks. A few are lost to spots something already stands in (7 of 12 came at worst in 600); spent on
            // elites, nineteen in twenty would be.
            List<Mob> came = looks(h, player, mixed, 3, roles);
            spawned.addAll(came);
            h.assertTrue(came.stream().noneMatch(m -> DirectorIndex.is(m, SpawnPool.Role.ELITE)), "an elite came past the cap");
            h.assertTrue(came.size() >= 5, "12 picks brought only " + came.size() + ": they went on elites at their cap");
        } finally {
            cleanUp(h, player, spawned);
        }
        h.succeed();
    }

    private static long elitesIn(List<Mob> mobs, RegionPos region) {
        return mobs.stream().filter(m -> DirectorIndex.is(m, SpawnPool.Role.ELITE) && RegionPos.of(m.blockPosition()).equals(region)).count();
    }

    /** The arena's distances, a budget of 50 per player, 4 a look. */
    private static DirectorSettings settings() {
        DirectorSettings d = DirectorSettings.DEFAULT;
        return new DirectorSettings(20, 40, 16, 3, 7, 50, 50, 4, 30, 60, 300, 96, 5 * 60_000L, 64, d.lightRules(), d.enabled(),
                d.dimensions(), List.of(), d.respectSafeZones(), d.enclosedCheck(), d.enclosedMaxCells(), 1_000_000,
                d.enclosedPlayerShare());
    }

    @SuppressWarnings("removal")
    private static ServerPlayer playerAt(GameTestHelper h) {
        ServerPlayer player = RaidTestPlayers.neutral(h.makeMockServerPlayerInLevel());
        Vec3 at = h.absoluteVec(new Vec3(CENTRE, 0, CENTRE));
        player.moveTo(at.x, at.y, at.z, 0, 0);
        return player;
    }

    private static void cleanUp(GameTestHelper h, ServerPlayer player, List<Mob> spawned) {
        spawned.forEach(m -> m.getRootVehicle().getSelfAndPassengers().toList().forEach(Entity::discard));
        h.getLevel().getServer().getPlayerList().remove(player);
    }
}
