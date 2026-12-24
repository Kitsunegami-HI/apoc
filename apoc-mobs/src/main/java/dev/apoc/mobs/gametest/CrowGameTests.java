package dev.apoc.mobs.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.lib.attach.SpawnOrigin;
import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.service.SafehouseQuery;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.MobsConfig;
import dev.apoc.mobs.bandit.Bandit;
import dev.apoc.mobs.bandit.Bandits;
import dev.apoc.mobs.crow.Crow;
import dev.apoc.mobs.crow.CrowSpawner;
import dev.apoc.mobs.crow.Crows;
import dev.apoc.mobs.crow.Perch;
import dev.apoc.mobs.crow.Perches;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.InfectedTypes;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.IntConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.storage.ServerLevelData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;

/**
 * The crows (design doc, mobs: crows). Without the other modules here a pane stands in for a blade sign, a fence for a pole,
 * and {@link CrowStandIns} for the towns. Each in a batch of its own: they look at every player about and hear every shot.
 */
@GameTestHolder(ApocMobs.MODID)
@PrefixGameTestTemplate(false)
public final class CrowGameTests {
    private static final Logger LOG = LogUtils.getLogger();
    private static final long NOON = 6000, MIDNIGHT = 18000;

    private CrowGameTests() {}

    // ---- where it sits ----------------------------------------------------------------------------------------------------------

    /** On a thin sign, on a pole and at the edge of a roof its feet are on the very top of what is there; and stay there. */
    @GameTest(template = MobsGameTests.ARENA, skyAccess = true, batch = "crow-sits", timeoutTicks = 200)
    public static void itSitsOnASignAPoleAndARoofWithItsFeetOnThem(GameTestHelper h) {
        ServerLevel level = noon(h);
        BlockPos sign = new BlockPos(3, 3, 3), pole = new BlockPos(8, 5, 3);
        // A sign out from a wall: thin from west to east, long from north to south.
        for (int y = 1; y <= 3; y++) {
            level.setBlock(h.absolutePos(sign.atY(y)), Blocks.GLASS_PANE.defaultBlockState().setValue(IronBarsBlock.NORTH, true).setValue(IronBarsBlock.SOUTH, true),
                    Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
        post(h, pole);
        for (int x = 5; x <= 11; x++) for (int z = 9; z <= 15; z++) h.setBlock(new BlockPos(x, 3, z), Blocks.STONE);
        Perch onSign = perch(h, sign), onPole = perch(h, pole), onRoof = perch(h, new BlockPos(5, 3, 12));
        h.assertTrue(perches(h, new BlockPos(8, 3, 12)).isEmpty(), "it would sit in the middle of a roof");
        h.assertTrue(onSign.along() == Direction.Axis.Z && onPole.along() == null, "the sign runs along " + onSign.along() + ", the pole along " + onPole.along());
        // A fence stops one half a block over its top; its top is where it ends.
        h.assertTrue(Math.abs(onPole.foot().y - h.absolutePos(pole).getY() - 1) < 1e-6, "on the pole its feet are at " + onPole.foot().y);
        double over = onRoof.foot().x - h.absolutePos(new BlockPos(5, 3, 12)).getX();
        h.assertTrue(over > 0.1 && over < 0.3, "at the edge of the roof it stands " + over + " blocks in");
        List<Crow> crows = new ArrayList<>();
        for (Perch on : List.of(onSign, onPole, onRoof)) {
            h.assertTrue(on.foot().y == top(level, on), "its feet are at " + on.foot().y + ", the top of what is there at " + top(level, on));
            crows.add(crow(h, on));
        }
        // Somebody whom all three see, or they might come down to the ground, or go to look for him.
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(1.5, 0, 8.5));
        h.runAfterDelay(100, () -> {
            for (int i = 0; i < 3; i++) {
                Crow c = crows.get(i);
                h.assertTrue(c.way() == Crow.Way.PERCHED && c.perch() != null, "number " + i + " does not sit any more: " + c.way());
                h.assertTrue(c.watched() == p, "number " + i + " does not see him");
                h.assertTrue(c.position().equals(c.perch().foot()) && c.getY() == top(level, c.perch()), "number " + i + " sits beside its perch");
            }
            float yaw = crows.getFirst().getYRot();
            h.assertTrue(Math.abs(Math.abs(Mth.wrapDegrees(yaw)) - 90) < 1, "on the thin sign it does not sit across it but at " + yaw);
            over(h, crows, p);
        });
    }

    /** Every block it likes best has a top it can stand on; of apoc-facility's only where that is there too. */
    @GameTest(template = MobsGameTests.ARENA, skyAccess = true, batch = "crow-likes", timeoutTicks = 100)
    public static void whatItLikesBestHasATop(GameTestHelper h) {
        ServerLevel level = noon(h);
        BlockPos pos = h.absolutePos(new BlockPos(8, 1, 8));
        List<String> none = new ArrayList<>();
        int looked = 0, blocks = 0;
        for (Block block : BuiltInRegistries.BLOCK) {
            if (!block.defaultBlockState().is(Perches.LIKED)) continue;
            blocks++;
            boolean any = false;
            for (BlockState state : block.getStateDefinition().getPossibleStates()) {
                looked++;
                level.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                List<Perch> found = new ArrayList<>();
                Perches.on(level, pos, state, found::add);
                any |= !found.isEmpty();
                for (Perch p : found) {
                    // apoc-facility's are taken from what is drawn: no more than a little off the shape, but for a wire that has none.
                    boolean vanilla = BuiltInRegistries.BLOCK.getKey(block).getNamespace().equals("minecraft");
                    h.assertTrue(!vanilla || p.foot().y == top(level, p), state + ": its feet are at " + (p.foot().y - pos.getY()));
                }
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
            if (!any) none.add(block.getDescriptionId());
        }
        LOG.info("Crows: {} blocks they like, {} states of them looked at", blocks, looked);
        h.assertTrue(blocks > 20 && none.isEmpty(), "no top at all: " + none);
        over(h, List.of());
    }

    /** Come to a street with a man in it, it goes up to where it looks down on him. */
    @GameTest(template = MobsGameTests.ARENA, skyAccess = true, batch = "crow-over", timeoutTicks = 900)
    public static void itSitsOverHisHead(GameTestHelper h) {
        noon(h);
        // Low walls all about, and a row of poles.
        for (int x = 1; x < 17; x += 3) h.setBlock(new BlockPos(x, 0, 15), Blocks.COBBLESTONE_WALL);
        for (int x = 0; x < 15; x++) for (int z = 0; z < 3; z++) post(h, new BlockPos(x, 5, z));
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 12.5));
        // Of a wall lower than his head and a pole, only the pole will do.
        h.setBlock(new BlockPos(16, 0, 1), Blocks.COBBLESTONE_WALL);
        Perch low = perch(h, new BlockPos(16, 0, 1)), high = perch(h, new BlockPos(2, 5, 1));
        List<Perch> best = Crows.best(h.getLevel(), List.of(low, high), List.of(p), List.of(), h.getLevel().random, any -> 0);
        h.assertTrue(best.equals(List.of(high)), "it would sit on " + best);
        Crow crow = h.spawn(Crows.CROW.get(), new Vec3(1.5, 0, 4.5));
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(crow.way() == Crow.Way.PERCHED, "it has not gone up: " + crow.way()))
                .thenExecute(() -> {
                    h.assertTrue(crow.getY() > p.getEyeY() + 0.3, "it sits at " + crow.getY() + ", his eyes are at " + p.getEyeY());
                    h.assertTrue(crow.getY() == top(h.getLevel(), crow.perch()), "come through the air it sits at " + crow.getY() + ", not on " + top(h.getLevel(), crow.perch()));
                    over(h, List.of(crow), p);
                });
    }

    // ---- what it does ----------------------------------------------------------------------------------------------------------

    /** Two of them on two poles look at the same man, and after him when he is somewhere else. */
    @GameTest(template = MobsGameTests.ARENA, skyAccess = true, batch = "crow-watches", timeoutTicks = 400)
    public static void theyTurnToHim(GameTestHelper h) {
        noon(h);
        List<Crow> crows = List.of(on(h, new BlockPos(7, 5, 8)), on(h, new BlockPos(10, 5, 8)));
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 0.5));
        h.startSequence()
                .thenWaitUntil(() -> crows.forEach(c -> looks(h, c, p)))
                .thenExecute(() -> p.moveTo(h.absoluteVec(new Vec3(8.5, 0, 16.5))))
                .thenIdle(5)
                .thenWaitUntil(() -> crows.forEach(c -> looks(h, c, p)))
                .thenExecute(() -> {
                    crows.forEach(c -> h.assertTrue(c.getXRot() > 10, "it does not look down: " + c.getXRot()));
                    p.moveTo(h.absoluteVec(new Vec3(8.5, 0, 60.5)));
                })
                .thenWaitUntil(() -> crows.forEach(c -> h.assertTrue(!c.watching() && c.watched() == null, "it still looks at one fifty blocks off")))
                .thenExecute(() -> over(h, crows, p));
    }

    /** One come within five blocks puts it up, one who sneaks not before two and a half; those beside it go too. */
    @GameTest(template = MobsGameTests.ARENA, skyAccess = true, batch = "crow-near", timeoutTicks = 400)
    public static void itFliesFromWhoComesNear(GameTestHelper h) {
        noon(h);
        List<Crow> crows = new ArrayList<>();
        for (int i = 0; i < 6; i++) crows.add(on(h, new BlockPos(6 + i, 2, 12)));
        Crow first = crows.getFirst();
        Vec3 before = first.position();
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(6.5, 0, 5.5));
        h.startSequence()
                .thenIdle(30)
                .thenExecute(() -> {
                    h.assertTrue(crows.stream().allMatch(c -> c.way() == Crow.Way.PERCHED), "they do not stay with somebody seven blocks off");
                    p.setShiftKeyDown(true);
                    p.moveTo(h.absoluteVec(new Vec3(6.5, 0, 8.7)));
                })
                .thenIdle(30)
                .thenExecute(() -> {
                    h.assertTrue(first.position().equals(before), "it flies from one who sneaks, four blocks off");
                    p.setShiftKeyDown(false);
                })
                .thenWaitUntil(() -> h.assertTrue(first.way() == Crow.Way.FLYING, "it does not fly from one four blocks off"))
                .thenIdle(25)
                .thenExecute(() -> {
                    h.assertTrue(crows.stream().filter(c -> c.way() == Crow.Way.FLYING || c.position().distanceTo(before) > 7).count() >= 3, "only it flew, not those beside it");
                    over(h, crows, p);
                });
    }

    /** A shot has them all in the air at once, for half a minute; what is only a little noise, or a smell, does not. */
    @GameTest(template = MobsGameTests.ARENA, skyAccess = true, batch = "crow-shot", timeoutTicks = 900)
    public static void aShotHasThemAllInTheAir(GameTestHelper h) {
        ServerLevel level = noon(h);
        List<Crow> crows = new ArrayList<>();
        for (int i = 0; i < 6; i++) crows.add(on(h, new BlockPos(1 + 3 * i, 4, 3 + i % 2 * 8)));
        Vec3 off = h.absoluteVec(new Vec3(8.5, 1, -25));
        ResourceLocation shot = ResourceLocation.fromNamespaceAndPath("apoc_raid", "gunshot");
        // With nobody about they might come down to the ground, but not in the rain.
        level.setRainLevel(1);
        NoiseEvent.post(level, off, 12, ResourceLocation.fromNamespaceAndPath("apoc_raid", "break"), null);
        NoiseEvent.post(level, h.absoluteVec(new Vec3(8.5, 1, 8.5)), 32, ResourceLocation.fromNamespaceAndPath("apoc_medical", "blood"), null);
        // Heard a quarter less far than it carries.
        NoiseEvent.post(level, off, 30, shot, null);
        h.startSequence()
                .thenIdle(30)
                .thenExecute(() -> {
                    level.setRainLevel(1);
                    h.assertTrue(crows.stream().allMatch(c -> c.way() == Crow.Way.PERCHED), "they fly from next to nothing");
                    NoiseEvent.post(level, off, 64, shot, null);
                })
                .thenIdle(20)
                .thenExecute(() -> {
                    for (Crow c : crows) h.assertTrue(c.way() == Crow.Way.FLYING, "one still sits there: " + c.position());
                })
                .thenIdle(400)
                .thenExecute(() -> {
                    double ground = h.absolutePos(BlockPos.ZERO).getY();
                    for (Crow c : crows) {
                        h.assertTrue(c.isRemoved() || c.way() == Crow.Way.FLYING, "one is down again after twenty seconds");
                        h.assertTrue(c.isRemoved() || c.getY() > ground + 4, "one flies " + (c.getY() - ground) + " blocks over the ground");
                    }
                    over(h, crows);
                });
    }

    /** With somebody ten blocks off it stays up; alone it comes down to the ground, and goes up from the first who comes. */
    @GameTest(template = MobsGameTests.ARENA, skyAccess = true, batch = "crow-ground", timeoutTicks = 600)
    public static void itComesDownOnlyAlone(GameTestHelper h) {
        noon(h);
        Crow crow = on(h, new BlockPos(8, 4, 8));
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 0.5));
        h.startSequence()
                .thenIdle(5)
                .thenExecute(() -> {
                    for (int i = 0; i < 20; i++) h.assertFalse(crow.goDown(), "it comes down with somebody there");
                    p.moveTo(h.absoluteVec(new Vec3(8.5, 0, -60)));
                    boolean goes = false;
                    for (int i = 0; i < 20 && !goes; i++) goes = crow.goDown();
                    h.assertTrue(goes, "alone it does not come down");
                })
                .thenWaitUntil(() -> h.assertTrue(crow.way() == Crow.Way.GROUND, "it is not down: " + crow.way()))
                .thenIdle(60)
                .thenExecute(() -> {
                    h.assertTrue(crow.way() == Crow.Way.GROUND, "it did not stay down");
                    BlockPos under = BlockPos.containing(crow.position().add(0, -0.01, 0));
                    double top = under.getY() + h.getLevel().getBlockState(under).getCollisionShape(h.getLevel(), under).max(Direction.Axis.Y);
                    h.assertTrue(Math.abs(crow.getY() - top) < 1e-6, "it walks at " + crow.getY() + ", the ground is at " + top);
                    p.moveTo(crow.position().add(4, 0, 0));
                })
                .thenWaitUntil(() -> h.assertTrue(crow.way() == Crow.Way.FLYING, "it does not fly up from him"))
                .thenExecute(() -> over(h, List.of(crow), p));
    }

    /** At night it sleeps and looks at nobody ten blocks off; in the morning it is awake. */
    @GameTest(template = MobsGameTests.ARENA, skyAccess = true, batch = "crow-night", timeoutTicks = 300)
    public static void itSleepsAtNight(GameTestHelper h) {
        ServerLevel level = noon(h);
        Crow crow = on(h, new BlockPos(8, 8, 8));
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, -4.5));
        level.setDayTime(MIDNIGHT);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(crow.asleep() && !crow.watching(), "it is awake"))
                .thenExecute(() -> level.setDayTime(NOON))
                .thenWaitUntil(() -> h.assertTrue(!crow.asleep() && crow.watching(), "it sleeps by day"))
                .thenExecute(() -> over(h, List.of(crow), p));
    }

    /** It is nobody's prey and nobody's enemy, takes animals' room, and is gone once far from everybody. */
    @GameTest(template = MobsGameTests.ARENA, skyAccess = true, batch = "crow-nobody", timeoutTicks = 200)
    public static void nobodyCaresAboutIt(GameTestHelper h) {
        noon(h);
        Crow crow = on(h, new BlockPos(8, 4, 8));
        Infected infected = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(1.5, 0, 8.5));
        Bandit bandit = h.spawn(Bandits.BANDIT.get(), new Vec3(15.5, 0, 8.5));
        h.assertTrue(crow.getType().getCategory() == MobCategory.CREATURE && !(crow instanceof Enemy), "it is no animal");
        h.assertTrue(!crow.isPersistenceRequired() && !crow.requiresCustomPersistence() && crow.removeWhenFarAway(100 * 100) && !crow.removeWhenFarAway(60 * 60), "it does not go as others go");
        h.assertFalse(bandit.isFoe(crow), "bandits are after it");
        h.assertTrue(crow.getMaxHealth() == 4, "it has " + crow.getMaxHealth());
        h.runAfterDelay(60, () -> {
            h.assertTrue(infected.getTarget() != crow && bandit.getTarget() != crow, "somebody is after it: " + infected.getTarget() + ", " + bandit.getTarget());
            infected.discard();
            bandit.discard();
            // Another, for the first may have flown from their fight.
            Crow hit = on(h, new BlockPos(8, 4, 14));
            hit.hurt(h.getLevel().damageSources().generic(), 1);
            h.assertTrue(hit.getHealth() == 3 && hit.getTarget() == null, "it does not take a hit as others do: " + hit.getHealth());
            h.runAfterDelay(12, () -> {
                h.assertTrue(hit.way() == Crow.Way.FLYING, "hit, it does not fly");
                over(h, List.of(crow, hit));
            });
        });
    }

    // ---- where they come -----------------------------------------------------------------------------------------------------------

    /**
     * They come in a town and about a shrine, nowhere else: on perches twenty to fifty-six blocks off, marked, not persistent,
     * no more than ten, or four with the animals' room taken; not at night, in a storm, in a safehouse or on the ark.
     */
    @GameTest(template = MobsGameTests.ARENA, skyAccess = true, batch = "crow-comes", timeoutTicks = 1200)
    public static void theyComeInTownsAndAtShrinesAndNowhereElse(GameTestHelper h) {
        ServerLevel level = noon(h);
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 8.5));
        Vec3 middle = p.position();
        BlockPos his = BlockPos.containing(middle);
        RandomSource random = RandomSource.create(7);
        List<BlockPos> poles = new ArrayList<>();
        // A shrine to the south: a chunk that knows of one.
        ChunkPos shrine = new ChunkPos(his.offset(0, 0, 36));
        Structure hut = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getOrThrow(BuiltinStructures.SWAMP_HUT);
        Cow[] cows = new Cow[10];
        h.startSequence()
                .thenWaitUntil(() -> {
                    for (int dx = -5; dx <= 5; dx++) for (int dz = -5; dz <= 5; dz++) h.assertTrue(level.isPositionEntityTicking(his.offset(dx * 16, 0, dz * 16)), "the world round him is not there yet");
                })
                .thenExecute(() -> {
                    // A pole every six blocks.
                    for (int dx = -60; dx <= 60; dx += 6) for (int dz = -60; dz <= 60; dz += 6) {
                        if (dx * dx + dz * dz < 18 * 18) continue;
                        BlockPos foot = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, his.offset(dx, 0, dz));
                        for (int y = 0; y < 6; y++) {
                            level.setBlock(foot.above(y), Blocks.OAK_FENCE.defaultBlockState(), Block.UPDATE_CLIENTS);
                            poles.add(foot.above(y));
                        }
                    }
                    h.assertTrue(tries(level, p, random, 150) == 0, "they come where there is neither town nor shrine");
                    CrowStandIns.town = c -> true;
                    level.setDayTime(MIDNIGHT);
                    h.assertTrue(tries(level, p, random, 60) == 0, "they come at night");
                    level.setDayTime(NOON);
                    level.setRainLevel(1);
                    level.setThunderLevel(1);
                    h.assertTrue(tries(level, p, random, 60) == 0, "they come in a thunderstorm");
                    level.setRainLevel(0);
                    level.setThunderLevel(0);
                    CrowStandIns.safehouse = new SafehouseQuery.Safehouse(his, 90);
                    h.assertTrue(ModList.get().isLoaded("apoc_facility") || tries(level, p, random, 60) == 0, "they come into a safehouse");
                    CrowStandIns.safehouse = null;
                    CrowStandIns.aboard = true;
                    h.assertTrue(tries(level, p, random, 60) == 0, "they come aboard the ark");
                    CrowStandIns.aboard = false;
                    CrowStandIns.quiet = false;
                    for (int i = 0; i < cows.length; i++) {
                        cows[i] = EntityType.COW.create(level);
                        cows[i].setPos(middle.add(i - 5, 0, 6));
                        level.addFreshEntity(cows[i]);
                    }
                    // A few there is always room for.
                    int few = tries(level, p, random, 300);
                    h.assertTrue(few >= 1 && few <= 4, few + " come though the animals' room is taken");
                    about(level, middle).forEach(Crow::discard);
                    for (Cow cow : cows) cow.discard();
                    CrowStandIns.quiet = true;
                })
                .thenIdle(3) // vanilla counts the animals each tick
                .thenExecute(() -> {
                    int came = tries(level, p, random, 400);
                    List<Crow> here = about(level, middle);
                    h.assertTrue(came == here.size() && came >= 3, came + " came, " + here.size() + " are there");
                    h.assertTrue(here.size() <= MobsConfig.crowsTogether(), here.size() + " are too many");
                    for (Crow c : here) {
                        h.assertTrue(SpawnOrigin.get(c).equals(CrowSpawner.ORIGIN), "one is marked " + SpawnOrigin.get(c));
                        h.assertFalse(c.isPersistenceRequired(), "one is persistent");
                        double off = c.position().distanceTo(p.position());
                        h.assertTrue(c.way() == Crow.Way.FLYING || off >= 20 && off <= 56, "one came to sit " + off + " blocks off");
                        h.assertTrue(c.way() == Crow.Way.PERCHED || off >= 48, "one came to be in the air " + off + " blocks off");
                    }
                    here.forEach(Crow::discard);
                    // Not beyond the edge of the town.
                    CrowStandIns.town = c -> c.x > new ChunkPos(his).x;
                })
                .thenIdle(3)
                .thenExecute(() -> {
                    tries(level, p, random, 200);
                    List<Crow> here = about(level, middle);
                    h.assertFalse(here.isEmpty(), "none came to the half that is town");
                    for (Crow c : here) if (c.perch() != null) h.assertTrue(c.chunkPosition().x > new ChunkPos(his).x, "one came to sit out of town");
                    here.forEach(Crow::discard);
                    CrowStandIns.clear();
                    level.getChunk(shrine.x, shrine.z).addReferenceForStructure(hut, shrine.toLong());
                })
                .thenIdle(3)
                .thenExecute(() -> {
                    tries(level, p, random, 600);
                    List<Crow> here = about(level, middle);
                    h.assertTrue(!here.isEmpty() && here.size() <= 10, here.size() + " came to the shrine");
                    for (Crow c : here) if (c.perch() != null) h.assertTrue(c.chunkPosition().getChessboardDistance(shrine) <= 1, "one came to sit at " + c.position() + ", not at the shrine");
                    here.forEach(Crow::discard);
                    level.getChunk(shrine.x, shrine.z).setAllReferences(Map.of());
                    for (BlockPos pole : poles) level.setBlock(pole, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                    over(h, List.of(), p);
                });
    }

    private static void land(GameTestHelper h, boolean on) {
        ChunkPos.rangeClosed(new ChunkPos(h.absolutePos(new BlockPos(8, 0, 8))), 6).forEach(c -> {
            h.getLevel().setChunkForced(c.x, c.z, on);
            if (on) h.getLevel().getChunk(c.x, c.z);
        });
    }

    /**
     * What ten of them take of the server's time over ten minutes, sitting about a man and moving now and then, beside one infected
     * after him; only written down, for machines differ.
     */
    @GameTest(template = MobsGameTests.ARENA, skyAccess = true, batch = "crow-cost", timeoutTicks = 200)
    public static void whatTheyCost(GameTestHelper h) {
        ServerLevel level = noon(h);
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 8.5));
        p.setInvulnerable(true);
        List<Crow> crows = new ArrayList<>();
        for (int i = 0; i < 10; i++) crows.add(on(h, new BlockPos(i % 5 * 4, 5, i / 5 * 16)));
        Infected infected = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(8.5, 0, 14.5));
        infected.setTarget(p);
        Vec3 far = infected.position();
        int rounds = 12000;
        ServerLevelData clock = (ServerLevelData) level.getLevelData();
        long now = clock.getGameTime(), ten = 0, one = 0;
        // The infected goes before their turn: they fly from one that walks about under them.
        for (int warm = 0; warm < 2; warm++) one = time(rounds, i -> {
            clock.setGameTime(now + i);
            infected.tickCount++;
            // It is to keep on coming.
            if (infected.distanceToSqr(p) < 9) infected.setPos(far);
            infected.tick();
        });
        infected.discard();
        for (int warm = 0; warm < 2; warm++) ten = time(rounds, i -> {
            clock.setGameTime(now + i);
            for (Crow c : crows) {
                c.tickCount++;
                c.tick();
            }
        });
        clock.setGameTime(now);
        long look = time(300, i -> Perches.around(level, p.position(), 0, 24, 72, level.random));
        LOG.info(String.format(Locale.ROOT, "Crows cost: ten of them %.2f us a tick, one infected %.2f us, one look for perches (72 columns) %.1f us; %d of them sit", ten / 1e3 / rounds, one / 1e3 / rounds,
                look / 1e3 / 300, crows.stream().filter(c -> c.way() == Crow.Way.PERCHED).count()));
        over(h, crows, p);
    }

    private static long time(int rounds, IntConsumer what) {
        long from = System.nanoTime();
        for (int i = 0; i < rounds; i++) what.accept(i);
        return System.nanoTime() - from;
    }

    // ---- by hand ----------------------------------------------------------------------------------------------------------------

    private static ServerLevel noon(GameTestHelper h) {
        CrowStandIns.clear();
        CrowStandIns.quiet = true;
        h.getLevel().setDayTime(NOON);
        // Room to fly in, by hand: the tests' clock does not wait for land to be made.
        land(h, true);
        h.getLevel().getEntitiesOfClass(Animal.class, new AABB(h.absolutePos(BlockPos.ZERO)).inflate(150)).forEach(Animal::discard);
        about(h.getLevel(), h.absoluteVec(new Vec3(8, 0, 8))).forEach(Crow::discard);
        // The tests' own walls: they would sit on them, and see nobody through them.
        for (int x = -1; x <= 17; x++) for (int z = -1; z <= 17; z++) for (int y = 0; y < 6; y++) {
            BlockPos at = h.absolutePos(new BlockPos(x, y, z));
            if (h.getLevel().getBlockState(at).is(Blocks.BARRIER)) h.getLevel().setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        return h.getLevel();
    }

    private static List<Crow> about(ServerLevel level, Vec3 at) {
        return level.getEntitiesOfClass(Crow.class, new AABB(at, at).inflate(150));
    }

    private static int tries(ServerLevel level, ServerPlayer p, RandomSource random, int times) {
        int came = 0;
        // The test server has mobs' own coming turned off.
        GameRules.BooleanValue comes = level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING);
        comes.set(true, level.getServer());
        for (int i = 0; i < times; i++) came += CrowSpawner.attempt(level, p, random);
        comes.set(false, level.getServer());
        return came;
    }

    /** A pole whose top is {@code top}. */
    private static void post(GameTestHelper h, BlockPos top) {
        for (int y = 0; y <= top.getY(); y++) h.setBlock(top.atY(y), Blocks.OAK_FENCE);
    }

    private static Crow on(GameTestHelper h, BlockPos top) {
        post(h, top);
        return crow(h, perch(h, top));
    }

    private static Crow crow(GameTestHelper h, Perch perch) {
        Crow crow = Crows.CROW.get().create(h.getLevel());
        crow.sit(perch);
        h.getLevel().addFreshEntity(crow);
        return crow;
    }

    private static List<Perch> perches(GameTestHelper h, BlockPos at) {
        BlockPos pos = h.absolutePos(at);
        List<Perch> found = new ArrayList<>();
        Perches.column(h.getLevel(), pos.getX(), pos.getZ(), found::add);
        return found;
    }

    private static Perch perch(GameTestHelper h, BlockPos at) {
        List<Perch> found = perches(h, at);
        h.assertTrue(found.size() == 1 && found.getFirst().block().equals(h.absolutePos(at)), "there is no one perch at " + at + ": " + found);
        return found.getFirst();
    }

    /** The highest there is right under the feet of one on {@code perch}, by the shape one sees. */
    private static double top(ServerLevel level, Perch perch) {
        double x = perch.foot().x - perch.block().getX(), z = perch.foot().z - perch.block().getZ(), top = Double.NEGATIVE_INFINITY;
        for (AABB b : level.getBlockState(perch.block()).getShape(level, perch.block()).toAabbs()) {
            if (x > b.minX - 1e-6 && x < b.maxX + 1e-6 && z > b.minZ - 1e-6 && z < b.maxZ + 1e-6) top = Math.max(top, b.maxY);
        }
        return perch.block().getY() + top;
    }

    private static void looks(GameTestHelper h, Crow c, ServerPlayer p) {
        h.assertTrue(c.watched() == p && c.watching(), "it does not look at him");
        Vec3 to = p.getEyePosition().subtract(c.getEyePosition());
        float yaw = (float) (Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90;
        h.assertTrue(Math.abs(Mth.degreesDifference(c.getYHeadRot(), yaw)) < 12, "it looks " + c.getYHeadRot() + ", he is at " + yaw);
    }

    /** Takes all of it away and is done. */
    private static void over(GameTestHelper h, List<? extends LivingEntity> crows, ServerPlayer... players) {
        crows.forEach(LivingEntity::discard);
        for (ServerPlayer p : players) TestPlayers.leave(p);
        CrowStandIns.clear();
        h.getLevel().setDayTime(NOON);
        h.getLevel().setRainLevel(0);
        land(h, false);
        for (int x = 0; x < 17; x++) for (int z = 0; z < 17; z++) for (int y = 9; y >= 0; y--) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        h.succeed();
    }
}
