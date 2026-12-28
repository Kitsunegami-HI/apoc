package dev.apoc.facility.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityConfig;
import dev.apoc.facility.gametest.IcebreakerGameTests.Ship;
import dev.apoc.facility.gametest.ReactorGameTests.Ticks;
import dev.apoc.facility.reactor.Course;
import dev.apoc.facility.reactor.Reactors;
import dev.apoc.lib.service.BuildingQuery;
import dev.apoc.lib.service.MedicalApi;
import dev.apoc.lib.service.RegionQuery;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.zip.DeflaterOutputStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.storage.ChunkSerializer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;

/**
 * The icebreaker's reactor with the mods whose clock, boxes, infected and wounds it goes by: {@code ./gradlew :apoc-facility:runGameTestServer -PcompatTests
 * -PfacilityWith=apoc-raid,apoc-medical,apoc-mobs}. A group of their own ({@link #NAMESPACE}), which the standalone check leaves out.
 */
@PrefixGameTestTemplate(false)
@SuppressWarnings("removal") // Bus.MOD: a mod-bus event
@EventBusSubscriber(modid = ApocFacility.MODID, bus = EventBusSubscriber.Bus.MOD)
public final class ReactorWithOthersTests {
    private static final Logger LOG = LogUtils.getLogger();
    static final String NAMESPACE = "apoc_facility_compat";

    private ReactorWithOthersTests() {}

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        if (ModList.get().isLoaded("apoc_raid") && ModList.get().isLoaded("apoc_medical") && ModList.get().isLoaded("apoc_mobs")) event.register(ReactorWithOthersTests.class);
    }

    /**
     * By the surge clock, drawn in its last half hour because somebody is there, it blows up by itself: who was near is dead, who was in the open is wounded, who was behind walls is
     * not; the infected come; the hall's boxes have let their things out, the fuel store's are as they were. The surge ends, everybody has gone, and she is as she was built, to the
     * last block; what is found aboard goes by the same dose all along, and it can happen again.
     */
    @GameTest(templateNamespace = NAMESPACE, template = "gametest/empty", batch = "reactor_with", timeoutTicks = 20_000)
    public static void fromOneRefreshToTheNext(GameTestHelper h) {
        Ship ship = IcebreakerGameTests.ship(h);
        ship.load(true);
        ServerLevel level = ship.level();
        MinecraftServer server = level.getServer();
        BlockPos source = ReactorGameTests.source(ship);
        Reactors.loadForTests(level, source, Optional.empty());
        Map<BlockPos, BlockState> left = Reactors.wreckForTests(level, ReactorGameTests.core(ship), true), built = new HashMap<>();
        left.keySet().forEach(at -> built.put(at, level.getBlockState(at)));
        ReactorGameTests.Kept was = new ReactorGameTests.Kept(level, left);
        double chance = FacilityConfig.REACTOR_CHANCE.get();
        ServerPlayer[] who = new ServerPlayer[3];
        Mob[] infected = new Mob[1];
        Ticks ticks = new Ticks();
        long[] epoch = new long[1];
        double[] far = new double[1];
        Map<String, Double> most = new HashMap<>();
        ReactorGameTests.guarded(h, () -> {
            FacilityConfig.REACTOR_CHANCE.set(chance);
            ticks.stop();
            for (ServerPlayer p : who) if (p != null) server.getPlayerList().remove(p);
            if (infected[0] != null) infected[0].discard();
            command(server, "apoc_raid surge stop");
            was.putBack();
            Reactors.loadForTests(level, source, Optional.empty());
            ship.load(false);
        }, seq -> seq
                .thenWaitUntil(() -> h.assertTrue(ship.ticks(), "her chunks do not tick yet"))
                .thenExecute(() -> {
                    h.assertTrue(BuildingQuery.get().at(level, source).filter(BuildingQuery.Building::renewed).isPresent(), "she is no building that is renewed");
                    who[0] = ReactorGameTests.somebody(h, ship, 88, 4, 5);
                    who[1] = ReactorGameTests.somebody(h, ship, 80, 9, -9);
                    who[2] = ReactorGameTests.somebody(h, ship, 121, -6, 0);
                    FacilityConfig.REACTOR_CHANCE.set(1.0);
                    most.put("the store", ReactorGameTests.most(ship, new int[] {103, 4, -5}));
                    most.put("the house", ReactorGameTests.most(ship, new int[] {60, 13, 0}));
                    epoch[0] = RegionQuery.get().epochAt(level, source);
                    h.assertTrue(command(server, "apoc_raid surge start") > 0, "the surge does not begin");
                })
                .thenWaitUntil(() -> h.assertTrue(ReactorGameTests.course(ship).omen() != Course.NEVER, "it is not drawn"))
                .thenExecute(() -> {
                    RegionQuery.Cycle cycle = RegionQuery.get().cycle(level, source).orElseThrow();
                    h.assertTrue(cycle.until() < 30 * 1200 && cycle.until() > 15 * 1200, "as the warning begins the clock stands at " + cycle);
                })
                .thenWaitUntil(() -> h.assertTrue(level.getGameTime() >= ReactorGameTests.course(ship).due() - 60, "it is not due yet"))
                .thenExecute(() -> {
                    infected[0] = (Mob) BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.fromNamespaceAndPath("apoc_mobs", "runner")).create(level);
                    infected[0].moveTo(ship.exactly(new double[] {4.5, 1, -40.5}));
                    infected[0].setPersistenceRequired();
                    level.addFreshEntity(infected[0]);
                    far[0] = infected[0].position().distanceTo(Vec3.atCenterOf(source));
                    for (ServerPlayer p : who) ReactorGameTests.vulnerable(p);
                    // Boxes nobody has opened hold nothing yet: raid fills them for whoever does.
                    for (int[] box : new int[][] {{86, 4, 6}, {103, 4, 1}, {107, 4, 6}}) {
                        ReactorGameTests.put(ship, who[0], box[0] - 1, 4, box[2]);
                        BlockPos at = ship.at(box[0], box[1], box[2]);
                        who[0].gameMode.useItemOn(who[0], level, ItemStack.EMPTY, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false));
                        h.assertTrue(who[0].containerMenu != who[0].inventoryMenu, "the box at " + at.toShortString() + " does not open: " + level.getBlockState(at));
                        who[0].doCloseContainer();
                    }
                    ReactorGameTests.vulnerable(who[0]);
                })
                .thenExecuteAfter(5, ticks::start)
                .thenWaitUntil(() -> h.assertTrue(ReactorGameTests.course(ship).gone(), "it does not blow up"))
                .thenExecuteAfter(6, () -> {
                    h.assertTrue(!who[0].isAlive() || MedicalApi.get().isDowned(who[0]), "one beside the pit lives: " + who[0].getHealth());
                    h.assertFalse(who[0].isAlive(), "one beside the pit is down, not dead");
                    LOG.info("One on deck in the open: health {}, down {}, wounds {}", who[1].getHealth(), MedicalApi.get().isDowned(who[1]), MedicalApi.get().treatment(who[1]).or(() -> MedicalApi.get().bringingRound(who[1])));
                    h.assertTrue(!who[1].isAlive() || MedicalApi.get().isDowned(who[1]) || MedicalApi.get().treatment(who[1]).isPresent(), "one on deck has no wound");
                    h.assertTrue(who[2].isAlive() && MedicalApi.get().treatment(who[2]).isEmpty(), "one in the turbine hall is wounded");
                })
                .thenWaitUntil(() -> h.assertTrue(left.entrySet().stream().filter(c -> c.getKey().distSqr(source) < 14 * 14).allMatch(c -> ReactorGameTests.as(level, c.getKey(), c.getValue())), "what is left does not stand there yet"))
                .thenExecute(() -> {
                    List<ItemEntity> out = level.getEntitiesOfClass(ItemEntity.class, new AABB(source).inflate(24));
                    LOG.info("Out of the hall's boxes came {} stacks", out.size());
                    h.assertTrue(!out.isEmpty(), "nothing came out of the hall's boxes");
                    out.forEach(ItemEntity::discard);
                })
                .thenExecuteAfter(200, () -> {
                    LOG.info("With the others: {}", ticks);
                    List<String> wrong = left.entrySet().stream().filter(c -> !ReactorGameTests.as(level, c.getKey(), c.getValue())).map(c -> c.getValue() + " is " + level.getBlockState(c.getKey())).toList();
                    h.assertTrue(wrong.isEmpty(), wrong.size() + " blocks are not as drawn: " + wrong.stream().limit(5).toList());
                    double now = infected[0].position().distanceTo(Vec3.atCenterOf(source));
                    // There is no ice there without apoc-land: it swims.
                    h.assertTrue(now < far[0] - 2, "the infected does not come: it was " + far[0] + " off and is " + now);
                    LOG.info("What the ship's chunks keep of what has changed: {}", worn(ship, level));
                    for (ServerPlayer p : who) server.getPlayerList().remove(p);
                    who[0] = who[1] = who[2] = null;
                    // Somebody has to be on, or the clock stands still.
                    who[0] = h.makeMockServerPlayerInLevel();
                    for (int i = 0; i < 3; i++) command(server, "apoc_raid surge next");
                    h.assertTrue(RegionQuery.get().epochAt(level, source) == epoch[0] + 1, "the surge's end is no new epoch");
                })
                .thenWaitUntil(() -> {
                    List<String> wrong = built.entrySet().stream().filter(c -> !ReactorGameTests.as(level, c.getKey(), c.getValue())).map(c -> c.getValue() + " is " + level.getBlockState(c.getKey()) + " at " + c.getKey().toShortString()).toList();
                    h.assertTrue(wrong.isEmpty(), "after the refresh " + wrong.size() + " of " + built.size() + " blocks are not as built: " + wrong.stream().limit(6).toList());
                })
                .thenExecuteAfter(25, () -> {
                    LOG.info("Put back: {}", ticks);
                    h.assertTrue(ReactorGameTests.course(ship).equals(Course.QUIET) && ReactorGameTests.dose(ship, new int[] {4, 11, 0}) == 0, "after the refresh it is " + ReactorGameTests.course(ship));
                    h.assertTrue(most.get("the store") == ReactorGameTests.most(ship, new int[] {103, 4, -5}) && most.get("the house") == ReactorGameTests.most(ship, new int[] {60, 13, 0}), "what is found there goes by another dose");
                    h.assertTrue(Reactors.set(level, ReactorGameTests.core(ship), Course.OMEN), "it cannot blow up again");
                }));
    }

    /**
     * Whoever comes near her on the ice finds the six under her: one at each place on the bed, on its feet, asleep, its face to the light; and no more of them.
     */
    @GameTest(templateNamespace = NAMESPACE, template = "gametest/empty", batch = "reactor_six", timeoutTicks = 3000)
    public static void sixStandRoundTheLight(GameTestHelper h) {
        Ship ship = IcebreakerGameTests.ship(h);
        ship.load(true);
        ServerLevel level = ship.level();
        ServerPlayer[] who = new ServerPlayer[1];
        BlockPos middle = ship.at(102, -11, 0);
        AABB under = new AABB(middle).inflate(12, 40, 12);
        EntityType<?> sunken = BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.fromNamespaceAndPath("apoc_mobs", "sunken"));
        ReactorGameTests.guarded(h, () -> {
            level.getEntities(sunken, under, e -> true).forEach(Entity::discard);
            if (who[0] != null) level.getServer().getPlayerList().remove(who[0]);
            // A GameTest server's world has no monsters come.
            level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, level.getServer());
            ship.load(false);
        }, seq -> seq
                .thenWaitUntil(() -> h.assertTrue(ship.ticks(), "her chunks do not tick yet"))
                .thenExecute(() -> level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(true, level.getServer()))
                .thenExecute(() -> who[0] = ReactorGameTests.somebody(h, ship, 60, 13, 0))
                .thenWaitUntil(() -> h.assertTrue(level.getEntities(sunken, under, e -> true).size() == 6, "there are " + level.getEntities(sunken, under, e -> true).size() + " of the six"))
                .thenExecuteAfter(40, () -> {
                    List<? extends Entity> all = level.getEntities(sunken, under, e -> true);
                    h.assertTrue(all.size() == 6, "there are " + all.size());
                    for (int[] one : IcebreakerGameTests.SIX) {
                        BlockPos at = IcebreakerGameTests.bed(ship, one[0], one[1]);
                        h.assertTrue(level.getBlockState(at).getFluidState().isSource(), "its marker is no water: " + level.getBlockState(at));
                        Entity there = all.stream().filter(e -> e.position().distanceTo(Vec3.atBottomCenterOf(at)) < 0.1).findFirst().orElse(null);
                        h.assertTrue(there != null, "nobody stands at " + one[0] + ", " + one[1] + ", " + at.toShortString() + "; they are at " + all.stream().map(e -> e.blockPosition().toShortString()).toList());
                        CompoundTag tag = there.saveWithoutId(new CompoundTag());
                        h.assertTrue(tag.getByte("Dormant") == 3, "it is awake, or lies: " + tag.getByte("Dormant"));
                        int light = level.getBrightness(LightLayer.BLOCK, at.above());
                        Vec3 to = Vec3.atCenterOf(middle).subtract(there.position()).multiply(1, 0, 1).normalize();
                        double off = Math.toDegrees(Math.acos(Math.min(1, to.dot(Vec3.directionFromRotation(0, there.getYRot())))));
                        LOG.info("One of the six at {}, {}: {} under the ice, light {}, {} degrees off the light", one[0], one[1], ship.at(0, 0, 0).getY() - at.getY(), light, (int) off);
                        h.assertTrue(off < 60, "it looks " + off + " degrees off the light");
                    }
                }));
    }

    private static int command(MinecraftServer server, String line) {
        int[] did = new int[1];
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput().withCallback((ok, result) -> did[0] = ok ? result : 0), line);
        return did[0];
    }

    /** How much of a save the attachments of her chunks take that note what has changed. */
    static String worn(Ship ship, ServerLevel level) {
        int chunks = 0;
        long plain = 0, packed = 0, whole = 0;
        for (ChunkPos c : new ArrayList<>(ship.chunks())) {
            CompoundTag all = level.getChunk(c.x, c.z).writeAttachmentsToNBT(level.registryAccess());
            if (all == null || !all.contains("apoc_raid:wear")) continue;
            chunks++;
            CompoundTag wear = new CompoundTag();
            wear.put("wear", all.get("apoc_raid:wear"));
            plain += size(wear, false);
            packed += size(wear, true);
            whole += size(ChunkSerializer.write(level, level.getChunk(c.x, c.z)), true);
        }
        return chunks + " chunks, " + plain + " bytes, " + packed + " packed, of " + whole + " packed for these chunks in all";
    }

    private static long size(CompoundTag tag, boolean packed) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (DataOutputStream data = new DataOutputStream(packed ? new DeflaterOutputStream(out) : out)) {
            NbtIo.write(tag, data);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out.size();
    }
}
