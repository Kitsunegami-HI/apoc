package dev.apoc.raid.gametest;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apoc.lib.attach.SpawnOrigin;
import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.director.Director;
import dev.apoc.raid.director.DirectorIndex;
import dev.apoc.raid.director.DirectorSettings;
import dev.apoc.raid.director.SpawnZone;
import dev.apoc.raid.director.SpawnZones;
import dev.apoc.raid.director.NoiseHeat;
import dev.apoc.raid.director.PlacedBlocks;
import dev.apoc.raid.director.SpawnPool;
import dev.apoc.raid.director.SpawnPools;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.minecraft.world.level.LightLayer;

/**
 * The spawn director. The tests shrink its distances (3-7 blocks instead of 24-64) so everything happens inside a
 * 17 x 4 x 17 arena, and pass their players and pools in; each runs in its own batch, so no other test's monsters or
 * players are near. (The running director stays off on the GameTest server, which turns doMobSpawning off.)
 */
@GameTestHolder(ApocRaid.MODID)
@PrefixGameTestTemplate(false)
public final class DirectorGameTests {
    private static final String ARENA = "gametest/arena";
    private static final String EMPTY = "gametest/empty";
    private static final double CENTRE = 8.5;
    /**
     * What the tests spawn: skeletons, which finalize without vanilla's chicken jockeys (a baby zombie now and then comes
     * on a chicken, two mobs where the test counted one). Jockeys have their own test.
     */
    private static final List<SpawnPool> MONSTERS = List.of(new SpawnPool(List.of(), List.of(), 1, 5,
            List.of(SpawnPool.Entry.of(ResourceLocation.withDefaultNamespace("skeleton"), 1))));

    private DirectorGameTests() {}

    /** The defaults' switches and checks (light rules off, shut-in check on), with the test's distances and caps. */
    private static DirectorSettings settings(int maxSpawns, int capPerPlayer, int capPerRegion, int capServer, double reclaim) {
        DirectorSettings d = DirectorSettings.DEFAULT;
        return new DirectorSettings(20, 40, 16, 3, 7, 50, 50, maxSpawns, capPerPlayer, capPerRegion, capServer, reclaim,
                5 * 60_000L, 64, d.lightRules(), d.enabled(), d.dimensions(), List.of(), d.respectSafeZones(), d.enclosedCheck(),
                d.enclosedMaxCells(), 1_000_000, d.enclosedPlayerShare());
    }

    /** No more director monsters near a cluster than capPerPlayer times its players, however large the budget. */
    @GameTest(template = ARENA, batch = "director_cap_player")
    public static void capNearPlayers(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer player = playerAt(h, CENTRE, CENTRE, 0);
        List<Mob> spawned = new ArrayList<>();
        try {
            DirectorSettings s = settings(50, 4, 60, 300, 96);
            // A look may come up short (no spot found, or a spot another mob stands on); later looks fill up.
            for (int look = 0; look < 6; look++) {
                spawned.addAll(Director.evaluate(level, List.of(player), s, MONSTERS, level.getRandom()));
                h.assertTrue(spawned.size() <= 4, "spawned " + spawned.size() + " under a cap of 4");
            }
            h.assertTrue(spawned.size() == 4, "expected 4 under a cap of 4 after six looks, spawned " + spawned.size());
            for (Mob mob : spawned) {
                h.assertTrue(SpawnOrigin.get(mob).equals(Director.ORIGIN), "a director monster is marked " + SpawnOrigin.get(mob));
                h.assertTrue(DirectorIndex.in(level.dimension()).contains(mob), "a director monster is missing from the index");
            }
        } finally {
            leave(h, player);
            spawned.forEach(DirectorGameTests::discard);
        }
        for (Mob mob : spawned) h.assertFalse(DirectorIndex.in(level.dimension()).contains(mob), "a removed monster stayed in the index");
        h.succeed();
    }

    /** No more than capPerRegion in one region. */
    @GameTest(template = ARENA, batch = "director_cap_region")
    public static void capPerRegion(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer player = playerAt(h, CENTRE, CENTRE, 0);
        List<Mob> spawned = new ArrayList<>();
        try {
            spawned.addAll(Director.evaluate(level, List.of(player), settings(50, 50, 3, 300, 96), MONSTERS, level.getRandom()));
            Map<RegionPos, Integer> byRegion = new HashMap<>();
            for (Mob mob : spawned) byRegion.merge(RegionPos.of(mob.blockPosition()), 1, Integer::sum);
            h.assertTrue(!byRegion.isEmpty() && byRegion.values().stream().allMatch(n -> n <= 3), "over 3 in a region: " + byRegion);
            h.assertTrue(byRegion.containsValue(3), "no region was filled to its cap of 3: " + byRegion);
        } finally {
            leave(h, player);
            spawned.forEach(DirectorGameTests::discard);
        }
        h.succeed();
    }

    /** No more than capServer on the whole server. */
    @GameTest(template = ARENA, batch = "director_cap_server")
    public static void capOnTheServer(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer player = playerAt(h, CENTRE, CENTRE, 0);
        List<Mob> spawned = new ArrayList<>();
        try {
            int cap = DirectorIndex.total() + 2;
            spawned.addAll(Director.evaluate(level, List.of(player), settings(50, 50, 60, cap, 96), MONSTERS, level.getRandom()));
            h.assertTrue(spawned.size() == 2, "expected 2 up to a server cap of " + cap + ", spawned " + spawned.size());
            h.assertTrue(DirectorIndex.total() == cap, "the server holds " + DirectorIndex.total() + " director monsters, cap " + cap);
        } finally {
            leave(h, player);
            spawned.forEach(DirectorGameTests::discard);
        }
        h.succeed();
    }

    /**
     * Spawn spots keep their distance and stay out of sight: in the open, only behind or beside the player; with a wall
     * in front, also behind the wall.
     */
    @GameTest(template = ARENA, batch = "director_sight")
    public static void spawnsOutOfSight(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer player = playerAt(h, CENTRE, CENTRE, 0); // facing south, +z
        DirectorSettings s = settings(50, 50, 60, 300, 96);
        double viewCos = Math.cos(Math.toRadians(70));
        try {
            for (int i = 0; i < 100; i++) {
                Vec3 feet = spot(h, player, s, null);
                double distance = Math.sqrt(player.distanceToSqr(feet));
                h.assertTrue(distance >= 3 && distance <= 7, "a spot " + distance + " blocks away, outside 3-7");
                h.assertFalse(Director.seenBy(player, feet, EntityType.ZOMBIE.getHeight()), "the player sees the spot " + feet);
                h.assertTrue(facing(player, feet) < viewCos, "in the open, a spot in front of the player: " + h.relativeVec(feet));
            }
            int wallZ = 11;
            for (int x = 0; x < 17; x++) for (int y = 0; y < 4; y++) h.setBlock(x, y, wallZ, Blocks.STONE);
            int inFront = 0;
            for (int i = 0; i < 200; i++) {
                Vec3 feet = spot(h, player, s, null);
                if (facing(player, feet) < viewCos) continue;
                inFront++;
                h.assertTrue(h.relativeVec(feet).z > wallZ + 1, "a spot in front of the player, on this side of the wall: " + h.relativeVec(feet));
            }
            h.assertTrue(inFront > 0, "no spot behind the wall in front of the player");
        } finally {
            leave(h, player);
        }
        h.succeed();
    }

    /** A noise heats the spot it came from; spawns lean towards it and the budget grows with it. */
    @GameTest(template = ARENA, batch = "director_noise")
    public static void spawnsLeanTowardsNoise(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        NoiseHeat.clear();
        ServerPlayer player = playerAt(h, CENTRE, CENTRE, 0);
        DirectorSettings s = settings(50, 50, 60, 300, 96);
        try {
            Vec3 noise = h.absoluteVec(new Vec3(15.5, 0, CENTRE)); // east, +x
            NoiseEvent.post(level, noise, 64, ApocRaid.id("gametest"), player);
            long now = level.getServer().getTickCount();
            Optional<Vec3> hot = NoiseHeat.hottestNear(level.dimension(), player.position(), 32, now);
            h.assertTrue(hot.isPresent() && hot.get().equals(noise), "the noise left no hot spot: " + hot);
            double heat = NoiseHeat.heatNear(level.dimension(), player.position(), 32, now);
            h.assertTrue(heat >= 63 && heat <= 64, "a fresh noise of 64 has heat " + heat);
            int east = 0;
            for (int i = 0; i < 200; i++) if (spot(h, player, s, hot.get()).x > player.getX()) east++;
            h.assertTrue(east > 130, "only " + east + " of 200 spots lean east, towards the noise");
            int quiet = Director.budget(DirectorSettings.DEFAULT, 1, 1, false, RegionQuery.Info.NEUTRAL, 0);
            int loud = Director.budget(DirectorSettings.DEFAULT, 1, 1, false, RegionQuery.Info.NEUTRAL, heat);
            h.assertTrue(quiet > 0 && loud == 2 * quiet, "a heat of 64 took the budget from " + quiet + " to " + loud + ", not double");
        } finally {
            NoiseHeat.clear();
            leave(h, player);
        }
        h.succeed();
    }

    /**
     * Director monsters far from every player are reclaimed, unless vanilla would keep them too (a target, persistence, a
     * name, a leash, an owner) or they ride something that is not the director's.
     */
    @GameTest(template = ARENA, batch = "director_reclaim")
    public static void reclaimsIdleFarMonsters(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer player = playerAt(h, 1.5, 1.5, 0);
        Mob near = directorZombie(h, 3, 3);
        Mob far = directorZombie(h, 15, 15);
        Mob fighting = directorZombie(h, 15, 1);
        fighting.setTarget(player);
        Mob persistent = directorZombie(h, 1, 15);
        persistent.setPersistenceRequired();
        Mob named = directorZombie(h, 3, 15);
        named.setCustomName(Component.literal("Steve"));
        Mob leashed = directorZombie(h, 5, 15);
        leashed.setLeashedTo(player, true);
        Mob owned = directorMob(h, EntityType.WOLF, 7, 15);
        ((Wolf) owned).setOwnerUUID(UUID.randomUUID());
        Mob boating = directorZombie(h, 9, 15);
        Boat boat = EntityType.BOAT.create(level);
        boat.moveTo(boating.getX(), boating.getY(), boating.getZ(), 0, 0);
        level.addFreshEntity(boat);
        boating.startRiding(boat, true);
        Zombie stranger = h.spawn(EntityType.ZOMBIE, 15, 0, 8);
        List<Entity> all = List.of(near, far, fighting, persistent, named, leashed, owned, boating, boat, stranger);
        try {
            int removed = Director.reclaim(level, settings(4, 30, 60, 300, 8));
            h.assertTrue(removed >= 1 && far.isRemoved(), "the far idle zombie was not reclaimed");
            h.assertFalse(near.isRemoved(), "a zombie near the player was reclaimed");
            h.assertFalse(fighting.isRemoved(), "a zombie with a target was reclaimed");
            h.assertFalse(persistent.isRemoved(), "a persistent zombie was reclaimed");
            h.assertFalse(named.isRemoved(), "a named zombie was reclaimed");
            h.assertFalse(leashed.isRemoved(), "a leashed zombie was reclaimed");
            h.assertFalse(owned.isRemoved(), "a wolf with an owner was reclaimed");
            h.assertFalse(boating.isRemoved(), "a zombie in a boat was reclaimed");
            h.assertFalse(stranger.isRemoved(), "a zombie that is not the director's was reclaimed");
        } finally {
            leave(h, player);
            all.forEach(DirectorGameTests::discard);
        }
        h.succeed();
    }

    /** One cluster is looked at once per due time, every 20-40 ticks, whoever of its players is due. */
    @GameTest(template = ARENA, batch = "director_schedule")
    public static void clustersAreLookedAtEvery20To40Ticks(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer a = playerAt(h, CENTRE - 1, CENTRE, 0);
        ServerPlayer b = playerAt(h, CENTRE + 1, CENTRE, 0);
        DirectorSettings s = settings(1, 50, 60, 300, 96);
        List<Mob> spawned = new ArrayList<>();
        List<Long> looks = new ArrayList<>();
        try {
            long start = 1_000_000;
            for (long t = start; t <= start + 200; t++) {
                Director.Looks now = Director.tick(level, List.of(a, b), s, MONSTERS, t, level.getRandom());
                h.assertTrue(now.clusters() <= 1, "two players of one cluster were looked at separately at " + t);
                if (now.clusters() > 0) looks.add(t);
                spawned.addAll(now.spawned());
            }
            h.assertTrue(!looks.isEmpty() && looks.get(0) <= start + 40, "the first look came at " + looks);
            for (int i = 1; i < looks.size(); i++) {
                long gap = looks.get(i) - looks.get(i - 1);
                h.assertTrue(gap >= 20 && gap <= 40, "looks " + gap + " ticks apart: " + looks);
            }
        } finally {
            leave(h, a);
            leave(h, b);
            spawned.forEach(DirectorGameTests::discard);
        }
        h.succeed();
    }

    /**
     * With the config's own numbers (24-64 blocks) and the pools the data packs loaded, the director spawns around a
     * player. The chunks around the arena are force-loaded for the test, since the director never spawns into chunks
     * that are not running.
     */
    @GameTest(template = ARENA, batch = "director_configured", timeoutTicks = TestWaits.TICKS)
    public static void configuredDirectorSpawnsFromItsPools(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer player = playerAt(h, CENTRE, CENTRE, 0);
        List<ChunkPos> forced = forceChunksAround(level, player, 5);
        DirectorSettings s = RaidConfig.director();
        List<SpawnPool> pools = SpawnPools.all();
        List<Mob> spawned = new ArrayList<>();
        h.succeedWhen(TestWaits.resting(() -> {
            if (spawned.isEmpty()) spawned.addAll(Director.evaluate(level, List.of(player), s, pools, level.getRandom()));
            h.assertTrue(!spawned.isEmpty(), "the director spawned nothing yet");
            for (Mob mob : spawned) {
                double distance = Math.sqrt(player.distanceToSqr(mob));
                h.assertTrue(distance >= s.minDistance() && distance <= s.maxDistance() + 3, "a monster " + distance + " blocks away");
                h.assertTrue(SpawnOrigin.get(mob).equals(Director.ORIGIN), "a director monster is marked " + SpawnOrigin.get(mob));
                // What a monster rides in on is not from the pool (a baby zombie's chicken).
                h.assertTrue(mob.isVehicle() || mob.getType().getCategory() == MobCategory.MONSTER, "the default pool spawned " + mob.getType());
            }
            spawned.forEach(DirectorGameTests::discard);
            forced.forEach(c -> level.setChunkForced(c.x, c.z, false));
            leave(h, player);
        }));
    }

    /**
     * The running director, through its server-tick listener: with doMobSpawning turned on for this test, the config's
     * numbers and the loaded pools, it spawns around a player and stops at that player's budget. Afterwards
     * doMobSpawning goes back to what it was, and every mob that joined any level meanwhile is removed (the server's
     * other players, left over from the lib's tests, get monsters too).
     */
    @GameTest(template = ARENA, batch = "director_live", timeoutTicks = TestWaits.TIMEOUT)
    public static void runsOnTheServerTick(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MinecraftServer server = level.getServer();
        h.assertTrue(RaidConfig.directorEnabled(), "the director is off in the config");
        BlockPos middle = BlockPos.containing(h.absoluteVec(new Vec3(CENTRE, 0, CENTRE)));
        List<ChunkPos> forced = forceChunksAround(level, middle, 5);
        GameRules.BooleanValue spawning = level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING);
        boolean spawningWas = spawning.get();
        DirectorSettings s = RaidConfig.director();
        boolean[] nightAtStart = new boolean[1];
        double[] heatAtStart = new double[1];
        ServerPlayer[] made = new ServerPlayer[1];
        // Spawning goes on only once the chunks the director spawns into are running (on a loaded machine that can
        // take long), and the player comes then; from then on the director has 160 ticks. Given up waiting, nothing
        // was switched on and only the forced chunks are let go.
        TestWaits.waitFor(h, () -> TestWaits.ticking(level, middle, 4), "the chunks around the arena are not running",
                () -> forced.forEach(c -> level.setChunkForced(c.x, c.z, false)), () -> {
            made[0] = playerAt(h, CENTRE, CENTRE, 0);
            DirectorTestHooks.recordJoins();
            spawning.set(true, server);
            nightAtStart[0] = level.isNight();
            heatAtStart[0] = NoiseHeat.heatNear(level.dimension(), made[0].position(), s.clusterRadius() / 2 + s.maxDistance(), server.getTickCount());
        }).thenExecuteAfter(160, () -> {
            ServerPlayer player = made[0];
            spawning.set(spawningWas, server);
            double reach = s.maxDistance() + 16;
            List<Mob> ours = DirectorIndex.in(level.dimension()).stream().filter(m -> m.distanceToSqr(player) <= reach * reach).toList();
            double heat = NoiseHeat.heatNear(level.dimension(), player.position(), s.clusterRadius() / 2 + s.maxDistance(), server.getTickCount());
            RegionQuery.Info region = RegionQuery.get().at(level, player.blockPosition());
            // What an earlier test's noises left here cools meanwhile: the budget was larger to begin with.
            double hottest = Math.max(heat, heatAtStart[0]);
            int budget = Math.max(Director.budget(s, 1, 1, nightAtStart[0], region, hottest), Director.budget(s, 1, 1, level.isNight(), region, hottest));
            try {
                h.assertTrue(!ours.isEmpty(), "the director spawned nothing around the player in 160 ticks");
                // (Not their distance: they have been walking about for 160 ticks. Spawn distances are checked as they spawn.)
                h.assertTrue(ours.size() <= budget, ours.size() + " director monsters around one player, over the budget of " + budget);
            } finally {
                // Every mob that came in anywhere while spawning was on: the director's, and vanilla's natural spawns.
                DirectorTestHooks.stopRecording().forEach(DirectorGameTests::discard);
                forced.forEach(c -> level.setChunkForced(c.x, c.z, false));
                leave(h, player);
            }
            h.succeed();
        });
    }

    /**
     * Light keeps nothing away by default (torches do not stop the apocalypse): in an arena lit by glowstone set into the
     * floor, zombies still find spots. Turned on, lightRules keeps monsters out of block light above the dimension's
     * limit (0 in the overworld); animals still come.
     */
    @GameTest(template = ARENA, batch = "director_light", timeoutTicks = TestWaits.TICKS)
    public static void lightKeepsNothingAwayUnlessConfigured(GameTestHelper h) {
        for (int x = 0; x <= 16; x += 4) for (int z = 0; z <= 16; z += 4) h.setBlock(x, -1, z, Blocks.GLOWSTONE);
        // Light spreads on its own thread, a few ticks behind, or many on a loaded machine: wait until every open spot on
        // the floor a spawn could take (3-7 blocks from the middle, so 1-15 across) is lit, then look.
        h.startSequence().thenWaitUntil(TestWaits.resting(() -> {
            ServerLevel level = h.getLevel();
            int limit = level.dimensionType().monsterSpawnBlockLightLimit();
            for (int x = 1; x <= 15; x++) {
                for (int z = 1; z <= 15; z++) {
                    BlockPos at = h.absolutePos(new BlockPos(x, 0, z));
                    if (!level.getBlockState(at).isAir()) continue;
                    h.assertTrue(level.getBrightness(LightLayer.BLOCK, at) > limit, "the floor is not lit yet at " + x + ", " + z);
                }
            }
        })).thenExecute(() -> {
            ServerLevel level = h.getLevel();
            ServerPlayer player = playerAt(h, CENTRE, CENTRE, 0);
            try {
                h.assertTrue(Director.findSpawnPos(level, List.of(player), EntityType.ZOMBIE, settings(50, 50, 60, 300, 96),
                        level.getRandom(), null).isPresent(), "by default, no zombie spot in a lit arena");
                DirectorSettings rules = settings(50, 50, 60, 300, 96).withLightRules(true);
                for (int i = 0; i < 30; i++) {
                    h.assertTrue(Director.findSpawnPos(level, List.of(player), EntityType.ZOMBIE, rules, level.getRandom(), null).isEmpty(),
                            "a zombie spot in block light");
                }
                h.assertTrue(Director.findSpawnPos(level, List.of(player), EntityType.COW, rules, level.getRandom(), null).isPresent(),
                        "with lightRules on, no spot for a cow, which is not a monster");
            } finally {
                leave(h, player);
            }
        }).thenSucceed();
    }

    /**
     * What stops a spawn, first to last, each alone enough: the server's spawn-monsters (monsters only), the director's
     * switches (on, then dimensions), the no-spawn zones (the config's and the admins'), then the spot. The safe zones of
     * RegionQuery come after the zones; no mod reports any until raid provides region state (M1).
     */
    @GameTest(template = EMPTY)
    public static void vetoesComeInOrder(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos at = h.absolutePos(new BlockPos(1, 0, 1));
        ResourceLocation overworld = Level.OVERWORLD.location();
        DirectorSettings all = settings(4, 30, 60, 300, 96);
        DirectorSettings zoned = all.withNoSpawnZones(List.of(SpawnZone.column("test", Level.OVERWORLD, at, 4)));
        DirectorSettings off = zoned.withSwitches(false, List.of());
        DirectorSettings elsewhere = zoned.withSwitches(true, List.of(Level.NETHER.location()));
        assertVeto(h, Director.Veto.SERVER_NO_MONSTERS, Director.veto(false, off, level, EntityType.ZOMBIE, at));
        assertVeto(h, Director.Veto.DIRECTOR_OFF, Director.veto(false, off, level, EntityType.COW, at)); // not a monster
        assertVeto(h, Director.Veto.DIRECTOR_OFF, Director.veto(true, off, level, EntityType.ZOMBIE, at));
        assertVeto(h, Director.Veto.DIMENSION_OFF, Director.veto(true, elsewhere, level, EntityType.ZOMBIE, at));
        assertVeto(h, Director.Veto.NO_SPAWN_ZONE, Director.veto(true, zoned, level, EntityType.ZOMBIE, at));
        assertVeto(h, Director.Veto.NONE, Director.veto(true, all, level, EntityType.ZOMBIE, at));
        assertVeto(h, Director.Veto.NONE, Director.veto(true, zoned, level, EntityType.ZOMBIE, at.offset(10, 0, 0)));
        // The admins' zones, kept with the world, count as the config's do.
        SpawnZones.of(level.getServer()).put(SpawnZones.Kind.NO_SPAWN, SpawnZone.box("gametest_veto", Level.OVERWORLD, at, at.offset(2, 2, 2)));
        try {
            assertVeto(h, Director.Veto.NO_SPAWN_ZONE, Director.veto(true, all, level, EntityType.ZOMBIE, at.offset(1, 1, 1)));
            assertVeto(h, Director.Veto.NONE, Director.veto(true, all.withSwitches(true, List.of(overworld)), level, EntityType.ZOMBIE, at.offset(3, 0, 0)));
        } finally {
            SpawnZones.of(level.getServer()).remove(SpawnZones.Kind.NO_SPAWN, "gametest_veto");
        }
        h.succeed();
    }

    /**
     * Each layer alone stops the director around a player who would otherwise get monsters: its switch, its dimensions,
     * a zone from the config, a zone an admin sets with /apoc_raid nospawn. Removing the admin's zone lets it spawn again.
     */
    @GameTest(template = ARENA, batch = "director_vetoes")
    public static void eachLayerStopsTheDirector(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer player = playerAt(h, CENTRE, CENTRE, 0);
        DirectorSettings s = settings(4, 30, 60, 300, 96);
        List<Mob> spawned = new ArrayList<>();
        try {
            spawned.addAll(Director.evaluate(level, List.of(player), s.withSwitches(false, s.dimensions()), MONSTERS, level.getRandom()));
            h.assertTrue(spawned.isEmpty(), "the director spawned while switched off");
            spawned.addAll(Director.evaluate(level, List.of(player), s.withSwitches(true, List.of(Level.NETHER.location())), MONSTERS, level.getRandom()));
            h.assertTrue(spawned.isEmpty(), "the director spawned in a dimension it is not on in");
            spawned.addAll(Director.evaluate(level, List.of(player),
                    s.withNoSpawnZones(List.of(SpawnZone.column("config", Level.OVERWORLD, player.blockPosition(), 32))), MONSTERS, level.getRandom()));
            h.assertTrue(spawned.isEmpty(), "the director spawned in a zone from the config");

            BlockPos p = player.blockPosition();
            var source = level.getServer().createCommandSourceStack().withLevel(level).withPermission(2).withSuppressedOutput();
            int added = level.getServer().getCommands().getDispatcher().execute(
                    "apoc_raid nospawn add gametest_base radius " + p.getX() + " " + p.getY() + " " + p.getZ() + " 32", source);
            h.assertTrue(added == 1, "/apoc_raid nospawn add did not add the zone");
            spawned.addAll(Director.evaluate(level, List.of(player), s, MONSTERS, level.getRandom()));
            h.assertTrue(spawned.isEmpty(), "the director spawned in a zone an admin set");
            h.assertTrue(level.getServer().getCommands().getDispatcher().execute("apoc_raid nospawn list", source) >= 1,
                    "/apoc_raid nospawn list does not show the zone");
            h.assertTrue(level.getServer().getCommands().getDispatcher().execute("apoc_raid nospawn remove gametest_base", source) == 1,
                    "/apoc_raid nospawn remove did not remove the zone");
            spawned.addAll(Director.evaluate(level, List.of(player), s, MONSTERS, level.getRandom()));
            h.assertTrue(!spawned.isEmpty(), "with the zone gone, the director still spawned nothing");
        } catch (CommandSyntaxException e) {
            throw new IllegalStateException(e);
        } finally {
            SpawnZones.of(level.getServer()).remove(SpawnZones.Kind.NO_SPAWN, "gametest_base");
            leave(h, player);
            spawned.forEach(DirectorGameTests::discard);
        }
        h.succeed();
    }

    /** The sealed room the shut-in tests use: stone walls and roof, 13 blocks a side and 13 high inside, on the arena floor. */
    private static final int ROOM_TOP = 13;

    /** Every block of the sealed room's walls and roof, relative to the test. */
    private static List<BlockPos> roomBlocks() {
        List<BlockPos> blocks = new ArrayList<>();
        for (int y = 0; y < ROOM_TOP; y++) {
            for (int i = 1; i <= 15; i++) {
                blocks.add(new BlockPos(i, y, 1));
                blocks.add(new BlockPos(i, y, 15));
                if (i > 1 && i < 15) {
                    blocks.add(new BlockPos(1, y, i));
                    blocks.add(new BlockPos(15, y, i));
                }
            }
        }
        for (int x = 1; x <= 15; x++) for (int z = 1; z <= 15; z++) blocks.add(new BlockPos(x, ROOM_TOP, z));
        return blocks;
    }

    /** Places a block as a player does: set, then announced to every listener as that player's placement. */
    private static void build(GameTestHelper h, ServerPlayer player, BlockPos relative, Block block) {
        ServerLevel level = h.getLevel();
        BlockPos pos = h.absolutePos(relative);
        BlockSnapshot before = BlockSnapshot.create(level.dimension(), level, pos);
        level.setBlockAndUpdate(pos, block.defaultBlockState());
        NeoForge.EVENT_BUS.post(new BlockEvent.EntityPlaceEvent(before, level.getBlockState(pos.below()), player));
    }

    /** Clears what the shut-in tests built, and what was recorded of it. */
    private static void clearRoom(GameTestHelper h) {
        for (int y = 0; y <= ROOM_TOP; y++) {
            for (int x = 1; x <= 15; x++) {
                for (int z = 1; z <= 15; z++) {
                    h.setBlock(x, y, z, Blocks.AIR);
                    PlacedBlocks.mark(h.getLevel(), h.absolutePos(new BlockPos(x, y, z)), false);
                }
            }
        }
    }

    /**
     * No spawns in a player's building (#31): the sealed room around the player, its walls and roof placed by a player
     * (big enough that every spot looked at is inside it). Without its roof it opens to the sky and gets monsters.
     */
    @GameTest(template = ARENA, batch = "director_enclosed", skyAccess = true)
    public static void playerBuildingsStayEmpty(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer player = playerAt(h, CENTRE, CENTRE, 0);
        for (BlockPos p : roomBlocks()) build(h, player, p, Blocks.STONE);
        DirectorSettings s = settings(4, 30, 60, 300, 96).withEnclosedCheck(true, 4096, 1_000_000);
        List<Mob> spawned = new ArrayList<>();
        try {
            BlockPos inside = h.absolutePos(new BlockPos(4, 0, 4));
            h.assertTrue(Director.enclosed(level, inside, 4096), "the sealed room does not count as shut in");
            h.assertFalse(Director.enclosed(level, inside, 256), "a space past the cell cap still counts as shut in");
            Director.Enclosure room = Director.enclosure(level, inside, 4096);
            h.assertTrue(room.playerBuilding(s.enclosedPlayerShare()), "a room players walled and roofed is not their building: " + room);
            spawned.addAll(Director.evaluate(level, List.of(player), s, MONSTERS, level.getRandom()));
            h.assertTrue(spawned.isEmpty(), "the director spawned " + spawned.size() + " in a player's building");

            for (int x = 1; x <= 15; x++) for (int z = 1; z <= 15; z++) h.setBlock(x, ROOM_TOP, z, Blocks.AIR);
            h.assertFalse(Director.enclosed(level, inside, 4096), "the room open to the sky still counts as shut in");
            spawned.addAll(Director.evaluate(level, List.of(player), s, MONSTERS, level.getRandom()));
            h.assertTrue(!spawned.isEmpty(), "the director spawned nothing in the room open to the sky");
        } finally {
            leave(h, player);
            spawned.forEach(DirectorGameTests::discard);
            clearRoom(h);
        }
        h.succeed();
    }

    /**
     * The same sealed room placed the way a structure template places it, with no player, still gets monsters: a ruin's
     * room is not a building. A player patching a stretch of its wall does not make it one; with enclosedPlayerShare 0
     * every shut-in space stays empty, as before #31.
     */
    @GameTest(template = ARENA, batch = "director_enclosed_world", skyAccess = true)
    public static void worldMadeRoomsGetSpawns(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        for (BlockPos p : roomBlocks()) h.setBlock(p, Blocks.STONE);
        ServerPlayer player = playerAt(h, CENTRE, CENTRE, 0);
        for (int y = 0; y < 4; y++) for (int x = 3; x <= 7; x++) build(h, player, new BlockPos(x, y, 1), Blocks.COBBLESTONE);
        DirectorSettings s = settings(4, 30, 60, 300, 96).withEnclosedCheck(true, 4096, 1_000_000);
        List<Mob> spawned = new ArrayList<>();
        try {
            BlockPos inside = h.absolutePos(new BlockPos(4, 0, 4));
            Director.Enclosure room = Director.enclosure(level, inside, 4096);
            h.assertTrue(!room.open() && room.placed() == 20 && room.walls() > 900, "unexpected walls around the patched ruin: " + room);
            h.assertFalse(room.playerBuilding(s.enclosedPlayerShare()), "a patched ruin counts as a player's building: " + room);
            h.assertTrue(room.playerBuilding(0), "with a share of 0 a shut-in space is not kept empty");
            spawned.addAll(Director.evaluate(level, List.of(player), s.withPlayerShare(0), MONSTERS, level.getRandom()));
            h.assertTrue(spawned.isEmpty(), "with a share of 0 the director spawned " + spawned.size() + " in a shut-in room");
            for (int look = 0; look < 3 && spawned.isEmpty(); look++) {
                spawned.addAll(Director.evaluate(level, List.of(player), s, MONSTERS, level.getRandom()));
            }
            h.assertTrue(!spawned.isEmpty(), "the director spawned nothing in a room the world made");
        } finally {
            leave(h, player);
            spawned.forEach(DirectorGameTests::discard);
            clearRoom(h);
        }
        h.succeed();
    }

    /** Open ground a player covered with torches still gets monsters: torches light, but neither shut in nor build. */
    @GameTest(template = ARENA, batch = "director_torches")
    public static void torchLitOpenGroundGetsSpawns(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer player = playerAt(h, CENTRE, CENTRE, 0);
        List<BlockPos> torches = new ArrayList<>();
        for (int x = 1; x <= 15; x += 2) for (int z = 1; z <= 15; z += 2) torches.add(new BlockPos(x, 0, z));
        for (BlockPos t : torches) build(h, player, t, Blocks.TORCH);
        List<Mob> spawned = new ArrayList<>();
        try {
            for (BlockPos t : torches) {
                h.assertFalse(PlacedBlocks.isPlaced(level, h.absolutePos(t)), "a torch was recorded as a building block");
            }
            for (int look = 0; look < 3 && spawned.isEmpty(); look++) {
                spawned.addAll(Director.evaluate(level, List.of(player), settings(4, 30, 60, 300, 96), MONSTERS, level.getRandom()));
            }
            h.assertTrue(!spawned.isEmpty(), "the director spawned nothing on open ground lit by torches");
        } finally {
            leave(h, player);
            spawned.forEach(DirectorGameTests::discard);
            for (BlockPos t : torches) h.setBlock(t, Blocks.AIR);
        }
        h.succeed();
    }

    /** Another mod refusing the director's spot (PositionCheck FAIL) keeps its monster out. */
    @GameTest(template = ARENA, batch = "director_refused")
    public static void refusedSpotsStayEmpty(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer player = playerAt(h, CENTRE, CENTRE, 0);
        List<Mob> spawned = new ArrayList<>();
        try {
            DirectorTestHooks.refuseDirectorSpots = true;
            spawned.addAll(Director.evaluate(level, List.of(player), settings(4, 30, 60, 300, 96), MONSTERS, level.getRandom()));
            h.assertTrue(spawned.isEmpty(), "the director spawned " + spawned.size() + " on refused spots");
            DirectorTestHooks.refuseDirectorSpots = false;
            spawned.addAll(Director.evaluate(level, List.of(player), settings(4, 30, 60, 300, 96), MONSTERS, level.getRandom()));
            h.assertTrue(!spawned.isEmpty(), "nothing spawned once the spots were no longer refused");
        } finally {
            DirectorTestHooks.refuseDirectorSpots = false;
            leave(h, player);
            spawned.forEach(DirectorGameTests::discard);
        }
        h.succeed();
    }

    /**
     * A jockey's mount (added while its rider was finalized, as vanilla's chicken is) and its rider are marked, indexed and
     * counted against the caps; one that would not fit is not let in; far from everyone, the whole stack is reclaimed.
     */
    @GameTest(template = ARENA, batch = "director_jockeys")
    public static void jockeysCountAndGoTogether(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer player = playerAt(h, CENTRE, CENTRE, 0);
        List<Mob> spawned = new ArrayList<>();
        try {
            DirectorTestHooks.makeJockeys = true;
            spawned.addAll(Director.evaluate(level, List.of(player), settings(50, 7, 60, 300, 96), MONSTERS, level.getRandom()));
            DirectorTestHooks.makeJockeys = false;
            // Each comes as a chicken, a zombie and a skeleton: two fit under a cap of 7, a third would not.
            h.assertTrue(spawned.size() == 6, "expected two jockeys of three under a cap of 7, spawned " + spawned.size());
            h.assertTrue(spawned.stream().filter(m -> m.getType() == EntityType.CHICKEN).count() == 2, "expected two chickens: " + spawned);
            for (Mob mob : spawned) {
                h.assertTrue(mob.isAddedToLevel() && !mob.isRemoved(), mob + " is not in the level");
                h.assertTrue(SpawnOrigin.get(mob).equals(Director.ORIGIN), mob + " is marked " + SpawnOrigin.get(mob));
                h.assertTrue(DirectorIndex.in(level.dimension()).contains(mob), mob + " is missing from the index");
            }
            leave(h, player);
            Director.reclaim(level, settings(4, 30, 60, 300, 8));
            h.assertTrue(spawned.stream().allMatch(Entity::isRemoved), "a jockey was not reclaimed whole: " + spawned);
        } finally {
            DirectorTestHooks.makeJockeys = false;
            leave(h, player);
            spawned.forEach(DirectorGameTests::discard);
        }
        h.succeed();
    }

    /** A mob with no placement rules of its own (as most mods' mobs) is still kept out of water. */
    @GameTest(template = ARENA, batch = "director_water")
    public static void noPlacementRulesStillMeansDryLand(GameTestHelper h) {
        h.assertTrue(SpawnPlacements.getPlacementType(EntityType.VEX) == SpawnPlacementTypes.NO_RESTRICTIONS,
                "vexes have placement rules now; the test needs a mob without");
        ServerLevel level = h.getLevel();
        for (int x = 0; x <= 16; x++) for (int z = 0; z <= 16; z++) h.setBlock(x, 0, z, Blocks.WATER);
        ServerPlayer player = playerAt(h, CENTRE, CENTRE, 0);
        try {
            for (int i = 0; i < 30; i++) {
                Optional<BlockPos> at = Director.findSpawnPos(level, List.of(player), EntityType.VEX, settings(50, 50, 60, 300, 96),
                        level.getRandom(), null);
                h.assertTrue(at.isEmpty(), "a vex spot over the flooded arena, on " + at.map(p -> level.getBlockState(p.below()).toString()).orElse(""));
            }
        } finally {
            leave(h, player);
            for (int x = 0; x <= 16; x++) for (int z = 0; z <= 16; z++) h.setBlock(x, 0, z, Blocks.AIR);
        }
        h.succeed();
    }

    /**
     * Out on a frozen sea they come over the ice as over any ground, whoever has placement rules of its own and whoever has none, also to a player who swims under it; none starts in the water below, but
     * what lives there, and that does not come up on the ice.
     */
    @GameTest(template = ARENA, batch = "director_ice", skyAccess = true)
    public static void iceIsGround(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        for (int x = 0; x <= 16; x++) for (int z = 0; z <= 16; z++) for (int y = 0; y <= 3; y++) h.setBlock(x, y, z, y == 3 ? Blocks.ICE : Blocks.WATER);
        int on = h.absolutePos(BlockPos.ZERO).getY() + 4;
        ServerPlayer player = playerAt(h, CENTRE, CENTRE, 0);
        try {
            for (int above = 0; above <= 4; above += 4) {
                player.moveTo(player.getX(), on - 4 + above, player.getZ(), 0, 0);
                for (EntityType<?> type : List.of(EntityType.ZOMBIE, EntityType.VEX)) {
                    int found = 0;
                    for (int i = 0; i < 30; i++) {
                        Optional<BlockPos> at = Director.findSpawnPos(level, List.of(player), type, settings(50, 50, 60, 300, 96), level.getRandom(), null);
                        if (at.isEmpty()) continue;
                        found++;
                        h.assertTrue(at.get().getY() == on && level.getBlockState(at.get().below()).is(Blocks.ICE), "one stands at " + at.get().toShortString() + " on " + level.getBlockState(at.get().below()) + ", the ice is at y " + (on - 1));
                    }
                    h.assertTrue(found > 20, "a place for " + type + " was found on the ice " + found + " times of 30");
                }
            }
            for (int i = 0; i < 30; i++) {
                Optional<BlockPos> at = Director.findSpawnPos(level, List.of(player), EntityType.GUARDIAN, settings(50, 50, 60, 300, 96), level.getRandom(), null);
                h.assertTrue(at.isEmpty() || at.get().getY() < on - 1, "a guardian comes up on the ice, at " + at);
            }
        } finally {
            leave(h, player);
            for (int x = 0; x <= 16; x++) for (int z = 0; z <= 16; z++) for (int y = 3; y >= 0; y--) h.setBlock(x, y, z, Blocks.AIR);
        }
        h.succeed();
    }

    /**
     * Under a floor, what the director brings stands on the floor, the highest place there is; in a town as often under it.
     * Those that come together stand on the same.
     */
    @GameTest(template = ARENA, batch = "director_town", skyAccess = true)
    public static void inATownTheyComeOnAnyFloor(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        for (int x = 0; x <= 16; x++) for (int z = 0; z <= 16; z++) h.setBlock(x, 3, z, Blocks.STONE);
        ServerPlayer player = playerAt(h, CENTRE, CENTRE, 0);
        int street = h.absolutePos(BlockPos.ZERO).getY(), floor = street + 4;
        BoundingBox under = BoundingBox.fromCorners(h.absolutePos(BlockPos.ZERO), h.absolutePos(new BlockPos(16, 8, 16)));
        SpawnPool.Entry four = new SpawnPool.Entry(ResourceLocation.withDefaultNamespace("skeleton"), 1, SpawnPool.Role.MAIN, SpawnPool.Time.ANY, 0, 100, 4, 4, List.of(), SpawnPool.Indoor.ANY, Optional.empty());
        List<Mob> spawned = new ArrayList<>();
        try {
            int[] out = floors(h, player, street, floor);
            h.assertTrue(out[0] == 0 && out[1] > 0, "out of town " + out[0] + " places are under the floor, " + out[1] + " on it");
            StandInTowns.with(c -> true, () -> {
                int[] in = floors(h, player, street, floor);
                h.assertTrue(in[0] >= 10 && in[1] >= 10, "in a town " + in[0] + " places are under the floor, " + in[1] + " on it");
                int apart = 0;
                for (int look = 0; look < 40; look++) {
                    List<Mob> group = Director.evaluate(level, List.of(player), settings(4, 50, 60, 300, 96), List.of(new SpawnPool(List.of(), List.of(), 1, 5, List.of(four))), level.getRandom());
                    spawned.addAll(group);
                    // Past the edge of the floor there is only the street. And one that found no place by the first leaves room for another group.
                    if (group.stream().map(Mob::blockPosition).filter(under::isInside).map(BlockPos::getY).distinct().count() > 1) apart++;
                    group.forEach(DirectorGameTests::discard);
                }
                h.assertTrue(apart < 20, "of forty groups " + apart + " are on two floors");
            });
            h.assertTrue(spawned.size() > 80, "only " + spawned.size() + " came in forty looks");
        } finally {
            leave(h, player);
            spawned.forEach(DirectorGameTests::discard);
            for (int x = 0; x <= 16; x++) for (int z = 0; z <= 16; z++) h.setBlock(x, 3, z, Blocks.AIR);
        }
        h.succeed();
    }

    /** Of a hundred places found round the player, how many are at {@code street} and how many at {@code floor}. */
    private static int[] floors(GameTestHelper h, ServerPlayer player, int street, int floor) {
        int[] found = new int[2];
        for (int i = 0; i < 100; i++) {
            Director.findSpawnPos(h.getLevel(), List.of(player), EntityType.SKELETON, settings(50, 50, 60, 300, 96), h.getLevel().getRandom(), null).ifPresent(at -> {
                if (at.getY() == street) found[0]++;
                else if (at.getY() == floor) found[1]++;
            });
        }
        return found;
    }

    /** The mod's own pool loads, names installed monsters, and applies in the overworld only. */
    @GameTest(template = EMPTY)
    public static void defaultPoolLoads(GameTestHelper h) {
        SpawnPool pool = SpawnPools.LOADER.get(ApocRaid.id("default")).orElse(null);
        h.assertTrue(pool != null, "apoc_raid:default did not load: " + SpawnPools.LOADER.entries().keySet());
        h.assertTrue(pool.entries().size() >= 5, "the default pool has " + pool.entries().size() + " entries");
        for (SpawnPool.Entry entry : pool.entries()) {
            h.assertTrue(entry.type().filter(t -> t.getCategory() == MobCategory.MONSTER).isPresent(), entry.entity() + " is not an installed monster");
        }
        h.assertTrue(pool.appliesIn(Level.OVERWORLD, RegionQuery.Info.NEUTRAL), "the default pool does not apply in the overworld");
        h.assertFalse(pool.appliesIn(Level.NETHER, RegionQuery.Info.NEUTRAL), "the default pool applies in the nether");
        h.succeed();
    }

    private static void assertVeto(GameTestHelper h, Director.Veto expected, Director.Veto got) {
        h.assertTrue(got == expected, "expected the veto " + expected + ", got " + got);
    }

    private static Vec3 spot(GameTestHelper h, ServerPlayer player, DirectorSettings s, Vec3 hotspot) {
        Optional<BlockPos> at = Director.findSpawnPos(h.getLevel(), List.of(player), EntityType.ZOMBIE, s, h.getLevel().getRandom(), hotspot);
        h.assertTrue(at.isPresent(), "found no spawn spot");
        return Vec3.atBottomCenterOf(at.get());
    }

    /** The cosine between where the player looks and the middle of something standing at {@code feet}. */
    private static double facing(ServerPlayer player, Vec3 feet) {
        Vec3 to = feet.add(0, EntityType.ZOMBIE.getHeight() / 2, 0).subtract(player.getEyePosition());
        return player.getViewVector(1).dot(to) / to.length();
    }

    private static ServerPlayer playerAt(GameTestHelper h, double x, double z, float yRot) {
        ServerPlayer player = RaidTestPlayers.neutral(h.makeMockServerPlayerInLevel());
        Vec3 at = h.absoluteVec(new Vec3(x, 0, z));
        player.moveTo(at.x, at.y, at.z, yRot, 0);
        return player;
    }

    /** Force-loads the chunks within {@code radius} chunks of the player; returns those this call forced. */
    private static List<ChunkPos> forceChunksAround(ServerLevel level, ServerPlayer player, int radius) {
        return forceChunksAround(level, player.blockPosition(), radius);
    }

    /** Force-loads the chunks within {@code radius} chunks of {@code at}; returns those this call forced. */
    private static List<ChunkPos> forceChunksAround(ServerLevel level, BlockPos at, int radius) {
        ChunkPos centre = new ChunkPos(at);
        List<ChunkPos> forced = new ArrayList<>();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                if (level.setChunkForced(centre.x + dx, centre.z + dz, true)) forced.add(new ChunkPos(centre.x + dx, centre.z + dz));
            }
        }
        return forced;
    }

    private static void leave(GameTestHelper h, ServerPlayer player) {
        h.getLevel().getServer().getPlayerList().remove(player);
    }

    private static Mob directorZombie(GameTestHelper h, double x, double z) {
        return directorMob(h, EntityType.ZOMBIE, x, z);
    }

    private static Mob directorMob(GameTestHelper h, EntityType<? extends Mob> type, double x, double z) {
        Mob mob = type.create(h.getLevel());
        Vec3 at = h.absoluteVec(new Vec3(x + 0.5, 0, z + 0.5));
        mob.moveTo(at.x, at.y, at.z, 0, 0);
        SpawnOrigin.mark(mob, Director.ORIGIN);
        h.getLevel().addFreshEntity(mob);
        return mob;
    }

    /** Removes a monster and whatever it rides or carries (a zombie may come as a chicken jockey). */
    private static void discard(Entity entity) {
        entity.getRootVehicle().getSelfAndPassengers().toList().forEach(Entity::discard);
    }
}
