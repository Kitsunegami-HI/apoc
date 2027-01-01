package dev.apoc.raid.gametest;

import dev.apoc.raid.director.FarOut;
import dev.apoc.lib.attach.SpawnOrigin;
import dev.apoc.lib.event.ReinforcementEvent;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.lib.region.SurgePhase;
import dev.apoc.lib.service.DifficultyQuery;
import dev.apoc.lib.service.HordeService;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.difficulty.DifficultyRules;
import dev.apoc.raid.difficulty.PlayerDifficulty;
import dev.apoc.raid.difficulty.RegionalDifficulty;
import dev.apoc.raid.director.Director;
import dev.apoc.raid.director.DirectorIndex;
import dev.apoc.raid.director.DirectorSettings;
import dev.apoc.raid.director.SpawnZone;
import dev.apoc.raid.director.SpawnZones;
import dev.apoc.raid.director.Pressure;
import dev.apoc.raid.director.Reinforcements;
import dev.apoc.raid.director.SpawnPool;
import dev.apoc.raid.extraction.Camps;
import dev.apoc.raid.region.Regions;
import dev.apoc.raid.sortie.Sortie;
import dev.apoc.raid.sortie.Sorties;
import dev.apoc.raid.surge.Pursuits;
import dev.apoc.raid.surge.Surges;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Player difficulty and staying out (#87, decided item 39), and the camp's rules from it: what D is made of, how it and
 * the time out scale what the director brings, pursuits, reclaiming monsters that chase anything but players, debts kept
 * by region, and camps visited only with players in them. Distances are shrunk to the arena (3-7 blocks), as in
 * {@link DirectorGameTests}; each test has a batch of its own.
 */
@GameTestHolder(ApocRaid.MODID)
@PrefixGameTestTemplate(false)
public final class PressureGameTests {
    private static final String ARENA = "gametest/arena";
    private static final String EMPTY = "gametest/empty";
    private static final double CENTRE = 8.5;
    private static final long MINUTE = 1200;
    private static final ResourceLocation SKELETON = ResourceLocation.withDefaultNamespace("skeleton");
    private static final List<SpawnPool> SKELETONS = pool(SpawnPool.Entry.of(SKELETON, 1));
    private static final List<SpawnPool> ELITES = pool(SpawnPool.Entry.of(SKELETON, 1).withRole(SpawnPool.Role.ELITE));
    /** Skeletons that come from miasma 20, as runners do. */
    private static final List<SpawnPool> RUNNERS = pool(new SpawnPool.Entry(SKELETON, 1, SpawnPool.Role.MAIN, SpawnPool.Time.ANY, 20, 100,
            1, 1, List.of(), SpawnPool.Indoor.ANY, Optional.empty()));
    /** Skeletons that come only at miasma 50 and up. */
    private static final List<SpawnPool> THICK = pool(new SpawnPool.Entry(SKELETON, 1, SpawnPool.Role.MAIN, SpawnPool.Time.ANY, 50, 100,
            1, 1, List.of(), SpawnPool.Indoor.ANY, Optional.empty()));

    private PressureGameTests() {}

    private static List<SpawnPool> pool(SpawnPool.Entry entry) {
        return List.of(new SpawnPool(List.of(), List.of(), 1, 5, List.of(entry)));
    }

    /** The defaults' switches and checks, with the arena's distances, {@code perPlayer} by day and night, and reclaiming past 8. */
    private static DirectorSettings settings(double perPlayer, int capPerPlayer) {
        DirectorSettings d = DirectorSettings.DEFAULT;
        return new DirectorSettings(20, 40, 16, 3, 7, perPlayer, perPlayer, 4, capPerPlayer, 60, 300, 8,
                5 * 60_000L, 64, d.lightRules(), d.enabled(), d.dimensions(), List.of(), d.respectSafeZones(), d.enclosedCheck(),
                d.enclosedMaxCells(), 1_000_000, d.enclosedPlayerShare());
    }

    private static void wear(ServerPlayer player, boolean diamond) {
        player.setItemSlot(EquipmentSlot.HEAD, diamond ? new ItemStack(Items.DIAMOND_HELMET) : ItemStack.EMPTY);
        player.setItemSlot(EquipmentSlot.CHEST, diamond ? new ItemStack(Items.DIAMOND_CHESTPLATE) : ItemStack.EMPTY);
        player.setItemSlot(EquipmentSlot.LEGS, diamond ? new ItemStack(Items.DIAMOND_LEGGINGS) : ItemStack.EMPTY);
        player.setItemSlot(EquipmentSlot.FEET, diamond ? new ItemStack(Items.DIAMOND_BOOTS) : ItemStack.EMPTY);
        player.getInventory().setItem(0, diamond ? new ItemStack(Items.DIAMOND_SWORD) : ItemStack.EMPTY);
    }

    private static Mob directorZombie(GameTestHelper h, double x, double z) {
        Mob mob = EntityType.ZOMBIE.create(h.getLevel());
        Vec3 at = h.absoluteVec(new Vec3(x + 0.5, 0, z + 0.5));
        mob.moveTo(at.x, at.y, at.z, 0, 0);
        SpawnOrigin.mark(mob, Director.ORIGIN);
        h.getLevel().addFreshEntity(mob);
        return mob;
    }

    private static List<Mob> newSince(ServerLevel level, List<Mob> before) {
        return DirectorIndex.in(level.dimension()).stream().filter(m -> !before.contains(m)).toList();
    }

    private static void discard(List<? extends Entity> entities) {
        for (Entity e : entities) e.getRootVehicle().getSelfAndPassengers().toList().forEach(Entity::discard);
    }

    /**
     * D is days played (0.4), extractions (0.3) and gear (0.3; without the extraction layer, days take the extractions'
     * share): a newcomer is near 0; sixty days, 25 extractions and diamond gear come to the formula's number. An admin can
     * fix it, and let it be worked out again.
     */
    @GameTest(template = EMPTY, batch = "pressure_parts")
    public static void difficultyIsMadeOfDaysExtractionsAndGear(GameTestHelper h) {
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        DifficultyRules rules = DifficultyRules.DEFAULT;
        try {
            PlayerDifficulty.fix(player, OptionalDouble.empty());
            PlayerDifficulty.Breakdown fresh = PlayerDifficulty.breakdown(player, rules);
            h.assertTrue(fresh.d() < 1, "a newcomer with nothing has difficulty " + fresh.d());

            player.getStats().setValue(player, Stats.CUSTOM.get(Stats.PLAY_TIME), 60 * 24000);
            player.setData(PlayerDifficulty.EXTRACTIONS, 25);
            wear(player, true);
            PlayerDifficulty.Breakdown b = PlayerDifficulty.breakdown(player, rules);
            h.assertTrue(Math.abs(b.days() - 60) < 1e-6, "60 days played read as " + b.days());
            double gear = rules.gearPart(20 + 8, rules.weaponPart(7));
            h.assertTrue(Math.abs(b.gear() - gear) < 1e-3, "diamond gear counted " + b.gear() + ", expected " + gear);
            double expected = rules.difficulty(1, 1, gear, RaidConfig.sortieEnabled());
            h.assertTrue(Math.abs(b.d() - expected) < 1e-3 && b.d() > 90, "a veteran's difficulty is " + b.d() + ", expected " + expected);

            PlayerDifficulty.fix(player, OptionalDouble.of(30));
            b = PlayerDifficulty.breakdown(player, rules);
            h.assertTrue(b.d() == 30 && Math.abs(b.worked() - expected) < 1e-3, "fixed at 30, it reads " + b.d() + " (worked out " + b.worked() + ")");
            PlayerDifficulty.fix(player, OptionalDouble.empty());
            h.assertTrue(Math.abs(PlayerDifficulty.breakdown(player, rules).d() - expected) < 1e-3, "set back to auto, it is not worked out again");

            // Off a sortie the gear part is the recent average, kept with the player: stripping does not drop it at once.
            PlayerDifficulty.sample(player, rules);
            wear(player, false);
            PlayerDifficulty.sample(player, rules);
            double recent = PlayerDifficulty.breakdown(player, rules).gear();
            h.assertTrue(recent > gear * 0.9 && recent < gear, "a second's bare sample moved the average from " + gear + " to " + recent);
        } finally {
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /**
     * What a player takes out on a sortie is their gear for all of it, worn or not: armor in the bag and a sword off the
     * hotbar count as worn and held, and taking gear off on the way changes nothing. Their extraction counts towards D,
     * and after it their gear is what they wear and hold again.
     */
    @GameTest(template = EMPTY, batch = "pressure_sortie_gear")
    public static void aSortieKeepsTheGearItSetOutWith(GameTestHelper h) {
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        DifficultyRules rules = DifficultyRules.DEFAULT;
        try {
            PlayerDifficulty.fix(player, OptionalDouble.empty());
            wear(player, true);
            double gear = PlayerDifficulty.gear(player, rules);
            // Everything moved into the bag, off the body and the hotbar.
            wear(player, false);
            player.getInventory().setItem(20, new ItemStack(Items.DIAMOND_HELMET));
            player.getInventory().setItem(21, new ItemStack(Items.DIAMOND_CHESTPLATE));
            player.getInventory().setItem(22, new ItemStack(Items.DIAMOND_LEGGINGS));
            player.getInventory().setItem(23, new ItemStack(Items.DIAMOND_BOOTS));
            player.getInventory().setItem(24, new ItemStack(Items.DIAMOND_SWORD));
            h.assertTrue(PlayerDifficulty.gear(player, rules) < 1e-6, "gear in the bag counts as worn");
            Sortie sortie = Sorties.start(player, player.blockPosition());
            h.assertTrue(Math.abs(sortie.gear() - gear) < 1e-3, "the sortie kept gear " + sortie.gear() + " from the bag, worn it is " + gear);
            player.getInventory().clearContent();
            PlayerDifficulty.Breakdown out = PlayerDifficulty.breakdown(player, rules);
            h.assertTrue(out.fromSortie() && Math.abs(out.gear() - gear) < 1e-3, "taking the gear off on the sortie changed it to " + out.gear());

            int extractions = player.getData(PlayerDifficulty.EXTRACTIONS);
            h.assertTrue(Sorties.extract(player, Sorties.BY_COMMAND).isPresent(), "the sortie did not extract");
            h.assertTrue(player.getData(PlayerDifficulty.EXTRACTIONS) == extractions + 1, "the extraction was not counted");
            PlayerDifficulty.Breakdown home = PlayerDifficulty.breakdown(player, rules);
            h.assertTrue(!home.fromSortie() && home.gear() < 1e-6, "back home, the gear still reads " + home.gear());
        } finally {
            Sorties.abandon(player);
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /** Death resets none of D: extractions, an admin's fixed D and the recent gear average are kept. */
    @GameTest(template = EMPTY, batch = "pressure_death")
    public static void difficultyOutlivesDeath(GameTestHelper h) {
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        ServerPlayer back = player;
        try {
            player.setData(PlayerDifficulty.EXTRACTIONS, 3);
            PlayerDifficulty.fix(player, OptionalDouble.of(42));
            player.setData(PlayerDifficulty.RECENT_GEAR, 0.7f);
            back = player.server.getPlayerList().respawn(player, false, Entity.RemovalReason.KILLED);
            h.assertTrue(back != player, "the player was not respawned as a new one");
            h.assertTrue(back.getData(PlayerDifficulty.EXTRACTIONS) == 3, "extractions after death: " + back.getData(PlayerDifficulty.EXTRACTIONS));
            h.assertTrue(back.getData(PlayerDifficulty.OVERRIDE) == 42, "the fixed D after death: " + back.getData(PlayerDifficulty.OVERRIDE));
            h.assertTrue(back.getData(PlayerDifficulty.RECENT_GEAR) == 0.7f, "the gear average after death: " + back.getData(PlayerDifficulty.RECENT_GEAR));
        } finally {
            RaidTestPlayers.leave(back);
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /**
     * How many come is each player's own (D 0 half, D 100 a quarter more), spawns are placed around players by it, and
     * how strong is the group's: no elites and none of the pools' thick-miasma entries around a newcomer, both around a
     * veteran.
     */
    @GameTest(template = ARENA, batch = "pressure_newcomers")
    public static void newcomersDrawFewerAndWeaker(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer newcomer = RaidTestPlayers.at(h, CENTRE, 0, CENTRE);
        ServerPlayer veteran = RaidTestPlayers.at(h, CENTRE, 0, CENTRE);
        BlockPos at = newcomer.blockPosition();
        RegionPos region = RegionPos.of(at);
        DirectorSettings s = settings(50, 8);
        DifficultyRules rules = RaidConfig.difficulty();
        double setting = rules.settingFactor(level.getDifficulty());
        List<Mob> spawned = new ArrayList<>();
        try {
            PlayerDifficulty.fix(newcomer, OptionalDouble.of(0));
            PlayerDifficulty.fix(veteran, OptionalDouble.of(100));
            RegionQuery.Info info = RegionQuery.get().at(level, at);
            Pressure alone = Pressure.of(level, List.of(newcomer), at, info, s);
            Pressure both = Pressure.of(level, List.of(veteran, newcomer), at, info, s);
            h.assertTrue(Math.abs(alone.capacity() - 0.5 * setting) < 1e-6, "a newcomer counts as " + alone.capacity() + " players");
            h.assertTrue(Math.abs(both.capacity() - 1.75 * setting) < 1e-6, "a veteran and a newcomer count as " + both.capacity());
            h.assertTrue(Math.abs(both.weights().get(0) / both.weights().get(1) - 2.5) < 1e-6, "spawns lean to them as " + both.weights());
            h.assertTrue(Math.abs(both.groupD() - 75) < 1e-6, "a veteran of 100 with a newcomer of 0 make a group of " + both.groupD());
            int cap = (int) Math.round(8 * 0.5 * setting);
            h.assertTrue(Director.budget(s, alone, false, info, 0) == cap, "a newcomer's budget is not capped at " + cap);
            h.assertTrue(alone.eliteScale() == 0, "elites come around a newcomer: x" + alone.eliteScale());

            for (int i = 0; i < 3; i++) spawned.addAll(Director.evaluate(level, List.of(newcomer), s, ELITES, level.getRandom()));
            h.assertTrue(spawned.isEmpty(), spawned.size() + " elite(s) came around a newcomer");
            for (int i = 0; i < 3 && spawned.isEmpty(); i++) spawned.addAll(Director.evaluate(level, List.of(veteran), s, ELITES, level.getRandom()));
            h.assertTrue(!spawned.isEmpty(), "no elite came around a veteran");
            discard(spawned);
            spawned.clear();

            Regions.add(level, region, 100, 0);
            info = RegionQuery.get().at(level, at);
            float newcomerCap = Pressure.of(level, List.of(newcomer), at, info, s).miasmaCap();
            float veteranCap = Pressure.of(level, List.of(veteran), at, info, s).miasmaCap();
            h.assertTrue(newcomerCap < 50 && veteranCap >= 50, "miasma read at " + newcomerCap + " and " + veteranCap + " in a region at " + info.miasma());
            for (int i = 0; i < 3; i++) spawned.addAll(Director.evaluate(level, List.of(newcomer), s, THICK, level.getRandom()));
            h.assertTrue(spawned.isEmpty(), "a thick-miasma entry came around a newcomer");
            for (int i = 0; i < 3 && spawned.isEmpty(); i++) spawned.addAll(Director.evaluate(level, List.of(veteran), s, THICK, level.getRandom()));
            h.assertTrue(!spawned.isEmpty(), "a thick-miasma entry did not come around a veteran");
            discard(spawned);
            spawned.clear();

            // Runners start at miasma 20: a first-day newcomer (D 10) in a region at 50 never meets one.
            Regions.add(level, region, -100, 0);
            Regions.add(level, region, 50, 0);
            PlayerDifficulty.fix(newcomer, OptionalDouble.of(10));
            for (int i = 0; i < 3; i++) spawned.addAll(Director.evaluate(level, List.of(newcomer), s, RUNNERS, level.getRandom()));
            h.assertTrue(spawned.isEmpty(), "a runner came around a newcomer of D 10 in a region at "
                    + RegionQuery.get().at(level, at).miasma());
            for (int i = 0; i < 3 && spawned.isEmpty(); i++) spawned.addAll(Director.evaluate(level, List.of(veteran), s, RUNNERS, level.getRandom()));
            h.assertTrue(!spawned.isEmpty(), "no runner came around a veteran in a region at 50");
        } finally {
            Regions.add(level, region, -100, 0);
            discard(spawned);
            RaidTestPlayers.leave(newcomer);
            RaidTestPlayers.leave(veteran);
        }
        h.succeed();
    }

    /**
     * Time on a sortie counts: x1 through the first 20 minutes, x1.5 at 40, x2 at 60. At 40 minutes a pursuit comes,
     * above the director's budget; none during a surge's waves, and none without a sortie.
     */
    @GameTest(template = ARENA, batch = "pressure_pursuit", timeoutTicks = 200)
    public static void stayingOutBringsMoreAndPursuits(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MinecraftServer server = level.getServer();
        ServerPlayer player = RaidTestPlayers.at(h, CENTRE, 0, CENTRE);
        GameRules.BooleanValue spawning = level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING);
        boolean wasSpawning = spawning.get();
        List<Mob> before = List.copyOf(DirectorIndex.in(level.dimension()));
        try {
            Surges.force(server, SurgePhase.CALM);
            h.assertTrue(Sorties.stay(player, 60 * MINUTE) == 0, "time out counted with no sortie");
            Sorties.start(player, player.blockPosition());
            Sorties.stay(player, 19 * MINUTE);
            h.assertTrue(RaidConfig.stay().factor(Sorties.current(player).online()) == 1, "19 minutes out already counts");

            // Natural spawning on for this tick only, so the director's own looks never see it.
            spawning.set(true, server);
            int waiting = Pursuits.waiting();
            Sorties.stay(player, 21 * MINUTE);
            h.assertTrue(Math.abs(RaidConfig.stay().factor(Sorties.current(player).online()) - 1.5) < 1e-6, "40 minutes out is not x1.5");
            h.assertTrue(Pursuits.waiting() == waiting + 1, "no pursuit was sent at 40 minutes");
            Pursuits.run(server, 4, settings(0, 30));
            int came = newSince(level, before).size();
            h.assertTrue(came > 0, "the pursuit brought nothing above a budget of nothing");
            spawning.set(false, server);

            // Where a visit would be turned away (a no-spawn zone here), no pursuit is sent, so no horn sounds for nothing.
            SpawnZones.of(server).put(SpawnZones.Kind.NO_SPAWN, SpawnZone.column("gametest_pursuit", level.dimension(), player.blockPosition(), 8));
            spawning.set(true, server);
            h.assertFalse(Pursuits.call(player), "a pursuit was sent into a no-spawn zone");
            SpawnZones.of(server).remove(SpawnZones.Kind.NO_SPAWN, "gametest_pursuit");
            spawning.set(false, server);

            Surges.force(server, SurgePhase.WAVE); // spawning is off, so the wave itself brings nothing
            spawning.set(true, server);
            h.assertFalse(Pursuits.call(player), "a pursuit came during a surge's waves");
            spawning.set(false, server);
            Sorties.stay(player, 20 * MINUTE);
            h.assertTrue(Math.abs(RaidConfig.stay().factor(Sorties.current(player).online()) - 2) < 1e-6, "60 minutes out is not x2");
        } finally {
            SpawnZones.of(server).remove(SpawnZones.Kind.NO_SPAWN, "gametest_pursuit");
            spawning.set(wasSpawning, server);
            Surges.force(server, SurgePhase.CALM);
            Sorties.abandon(player);
            discard(newSince(level, before));
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /**
     * Far from every player, a director monster chasing a villager (or a maid, or a pet) is reclaimed as an idle one is,
     * so nothing goes on breaking into an empty camp; one chasing a player stays.
     */
    @GameTest(template = ARENA, batch = "pressure_reclaim")
    public static void reclaimTakesThoseChasingAnythingButPlayers(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 0, 1.5);
        Mob villagerChaser = directorZombie(h, 15, 15);
        Villager villager = h.spawn(EntityType.VILLAGER, 15, 0, 12);
        villagerChaser.setTarget(villager);
        Mob playerChaser = directorZombie(h, 15, 1);
        playerChaser.setTarget(player);
        try {
            Director.reclaim(level, settings(4, 30));
            h.assertTrue(villagerChaser.isRemoved(), "a director monster chasing a villager far from every player stayed");
            h.assertFalse(playerChaser.isRemoved(), "a director monster chasing a player was reclaimed");
        } finally {
            discard(List.of(villagerChaser, villager, playerChaser));
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /** How far {@link #pastTheRegion} keeps from where it starts: well past any visit's spawns (7 blocks here) and a camp. */
    private static final int FAR = 128;

    /**
     * A spot in the region next to {@code here}'s, on the nearer side, at least 16 blocks past the edge and at least
     * {@link #FAR} blocks from {@code here}. Only past the edge is not enough: an arena a few blocks from a region's edge
     * would have its "elsewhere" within a visit's reach of it.
     */
    private static BlockPos pastTheRegion(BlockPos here) {
        RegionPos region = RegionPos.of(here);
        int size = RegionPos.sizeBlocks();
        boolean east = region.minBlockX() + size - here.getX() <= here.getX() - region.minBlockX();
        int x = east ? Math.max(region.minBlockX() + size + 16, here.getX() + FAR) : Math.min(region.minBlockX() - 17, here.getX() - FAR);
        return new BlockPos(x, here.getY(), here.getZ());
    }

    /** Keeps the chunks within {@code radius} chunks of {@code at} loaded and running; returns those this call forced. */
    private static List<ChunkPos> force(ServerLevel level, BlockPos at, int radius) {
        ChunkPos centre = new ChunkPos(at);
        List<ChunkPos> forced = new ArrayList<>();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                if (level.setChunkForced(centre.x + dx, centre.z + dz, true)) forced.add(new ChunkPos(centre.x + dx, centre.z + dz));
            }
        }
        return forced;
    }

    /** Puts {@code player} on the ground at {@code at}'s column. */
    private static void standAt(ServerPlayer player, ServerLevel level, BlockPos at) {
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, at.getX(), at.getZ());
        player.moveTo(at.getX() + 0.5, y, at.getZ() + 0.5, 0, 0);
    }

    private static List<Mob> near(List<Mob> mobs, Vec3 to, double reach) {
        return mobs.stream().filter(m -> m.distanceToSqr(to) <= reach * reach).toList();
    }

    /**
     * What withdraws is owed in its own region: a wave visiting a player in the next region brings them their own visit
     * but none of it; a wave visiting a player here brings it back above the budget, at most waveSpawnsPerPlayer times
     * their count factor in one wave.
     */
    @GameTest(template = ARENA, batch = "pressure_debt", timeoutTicks = TestWaits.TIMEOUT)
    public static void debtStaysInItsRegion(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MinecraftServer server = level.getServer();
        BlockPos here = h.absolutePos(new BlockPos(8, 0, 8));
        BlockPos elsewhere = pastTheRegion(here);
        List<ChunkPos> forced = force(level, elsewhere, 1);
        // Forced chunks can take many ticks to run on a loaded machine: wait for them, then go on once.
        TestWaits.waitThen(h, () -> TestWaits.ticking(level, elsewhere, 1), "the next region's chunks are not running",
                () -> forced.forEach(c -> level.setChunkForced(c.x, c.z, false)), () -> {
            GameRules.BooleanValue spawning = level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING);
            boolean wasSpawning = spawning.get();
            List<Mob> before = List.copyOf(DirectorIndex.in(level.dimension()));
            ServerPlayer away = RaidTestPlayers.at(h, CENTRE, 0, CENTRE);
            ServerPlayer home = null;
            try {
                Surges.force(server, SurgePhase.CALM);
                // What earlier batches (their arenas are near) left owed in either region.
                Surges.forgive(level, here);
                Surges.forgive(level, elsewhere);
                int owedBefore = Surges.debtAt(level, here);
                // All in the middle's own column: a region's edge may run through the arena.
                for (int i = 0; i < 12; i++) directorZombie(h, 8, 8).setData(Surges.SURGE, 1);
                Surges.withdraw(server, RaidConfig.surge());
                int owed = Surges.debtAt(level, here);
                h.assertTrue(owed - owedBefore == 6, "twelve withdrew here but " + (owed - owedBefore) + " are owed here");
                h.assertTrue(Surges.debtAt(level, elsewhere) == 0, "what withdrew here is owed in the next region");

                // A player in the next region: their visit comes, within the budget; nothing owed here comes with it.
                standAt(away, level, elsewhere);
                spawning.set(true, server); // for this tick only
                Surges.wave(server, settings(50, 30));
                for (int t = 0; t < 10 && Surges.waiting() > 0; t++) Surges.visit(server, 2, settings(50, 30));
                h.assertTrue(!near(newSince(level, before), away.position(), 16).isEmpty(), "the wave brought nothing to the next region");
                h.assertTrue(Surges.debtAt(level, here) == owed, "a wave to the next region paid off "
                        + (owed - Surges.debtAt(level, here)) + " owed here");

                // A player here, with a budget of nothing: what comes is what was owed, at most a wave's worth.
                home = RaidTestPlayers.at(h, CENTRE, 0, CENTRE);
                List<Mob> beforeHome = List.copyOf(DirectorIndex.in(level.dimension()));
                Surges.wave(server, settings(0, 30));
                for (int t = 0; t < 10 && Surges.waiting() > 0; t++) Surges.visit(server, 2, settings(0, 30));
                spawning.set(false, server);
                int came = near(newSince(level, beforeHome), home.position(), 16).size();
                int paid = owed - Surges.debtAt(level, here);
                int most = (int) Math.round(RaidConfig.surge().waveSpawnsPerPlayer() * RaidConfig.difficulty().countFactor(RaidConfig.difficulty().neutral()));
                h.assertTrue(came > 0 && paid == came, came + " came here and " + paid + " were paid off");
                h.assertTrue(paid <= most && Surges.debtAt(level, here) > 0, paid + " paid off in one wave, more than " + most);
            } finally {
                spawning.set(wasSpawning, server);
                Surges.forgive(level, here);
                Surges.forgive(level, elsewhere);
                discard(newSince(level, before));
                forced.forEach(c -> level.setChunkForced(c.x, c.z, false));
                RaidTestPlayers.leave(away);
                if (home != null) RaidTestPlayers.leave(home);
            }
        });
    }

    /**
     * The camp is a no-spawn zone, not a place out of reach: a wave visits a player in it, and what comes is placed
     * outside it (its radius, 5 here, is past the nearest spot, 3). With nobody in it, a wave visits the player where
     * they went and brings nothing near it.
     */
    @GameTest(template = ARENA, batch = "pressure_camp", timeoutTicks = TestWaits.TIMEOUT)
    public static void aCampIsVisitedOnlyWithPlayersInIt(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MinecraftServer server = level.getServer();
        BlockPos camp = h.absolutePos(new BlockPos(8, 0, 8));
        BlockPos elsewhere = pastTheRegion(camp);
        List<ChunkPos> forced = force(level, elsewhere, 1);
        TestWaits.waitThen(h, () -> TestWaits.ticking(level, elsewhere, 1), "the next region's chunks are not running",
                () -> forced.forEach(c -> level.setChunkForced(c.x, c.z, false)), () -> {
            ServerPlayer player = RaidTestPlayers.at(h, CENTRE, 0, CENTRE);
            int wasRadius = RaidConfig.CAMP_NO_SPAWN_RADIUS.get();
            boolean wasNoSpawn = RaidConfig.CAMP_NO_SPAWN.get();
            GameRules.BooleanValue spawning = level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING);
            boolean wasSpawning = spawning.get();
            List<Mob> before = List.copyOf(DirectorIndex.in(level.dimension()));
            DirectorSettings s = settings(50, 30);
            int radius = 5;
            try {
                Camps.setTestAnchorage(GlobalPos.of(level.dimension(), camp));
                RaidConfig.CAMP_NO_SPAWN.set(true);
                RaidConfig.CAMP_NO_SPAWN_RADIUS.set(radius);
                h.assertTrue(Director.veto(true, s, level, EntityType.SKELETON, camp) == Director.Veto.NO_SPAWN_ZONE, "the camp is not a no-spawn zone");
                h.assertTrue(Director.visitVeto(true, s, level, camp) == Director.Veto.NONE, "the camp turns a visit away");
                List<Mob> came = new ArrayList<>();
                for (int look = 0; look < 6 && came.isEmpty(); look++) {
                    came.addAll(Surges.burst(level, List.of(player), s, SKELETONS, level.getRandom(), 3, 0).spawned());
                }
                h.assertTrue(!came.isEmpty(), "a wave brought nothing to a player in the camp");
                for (Mob m : came) {
                    int dx = m.getBlockX() - camp.getX();
                    int dz = m.getBlockZ() - camp.getZ();
                    h.assertTrue(dx * dx + dz * dz > radius * radius, "a wave's monster was placed in the camp at " + m.blockPosition().toShortString());
                }
                discard(came);

                standAt(player, level, elsewhere);
                Vec3 middle = Vec3.atCenterOf(camp);
                double campReach = RaidConfig.CAMP_NO_SPAWN_RADIUS.getDefault();
                List<ServerPlayer> inCamp = level.players().stream().filter(p -> p.distanceToSqr(middle) <= campReach * campReach).toList();
                h.assertTrue(inCamp.isEmpty(), "the camp is not empty: " + inCamp);
                List<Mob> beforeWave = List.copyOf(DirectorIndex.in(level.dimension()));
                spawning.set(true, server); // for this tick only
                Surges.wave(server, s);
                for (int t = 0; t < 10 && Surges.waiting() > 0; t++) Surges.visit(server, 2, s);
                spawning.set(false, server);
                // Only what this wave brought.
                List<Mob> since = newSince(level, beforeWave);
                h.assertTrue(!near(since, player.position(), 16).isEmpty(), "the wave brought nothing to the player where they went");
                List<Mob> atCamp = near(since, middle, campReach);
                h.assertTrue(atCamp.isEmpty(), atCamp.size() + " monster(s) came within " + campReach + " of the camp with nobody in it, at "
                        + atCamp.stream().map(m -> m.blockPosition().toShortString()).toList() + "; the player stood at " + player.blockPosition().toShortString());
            } finally {
                spawning.set(wasSpawning, server);
                RaidConfig.CAMP_NO_SPAWN_RADIUS.set(wasRadius);
                RaidConfig.CAMP_NO_SPAWN.set(wasNoSpawn);
                Camps.setTestAnchorage(null);
                discard(newSince(level, before));
                forced.forEach(c -> level.setChunkForced(c.x, c.z, false));
                RaidTestPlayers.leave(player);
            }
        });
    }

    /** A newcomer who goes to the far end meets what is there: as many as anyone, of every kind, elites too. */
    @GameTest(template = EMPTY, batch = "pressure_far")
    public static void theFarEndSparesNoNewcomer(GameTestHelper h) {
        ServerPlayer newcomer = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        BlockPos at = newcomer.blockPosition();
        RegionQuery.Info region = RegionQuery.get().at(h.getLevel(), at);
        FarOut was = RaidConfig.setFarOutForTests(FarOut.DEFAULT);
        try {
            PlayerDifficulty.fix(newcomer, OptionalDouble.of(0));
            h.assertTrue(region.tier() == 5, "the tests stand in a region of tier " + region.tier());
            Pressure.Strength far = Pressure.strengthAt(h.getLevel(), at, 0, RaidConfig.difficulty());
            h.assertTrue(far.miasma() == 100 && far.eliteScale() >= 8, "at the far end the pools are read at " + far.miasma() + ", elites x" + far.eliteScale());
            RaidConfig.setFarOutForTests(was);
            Pressure.Strength near = Pressure.strengthAt(h.getLevel(), at, 0, RaidConfig.difficulty());
            h.assertTrue(near.miasma() <= 10 && near.eliteScale() == 0, "near the origin at " + near.miasma() + ", elites x" + near.eliteScale());
        } finally {
            RaidConfig.setFarOutForTests(was);
            RaidTestPlayers.leave(newcomer);
        }
        h.succeed();
    }

    /**
     * raid provides the lib's DifficultyQuery (#109) with the director's own numbers: a player's D, the group rule near a
     * place (100 with nobody near), the regional difficulty raid works out, and the strength cap from those two.
     */
    @GameTest(template = EMPTY, batch = "pressure_query")
    public static void raidAnswersDifficultyQueries(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer veteran = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        ServerPlayer newcomer = RaidTestPlayers.at(h, 2.5, 1, 1.5);
        BlockPos at = veteran.blockPosition();
        DifficultyRules rules = RaidConfig.difficulty();
        try {
            PlayerDifficulty.fix(veteran, OptionalDouble.of(80));
            PlayerDifficulty.fix(newcomer, OptionalDouble.of(10));
            DifficultyQuery query = DifficultyQuery.get();
            h.assertTrue(query != DifficultyQuery.ABSENT, "raid does not provide DifficultyQuery");
            h.assertTrue(query.of(veteran) == 80, "of() reads " + query.of(veteran) + " for a D fixed at 80");
            double near = query.near(level, at);
            h.assertTrue(Math.abs(near - 62.5) < 1e-6, "a veteran of 80 with a newcomer of 10 make " + near + " near them");
            h.assertTrue(query.near(level, at.offset(500, 0, 0)) == 100, "with nobody near, near() is not 100");
            double special = RegionalDifficulty.at(level, at, rules).getSpecialMultiplier();
            h.assertTrue(query.regional(level, at) == special, "regional() is " + query.regional(level, at) + ", raid works out " + special);
            float miasma = RegionQuery.get().at(level, at).miasma();
            float cap = rules.miasmaCap(62.5, RegionalDifficulty.special(level, at, rules, miasma));
            h.assertTrue(Math.abs(query.strengthCap(level, at) - cap) < 1e-4, "strengthCap() is " + query.strengthCap(level, at) + ", expected " + cap);
        } finally {
            RaidTestPlayers.leave(veteran);
            RaidTestPlayers.leave(newcomer);
        }
        h.succeed();
    }

    /**
     * An elite's call for reinforcements (#106) is one small visit: up to the call's size within the budget, how many
     * came written back, finalized as REINFORCEMENT and set on the caller's target (as vanilla's zombies' reinforcements);
     * nothing above a budget of nothing, and nothing where no player hears it.
     */
    @GameTest(template = ARENA, batch = "pressure_reinforcements")
    public static void reinforcementsComeWithinTheBudget(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MinecraftServer server = level.getServer();
        ServerPlayer player = RaidTestPlayers.at(h, CENTRE, 0, CENTRE);
        Mob caller = h.spawn(EntityType.ZOMBIE, 9, 0, 9);
        ResourceLocation cause = ApocRaid.id("gametest/call");
        GameRules.BooleanValue spawning = level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING);
        boolean wasSpawning = spawning.get();
        List<Mob> came = new ArrayList<>();
        try {
            spawning.set(true, server); // for this tick only
            ReinforcementEvent call = new ReinforcementEvent(level, caller.blockPosition(), 3, caller, player, cause);
            came.addAll(Reinforcements.answer(call, settings(50, 30), SKELETONS));
            h.assertTrue(!came.isEmpty() && came.size() <= 3, came.size() + " came for a call of 3");
            h.assertTrue(call.granted() == came.size(), came.size() + " came, but " + call.granted() + " were written back");
            for (Mob m : came) {
                h.assertTrue(m.getSpawnType() == MobSpawnType.REINFORCEMENT, "reinforcements were finalized as " + m.getSpawnType());
                h.assertTrue(m.getTarget() == player, "reinforcements are not set on the caller's target but on " + m.getTarget());
            }

            LivingEntity aloft = EntityType.VILLAGER.create(server.getLevel(Level.NETHER));
            ReinforcementEvent shelled = new ReinforcementEvent(level, caller.blockPosition(), 3, caller, aloft, cause);
            List<Mob> after = Reinforcements.answer(shelled, settings(50, 30), SKELETONS);
            came.addAll(after);
            h.assertTrue(!after.isEmpty() && after.stream().allMatch(m -> m.getTarget() == null), "reinforcements are set on a gunner in another dimension");

            ReinforcementEvent broke = new ReinforcementEvent(level, caller.blockPosition(), 3, caller, player, cause);
            came.addAll(Reinforcements.answer(broke, settings(0, 30), SKELETONS));
            h.assertTrue(broke.granted() == 0, broke.granted() + " came above a budget of nothing");

            ReinforcementEvent unheard = new ReinforcementEvent(level, caller.blockPosition().offset(500, 0, 0), 3, caller, null, cause);
            came.addAll(Reinforcements.answer(unheard, settings(50, 30), SKELETONS));
            h.assertTrue(unheard.granted() == 0, unheard.granted() + " came to a call no player was near");
        } finally {
            spawning.set(wasSpawning, server);
            discard(came);
            caller.discard();
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    @GameTest(template = ARENA, batch = "pressure_last_wave")
    public static void onlyTheLastWaveOfASeasonAsksForItsProfile(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MinecraftServer server = level.getServer();
        ServerPlayer player = RaidTestPlayers.at(h, CENTRE, 0, CENTRE);
        List<Optional<ResourceLocation>> asked = new ArrayList<>();
        GameRules.BooleanValue spawning = level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING);
        boolean wasSpawning = spawning.get();
        int season = RaidConfig.SURGE_SEASON.get();
        double interval = RaidConfig.SURGE_WAVE_INTERVAL.get();
        String profile = RaidConfig.LAST_WAVE_PROFILE.get();
        try {
            Surges.setTestHordes((l, request) -> {
                asked.add(request.profile());
                return Optional.of(UUID.randomUUID());
            });
            spawning.set(true, server);
            RaidConfig.SURGE_SEASON.set(1);
            RaidConfig.LAST_WAVE_PROFILE.set("apoc_mobs:season_end");
            RaidConfig.SURGE_WAVE_INTERVAL.set(45.0);
            Surges.force(server, SurgePhase.CALM);
            Surges.force(server, SurgePhase.WAVE);
            // An interval longer than the phase makes its first wave its last.
            RaidConfig.SURGE_WAVE_INTERVAL.set(3600.0);
            RaidConfig.SURGE_SEASON.set(Surges.status(server).surge() + 1);
            Surges.force(server, SurgePhase.WAVE);
            RaidConfig.SURGE_SEASON.set(1);
            Surges.force(server, SurgePhase.WAVE);
            RaidConfig.SURGE_SEASON.set(0);
            Surges.force(server, SurgePhase.WAVE);
            RaidConfig.SURGE_SEASON.set(1);
            RaidConfig.LAST_WAVE_PROFILE.set("");
            Surges.force(server, SurgePhase.WAVE);
            h.assertTrue(asked.equals(List.of(Optional.empty(), Optional.empty(), Optional.of(ResourceLocation.parse("apoc_mobs:season_end")),
                    Optional.empty(), Optional.empty())), "profiles requested " + asked);
        } finally {
            spawning.set(wasSpawning, server);
            RaidConfig.SURGE_SEASON.set(season);
            RaidConfig.SURGE_WAVE_INTERVAL.set(interval);
            RaidConfig.LAST_WAVE_PROFILE.set(profile);
            Surges.force(server, SurgePhase.CALM);
            Surges.withdraw(server, RaidConfig.surge());
            Surges.setTestHordes(null);
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /**
     * With apoc-mobs (a stand-in here), a wave's horde follows the cluster's players and is called back as the ebb ends;
     * a pursuit's horde follows its players too but is not the surge's to call back.
     */
    @GameTest(template = ARENA, batch = "pressure_hordes")
    public static void aWavesHordeFollowsItsPlayersAndIsCalledBack(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MinecraftServer server = level.getServer();
        ServerPlayer player = RaidTestPlayers.at(h, CENTRE, 0, CENTRE);
        List<Collection<UUID>> followed = new ArrayList<>();
        List<ResourceLocation> causes = new ArrayList<>();
        List<UUID> started = new ArrayList<>();
        List<UUID> dismissed = new ArrayList<>();
        HordeService standIn = new HordeService() {
            @Override
            public Optional<UUID> request(ServerLevel l, Request request) {
                return request(l, request, List.of());
            }

            @Override
            public Optional<UUID> request(ServerLevel l, Request request, Collection<UUID> players) {
                followed.add(List.copyOf(players));
                causes.add(request.cause());
                UUID id = UUID.randomUUID();
                started.add(id);
                return Optional.of(id);
            }

            @Override
            public boolean dismiss(ServerLevel l, UUID horde) {
                dismissed.add(horde);
                return false;
            }
        };
        try {
            Surges.setTestHordes(standIn);
            Surges.Burst wave = Surges.burst(level, List.of(player), settings(50, 30), SKELETONS, level.getRandom(), 4, 0);
            Surges.Burst pursuit = Surges.burst(level, List.of(player), settings(50, 30), SKELETONS, level.getRandom(), 4, 4, Pursuits.CAUSE);
            h.assertTrue(wave.horde() && pursuit.horde(), "the stand-in's hordes were not taken");
            h.assertTrue(followed.equals(List.of(List.of(player.getUUID()), List.of(player.getUUID()))), "the hordes follow " + followed);
            h.assertTrue(causes.equals(List.of(Surges.CAUSE, Pursuits.CAUSE)), "the hordes were asked for as " + causes);
            Surges.withdraw(server, RaidConfig.surge());
            h.assertTrue(dismissed.equals(List.of(started.get(0))), "the ebb called back " + dismissed + " of " + started);
        } finally {
            Surges.setTestHordes(null);
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }
}
