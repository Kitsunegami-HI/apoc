package dev.apoc.facility.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityConfig;
import dev.apoc.facility.gametest.IcebreakerGameTests.Ship;
import dev.apoc.facility.radiation.RadiationSourceBlockEntity;
import dev.apoc.facility.reactor.Course;
import dev.apoc.facility.reactor.Reactors;
import dev.apoc.facility.sea.SeaBlocks;
import dev.apoc.facility.weapon.OrdnanceWeapons;
import dev.apoc.lib.event.AreaStrikeEvent;
import dev.apoc.lib.region.SurgePhase;
import dev.apoc.lib.service.RadiationQuery;
import dev.apoc.lib.service.RegionQuery;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;

/**
 * The icebreaker's reactor blows up ({@link Reactors}): when, by whose hand, what it does to whom, what is left, what one takes there, and that it is over
 * with the refresh. The clock and the epoch are stood in for; that all is put back, and what comes out of the boxes, is looked at together with the mods that do
 * it ({@link ReactorWithOthersTests}). The ship is the one the game made for {@link IcebreakerGameTests}, and is given back as it was.
 */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class ReactorGameTests {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String EMPTY = "gametest/empty";
    static final BlockPos SOURCE = new BlockPos(94, -5, 5);
    private static final int MINUTE = 1200;

    private static long epoch = 7;
    private static @Nullable RegionQuery.Cycle cycle;

    private static final RegionQuery REGIONS = new RegionQuery() {
        @Override
        public Info at(ServerLevel level, BlockPos pos) {
            return new Info(0, 0, 1, Optional.empty(), SurgePhase.CALM, false, epoch);
        }

        @Override
        public Optional<Cycle> cycle(ServerLevel level, BlockPos pos) {
            return Optional.ofNullable(cycle);
        }
    };

    private ReactorGameTests() {}

    /** The ship, loaded, her reactor as built, and nobody keeps a clock yet. */
    static Ship ready(GameTestHelper h) {
        Ship ship = IcebreakerGameTests.ship(h);
        ship.load(true);
        Reactors.setRegionsForTests(REGIONS);
        cycle = null;
        Reactors.loadForTests(ship.level(), source(ship), Optional.empty());
        return ship;
    }

    static void over(Ship ship) {
        Reactors.loadForTests(ship.level(), source(ship), Optional.empty());
        Reactors.setRegionsForTests(null);
        ship.load(false);
    }

    static BlockPos source(Ship ship) {
        return ship.at(SOURCE.getX(), SOURCE.getY(), SOURCE.getZ());
    }

    static RadiationSourceBlockEntity core(Ship ship) {
        return (RadiationSourceBlockEntity) ship.level().getBlockEntity(source(ship));
    }

    static Course course(Ship ship) {
        return Reactors.course(ship.level(), source(ship));
    }

    private static int drawn(Ship ship) {
        return Reactors.savedForTests(ship.level(), source(ship)).map(t -> t.getInt("drawn")).orElse(0);
    }

    private static void clock(int since, int until) {
        cycle = new RegionQuery.Cycle((long) since * MINUTE, (long) until * MINUTE);
    }

    /** Somebody of flesh and blood in her level, on his feet. */
    static ServerPlayer somebody(GameTestHelper h, Ship ship, double x, double y, double z) {
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        put(ship, player, x, y, z);
        return player;
    }

    static void put(Ship ship, ServerPlayer player, double x, double y, double z) {
        Vec3 at = ship.exactly(new double[] {x + 0.5, y, z + 0.5});
        player.teleportTo(ship.level(), at.x, at.y, at.z, 0, 0);
        player.setOnGround(true);
    }

    private static void gone(ServerPlayer player) {
        player.getServer().getPlayerList().remove(player);
    }

    /**
     * Ten minutes after a refresh, in the second half and in the last half hour it is drawn once each, when somebody on the ground comes within 120 blocks; not for one who is
     * further off or in the air, nor before, nor twice. Drawn, the omen is one to three minutes off, and a minute after that it is due.
     */
    @GameTest(template = EMPTY, batch = "reactor_drawn", timeoutTicks = 3000)
    public static void itIsDrawnOnceAStretch(GameTestHelper h) {
        Ship ship = ready(h);
        ServerPlayer[] who = new ServerPlayer[1];
        double chance = FacilityConfig.REACTOR_CHANCE.get();
        Runnable end = () -> {
            FacilityConfig.REACTOR_CHANCE.set(chance);
            if (who[0] != null) gone(who[0]);
            over(ship);
        };
        guarded(h, end, seq -> seq
                .thenWaitUntil(() -> h.assertTrue(ship.ticks(), "her chunks do not tick yet"))
                .thenExecute(() -> {
                    FacilityConfig.REACTOR_CHANCE.set(1.0);
                    clock(40, 60);
                })
                .thenExecuteAfter(45, () -> h.assertTrue(drawn(ship) == 0, "it was drawn with nobody there"))
                .thenExecute(() -> who[0] = somebody(h, ship, 94, 1, -130))
                .thenExecuteAfter(45, () -> h.assertTrue(drawn(ship) == 0, "it was drawn for one who is 135 blocks off"))
                .thenExecute(() -> {
                    put(ship, who[0], 20, 9, 0);
                    who[0].setOnGround(false);
                })
                .thenExecuteAfter(45, () -> h.assertTrue(drawn(ship) == 0, "it was drawn for one in the air"))
                .thenExecute(() -> {
                    who[0].setOnGround(true);
                    clock(9, 90);
                })
                .thenExecuteAfter(45, () -> h.assertTrue(drawn(ship) == 0, "it was drawn nine minutes after the refresh"))
                .thenExecute(() -> {
                    FacilityConfig.REACTOR_CHANCE.set(0.0);
                    clock(11, 90);
                })
                .thenExecuteAfter(45, () -> {
                    h.assertTrue(drawn(ship) == 0b0010, "eleven minutes after the refresh it was drawn as " + drawn(ship));
                    FacilityConfig.REACTOR_CHANCE.set(1.0);
                    clock(40, 60);
                })
                .thenExecuteAfter(45, () -> {
                    h.assertTrue(course(ship).equals(Course.QUIET), "it was drawn twice in one stretch: " + course(ship));
                    FacilityConfig.REACTOR_CHANCE.set(0.0);
                    clock(60, 60);
                })
                .thenExecuteAfter(45, () -> {
                    h.assertTrue(drawn(ship) == 0b0110, "in the second half it was drawn as " + drawn(ship));
                    FacilityConfig.REACTOR_CHANCE.set(1.0);
                    clock(90, 31);
                })
                .thenExecuteAfter(45, () -> {
                    h.assertTrue(course(ship).equals(Course.QUIET), "it was drawn twice in the second half");
                    clock(91, 29);
                })
                .thenExecuteAfter(25, () -> {
                    long now = ship.level().getGameTime();
                    Course c = course(ship);
                    h.assertTrue(drawn(ship) == 0b1110 && c.omen() >= now + 1200 - 25 && c.omen() <= now + 3600 && c.due() == c.omen() + 1200, "in the last half hour it was drawn as " + drawn(ship) + ": " + c + ", at " + now);
                    // The next epoch has its own draws, and what was to come is off.
                    epoch++;
                    clock(1, 100);
                })
                .thenExecuteAfter(25, () -> h.assertTrue(drawn(ship) == 0 && course(ship).equals(Course.QUIET), "after the refresh it is still to blow up: " + course(ship))));
    }

    /** What is drawn is kept as it is saved. Due while nobody had her loaded, it has happened when she is: what is left stands there, and nobody about is hurt. In the next epoch it has not. */
    @GameTest(template = EMPTY, batch = "reactor_kept", timeoutTicks = 3000)
    public static void theDrawIsKept(GameTestHelper h) {
        Ship ship = ready(h);
        ServerLevel level = ship.level();
        BlockPos source = source(ship);
        Map<BlockPos, BlockState> left = Reactors.wreckForTests(level, core(ship), true);
        Kept was = new Kept(level, left);
        LivingEntity[] near = new LivingEntity[1];
        guarded(h, () -> {
            if (near[0] != null) near[0].discard();
            was.putBack();
            over(ship);
        }, seq -> seq
                .thenWaitUntil(() -> h.assertTrue(ship.ticks(), "her chunks do not tick yet"))
                .thenExecute(() -> {
                    h.assertTrue(Reactors.roll(level, core(ship)).isPresent(), "it cannot be drawn");
                    Reactors.set(level, core(ship), Course.OMEN);
                    CompoundTag saved = Reactors.savedForTests(level, source).orElseThrow();
                    Reactors.loadForTests(level, source, Optional.of(saved));
                    h.assertTrue(Reactors.savedForTests(level, source).orElseThrow().equals(saved) && course(ship).due() == level.getGameTime() + Course.OMEN, "of " + saved + " there was kept " + Reactors.savedForTests(level, source));
                    near[0] = being(ship, EntityType.HUSK, 86, 4, 0);
                    // As if she had been let go of a minute before it was due, and a minute has gone by since.
                    long now = level.getGameTime();
                    CompoundTag missed = saved.copy();
                    missed.put("course", course(new Course(Course.NEVER, Course.NEVER, now - 2400, now - 1200, Course.NEVER)));
                    Reactors.loadForTests(level, source, Optional.of(missed));
                })
                .thenWaitUntil(() -> allThere(h, level, left))
                .thenExecute(() -> {
                    h.assertTrue(course(ship).blown() == course(ship).due(), "it blew up at " + course(ship));
                    h.assertTrue(near[0].isAlive() && near[0].getHealth() == near[0].getMaxHealth(), "a blast nobody saw hurt somebody");
                    epoch++;
                })
                .thenExecuteAfter(25, () -> h.assertTrue(course(ship).equals(Course.QUIET), "it is still blown up in the next epoch")));
    }

    private static Tag course(Course c) {
        return Course.CODEC.encodeStart(NbtOps.INSTANCE, c).getOrThrow();
    }

    /**
     * The bundle that is stuck half out, pushed: it flares once, at once; then it stays bright; then it is twenty seconds, and nothing puts that off. Each time it goes in by
     * a block. No other lattice can be pushed.
     */
    @GameTest(template = EMPTY, batch = "reactor_pushed", timeoutTicks = 9000)
    public static void threePushes(GameTestHelper h) {
        Ship ship = ready(h);
        ServerLevel level = ship.level();
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        Kept was = new Kept(level, Map.of(ship.at(92, 1, 6), Blocks.AIR.defaultBlockState(), ship.at(92, 0, 6), Blocks.AIR.defaultBlockState(), ship.at(92, -1, 6), Blocks.AIR.defaultBlockState()));
        Vec3 by = ship.exactly(new double[] {94.5, 4, 0.5});
        double[] quiet = new double[2];
        long[] at = new long[1];
        guarded(h, () -> {
            was.putBack();
            over(ship);
        }, seq -> seq
                .thenWaitUntil(() -> h.assertTrue(ship.ticks() && level.getGameTime() % 4800 < 100, "it is not quiet just now"))
                .thenExecute(() -> {
                    quiet[0] = dose(level, by);
                    h.assertFalse(push(level, player, ship.at(97, -6, 4)) || push(level, player, ship.at(100, -9, 1)), "any lattice can be pushed");
                    h.assertTrue(push(level, player, ship.at(92, 1, 6)), "the bundle cannot be pushed");
                    at[0] = level.getGameTime();
                    h.assertFalse(level.getBlockState(ship.at(92, 1, 6)).is(SeaBlocks.FUEL_LATTICE), "it has not moved");
                })
                .thenExecuteAfter(25, () -> h.assertTrue(near(dose(level, by), 3 * quiet[0]), "pushed once it does not flare: " + dose(level, by) + " after " + quiet[0]))
                // As bright and as long as a flare is: 45 seconds, and 15 to fall.
                .thenExecuteAfter(20 * 61, () -> h.assertTrue(near(dose(level, by), quiet[0]), "it does not fall again: " + dose(level, by)))
                .thenExecute(() -> h.assertTrue(push(level, player, ship.at(92, 0, 6)), "it cannot be pushed again"))
                .thenExecuteAfter(25, () -> h.assertTrue(near(dose(level, by), 3 * quiet[0]), "pushed twice it does not flare"))
                .thenExecuteAfter(20 * 65, () -> {
                    h.assertTrue(near(dose(level, by), 3 * quiet[0]), "it has fallen again: " + dose(level, by));
                    h.assertTrue(course(ship).omen() == Course.NEVER, "two pushes blow it up");
                    h.assertTrue(push(level, player, ship.at(92, -1, 6)), "it cannot be pushed a third time");
                    Course c = course(ship);
                    h.assertTrue(c.omen() == level.getGameTime() && c.due() == c.omen() + 400, "pushed a third time: " + c + ", at " + level.getGameTime());
                    push(level, player, ship.at(92, -2, 6));
                    h.assertTrue(course(ship).due() == c.due(), "a push more puts it off");
                }));
    }

    private static boolean push(ServerLevel level, Player player, BlockPos at) {
        BlockState state = level.getBlockState(at);
        return state.is(SeaBlocks.FUEL_LATTICE) && state.useWithoutItem(level, player, new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false)).consumesAction();
    }

    /** Whatever explodes in the pit, whoever tells of it, and it blows up; not what explodes over it on the deck, nor a gust. */
    @GameTest(template = EMPTY, batch = "reactor_struck", timeoutTicks = 3000)
    public static void anExplosionInThePit(GameTestHelper h) {
        Ship ship = ready(h);
        ServerLevel level = ship.level();
        BlockPos source = source(ship);
        Vec3 pit = ship.exactly(new double[] {95.5, -0.6, 6.5}), deck = ship.exactly(new double[] {88, 10, 5.5});
        guarded(h, () -> over(ship), seq -> seq
                .thenWaitUntil(() -> h.assertTrue(ship.ticks(), "her chunks do not tick yet"))
                .thenExecute(() -> {
                    level.explode(null, deck.x, deck.y, deck.z, 1, Level.ExplosionInteraction.NONE);
                    AreaStrikeEvent.post(level, ship.exactly(new double[] {102, 1, -3}), 3, 20, ApocFacility.id("gametest"), null);
                    level.explode(null, pit.x, pit.y, pit.z, 1, Level.ExplosionInteraction.TRIGGER);
                    h.assertTrue(course(ship).equals(Course.QUIET), "it blows up of what is not in the pit");
                    level.explode(null, pit.x, pit.y, pit.z, 1, Level.ExplosionInteraction.NONE);
                    h.assertTrue(course(ship).due() == level.getGameTime(), "an explosion in the pit does nothing: " + course(ship));
                    Reactors.loadForTests(level, source, Optional.empty());
                    AreaStrikeEvent.post(level, pit, 3, 20, ApocFacility.id("gametest"), null);
                    h.assertTrue(course(ship).due() == level.getGameTime(), "a strike in the pit does nothing: " + course(ship));
                    Reactors.loadForTests(level, source, Optional.empty());
                    OrdnanceWeapons.detonate(level, null, deck, null, 10, 4, 0);
                    h.assertTrue(course(ship).equals(Course.QUIET), "a mortar bomb on deck blows it up");
                    OrdnanceWeapons.detonate(level, null, pit, null, 10, 4, 0);
                    h.assertTrue(course(ship).due() == level.getGameTime(), "a mortar bomb in the pit does nothing: " + course(ship));
                    Reactors.loadForTests(level, source, Optional.empty());
                }));
    }

    /**
     * It blows up. Within seventeen blocks all are dead, behind walls too; further off who is in the open is hurt and who is not is dazed; further still one is thrown over and
     * unhurt. What is left is as drawn, to the last block, the lid some seconds later; one walks in over her side and into the fuel store. The dose is steady and reaches to her ends, more
     * near a lump; what is found there goes by the dose of before. With the refresh it flares again as if nothing had been.
     */
    @GameTest(template = EMPTY, batch = "reactor_blown", timeoutTicks = 6000)
    public static void itBlowsUp(GameTestHelper h) {
        Ship ship = ready(h);
        ServerLevel level = ship.level();
        Map<BlockPos, BlockState> torn = Reactors.wreckForTests(level, core(ship), false), left = Reactors.wreckForTests(level, core(ship), true);
        Kept was = new Kept(level, left);
        List<LivingEntity> beings = new ArrayList<>();
        ServerPlayer[] who = new ServerPlayer[1];
        Map<String, Double> most = new HashMap<>();
        Ticks ticks = new Ticks();
        guarded(h, () -> {
            ticks.stop();
            beings.forEach(LivingEntity::discard);
            if (who[0] != null) gone(who[0]);
            was.putBack();
            over(ship);
        }, seq -> seq
                .thenWaitUntil(() -> h.assertTrue(ship.ticks(), "her chunks do not tick yet"))
                .thenExecute(() -> {
                    beings.add(being(ship, EntityType.HUSK, 100, 4, 13));       // 0: behind her side, in the port passage
                    beings.add(being(ship, EntityType.IRON_GOLEM, 94, 4, -11)); // 1: on the far side of the hall, in the clean passage
                    beings.add(being(ship, EntityType.IRON_GOLEM, 80, 9, -9));  // 2: on her deck
                    beings.add(being(ship, EntityType.HUSK, 121, -6, 0));       // 3: in the turbine hall
                    beings.add(being(ship, EntityType.HUSK, 150, 13, 5));       // 4: on the helicopter deck
                    beings.add(being(ship, EntityType.HUSK, 110, 1, -110));     // 5: far out on the ice
                    who[0] = somebody(h, ship, 88, 4, 5);
                    vulnerable(who[0]);
                    // Snow that has fallen since, on ice that is going to go.
                    level.setBlock(ship.at(96, 12, -7), Blocks.SNOW.defaultBlockState(), Block.UPDATE_CLIENTS);
                    h.assertTrue(level.getBlockState(ship.at(96, 12, -7)).is(Blocks.SNOW), "no snow lies on the ice on her deck");
                    for (String place : PLACES.keySet()) most.put(place, most(ship, PLACES.get(place)));
                    h.assertTrue(dose(ship, PLACES.get("the bow")) == 0, "at the bow there is a dose before");
                    h.assertTrue(Reactors.set(level, core(ship), 0), "it cannot blow up");
                    ticks.start();
                })
                .thenWaitUntil(() -> h.assertTrue(course(ship).gone(), "it does not blow up: " + course(ship)))
                .thenExecute(() -> {
                    h.assertTrue(!beings.get(0).isAlive() && beings.get(4).getDeltaMovement().horizontalDistance() < 0.05, "it does not go out from the pit");
                    h.assertTrue(level.getBlockState(ship.at(94, 4, 14)).isSolidRender(level, ship.at(94, 4, 14)), "her side is out before it has gone through");
                })
                .thenExecuteAfter(6, () -> {
                    h.assertTrue(!beings.get(0).isAlive() && !beings.get(1).isAlive() && !who[0].isAlive(), "within seventeen blocks " + beings.subList(0, 2) + " and " + who[0] + " live");
                    float hurt = beings.get(2).getMaxHealth() - beings.get(2).getHealth();
                    h.assertTrue(hurt > 60 && hurt < 80, "on deck, in the open, it did " + hurt);
                    for (int i : new int[] {3, 4, 5}) h.assertTrue(beings.get(i).isAlive() && beings.get(i).getHealth() == beings.get(i).getMaxHealth(), i + " was hurt: " + beings.get(i).getHealth());
                    h.assertTrue(beings.get(3).hasEffect(MobEffects.MOVEMENT_SLOWDOWN) && beings.get(4).hasEffect(MobEffects.MOVEMENT_SLOWDOWN) && !beings.get(5).hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "the wrong ones are dazed");
                    double thrown = beings.get(4).getDeltaMovement().horizontalDistance(), shaken = beings.get(3).getDeltaMovement().horizontalDistance();
                    h.assertTrue(thrown > 0.5 && shaken < thrown && beings.get(5).getDeltaMovement().horizontalDistance() < 0.05, "one on deck was thrown at " + thrown + ", one behind walls at " + shaken);
                })
                .thenWaitUntil(() -> allThere(h, level, torn))
                .thenExecute(() -> LOG.info("The reactor blew up: {} blocks in {} chunks; {}", torn.size(), torn.keySet().stream().map(ChunkPos::new).distinct().count(), ticks))
                .thenExecute(() -> beings.add(being(ship, EntityType.IRON_GOLEM, 112, 1, 24)))      // 6: where the lid comes down
                .thenExecuteAfter(Reactors.FLIGHT + 5, () -> {
                    allThere(h, level, left);
                    h.assertTrue(beings.get(6).getHealth() < beings.get(6).getMaxHealth() - 60, "the lid came down on one and he has " + beings.get(6).getHealth());
                    LOG.info("The reactor blew up, and its lid is down: {}", ticks);
                    h.assertTrue(level.getBlockState(ship.at(96, 12, -7)).isAir(), "snow hangs in the air");
                    IcebreakerGameTests.walks(h, ship, new BlockPos(93, 1, 21), new BlockPos(103, 4, -5), "in from the ice into the fuel store");
                    // As the plan has it: 8 a second in the middle, five in the house, four at the stern, two and a half at the bow.
                    Map.of("the pit", new double[] {7.2, 8}, "the house", new double[] {4.5, 6}, "the bow", new double[] {2.2, 3}, "the stern", new double[] {3.8, 4.6}).forEach((place, is) -> {
                        double now = dose(ship, PLACES.get(place));
                        h.assertTrue(now >= is[0] && now <= is[1], "at " + place + " the dose is " + now);
                    });
                    h.assertTrue(dose(ship, new int[] {94, 1, -125}) == 0, "it reaches further than 120 blocks");
                    PLACES.forEach((place, at) -> h.assertTrue(most(ship, at) == most.get(place), "what is found at " + place + " goes by " + most(ship, at) + ", before by " + most.get(place)));
                    long lumps = left.entrySet().stream().filter(c -> c.getValue().is(SeaBlocks.FUEL_LATTICE) && c.getKey().getY() >= TestSea.LEVEL).count();
                    h.assertTrue(lumps >= 10 && lumps <= 12, lumps + " lumps lie about");
                    BlockPos lump = left.entrySet().stream().filter(c -> c.getValue().is(SeaBlocks.FUEL_LATTICE) && c.getKey().getY() >= TestSea.LEVEL).findFirst().orElseThrow().getKey();
                    double by = dose(level, Vec3.atBottomCenterOf(lump).add(1, 0, 0)), off = dose(level, Vec3.atBottomCenterOf(lump).add(6, 0, 0));
                    h.assertTrue(by > off + 3, "beside a lump the dose is " + by + ", and off it " + off);
                    h.assertFalse(Reactors.set(level, core(ship), 0), "it blows up twice");
                    epoch++;
                })
                .thenExecuteAfter(25, () -> {
                    h.assertTrue(dose(ship, PLACES.get("the bow")) == 0 && dose(ship, PLACES.get("the pit")) > 5, "after the refresh the dose is " + dose(ship, PLACES.get("the bow")) + " at the bow");
                    // Her blocks nobody has put back here: until somebody does, she stays quiet.
                    h.assertFalse(Reactors.set(level, core(ship), 0), "it blows up again before anybody has put it back");
                }));
    }

    /** It loads nothing: where she is not loaded what is left goes up once she is. */
    @GameTest(template = EMPTY, batch = "reactor_loaded", timeoutTicks = 6000)
    public static void whatIsNotLoadedFollows(GameTestHelper h) {
        Ship ship = ready(h);
        ServerLevel level = ship.level();
        Map<BlockPos, BlockState> left = Reactors.wreckForTests(level, core(ship), true);
        Kept was = new Kept(level, left);
        ChunkPos middle = new ChunkPos(source(ship));
        // A chunk that is held loaded has those two further on loaded with it.
        List<ChunkPos> far = left.keySet().stream().map(ChunkPos::new).distinct().filter(c -> c.getChessboardDistance(middle) > 2).toList(), away = ship.chunks().stream().filter(c -> !c.equals(middle)).toList();
        guarded(h, () -> {
            ship.load(true);
            was.putBack();
            over(ship);
        }, seq -> seq
                .thenWaitUntil(() -> h.assertTrue(ship.ticks(), "her chunks do not tick yet"))
                .thenExecute(() -> {
                    h.assertTrue(!far.isEmpty(), "all of what is left is near the pit");
                    away.forEach(c -> level.setChunkForced(c.x, c.z, false));
                })
                .thenWaitUntil(() -> h.assertTrue(far.stream().anyMatch(c -> level.getChunkSource().getChunkNow(c.x, c.z) == null), "her ends are still loaded"))
                .thenExecuteAfter(40, () -> Reactors.set(level, core(ship), 0))
                .thenExecuteAfter(Reactors.FLIGHT + 60, () -> {
                    long loaded = far.stream().filter(c -> level.getChunkSource().getChunkNow(c.x, c.z) != null).count();
                    LOG.info("Blown up with {} of {} chunks at her ends loaded", loaded, far.size());
                    h.assertTrue(loaded < far.size(), "it has loaded her ends");
                    left.forEach((at, state) -> {
                        if (new ChunkPos(at).getChessboardDistance(middle) <= 2) h.assertTrue(as(level, at, state), "near the pit " + state + " is " + level.getBlockState(at) + " at " + at.toShortString());
                    });
                    ship.load(true);
                    // Loaded for a moment and let go of again it would not show but by this.
                    List<BlockPos> already = left.keySet().stream().filter(at -> new ChunkPos(at).getChessboardDistance(middle) > 2 && !was.as(at)).toList();
                    h.assertTrue(already.isEmpty(), "her ends were loaded for it: " + already.size() + " blocks there have changed");
                })
                .thenWaitUntil(() -> allThere(h, level, left)));
    }

    private static final Map<String, int[]> PLACES = Map.of("the pit", new int[] {94, 0, 5}, "the house", new int[] {60, 13, 0}, "the bow", new int[] {4, 11, 0}, "the stern", new int[] {150, 13, 0},
            "the fuel store", new int[] {105, 4, -7}, "the passage", new int[] {104, 4, 13});

    // ---- What they share.

    /** Runs it, and {@code end} after it, however it ends. */
    static void guarded(GameTestHelper h, Runnable end, Consumer<GameTestSequence> steps) {
        h.testInfo.addListener(new GameTestListener() {
            @Override
            public void testStructureLoaded(GameTestInfo test) {}

            @Override
            public void testPassed(GameTestInfo test, GameTestRunner runner) {
                end.run();
            }

            @Override
            public void testFailed(GameTestInfo test, GameTestRunner runner) {
                end.run();
            }

            @Override
            public void testAddedForRerun(GameTestInfo test, GameTestInfo again, GameTestRunner runner) {}
        });
        var sequence = h.startSequence();
        steps.accept(sequence);
        sequence.thenSucceed();
    }

    /** What stood where something is going to be another, and what it held; to put back. */
    static final class Kept {
        private final ServerLevel level;
        private final Map<BlockPos, BlockState> states = new HashMap<>();
        private final Map<BlockPos, CompoundTag> held = new HashMap<>();

        Kept(ServerLevel level, Map<BlockPos, BlockState> where) {
            this.level = level;
            for (BlockPos at : where.keySet()) {
                states.put(at, level.getBlockState(at));
                BlockEntity entity = level.getBlockEntity(at);
                if (entity != null) held.put(at, entity.saveWithFullMetadata(level.registryAccess()));
            }
        }

        /** Whether it still stands there as it did. */
        boolean as(BlockPos at) {
            return level.getBlockState(at) == states.get(at);
        }

        void putBack() {
            states.forEach((at, state) -> level.setBlock(at, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS));
            held.forEach((at, data) -> level.setBlockEntity(BlockEntity.loadStatic(at, states.get(at), data, level.registryAccess())));
        }
    }

    /** How long the server's ticks take from when it starts. */
    static final class Ticks {
        private final List<Double> took = new ArrayList<>();
        private long began;
        private final Consumer<ServerTickEvent.Pre> pre = e -> began = System.nanoTime();
        private final Consumer<ServerTickEvent.Post> post = e -> took.add((System.nanoTime() - began) / 1e6);

        void start() {
            took.clear();
            began = System.nanoTime();
            NeoForge.EVENT_BUS.addListener(ServerTickEvent.Pre.class, pre);
            NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, post);
        }

        void stop() {
            NeoForge.EVENT_BUS.unregister(pre);
            NeoForge.EVENT_BUS.unregister(post);
        }

        @Override
        public String toString() {
            return took.size() + " ticks of the server, the longest (in ms, by number) " + IntStream.range(0, took.size()).boxed().sorted(Comparator.comparing(took::get).reversed()).limit(8)
                    .map(i -> i + ": " + String.format(Locale.ROOT, "%.1f", took.get(i))).toList();
        }
    }

    /** Whether it is as drawn there; open water may have frozen again meanwhile, snow fallen, and the sea's own animals walked over the thin ice. */
    static boolean as(ServerLevel level, BlockPos at, BlockState drawn) {
        BlockState there = level.getBlockState(at);
        if (drawn.is(SeaBlocks.THIN_ICE)) return there.is(SeaBlocks.THIN_ICE) || there.is(Blocks.WATER) || there.is(Blocks.ICE);
        return there == drawn || drawn.is(Blocks.WATER) && there.is(Blocks.ICE) || drawn.isAir() && there.is(Blocks.SNOW);
    }

    /** All of what is left stands there as drawn. */
    static void allThere(GameTestHelper h, ServerLevel level, Map<BlockPos, BlockState> left) {
        List<String> wrong = left.entrySet().stream().filter(c -> !as(level, c.getKey(), c.getValue())).map(c -> c.getValue() + " is " + level.getBlockState(c.getKey()) + " at " + c.getKey().toShortString()).toList();
        h.assertTrue(wrong.isEmpty(), wrong.size() + " of " + left.size() + " blocks are not as drawn: " + wrong.stream().limit(5).toList());
    }

    static <T extends Mob> T being(Ship ship, EntityType<T> type, int x, int y, int z) {
        T being = type.create(ship.level());
        being.moveTo(ship.exactly(new double[] {x + 0.5, y, z + 0.5}));
        being.setNoAi(true);
        being.setPersistenceRequired();
        ship.level().addFreshEntity(being);
        return being;
    }

    /** A player who has just come cannot be hurt for some seconds, nor one from another level until his client says it is there: a test's never does. */
    static void vulnerable(ServerPlayer player) {
        player.hasChangedDimension();
        try {
            var field = ServerPlayer.class.getDeclaredField("spawnInvulnerableTime");
            field.setAccessible(true);
            field.setInt(player, 0);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static double dose(ServerLevel level, Vec3 at) {
        return RadiationQuery.places().at(level, at);
    }

    static double dose(Ship ship, int[] at) {
        return dose(ship.level(), Vec3.atBottomCenterOf(ship.at(at[0], at[1], at[2])));
    }

    static double most(Ship ship, int[] at) {
        return ship.most(at[0], at[1], at[2]);
    }

    private static boolean near(double a, double b) {
        return Math.abs(a - b) < 0.05 * Math.max(a, b);
    }
}
