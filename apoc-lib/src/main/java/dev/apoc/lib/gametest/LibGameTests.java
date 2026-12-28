package dev.apoc.lib.gametest;

import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import dev.apoc.lib.ApocLib;
import dev.apoc.lib.attach.SpawnOrigin;
import dev.apoc.lib.attach.TravelPermit;
import dev.apoc.lib.body.Severing;
import dev.apoc.lib.data.Condition;
import dev.apoc.lib.data.Conditions;
import dev.apoc.lib.data.Cost;
import dev.apoc.lib.data.Costs;
import dev.apoc.lib.data.Milestones;
import dev.apoc.lib.data.Reward;
import dev.apoc.lib.event.DisasterEvent;
import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.lib.event.ReinforcementEvent;
import dev.apoc.lib.hook.FunctionHooks;
import dev.apoc.lib.region.SurgePhase;
import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.Belongings;
import dev.apoc.lib.service.BuildingQuery;
import dev.apoc.lib.service.CompanionQuery;
import dev.apoc.lib.service.DifficultyQuery;
import dev.apoc.lib.service.HordeService;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.lib.service.SquadView;
import dev.apoc.lib.service.Wallet;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageSources;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.ReadOnlyScoreInfo;
import net.minecraft.world.scores.ScoreHolder;
import net.minecraft.world.scores.Scoreboard;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.RegistryManager;

/**
 * The lib's own tests. They also run beside each gameplay mod (its GameTest server enables the lib's namespace), so a
 * test of an absent implementation checks first that nobody provides the service.
 * Run with {@code ./gradlew :apoc-lib:runGameTestServer}, or {@code /test runall} in a dev client.
 */
@GameTestHolder(ApocLib.MODID)
@PrefixGameTestTemplate(false)
public final class LibGameTests {
    private static final String EMPTY = "gametest/empty";

    @GameTest(template = EMPTY)
    public static void loads(GameTestHelper h) {
        h.assertTrue(ModList.get().isLoaded(ApocLib.MODID), "apoc-lib is not loaded");
        h.succeed();
    }

    /** Of what says nothing of itself, a blow struck by hand takes a limb off as a sword does, and nothing else takes any off (lib 1.54.0). */
    @GameTest(template = EMPTY)
    public static void whatSaysNothingOfItselfSeversByHandAlone(GameTestHelper h) {
        DamageSources sources = h.getLevel().damageSources();
        Zombie zombie = h.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(1, 1, 1));
        h.assertTrue(Severing.of(sources.mobAttack(zombie)) == Severing.BY_HAND, "a fist");
        zombie.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
        h.assertTrue(Severing.of(sources.mobAttack(zombie)) == Severing.BY_HAND, "a stick");
        Arrow arrow = new Arrow(h.getLevel(), zombie, new ItemStack(Items.ARROW), new ItemStack(Items.BOW));
        for (DamageSource other : List.of(sources.fall(), sources.arrow(arrow, zombie), sources.explosion(zombie, zombie), sources.thorns(zombie), sources.sonicBoom(zombie), sources.indirectMagic(arrow, zombie), sources.magic()))
            h.assertTrue(Severing.of(other) == 0, other + " takes a limb off: " + Severing.of(other));
        // Both maps are known to the game: what a data pack puts there is read, and not left out as a map of nobody's.
        h.assertTrue(RegistryManager.getDataMap(Registries.ITEM, ApocLib.id("severing")) == Severing.ITEMS && RegistryManager.getDataMap(Registries.DAMAGE_TYPE, ApocLib.id("severing")) == Severing.DAMAGE_TYPES, "the data maps");
        h.succeed();
    }

    /** A noise comes out as loud as those asked first leave it, and one nothing is left of is not heard of (lib 1.40.0). */
    @GameTest(template = EMPTY)
    public static void aNoiseIsAsLoudAsItIsMade(GameTestHelper h) {
        ResourceLocation twice = ApocLib.id("gametest/twice"), never = ApocLib.id("gametest/never"), plain = ApocLib.id("gametest/plain");
        List<String> heard = new ArrayList<>();
        Consumer<NoiseEvent.Making> making = e -> {
            if (e.kind().equals(twice)) e.scale(2);
            if (e.kind().equals(never)) e.scale(0);
        };
        Consumer<NoiseEvent> noise = e -> {
            if (e.kind().getPath().startsWith("gametest/")) heard.add(e.kind().getPath() + " " + e.loudness());
        };
        NeoForge.EVENT_BUS.addListener(NoiseEvent.Making.class, making);
        NeoForge.EVENT_BUS.addListener(NoiseEvent.class, noise);
        try {
            for (ResourceLocation kind : List.of(plain, twice, never)) NoiseEvent.post(h.getLevel(), Vec3.ZERO, 8, kind, null);
        } finally {
            NeoForge.EVENT_BUS.unregister(making);
            NeoForge.EVENT_BUS.unregister(noise);
        }
        h.assertTrue(heard.equals(List.of("gametest/plain 8.0", "gametest/twice 16.0")), "heard " + heard);
        h.succeed();
    }

    /** Without apoc-raid every place is a neutral region, and none is in the danger zone. */
    @GameTest(template = EMPTY)
    public static void regionNeutralWhenAbsent(GameTestHelper h) {
        if (!ApocServices.present(RegionQuery.KEY)) {
            RegionQuery.Info info = RegionQuery.get().at(h.getLevel(), h.absolutePos(BlockPos.ZERO));
            h.assertTrue(info.equals(RegionQuery.Info.NEUTRAL), "expected a neutral region, got " + info);
            h.assertFalse(RegionQuery.get().risk(h.getLevel(), h.absolutePos(BlockPos.ZERO)), "an absent region service has a danger zone");
            h.assertTrue(RegionQuery.get().cycle(h.getLevel(), h.absolutePos(BlockPos.ZERO)).isEmpty(), "an absent region service keeps a clock");
        }
        h.succeed();
    }

    /**
     * What is in a building goes by the epoch at the building's home, whatever region it is in itself, and what is in none
     * by its own (lib 1.47.0). Of two buildings in one place the one that is renewed counts, whoever knows it.
     */
    @GameTest(template = EMPTY)
    public static void aBuildingGoesByTheTimeAtItsHome(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos in = h.absolutePos(BlockPos.ZERO), home = in.offset(1000, 0, 0), beside = in.above();
        RegionQuery regions = (l, pos) -> new RegionQuery.Info(0, 0, 1, Optional.empty(), SurgePhase.CALM, false, pos.getX() == home.getX() ? 7 : 3);
        BuildingQuery.Building kept = new BuildingQuery.Building(ApocLib.id("gametest/kept"), in, 1, false), renewed = new BuildingQuery.Building(ApocLib.id("gametest/renewed"), home, 2, true);
        try {
            BUILDINGS.addAll(List.of(new Stands(in, kept), new Stands(in, renewed)));
            h.assertTrue(BuildingQuery.get().at(level, in).equals(Optional.of(renewed)), "there is " + BuildingQuery.get().at(level, in));
            h.assertTrue(BuildingQuery.get().home(level, in).equals(home) && BuildingQuery.get().home(level, beside).equals(beside), "its time is told elsewhere");
            h.assertTrue(regions.epochAt(level, in) == 7, "in the building it is epoch " + regions.epochAt(level, in));
            h.assertTrue(regions.epochAt(level, beside) == 3, "beside it, it is epoch " + regions.epochAt(level, beside));
            h.assertTrue(BuildingQuery.get().renewedIn(level, level.getChunkAt(in)), "its chunk holds none that is renewed");
            BUILDINGS.removeLast();
            h.assertFalse(BuildingQuery.get().renewedIn(level, level.getChunkAt(in)), "its chunk holds one that is renewed");
        } finally {
            BUILDINGS.clear();
        }
        h.succeed();
    }

    /** What is found in a building goes by the tier it says, whichever source knows it; where none says any, nothing is said (lib 1.56.0). */
    @GameTest(template = EMPTY)
    public static void aBuildingSaysItsTier(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos in = h.absolutePos(BlockPos.ZERO), beside = in.above(), plain = beside.above();
        BuildingQuery.Building building = new BuildingQuery.Building(ApocLib.id("gametest/tiered"), in, 1, false);
        try {
            BUILDINGS.addAll(List.of(new Stands(plain, building), new Stands(in, building, OptionalInt.of(4))));
            h.assertTrue(BuildingQuery.get().tierAt(level, in).equals(OptionalInt.of(4)), "the second source's tier is " + BuildingQuery.get().tierAt(level, in));
            h.assertTrue(BuildingQuery.get().tierAt(level, plain).isEmpty() && BuildingQuery.get().tierAt(level, beside).isEmpty(), "a tier nobody says");
            BUILDINGS.set(0, new Stands(in, building, OptionalInt.of(2)));
            h.assertTrue(BuildingQuery.get().tierAt(level, in).equals(OptionalInt.of(2)), "not the first source's: " + BuildingQuery.get().tierAt(level, in));
        } finally {
            BUILDINGS.clear();
        }
        h.succeed();
    }

    /** A building at one place, for the tests above. */
    private record Stands(BlockPos at, BuildingQuery.Building building, OptionalInt tier) implements BuildingQuery {
        Stands(BlockPos at, BuildingQuery.Building building) {
            this(at, building, OptionalInt.empty());
        }

        @Override
        public OptionalInt tierAt(ServerLevel level, BlockPos pos) {
            return pos.equals(at) ? tier : OptionalInt.empty();
        }

        @Override
        public Optional<Building> at(ServerLevel level, BlockPos pos) {
            return pos.equals(at) ? Optional.of(building) : Optional.empty();
        }

        @Override
        public boolean renewedIn(ServerLevel level, ChunkAccess chunk) {
            return building.renewed() && new ChunkPos(at).equals(chunk.getPos());
        }
    }

    private static final List<Stands> BUILDINGS = new ArrayList<>();

    static {
        for (int i = 0; i < 2; i++) {
            int one = i;
            BuildingQuery.add(new BuildingQuery() {
                @Override
                public Optional<Building> at(ServerLevel level, BlockPos pos) {
                    return one < BUILDINGS.size() ? BUILDINGS.get(one).at(level, pos) : Optional.empty();
                }

                @Override
                public boolean renewedIn(ServerLevel level, ChunkAccess chunk) {
                    return one < BUILDINGS.size() && BUILDINGS.get(one).renewedIn(level, chunk);
                }

                @Override
                public OptionalInt tierAt(ServerLevel level, BlockPos pos) {
                    return one < BUILDINGS.size() ? BUILDINGS.get(one).tierAt(level, pos) : OptionalInt.empty();
                }
            });
        }
    }

    /** What is changed for good is so only while it is changed, even if that goes wrong. */
    @GameTest(template = EMPTY)
    public static void aChangeForGoodEnds(GameTestHelper h) {
        h.assertFalse(BuildingQuery.lasting(), "all changes are for good");
        BuildingQuery.lasting(() -> {
            BuildingQuery.lasting(() -> {});
            h.assertTrue(BuildingQuery.lasting(), "one within another ended both");
        });
        try {
            BuildingQuery.lasting(() -> {
                throw new IllegalStateException();
            });
        } catch (IllegalStateException e) {
            h.assertFalse(BuildingQuery.lasting(), "one gone wrong has not ended");
            h.succeed();
        }
    }

    /** A milestone is granted whole, and once; one that no data pack has is not. */
    @GameTest(template = EMPTY)
    public static void milestonesAreGrantedOnce(GameTestHelper h) {
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        ResourceLocation id = ApocLib.id("gametest/milestone");
        Condition reached = new Conditions.Advancement(id);
        h.assertFalse(reached.test(player), "they have it already");
        h.assertTrue(Milestones.grant(player, id) && reached.test(player), "they did not get it");
        h.assertFalse(Milestones.grant(player, id), "they got it twice");
        h.assertFalse(Milestones.grant(player, ApocLib.id("gametest/no_such_milestone")), "they got one there is not");
        h.assertTrue(player.server.getAdvancements().get(ApocLib.id("root")) != null, "there is no root for them");
        player.server.getPlayerList().remove(player);
        h.succeed();
    }

    /** A money price written as apoc:fallback becomes its item price without a wallet, and paying takes the items. */
    @GameTest(template = EMPTY)
    public static void priceFallsBackToItems(GameTestHelper h) {
        Cost price = parse(h, Cost.CODEC, """
                {"type": "apoc:fallback",
                 "primary": {"type": "apoc:money", "amount": 120},
                 "fallback": {"type": "apoc:items", "ingredient": {"item": "minecraft:diamond"}, "count": 3}}""");
        if (Wallet.present()) {
            h.succeed();
            return;
        }
        h.assertTrue(((Costs.Fallback) price).chosen() instanceof Costs.Items, "without a wallet the item price should be chosen");
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        player.getInventory().add(new ItemStack(Items.DIAMOND, 5));
        h.assertTrue(price.canPay(player), "5 diamonds should cover 3");
        h.assertTrue(price.pay(player), "paying 3 of 5 diamonds failed");
        h.assertTrue(player.getInventory().countItem(Items.DIAMOND) == 2, "expected 2 diamonds left, have " + player.getInventory().countItem(Items.DIAMOND));
        h.assertFalse(parse(h, Cost.CODEC, "{\"type\": \"apoc:items\", \"ingredient\": {\"item\": \"minecraft:diamond\"}, \"count\": 3}").canPay(player),
                "2 diamonds should not cover 3");
        h.succeed();
    }

    @GameTest(template = EMPTY)
    public static void rewardsGrant(GameTestHelper h) {
        Reward reward = parse(h, Reward.CODEC, """
                {"type": "apoc:all", "rewards": [
                  {"type": "apoc:item", "item": {"id": "minecraft:emerald", "count": 2}},
                  {"type": "apoc:experience", "points": 7}]}""");
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        reward.grant(player);
        h.assertTrue(player.getInventory().countItem(Items.EMERALD) == 2, "expected 2 emeralds");
        h.assertTrue(player.totalExperience == 7, "expected 7 experience points, have " + player.totalExperience);
        h.succeed();
    }

    @GameTest(template = EMPTY)
    public static void conditionsCompose(GameTestHelper h) {
        Condition fresh = parse(h, Condition.CODEC, """
                {"type": "apoc:all_of", "conditions": [
                  {"type": "apoc:not", "condition": {"type": "apoc:advancement", "advancement": "minecraft:story/mine_diamond"}},
                  {"type": "apoc:region", "max_tier": 5}]}""");
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        h.assertTrue(fresh.test(player), "a fresh player has not mined diamonds and stands in some region");
        Condition never = parse(h, Condition.CODEC, "{\"type\": \"apoc:region\", \"types\": [\"apoc:no_such_region\"]}");
        h.assertFalse(never.test(player), "no region has the type apoc:no_such_region");
        h.succeed();
    }

    /** The mark stays with an entity through a save, and an unmarked entity saves nothing for it. */
    @GameTest(template = EMPTY)
    public static void spawnOriginSurvivesSave(GameTestHelper h) {
        Zombie marked = h.spawn(EntityType.ZOMBIE, 1, 1, 1);
        SpawnOrigin origin = SpawnOrigin.of(SpawnOrigin.Kind.DIRECTOR, ApocLib.id("gametest"));
        SpawnOrigin.mark(marked, origin);
        CompoundTag saved = marked.saveWithoutId(new CompoundTag());
        Zombie copy = EntityType.ZOMBIE.create(h.getLevel());
        copy.load(saved);
        h.assertTrue(SpawnOrigin.get(copy).equals(origin), "the origin did not survive a save: " + SpawnOrigin.get(copy));

        Zombie plain = h.spawn(EntityType.ZOMBIE, 1, 1, 1);
        CompoundTag plainSaved = plain.saveWithoutId(new CompoundTag());
        h.assertFalse(plainSaved.getCompound("neoforge:attachments").contains(ApocLib.id("spawn_origin").toString()),
                "an unmarked entity should save no origin");
        h.assertFalse(SpawnOrigin.marked(plain), "an unmarked entity reads as marked");
        h.succeed();
    }

    @GameTest(template = EMPTY)
    public static void travelPermitsAreSpentAndExpire(GameTestHelper h) {
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        TravelPermit.grant(player, Level.NETHER, 100, ApocLib.id("gametest"));
        h.assertTrue(TravelPermit.holds(player, Level.NETHER), "a fresh permit does not hold");
        h.assertFalse(TravelPermit.holds(player, Level.END), "a permit to the nether lets the player into the end");
        h.assertTrue(TravelPermit.consume(player, Level.NETHER).isPresent(), "a held permit could not be spent");
        h.assertFalse(TravelPermit.consume(player, Level.NETHER).isPresent(), "a permit was spent twice");
        TravelPermit.grant(player, Level.END, 1, ApocLib.id("gametest"));
        h.runAfterDelay(3, () -> {
            h.assertFalse(TravelPermit.holds(player, Level.END), "a permit outlived its deadline");
            h.assertFalse(TravelPermit.consume(player, Level.END).isPresent(), "an expired permit was spent");
            h.succeed();
        });
    }

    /** {@code #apoc:hooks/gametest/probe} holds one function, which tags its {@code @s}. */
    @GameTest(template = EMPTY)
    public static void functionHooksRun(GameTestHelper h) {
        ArmorStand stand = h.spawn(EntityType.ARMOR_STAND, 1, 1, 1);
        int ran = FunctionHooks.run("gametest/probe", stand);
        h.assertTrue(ran == 1, "expected one hooked function, ran " + ran);
        h.assertTrue(stand.getTags().contains("apoc_gametest_probe"), "the hooked function did not run as the entity");
        h.assertTrue(FunctionHooks.run(h.getLevel().getServer(), "gametest/no_such_hook") == 0, "an empty hook ran something");
        h.succeed();
    }

    /** A landing reaches listeners on the game bus with the player, the spot and the kind of pod. */
    @GameTest(template = EMPTY)
    public static void landingReachesListeners(GameTestHelper h) {
        net.minecraft.server.level.ServerPlayer player = h.makeMockServerPlayerInLevel();
        net.minecraft.core.BlockPos spot = h.absolutePos(new net.minecraft.core.BlockPos(1, 1, 1));
        net.minecraft.resources.ResourceLocation pod = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("apoc_ark", "emergency");
        java.util.concurrent.atomic.AtomicReference<dev.apoc.lib.event.LandingEvent> seen = new java.util.concurrent.atomic.AtomicReference<>();
        java.util.function.Consumer<dev.apoc.lib.event.LandingEvent> listener = seen::set;
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.NORMAL, false, dev.apoc.lib.event.LandingEvent.class, listener);
        try {
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new dev.apoc.lib.event.LandingEvent(player, spot, pod));
        } finally {
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(listener);
        }
        dev.apoc.lib.event.LandingEvent e = seen.get();
        h.assertTrue(e != null, "the landing did not reach the listener");
        h.assertTrue(e.player() == player && e.landing().equals(spot) && e.pod().equals(pod), "the landing's fields changed on the way");
        h.succeed();
    }

    /** A call for reinforcements reaches listeners with its fields; what is granted stays between 0 and the size asked. */
    @GameTest(template = EMPTY)
    public static void reinforcementCallsCarryTheirAsk(GameTestHelper h) {
        Zombie caller = h.spawn(EntityType.ZOMBIE, 1, 1, 1);
        BlockPos at = h.absolutePos(new BlockPos(1, 1, 1));
        ResourceLocation cause = ApocLib.id("gametest/call");
        AtomicReference<ReinforcementEvent> seen = new AtomicReference<>();
        Consumer<ReinforcementEvent> listener = e -> {
            seen.set(e);
            e.setGranted(3);
        };
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, ReinforcementEvent.class, listener);
        ReinforcementEvent call = new ReinforcementEvent(h.getLevel(), at, 4, caller, null, cause);
        try {
            NeoForge.EVENT_BUS.post(call);
        } finally {
            NeoForge.EVENT_BUS.unregister(listener);
        }
        h.assertTrue(seen.get() == call, "the call did not reach the listener");
        h.assertTrue(call.level() == h.getLevel() && call.pos().equals(at) && call.size() == 4 && call.caller() == caller
                && call.target() == null && call.cause().equals(cause), "the call's fields changed on the way");
        h.assertTrue(call.granted() == 3, "granted should be 3, is " + call.granted());
        call.setGranted(99);
        h.assertTrue(call.granted() == 4, "granted went past the size asked: " + call.granted());
        call.setGranted(-2);
        h.assertTrue(call.granted() == 0, "granted went below 0: " + call.granted());
        h.succeed();
    }

    /** Without apoc-raid nothing is eased: 100 for players and places, and vanilla's own regional difficulty. */
    @GameTest(template = EMPTY)
    public static void difficultyUneasedWhenAbsent(GameTestHelper h) {
        if (!ApocServices.present(DifficultyQuery.KEY)) {
            ServerPlayer player = h.makeMockServerPlayerInLevel();
            BlockPos at = h.absolutePos(BlockPos.ZERO);
            DifficultyQuery q = DifficultyQuery.get();
            h.assertTrue(q.of(player) == 100 && q.near(h.getLevel(), at) == 100 && q.strengthCap(h.getLevel(), at) == 100,
                    "an absent provider eased something");
            double vanilla = h.getLevel().getCurrentDifficultyAt(at).getSpecialMultiplier();
            h.assertTrue(q.regional(h.getLevel(), at) == vanilla, "regional should be vanilla's " + vanilla);
        }
        h.succeed();
    }

    /** A provider written before 1.2.0 still answers the following request, and dismissing does nothing by default. */
    @GameTest(template = EMPTY)
    public static void hordeAdditionsDefaultToTheOldRequest(GameTestHelper h) {
        UUID id = UUID.randomUUID();
        HordeService old = (level, request) -> Optional.of(id);
        HordeService.Request request = new HordeService.Request(h.absolutePos(BlockPos.ZERO), 10, 1, Optional.empty(),
                ApocLib.id("gametest/horde"));
        h.assertTrue(old.request(h.getLevel(), request, List.of(UUID.randomUUID())).equals(Optional.of(id)),
                "the following request did not fall back to the plain one");
        h.assertTrue(!old.dismiss(h.getLevel(), id), "dismissing should do nothing by default");
        h.assertTrue(HordeService.ABSENT.request(h.getLevel(), request, List.of()).isEmpty(), "the absent service started a horde");
        h.succeed();
    }

    /** Without apoc-raid no disaster is on anywhere. */
    @GameTest(template = EMPTY)
    public static void noDisastersWhenAbsent(GameTestHelper h) {
        if (!ApocServices.present(RegionQuery.KEY)) {
            h.assertTrue(RegionQuery.get().disasters(h.getLevel(), h.absolutePos(BlockPos.ZERO)).isEmpty(),
                    "an absent region service reported a disaster");
        }
        h.succeed();
    }

    /**
     * A disaster's phase change runs its own hook: {@code #apoc:hooks/disaster/apoc/gametest/storm/warning} holds one
     * function, which adds 1 to {@code #disaster} on the {@code apoc_gametest} objective.
     */
    @GameTest(template = EMPTY)
    public static void disasterPhasesRunTheirHooks(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        int before = disasterScore(server);
        NeoForge.EVENT_BUS.post(new DisasterEvent.PhaseChanged(server, ApocLib.id("gametest/storm"), DisasterEvent.Phase.CALM,
                DisasterEvent.Phase.WARNING, 1));
        h.assertTrue(disasterScore(server) == before + 1, "the disaster's warning hook did not run once");
        NeoForge.EVENT_BUS.post(new DisasterEvent.PhaseChanged(server, ApocLib.id("gametest/storm"), DisasterEvent.Phase.WARNING,
                DisasterEvent.Phase.ACTIVE, 1));
        h.assertTrue(disasterScore(server) == before + 1, "a hook ran for a phase that has none");
        h.assertTrue(DisasterEvent.Phase.CODEC.byName("easing") == DisasterEvent.Phase.EASING, "phase names changed");
        h.succeed();
    }

    private static int disasterScore(MinecraftServer server) {
        Scoreboard board = server.getScoreboard();
        Objective objective = board.getObjective("apoc_gametest");
        if (objective == null) return 0;
        ReadOnlyScoreInfo score = board.getPlayerScoreInfo(ScoreHolder.forNameOnly("#disaster"), objective);
        return score == null ? 0 : score.value();
    }

    /** data/apoc/gametest/samples holds a plain file, one for a mod that is not installed, and one that does not parse. */
    @GameTest(template = EMPTY)
    public static void conditionalDataSkipsMissingMods(GameTestHelper h) {
        var entries = TestListeners.SAMPLES.entries();
        h.assertTrue(entries.containsKey(ApocLib.id("present")), "the plain sample did not load: " + entries.keySet());
        h.assertFalse(entries.containsKey(ApocLib.id("absent")), "a sample for a missing mod loaded");
        h.assertFalse(entries.containsKey(ApocLib.id("broken")), "a sample that does not parse loaded");
        h.assertTrue(entries.get(ApocLib.id("present")).name().equals("present"), "the plain sample's content is wrong");
        h.succeed();
    }

    @GameTest(template = EMPTY)
    public static void playerActionsCanBeRefused(GameTestHelper h) {
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        PlayerActionEvent refused = PlayerActionEvent.check(player, TestListeners.DENIED);
        h.assertTrue(refused.isCanceled(), "a refused action went through");
        h.assertTrue(refused.reason() != null, "a refusal came without its reason");
        h.assertTrue(PlayerActionEvent.allowed(player, ApocLib.id("gametest/allowed")), "an action nobody refuses was refused");
        h.succeed();
    }

    /** Without apoc-companion nobody owns a companion; a cow is nobody's, whoever provides the query (1.24.0). */
    @GameTest(template = EMPTY)
    public static void companionsAreNobodysWhenAbsent(GameTestHelper h) {
        Cow cow = h.spawn(EntityType.COW, BlockPos.ZERO.above());
        h.assertTrue(CompanionQuery.get().ownerOf(cow) == null, "a cow has an owner");
        if (!ApocServices.present(CompanionQuery.KEY)) {
            h.assertTrue(CompanionQuery.get().companionsOf(UUID.randomUUID()).isEmpty(), "the absent query found companions");
            h.assertTrue(CompanionQuery.ABSENT.ownerOf(cow) == null, "the absent query found an owner");
        }
        cow.discard();
        h.succeed();
    }

    /**
     * Squads of entities (1.24.0): two players as the players' own answer (here the scoreboard team the absent view goes
     * by); what nobody owns, a cow, is with itself alone; a view without a cap always has room.
     */
    @GameTest(template = EMPTY)
    public static void entitiesSortieAsTheirOwners(GameTestHelper h) {
        SquadView teams = SquadView.ABSENT;
        ServerPlayer a = named(h, "a"), b = named(h, "b");
        Cow cow = h.spawn(EntityType.COW, BlockPos.ZERO.above());
        Scoreboard board = h.getLevel().getScoreboard();
        PlayerTeam team = board.addPlayerTeam("apoc_gt_" + UUID.randomUUID().toString().substring(0, 8));
        try {
            h.assertFalse(teams.sameSquad((Entity) a, (Entity) b), "two players on no team are one squad");
            board.addPlayerToTeam(a.getScoreboardName(), team);
            board.addPlayerToTeam(b.getScoreboardName(), team);
            h.assertTrue(teams.sameSquad((Entity) a, (Entity) b), "team mates, asked as entities, are not one squad");
            h.assertTrue(teams.sameSquad((Entity) a, (Entity) a) && teams.sameSquad(cow, cow), "something is not with itself");
            h.assertFalse(teams.sameSquad(cow, a) || teams.sameSquad(a, cow), "a cow nobody owns is in a squad");
            h.assertTrue(teams.room(a) == Integer.MAX_VALUE, "a view without a cap has a full squad");
        } finally {
            board.removePlayerTeam(team);
            for (ServerPlayer p : List.of(a, b)) p.server.getPlayerList().remove(p);
            cow.discard();
        }
        h.succeed();
    }

    /** Players in the game and companions are looked through, and nobody else; each thing on them once, in hand or not. */
    @GameTest(template = EMPTY)
    public static void whatPeopleHaveOnThem(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        ServerPlayer player = named(h, "has"), watching = named(h, "watches");
        watching.setGameMode(GameType.SPECTATOR);
        // #apoc:gametest/companions: a companion, here.
        Mob her = h.spawnWithNoFreeWill(EntityType.POLAR_BEAR, new BlockPos(1, 1, 1)), pig = h.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(1, 1, 1));
        try {
            List<LivingEntity> people = Belongings.people(server);
            h.assertTrue(people.contains(player) && people.contains(her) && !people.contains(watching) && !people.contains(pig), "people: " + people);
            player.getInventory().setItem(player.getInventory().selected, new ItemStack(Items.APPLE, 2));
            player.getInventory().setItem(20, new ItemStack(Items.BREAD));
            player.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
            player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
            player.containerMenu.setCarried(new ItemStack(Items.CARROT));
            has(h, player, "carrot false", "2 apple true", "bread false", "iron_helmet false", "shield true");
            her.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.APPLE));
            her.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
            has(h, her, "apple true", "iron_chestplate false");
            her.kill();
            h.assertFalse(Belongings.people(server).contains(her), "she is dead");
        } finally {
            for (ServerPlayer p : List.of(player, watching)) server.getPlayerList().remove(p);
            her.discard();
            pig.discard();
        }
        h.succeed();
    }

    private static void has(GameTestHelper h, LivingEntity who, String... things) {
        List<String> are = Belongings.of(who).stream().map(t -> (t.stack().getCount() > 1 ? t.stack().getCount() + " " : "")
                + net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(t.stack().getItem()).getPath() + " " + t.held()).sorted().toList();
        h.assertTrue(are.equals(java.util.stream.Stream.of(things).sorted().toList()), "has " + are);
    }

    /** A player of the test's own, by a name no other has (the scoreboard goes by names). */
    private static ServerPlayer named(GameTestHelper h, String name) {
        UUID id = UUID.randomUUID();
        MinecraftServer server = h.getLevel().getServer();
        net.minecraft.server.network.CommonListenerCookie cookie = net.minecraft.server.network.CommonListenerCookie.createInitial(
                new com.mojang.authlib.GameProfile(id, name + "-" + id.toString().substring(0, 8)), false);
        ServerPlayer player = new ServerPlayer(server, h.getLevel(), cookie.gameProfile(), cookie.clientInformation());
        net.minecraft.network.Connection connection = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        new io.netty.channel.embedded.EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        return player;
    }

    private static <T> T parse(GameTestHelper h, Codec<T> codec, String json) {
        return codec.parse(RegistryOps.create(JsonOps.INSTANCE, h.getLevel().registryAccess()), JsonParser.parseString(json))
                .getOrThrow(message -> new IllegalStateException("could not parse " + json + ": " + message));
    }
}
