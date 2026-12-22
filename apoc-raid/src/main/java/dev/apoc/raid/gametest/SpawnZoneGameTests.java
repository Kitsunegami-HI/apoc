package dev.apoc.raid.gametest;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.lib.service.SafehouseQuery;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.director.Director;
import dev.apoc.raid.director.DirectorIndex;
import dev.apoc.raid.director.DirectorSettings;
import dev.apoc.raid.director.Occupations;
import dev.apoc.raid.director.SpawnMarkerBlockEntity;
import dev.apoc.raid.director.SpawnMarkers;
import dev.apoc.raid.director.SpawnPool;
import dev.apoc.raid.director.SpawnZone;
import dev.apoc.raid.director.SpawnZones;
import dev.apoc.raid.extraction.Camps;
import dev.apoc.raid.extraction.Safehouses;
import dev.apoc.raid.region.Regions;
import dev.apoc.raid.sortie.Sorties;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Where monsters are named a place: the spawn zones, which outrank the no-spawn zones, and the spawn markers of
 * buildings. Distances are shrunk to the arena (3-7 blocks), as in {@link DirectorGameTests}; each test has a batch of its
 * own.
 */
@GameTestHolder(ApocRaid.MODID)
@PrefixGameTestTemplate(false)
public final class SpawnZoneGameTests {
    private static final String ARENA = "gametest/arena";
    private static final double CENTRE = 8.5;
    /** Looking west, away from the arena's east side. */
    private static final float WEST = 90, EAST = -90;
    private static final BlockPos MARKER = new BlockPos(13, 0, 8);
    /** A pool for markers alone: skeletons (GameTest data, not in the jar). */
    private static final ResourceLocation POOL = ApocRaid.id("gametest/marker");
    private static final ResourceLocation HAVEN = ApocRaid.id("gametest/haven");
    private static final List<SpawnPool> SKELETONS = List.of(new SpawnPool(List.of(), List.of(), 1, 5,
            List.of(SpawnPool.Entry.of(ResourceLocation.withDefaultNamespace("skeleton"), 1))));

    private SpawnZoneGameTests() {}

    private static DirectorSettings settings(int capPerPlayer, int capPerRegion, int capServer, double reclaim) {
        return settings(capPerPlayer, capPerRegion, capServer, reclaim, 64);
    }

    private static DirectorSettings settings(int capPerPlayer, int capPerRegion, int capServer, double reclaim, int attempts) {
        DirectorSettings d = DirectorSettings.DEFAULT;
        return new DirectorSettings(20, 40, 16, 3, 7, 50, 50, 50, capPerPlayer, capPerRegion, capServer, reclaim,
                5 * 60_000L, attempts, d.lightRules(), d.enabled(), d.dimensions(), List.of(), d.respectSafeZones(), d.enclosedCheck(),
                d.enclosedMaxCells(), 1_000_000, d.enclosedPlayerShare());
    }

    private static DirectorSettings settings() {
        return settings(30, 60, 300, 96);
    }

    private static ServerPlayer playerAt(GameTestHelper h, double x, double z, float yRot) {
        ServerPlayer player = RaidTestPlayers.at(h, x, 0, z);
        turn(player, yRot);
        return player;
    }

    private static void turn(ServerPlayer player, float yRot) {
        player.setYRot(yRot);
        player.setYHeadRot(yRot); // where they look
    }

    private static void discard(List<Mob> mobs) {
        for (Mob mob : mobs) mob.getRootVehicle().getSelfAndPassengers().toList().forEach(e -> e.discard());
    }

    private static int command(ServerLevel level, String what) {
        var source = level.getServer().createCommandSourceStack().withLevel(level).withPermission(2).withSuppressedOutput();
        try {
            return level.getServer().getCommands().getDispatcher().execute("apoc_raid " + what, source);
        } catch (CommandSyntaxException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * A spawn zone comes after the switches and before everything that keeps a place free: the no-spawn zones of the config
     * and the admins, the camp, a safehouse, a region's safe zone.
     */
    @GameTest(template = ARENA, batch = "spawn_zone_veto")
    public static void spawnZonesOutrankNoSpawnZones(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos at = h.absolutePos(new BlockPos(8, 0, 8));
        BlockPos beside = at.offset(3, 0, 0);
        RegionPos region = RegionPos.of(at);
        DirectorSettings none = settings();
        DirectorSettings spawn = none.withSpawnZones(List.of(SpawnZone.column("test", Level.OVERWORLD, at, 2)));
        DirectorSettings both = spawn.withNoSpawnZones(List.of(SpawnZone.column("test", Level.OVERWORLD, at, 8)));
        try {
            veto(h, Director.Veto.NONE, both, at, "in a no-spawn zone of the config");
            veto(h, Director.Veto.NO_SPAWN_ZONE, both, beside, "beside it, in the no-spawn zone");
            h.assertTrue(Director.veto(false, both, level, EntityType.ZOMBIE, at) == Director.Veto.SERVER_NO_MONSTERS, "spawn-monsters does not stop it");
            veto(h, Director.Veto.DIRECTOR_OFF, both.withSwitches(false, both.dimensions()), at, "with the director off");
            veto(h, Director.Veto.DIMENSION_OFF, both.withSwitches(true, List.of(Level.NETHER.location())), at, "in a dimension it is not on in");

            SpawnZones.of(level.getServer()).put(SpawnZones.Kind.NO_SPAWN, SpawnZone.column("gametest_zones", Level.OVERWORLD, at, 8));
            veto(h, Director.Veto.NONE, spawn, at, "in an admin's no-spawn zone");
            SpawnZones.of(level.getServer()).remove(SpawnZones.Kind.NO_SPAWN, "gametest_zones");
            Camps.setTestAnchorage(GlobalPos.of(level.dimension(), at));
            veto(h, Director.Veto.NONE, spawn, at, "in the camp");
            veto(h, Director.Veto.NO_SPAWN_ZONE, none, at, "in the camp, without it");
            Camps.setTestAnchorage(null);
            Safehouses.setTestQuery(ExtractionGameTests.safehouses(level, List.of(new SafehouseQuery.Safehouse(at, 8))));
            veto(h, Director.Veto.NONE, spawn, at, "in a safehouse");
            veto(h, Director.Veto.NO_SPAWN_ZONE, none, at, "in a safehouse, without it");
            Safehouses.setTestQuery(null);
            Regions.pin(level, region, Optional.of(HAVEN));
            veto(h, Director.Veto.NONE, spawn, at, "in a safe zone");
            veto(h, Director.Veto.SAFE_ZONE, none, at, "in a safe zone, without it");
        } finally {
            SpawnZones.of(level.getServer()).remove(SpawnZones.Kind.NO_SPAWN, "gametest_zones");
            Camps.setTestAnchorage(null);
            Safehouses.setTestQuery(null);
            Regions.pin(level, region, Optional.empty());
        }
        h.succeed();
    }

    private static void veto(GameTestHelper h, Director.Veto expected, DirectorSettings settings, BlockPos at, String where) {
        Director.Veto got = Director.veto(true, settings, h.getLevel(), EntityType.ZOMBIE, at);
        h.assertTrue(got == expected, where + ", the veto is " + got + ", not " + expected);
    }

    /**
     * In the middle of a no-spawn zone, or over one, or in a safe zone, what would come comes to a spawn zone an admin set, however
     * small, and nowhere else (one place tried for each: a place drawn at random seldom lies in it); with that gone, nothing.
     */
    @GameTest(template = ARENA, batch = "spawn_zone_look")
    public static void theDirectorFillsASpawnZone(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer player = playerAt(h, CENTRE, CENTRE, WEST);
        SpawnZone zone = SpawnZone.box("gametest_zone", Level.OVERWORLD, h.absolutePos(new BlockPos(13, 0, 7)), h.absolutePos(new BlockPos(14, 2, 9)));
        DirectorSettings open = settings(30, 60, 300, 96, 1);
        DirectorSettings shut = open.withNoSpawnZones(List.of(SpawnZone.column("test", Level.OVERWORLD, player.blockPosition(), 64)));
        RegionPos region = RegionPos.of(player.blockPosition());
        List<Mob> spawned = new ArrayList<>();
        try {
            BlockPos a = zone.from(), b = zone.to();
            h.assertTrue(command(level, "spawnzone add gametest_zone box " + a.getX() + " " + a.getY() + " " + a.getZ() + " " + b.getX() + " "
                    + b.getY() + " " + b.getZ()) == 1, "/apoc_raid spawnzone add did not add it");
            Vec3 floor = player.position();
            BlockPos low = player.blockPosition().offset(-64, 0, -64), high = player.blockPosition().offset(64, 2, 64);
            DirectorSettings below = open.withNoSpawnZones(List.of(SpawnZone.box("test", Level.OVERWORLD, low, high)));
            for (String where : List.of("in a no-spawn zone", "over a no-spawn zone", "in a safe zone")) {
                DirectorSettings s = where.equals("in a no-spawn zone") ? shut : where.equals("over a no-spawn zone") ? below : open;
                player.setPos(floor.add(0, s == below ? 3 : 0, 0));
                if (s == open) Regions.pin(level, region, Optional.of(HAVEN));
                List<Mob> now = new ArrayList<>();
                for (int look = 0; look < 4; look++) {
                    List<Mob> came = Director.evaluate(level, List.of(player), s, SKELETONS, level.getRandom(), 1, 0);
                    now.addAll(came);
                    discard(came); // out of the next one's way
                }
                h.assertTrue(now.size() >= 3, where + ", " + now.size() + " came to the spawn zone in four looks");
                for (Mob mob : now) {
                    h.assertTrue(zone.covers(level.dimension(), mob.blockPosition()), where + ", one came outside the spawn zone, at " + h.relativePos(mob.blockPosition()));
                }
            }
            Regions.pin(level, region, Optional.empty());
            h.assertTrue(command(level, "spawnzone list") == 1, "/apoc_raid spawnzone list does not show it");
            h.assertTrue(command(level, "spawnzone remove gametest_zone") == 1, "/apoc_raid spawnzone remove did not remove it");
            for (int look = 0; look < 4; look++) spawned.addAll(Director.evaluate(level, List.of(player), shut, SKELETONS, level.getRandom()));
            h.assertTrue(spawned.isEmpty(), "with the spawn zone gone, some came to the no-spawn zone");
        } finally {
            SpawnZones.of(level.getServer()).remove(SpawnZones.Kind.SPAWN, "gametest_zone");
            Regions.pin(level, region, Optional.empty());
            RaidTestPlayers.leave(player);
            discard(spawned);
        }
        h.succeed();
    }

    // ---- markers ----

    /** A marker at {@link #MARKER} that brings {@code count} out of {@link #POOL} within {@code radius}. */
    private static SpawnMarkerBlockEntity marker(GameTestHelper h, int count, int radius) {
        h.setBlock(MARKER, SpawnMarkers.BLOCK.get());
        SpawnMarkerBlockEntity marker = h.getBlockEntity(MARKER);
        CompoundTag data = new CompoundTag();
        data.putString("pool", POOL.toString());
        data.putInt("count", count);
        data.putInt("radius", radius);
        marker.loadCustomOnly(data, h.getLevel().registryAccess());
        return marker;
    }

    /** Mobs spawn (the GameTest server's rules say not) while {@code test} runs, and the marker is taken away after it. */
    private static void withMarkers(GameTestHelper h, List<Mob> spawned, ServerPlayer player, Runnable test) {
        GameRules.BooleanValue spawning = h.getLevel().getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING);
        boolean was = spawning.get();
        try {
            spawning.set(true, h.getLevel().getServer());
            test.run();
        } finally {
            spawning.set(was, h.getLevel().getServer());
            h.setBlock(MARKER, Blocks.AIR);
            RaidTestPlayers.leave(player);
            discard(spawned);
        }
        h.succeed();
    }

    /**
     * Once someone on a sortie is about, a marker brings as many as it says, out of its pool, near it; once in each of its
     * region's epochs, those still there counting. They are the director's and come as its own, but stay: it does not
     * reclaim them, nor count them to what it may have round a player or in a region. They count to the server's cap.
     */
    @GameTest(template = ARENA, batch = "spawn_marker_epoch")
    public static void aMarkerBringsItsMonstersOnceAnEpoch(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer player = playerAt(h, 5.5, CENTRE, WEST);
        SpawnMarkerBlockEntity marker = marker(h, 3, 2);
        BlockPos at = h.absolutePos(MARKER);
        List<Mob> spawned = new ArrayList<>();
        withMarkers(h, spawned, player, () -> {
            h.assertTrue(SpawnMarkers.look(marker, settings()).isEmpty(), "with nobody on a sortie, some came");
            Sorties.start(player, player.blockPosition());
            h.assertTrue(SpawnMarkers.look(marker, settings(30, 60, DirectorIndex.total(), 96)).isEmpty(), "past the server's cap, some came");
            List<Mob> first = SpawnMarkers.look(marker, settings());
            spawned.addAll(first);
            h.assertTrue(first.size() == 3, "a marker for 3 brought " + first.size());
            for (Mob mob : first) {
                BlockPos off = mob.blockPosition().subtract(at);
                h.assertTrue(mob.getType() == EntityType.SKELETON && DirectorIndex.isDirectors(mob), "it brought " + mob);
                h.assertTrue(Math.max(Math.abs(off.getX()), Math.abs(off.getZ())) <= 2 && Math.abs(off.getY()) <= 2, "one came " + off + " from it");
                h.assertTrue(mob.isPersistenceRequired() && at.equals(mob.getData(SpawnMarkers.FROM)), "one would not stay: " + mob);
            }
            Director.reclaim(level, settings(30, 60, 300, 1));
            h.assertTrue(first.stream().noneMatch(Mob::isRemoved), "the director reclaimed some");

            // They leave the director its own room: 2 round a player, 2 in the region.
            List<Mob> director = Director.evaluate(level, List.of(player), settings(2, 2, 300, 96), SKELETONS, level.getRandom());
            spawned.addAll(director);
            h.assertTrue(!director.isEmpty(), "with the marker's about, the director has no room");
            discard(director);

            first.getFirst().discard();
            h.assertTrue(SpawnMarkers.look(marker, settings()).isEmpty(), "some came twice in one epoch");
            Regions.refresh(level, RegionPos.of(at));
            // With two standing about, a look may hit on no room, and the next does: as in the game.
            List<Mob> second = List.of();
            for (int looks = 0; looks < 20 && second.isEmpty(); looks++) second = SpawnMarkers.look(marker, settings());
            spawned.addAll(second);
            h.assertTrue(second.size() == 1, "in the next epoch, two of the three still there, " + second.size() + " came");
            CompoundTag saved = marker.saveCustomOnly(level.registryAccess());
            marker.loadCustomOnly(saved, level.registryAccess());
            discard(spawned);
            h.assertTrue(SpawnMarkers.look(marker, settings()).isEmpty(), "loaded again, it has forgotten it brought some in this epoch");
        });
    }

    /**
     * One that says how likely it is brings them as likely as that, drawn once in each epoch: not there this time, it does
     * not draw again till the next; one that never brings any marks the epoch all the same. One that says how near someone
     * has to come brings them for one that far, and not for one further off. Both are kept as it is saved.
     */
    @GameTest(template = ARENA, batch = "spawn_marker_chance")
    public static void aMarkerIsThereAsLikelyAsItSays(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer player = playerAt(h, 5.5, CENTRE, WEST);
        SpawnMarkerBlockEntity marker = marker(h, 1, 2);
        BlockPos at = h.absolutePos(MARKER);
        List<Mob> spawned = new ArrayList<>();
        withMarkers(h, spawned, player, () -> {
            Sorties.start(player, player.blockPosition());
            tune(h, marker, 0, SpawnMarkers.REACH);
            for (int epoch = 0; epoch < 5; epoch++) {
                none(h, marker, settings(), "never there, in epoch " + epoch);
                Regions.refresh(level, RegionPos.of(at));
            }
            tune(h, marker, 0.5F, SpawnMarkers.REACH);
            int there = 0;
            for (int epoch = 0; epoch < 60; epoch++) {
                List<Mob> came = SpawnMarkers.look(marker, settings());
                if (!came.isEmpty()) there++;
                discard(came);
                none(h, marker, settings(), "looked at again in the same epoch");
                Regions.refresh(level, RegionPos.of(at));
            }
            h.assertTrue(there >= 15 && there <= 45, "half the time, it was there " + there + " times in 60");

            tune(h, marker, 1, 96);
            Vec3 here = player.position();
            player.moveTo(at.getX() - 97.5, here.y, here.z, WEST, 0);
            none(h, marker, settings(), "97 blocks off, with a reach of 96");
            player.moveTo(at.getX() - 60.5, here.y, here.z, WEST, 0);
            List<Mob> far = SpawnMarkers.look(marker, settings());
            spawned.addAll(far);
            h.assertTrue(far.size() == 1, "60 blocks off, with a reach of 96, " + far.size() + " came");
            CompoundTag saved = marker.saveCustomOnly(level.registryAccess());
            h.assertTrue(saved.getInt("reach") == 96 && !saved.contains("chance"), "it is saved as " + saved);
            tune(h, marker, 0.25F, 7);
            saved = marker.saveCustomOnly(level.registryAccess());
            marker.loadCustomOnly(saved, level.registryAccess());
            h.assertTrue(marker.chance() == 0.25F && marker.reach() == 7, "loaded again, it has chance " + marker.chance() + " and reach " + marker.reach());
        });
    }

    /**
     * Who holds a building is drawn by weight, the same each time for the same building and epoch: half and half over many,
     * never one of no weight. Two markers of a region outside any structure agree, epoch after epoch.
     */
    @GameTest(template = ARENA, batch = "spawn_marker_occupation")
    public static void aBuildingIsHeldByOneSideAtATime(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Occupations.Occupation even = new Occupations.Occupation(Map.of("a", 1, "b", 1)), held = new Occupations.Occupation(Map.of("a", 1, "b", 0));
        ResourceLocation id = ApocRaid.id("gametest/even");
        int a = 0;
        for (long epoch = 0; epoch < 400; epoch++) {
            String side = Occupations.draw(even, 1234, 99, epoch, id).orElseThrow();
            h.assertTrue(side.equals(Occupations.draw(even, 1234, 99, epoch, id).orElseThrow()), "drawn twice, epoch " + epoch + " came out two ways");
            if (side.equals("a")) a++;
            h.assertTrue(Occupations.draw(held, 1234, epoch, epoch, id).orElseThrow().equals("a"), "one of no weight held it");
        }
        h.assertTrue(a > 150 && a < 250, "half and half, one held it " + a + " times in 400");
        h.assertTrue(Occupations.draw(new Occupations.Occupation(Map.of("a", 0)), 1, 1, 1, id).isEmpty(), "with no weight at all, one held it");
        // Two places in one region, the arena's corner and one 13 blocks off it each way, whichever way stays in the region.
        BlockPos one = h.absolutePos(new BlockPos(1, 1, 1));
        RegionPos region = RegionPos.of(one);
        BlockPos other = one.offset(RegionPos.of(one.offset(13, 0, 0)).equals(region) ? 13 : -13, 0, RegionPos.of(one.offset(0, 0, 13)).equals(region) ? 13 : -13);
        for (int epoch = 0; epoch < 8; epoch++) {
            Optional<String> first = Occupations.holder(level, id, one), second = Occupations.holder(level, id, other);
            h.assertTrue(first.isPresent() && first.equals(second), "two markers of a region, epoch " + epoch + ": " + first + " and " + second);
            Regions.refresh(level, RegionPos.of(one));
        }
        h.assertTrue(Occupations.holder(level, ApocRaid.id("gametest/no_such"), one).isEmpty(), "an occupation there is not has a holder");
        // A building is one from its cellar to its roof.
        BlockPos in = LootValueGameTests.stands(level, h.absolutePos(BlockPos.ZERO).offset(4800, 0, 800), BuiltinStructures.DESERT_PYRAMID);
        BlockPos home = Occupations.home(level, in);
        h.assertTrue(home.equals(Occupations.home(level, in.above(9))) && home.equals(Occupations.home(level, in.offset(-9, 4, 5))), "its floors tell the time in different places");
        h.assertTrue(Occupations.home(level, one).equals(one), "what is in no building does not go by where it is");
        for (int epoch = 0; epoch < 8; epoch++) {
            Optional<String> below = Occupations.holder(level, id, in), above = Occupations.holder(level, id, in.above(9)), beside = Occupations.holder(level, id, in.offset(-9, 4, 5));
            h.assertTrue(below.isPresent() && below.equals(above) && below.equals(beside), "floors of one building, epoch " + epoch + ": " + below + ", " + above + " and " + beside);
            Regions.refresh(level, RegionPos.of(in));
        }
        h.succeed();
    }

    /**
     * A marker of a side brings its monsters while its side holds the building, and not while another does; then those it
     * brought go, as nobody sees them. One of an occupation there is not brings nothing. Its occupation and side are kept as
     * it is saved.
     */
    @GameTest(template = ARENA, batch = "spawn_marker_side")
    public static void aMarkerBringsItsMonstersForItsSide(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer player = playerAt(h, 5.5, CENTRE, WEST);
        SpawnMarkerBlockEntity marker = marker(h, 1, 2);
        List<Mob> spawned = new ArrayList<>();
        withMarkers(h, spawned, player, () -> {
            Sorties.start(player, player.blockPosition());
            side(h, marker, "apoc_raid:gametest/held", "b");
            none(h, marker, settings(), "while the other side holds it");
            side(h, marker, "apoc_raid:gametest/no_such", "a");
            none(h, marker, settings(), "of an occupation there is not");
            side(h, marker, "apoc_raid:gametest/held", "a");
            List<Mob> came = SpawnMarkers.look(marker, settings());
            spawned.addAll(came);
            h.assertTrue(came.size() == 1, "while its side holds it, " + came.size() + " came");
            CompoundTag saved = marker.saveCustomOnly(level.registryAccess());
            h.assertTrue(saved.getString("occupation").equals("apoc_raid:gametest/held") && saved.getString("side").equals("a"), "it is saved as " + saved);
            side(h, marker, "apoc_raid:gametest/held", "b");
            h.assertTrue(SpawnMarkers.look(marker, settings()).isEmpty(), "another side holds it, and some came");
            h.assertTrue(came.getFirst().isRemoved(), "another side holds it, and what came for the first is still there");
        });
    }

    /** Has {@code marker} go by who holds its building under {@code occupation}, bringing monsters for {@code side}. */
    private static void side(GameTestHelper h, SpawnMarkerBlockEntity marker, String occupation, String side) {
        CompoundTag data = marker.saveCustomOnly(h.getLevel().registryAccess());
        data.putString("occupation", occupation);
        data.putString("side", side);
        marker.loadCustomOnly(data, h.getLevel().registryAccess());
    }

    /**
     * An entry with others brings them all at once, about it, as one: all of the marker's, of the entry's role, with their
     * own data. While any of them is still there it brings none. Bosses are not held to one a region: another marker's
     * squad of bosses comes in the same region.
     */
    @GameTest(template = ARENA, batch = "spawn_marker_squad")
    public static void aMarkerBringsASquadAsOne(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer player = playerAt(h, 5.5, CENTRE, WEST);
        SpawnMarkerBlockEntity marker = marker(h, 1, 3);
        pool(h, marker, "apoc_raid:gametest/squad");
        BlockPos at = h.absolutePos(MARKER);
        BlockPos second = new BlockPos(13, 0, 3);
        List<Mob> spawned = new ArrayList<>();
        withMarkers(h, spawned, player, () -> {
            try {
                Sorties.start(player, player.blockPosition());
                List<Mob> came = SpawnMarkers.look(marker, settings());
                spawned.addAll(came);
                h.assertTrue(came.size() == 3, "a squad of three, " + came.size() + " came: " + came);
                h.assertTrue(came.stream().map(Mob::getType).toList().equals(List.of(EntityType.SKELETON, EntityType.ZOMBIE, EntityType.HUSK)), "came " + came);
                for (Mob mob : came) {
                    h.assertTrue(at.equals(mob.getData(SpawnMarkers.FROM)) && DirectorIndex.is(mob, SpawnPool.Role.BOSS), "one is not the marker's boss: " + mob);
                    h.assertTrue(mob.blockPosition().closerThan(came.getFirst().blockPosition(), 9), "one came far from the first: " + mob);
                }
                h.assertTrue(came.get(2).isLeftHanded(), "one came without its data");
                // Another marker of bosses in the region brings its own.
                h.setBlock(second, SpawnMarkers.BLOCK.get());
                SpawnMarkerBlockEntity other = h.getBlockEntity(second);
                CompoundTag data = new CompoundTag();
                data.putInt("count", 1);
                data.putInt("radius", 2);
                other.loadCustomOnly(data, level.registryAccess());
                pool(h, other, "apoc_raid:gametest/squad");
                List<Mob> theirs = SpawnMarkers.look(other, settings());
                spawned.addAll(theirs);
                h.assertTrue(theirs.size() == 3, "with one squad of bosses in the region, another marker brought " + theirs.size());
                came.get(0).discard();
                came.get(1).discard();
                Regions.refresh(level, RegionPos.of(at));
                none(h, marker, settings(), "with one of its squad still there");
            } finally {
                h.setBlock(second, Blocks.AIR);
            }
        });
    }

    /** Has {@code marker} draw from {@code pool}. */
    private static void pool(GameTestHelper h, SpawnMarkerBlockEntity marker, String pool) {
        CompoundTag data = marker.saveCustomOnly(h.getLevel().registryAccess());
        data.putString("pool", pool);
        marker.loadCustomOnly(data, h.getLevel().registryAccess());
    }

    /** Has {@code marker} say how likely it is and how near someone has to come, as its data would. */
    private static void tune(GameTestHelper h, SpawnMarkerBlockEntity marker, float chance, int reach) {
        CompoundTag data = marker.saveCustomOnly(h.getLevel().registryAccess());
        data.putFloat("chance", chance);
        data.putInt("reach", reach);
        marker.loadCustomOnly(data, h.getLevel().registryAccess());
    }

    /**
     * Nothing comes while a player sees the place or is near it, nor unless someone on a sortie is within reach, nor where
     * mobs do not spawn or the director is off; a no-spawn zone does not stop it.
     */
    @GameTest(template = ARENA, batch = "spawn_marker_seen")
    public static void aMarkerWaitsUnseen(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer player = playerAt(h, 6.5, CENTRE, EAST);
        SpawnMarkerBlockEntity marker = marker(h, 1, 0);
        BlockPos at = h.absolutePos(MARKER);
        List<Mob> spawned = new ArrayList<>();
        withMarkers(h, spawned, player, () -> {
            Sorties.start(player, player.blockPosition());
            none(h, marker, settings(), "before a player's eyes");
            turn(player, WEST);
            Vec3 here = player.position();
            player.moveTo(at.getX() - 1.5, here.y, here.z, WEST, 0);
            none(h, marker, settings(), "two blocks behind a player");
            player.moveTo(at.getX() - SpawnMarkers.REACH - 1, here.y, here.z, WEST, 0);
            none(h, marker, settings(), "out of reach");
            player.moveTo(here.x, here.y, here.z, WEST, 0);
            none(h, marker, settings().withSwitches(false, settings().dimensions()), "with the director off");
            none(h, marker, settings().withSwitches(true, List.of(Level.NETHER.location())), "in a dimension it is not on in");
            level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, level.getServer());
            none(h, marker, settings(), "with doMobSpawning off");
            level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(true, level.getServer());
            Camps.setTestAnchorage(GlobalPos.of(level.dimension(), at));
            try {
                spawned.addAll(SpawnMarkers.look(marker, settings().withNoSpawnZones(List.of(SpawnZone.column("test", Level.OVERWORLD, at, 64)))));
            } finally {
                Camps.setTestAnchorage(null);
            }
            h.assertTrue(spawned.size() == 1 && spawned.getFirst().blockPosition().equals(at), "unseen, in the camp and a no-spawn zone, " + spawned + " came");
        });
    }

    private static void none(GameTestHelper h, SpawnMarkerBlockEntity marker, DirectorSettings settings, String when) {
        List<Mob> came = SpawnMarkers.look(marker, settings);
        discard(came);
        h.assertTrue(came.isEmpty(), when + ", some came");
    }

    /**
     * A mob has the data its pool gives it, over what spawning makes of it: those of this one are silent and left-handed.
     * One that cannot have it does not come.
     */
    @GameTest(template = ARENA, batch = "spawn_marker_told")
    public static void aPoolGivesItsMobsData(GameTestHelper h) {
        ServerPlayer player = playerAt(h, 5.5, CENTRE, WEST);
        SpawnMarkerBlockEntity marker = marker(h, 2, 2);
        CompoundTag data = new CompoundTag();
        data.putString("pool", "apoc_raid:gametest/silent");
        data.putInt("count", 2);
        marker.loadCustomOnly(data, h.getLevel().registryAccess());
        // Out of a data pack a pair of small numbers comes as bytes.
        CompoundTag bytes = data.copy();
        bytes.putByteArray("count", new byte[] {2, 4});
        marker.loadCustomOnly(bytes, h.getLevel().registryAccess());
        h.assertTrue(marker.least() == 2 && marker.most() == 4, "[2, 4] is read as " + marker.least() + " to " + marker.most());
        marker.loadCustomOnly(data, h.getLevel().registryAccess());
        List<Mob> spawned = new ArrayList<>();
        withMarkers(h, spawned, player, () -> {
            Sorties.start(player, player.blockPosition());
            spawned.addAll(SpawnMarkers.look(marker, settings()));
            h.assertTrue(spawned.size() == 2 && spawned.stream().allMatch(m -> m.isSilent() && m.isLeftHanded() && m.getType() == EntityType.SKELETON), "it brought " + spawned);
            h.assertTrue(!spawned.get(0).getUUID().equals(spawned.get(1).getUUID()) && DirectorIndex.isDirectors(spawned.get(0)), "they are one, or not the director's");

            data.putString("pool", "apoc_raid:gametest/senseless");
            marker.loadCustomOnly(data, h.getLevel().registryAccess());
            discard(spawned); // so they are not counted as having come
            spawned.addAll(SpawnMarkers.look(marker, settings()));
            h.assertTrue(spawned.stream().allMatch(Mob::isRemoved), "with data it cannot have, it came: " + spawned);
        });
    }

    /** A marker that names no pool draws from its region's; one that names a pool there is not brings nothing. */
    @GameTest(template = ARENA, batch = "spawn_marker_pool")
    public static void aMarkerWithoutAPoolTakesTheRegions(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer player = playerAt(h, 5.5, CENTRE, WEST);
        SpawnMarkerBlockEntity marker = marker(h, 2, 2);
        List<Mob> spawned = new ArrayList<>();
        withMarkers(h, spawned, player, () -> {
            Sorties.start(player, player.blockPosition());
            CompoundTag data = new CompoundTag();
            data.putString("pool", "apoc_raid:gametest/no_such_pool");
            marker.loadCustomOnly(data, level.registryAccess());
            none(h, marker, settings(), "out of a pool there is not");
            marker.loadCustomOnly(new CompoundTag(), level.registryAccess());
            h.assertTrue(marker.pool().isEmpty() && marker.least() == 1 && marker.most() == 3 && marker.radius() == 4, "without data, the marker says otherwise");
            spawned.addAll(SpawnMarkers.look(marker, settings()));
            h.assertTrue(!spawned.isEmpty(), "out of the region's pools nothing came");
            h.assertTrue(Director.evaluate(level, List.of(player), settings(), List.of(new SpawnPool(List.of(), List.of(), 1, 5, SKELETONS.getFirst().entries(), true)),
                    level.getRandom()).isEmpty(), "the director drew from a pool for markers alone");
        });
    }

    /** To those who hold none it is not there: nothing to touch or hit, mined by nobody, and a block goes in its place. */
    @GameTest(template = ARENA, batch = "spawn_marker_block")
    public static void aMarkerIsNotThere(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos at = h.absolutePos(MARKER);
        ServerPlayer player = playerAt(h, CENTRE, CENTRE, WEST);
        SpawnMarkerBlockEntity marker = marker(h, 1, 0);
        List<Mob> spawned = new ArrayList<>();
        withMarkers(h, spawned, player, () -> {
            BlockState state = level.getBlockState(at);
            h.assertTrue(state.getShape(level, at, CollisionContext.of(player)).isEmpty() && state.getCollisionShape(level, at).isEmpty(), "it can be touched");
            h.assertTrue(state.getDestroySpeed(level, at) < 0 && state.canBeReplaced(), "it can be mined, or is in the way");
            h.assertFalse(state.isFaceSturdy(level, at, Direction.UP), "it can be stood on");
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(SpawnMarkers.ITEM.get()));
            h.assertFalse(state.getShape(level, at, CollisionContext.of(player)).isEmpty(), "who holds one cannot touch it");

            // Its data: a number, a list or an array, whichever the template's tools write.
            ListTag list = new ListTag();
            list.add(IntTag.valueOf(2));
            list.add(IntTag.valueOf(5));
            CompoundTag asList = new CompoundTag();
            asList.put("count", list);
            marker.loadCustomOnly(asList, level.registryAccess());
            h.assertTrue(marker.least() == 2 && marker.most() == 5, "a count of [2, 5] is read as " + marker.least() + " to " + marker.most());
            CompoundTag saved = marker.saveCustomOnly(level.registryAccess());
            marker.loadCustomOnly(new CompoundTag(), level.registryAccess());
            marker.loadCustomOnly(saved, level.registryAccess());
            h.assertTrue(marker.least() == 2 && marker.most() == 5, "saved, a count of [2, 5] is read as " + marker.least() + " to " + marker.most());
        });
    }
}
