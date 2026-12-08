package dev.apoc.raid.gametest;

import dev.apoc.lib.attach.SpawnOrigin;
import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.director.Director;
import dev.apoc.raid.director.DirectorIndex;
import dev.apoc.raid.director.DirectorSettings;
import dev.apoc.raid.director.NoiseHeat;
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
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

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
    private static final List<SpawnPool> ZOMBIES = List.of(new SpawnPool(List.of(), List.of(), 1, 5,
            List.of(SpawnPool.Entry.of(ResourceLocation.withDefaultNamespace("zombie"), 1))));

    private DirectorGameTests() {}

    private static DirectorSettings settings(int maxSpawns, int capPerPlayer, int capPerRegion, int capServer, double reclaim) {
        return settings(maxSpawns, capPerPlayer, capPerRegion, capServer, reclaim, true);
    }

    private static DirectorSettings settings(int maxSpawns, int capPerPlayer, int capPerRegion, int capServer, double reclaim,
                                             boolean lightRules) {
        return new DirectorSettings(20, 40, 16, 3, 7, 50, 50, maxSpawns, capPerPlayer, capPerRegion, capServer, reclaim,
                5 * 60_000L, 64, lightRules);
    }

    /** No more director monsters near a cluster than capPerPlayer times its players, however large the budget. */
    @GameTest(template = ARENA, batch = "director_cap_player")
    public static void capNearPlayers(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer player = playerAt(h, CENTRE, CENTRE, 0);
        List<Mob> spawned = new ArrayList<>();
        try {
            DirectorSettings s = settings(50, 4, 60, 300, 96);
            spawned.addAll(Director.evaluate(level, List.of(player), s, ZOMBIES, level.getRandom()));
            h.assertTrue(spawned.size() == 4, "expected 4 under a cap of 4, spawned " + spawned.size());
            List<Mob> more = Director.evaluate(level, List.of(player), s, ZOMBIES, level.getRandom());
            spawned.addAll(more);
            h.assertTrue(more.isEmpty(), "spawned " + more.size() + " more past the cap");
            for (Mob mob : spawned) {
                h.assertTrue(SpawnOrigin.get(mob).equals(Director.ORIGIN), "a director zombie is marked " + SpawnOrigin.get(mob));
                h.assertTrue(DirectorIndex.in(level.dimension()).contains(mob), "a director zombie is missing from the index");
            }
        } finally {
            leave(h, player);
            spawned.forEach(DirectorGameTests::discard);
        }
        for (Mob mob : spawned) h.assertFalse(DirectorIndex.in(level.dimension()).contains(mob), "a removed zombie stayed in the index");
        h.succeed();
    }

    /** No more than capPerRegion in one region. */
    @GameTest(template = ARENA, batch = "director_cap_region")
    public static void capPerRegion(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer player = playerAt(h, CENTRE, CENTRE, 0);
        List<Mob> spawned = new ArrayList<>();
        try {
            spawned.addAll(Director.evaluate(level, List.of(player), settings(50, 50, 3, 300, 96), ZOMBIES, level.getRandom()));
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
            spawned.addAll(Director.evaluate(level, List.of(player), settings(50, 50, 60, cap, 96), ZOMBIES, level.getRandom()));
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
                List<Mob> now = Director.tick(level, List.of(a, b), s, ZOMBIES, t, level.getRandom());
                h.assertTrue(now.size() <= 1, "two players of one cluster were looked at separately at " + t);
                if (!now.isEmpty()) looks.add(t);
                spawned.addAll(now);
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
    @GameTest(template = ARENA, batch = "director_configured", timeoutTicks = 200)
    public static void configuredDirectorSpawnsFromItsPools(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer player = playerAt(h, CENTRE, CENTRE, 0);
        List<ChunkPos> forced = forceChunksAround(level, player, 5);
        DirectorSettings s = RaidConfig.director();
        List<SpawnPool> pools = SpawnPools.all();
        List<Mob> spawned = new ArrayList<>();
        h.succeedWhen(() -> {
            if (spawned.isEmpty()) spawned.addAll(Director.evaluate(level, List.of(player), s, pools, level.getRandom()));
            h.assertTrue(!spawned.isEmpty(), "the director spawned nothing yet");
            for (Mob mob : spawned) {
                double distance = Math.sqrt(player.distanceToSqr(mob));
                h.assertTrue(distance >= s.minDistance() && distance <= s.maxDistance() + 3, "a monster " + distance + " blocks away");
                h.assertTrue(SpawnOrigin.get(mob).equals(Director.ORIGIN), "a director monster is marked " + SpawnOrigin.get(mob));
                h.assertTrue(mob.getType().getCategory() == MobCategory.MONSTER, "the default pool spawned " + mob.getType());
            }
            spawned.forEach(DirectorGameTests::discard);
            forced.forEach(c -> level.setChunkForced(c.x, c.z, false));
            leave(h, player);
        });
    }

    /**
     * The running director, through its server-tick listener: with doMobSpawning turned on for this test, the config's
     * numbers and the loaded pools, it spawns around a player and stops at that player's budget. Afterwards
     * doMobSpawning goes back to what it was, and every mob that joined any level meanwhile is removed (the server's
     * other players, left over from the lib's tests, get monsters too).
     */
    @GameTest(template = ARENA, batch = "director_live", timeoutTicks = 300)
    public static void runsOnTheServerTick(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MinecraftServer server = level.getServer();
        h.assertTrue(RaidConfig.directorEnabled(), "the director is off in the config");
        ServerPlayer player = playerAt(h, CENTRE, CENTRE, 0);
        DirectorTestHooks.recordJoins();
        List<ChunkPos> forced = forceChunksAround(level, player, 5);
        GameRules.BooleanValue spawning = level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING);
        boolean spawningWas = spawning.get();
        spawning.set(true, server);
        DirectorSettings s = RaidConfig.director();
        boolean nightAtStart = level.isNight();
        h.runAfterDelay(160, () -> {
            spawning.set(spawningWas, server);
            double reach = s.maxDistance() + 16;
            List<Mob> ours = DirectorIndex.in(level.dimension()).stream().filter(m -> m.distanceToSqr(player) <= reach * reach).toList();
            double heat = NoiseHeat.heatNear(level.dimension(), player.position(), s.clusterRadius() / 2 + s.maxDistance(), server.getTickCount());
            RegionQuery.Info region = RegionQuery.get().at(level, player.blockPosition());
            int budget = Math.max(Director.budget(s, 1, 1, nightAtStart, region, heat), Director.budget(s, 1, 1, level.isNight(), region, heat));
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
     * With lightRules on, no monster where block light is above the dimension's limit (0 in the overworld): glowstone set
     * into the floor lights the whole arena. Animals still find spots, and with the rule off monsters do too.
     */
    @GameTest(template = ARENA, batch = "director_light", timeoutTicks = 60)
    public static void monstersStayOutOfBlockLight(GameTestHelper h) {
        for (int x = 0; x <= 16; x += 4) for (int z = 0; z <= 16; z += 4) h.setBlock(x, -1, z, Blocks.GLOWSTONE);
        ServerPlayer player = playerAt(h, CENTRE, CENTRE, 0);
        h.runAfterDelay(10, () -> { // light spreads over a few ticks
            ServerLevel level = h.getLevel();
            try {
                DirectorSettings rules = settings(50, 50, 60, 300, 96, true);
                for (int i = 0; i < 30; i++) {
                    h.assertTrue(Director.findSpawnPos(level, List.of(player), EntityType.ZOMBIE, rules, level.getRandom(), null).isEmpty(),
                            "a zombie spot in block light");
                }
                h.assertTrue(Director.findSpawnPos(level, List.of(player), EntityType.COW, rules, level.getRandom(), null).isPresent(),
                        "no spot for a cow, which is not a monster");
                h.assertTrue(Director.findSpawnPos(level, List.of(player), EntityType.ZOMBIE, settings(50, 50, 60, 300, 96, false),
                        level.getRandom(), null).isPresent(), "no zombie spot with lightRules off");
            } finally {
                leave(h, player);
            }
            h.succeed();
        });
    }

    /** Another mod refusing the director's spot (PositionCheck FAIL) keeps its monster out. */
    @GameTest(template = ARENA, batch = "director_refused")
    public static void refusedSpotsStayEmpty(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer player = playerAt(h, CENTRE, CENTRE, 0);
        List<Mob> spawned = new ArrayList<>();
        try {
            DirectorTestHooks.refuseDirectorSpots = true;
            spawned.addAll(Director.evaluate(level, List.of(player), settings(4, 30, 60, 300, 96), ZOMBIES, level.getRandom()));
            h.assertTrue(spawned.isEmpty(), "the director spawned " + spawned.size() + " on refused spots");
            DirectorTestHooks.refuseDirectorSpots = false;
            spawned.addAll(Director.evaluate(level, List.of(player), settings(4, 30, 60, 300, 96), ZOMBIES, level.getRandom()));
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
            spawned.addAll(Director.evaluate(level, List.of(player), settings(50, 7, 60, 300, 96), ZOMBIES, level.getRandom()));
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
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        Vec3 at = h.absoluteVec(new Vec3(x, 0, z));
        player.moveTo(at.x, at.y, at.z, yRot, 0);
        return player;
    }

    /** Force-loads the chunks within {@code radius} chunks of the player; returns those this call forced. */
    private static List<ChunkPos> forceChunksAround(ServerLevel level, ServerPlayer player, int radius) {
        ChunkPos centre = new ChunkPos(player.blockPosition());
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
