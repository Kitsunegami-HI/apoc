package dev.apoc.raid.gametest;

import dev.apoc.lib.event.FireEvent;
import dev.apoc.lib.event.MovingStructureEvent;
import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.lib.service.BuildingQuery;
import dev.apoc.lib.service.DoorJams;
import dev.apoc.lib.service.MovingStructures;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.loot.MedicalLoot;
import dev.apoc.raid.nest.GlandBlock;
import dev.apoc.raid.nest.Nest;
import dev.apoc.raid.nest.NestCore;
import dev.apoc.raid.nest.NestKind;
import dev.apoc.raid.nest.NestMarkerBlockEntity;
import dev.apoc.raid.nest.Nesting;
import dev.apoc.raid.nest.Nests;
import dev.apoc.raid.region.Regions;
import dev.apoc.raid.sortie.Sorties;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Nests ({@link Nests}), in a stone room of the arena's with one door: how one grows, what it does to those in it, and how
 * it ends. A nest there is a small one; waves are asked for and granted, and none comes. Each has a batch of its own.
 */
@GameTestHolder(ApocRaid.MODID)
@PrefixGameTestTemplate(false)
public final class NestGameTests {
    private static final String ARENA = "gametest/arena";
    private static final ResourceLocation SMALL = ApocRaid.id("gametest/small");
    private static final int LOW = 3, HIGH = 13;
    private static final BlockPos CORE = new BlockPos(8, 0, 9), DOOR = new BlockPos(6, 0, LOW);

    private NestGameTests() {}

    /** A room of stone with a wooden door in its north wall, and nothing of a nest left over in it. */
    private static void room(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        for (Nest n : Nests.get(level).all()) if (n.at().closerThan(h.absolutePos(CORE), 32)) Nests.get(level).remove(level, n);
        for (BlockPos p : BlockPos.betweenClosed(LOW, 0, LOW, HIGH, 4, HIGH)) {
            boolean wall = p.getX() == LOW || p.getX() == HIGH || p.getZ() == LOW || p.getZ() == HIGH || p.getY() == 4;
            h.setBlock(p, wall ? Blocks.STONE : Blocks.AIR);
        }
        BlockState door = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.SOUTH);
        level.setBlock(h.absolutePos(DOOR), door, Block.UPDATE_CLIENTS);
        level.setBlock(h.absolutePos(DOOR.above()), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), Block.UPDATE_CLIENTS);
    }

    private static Nest come(GameTestHelper h) {
        BlockPos at = h.absolutePos(CORE);
        return Nests.get(h.getLevel()).come(h.getLevel(), SMALL, at).orElseThrow();
    }

    private static NestCore core(GameTestHelper h, Nest nest) {
        return (NestCore) h.getLevel().getEntity(nest.core());
    }

    private static boolean there(GameTestHelper h, Nest nest) {
        return Nests.get(h.getLevel()).all().contains(nest);
    }

    /** How many veins there are in the room and about it. */
    private static int veins(GameTestHelper h) {
        int n = 0;
        for (BlockPos p : BlockPos.betweenClosed(h.absolutePos(new BlockPos(-4, -4, -4)), h.absolutePos(new BlockPos(20, 8, 20)))) {
            if (h.getLevel().getBlockState(p).is(Nesting.VEINS.get())) n++;
        }
        return n;
    }

    /** A vein on the floor well off the core. */
    private static BlockPos floorVein(GameTestHelper h, Nest nest) {
        for (long v : nest.all()) {
            BlockPos p = BlockPos.of(v);
            BlockState state = h.getLevel().getBlockState(p);
            if (state.getValue(MultifaceBlock.getFaceProperty(Direction.DOWN)) && !p.closerThan(nest.at(), 2.5) && inside(h, p)) return p;
        }
        throw new GameTestAssertException("no vein on the floor: of " + nest.size() + ", " + nest.all().longStream().mapToObj(v -> rel(h, BlockPos.of(v)).toShortString()).toList());
    }

    /** {@code p} in the test's coordinates (the helper's own turns them about). */
    private static BlockPos rel(GameTestHelper h, BlockPos p) {
        return p.subtract(h.absolutePos(BlockPos.ZERO));
    }

    private static boolean inside(GameTestHelper h, BlockPos p) {
        BlockPos r = rel(h, p);
        return r.getX() > LOW && r.getX() < HIGH && r.getZ() > LOW && r.getZ() < HIGH && r.getY() >= 0 && r.getY() < 4;
    }

    private static long heard(BlockPos about, ResourceLocation kind, long since) {
        return NoiseTestHooks.heard().stream().filter(n -> n.kind().equals(kind) && n.pos().closerThan(about.getCenter(), 24)).count() - since;
    }

    /** Runs {@code body} once a nest has grown in the room; takes all of it away after. */
    private static void grown(GameTestHelper h, Consumer<Nest> body) {
        room(h);
        NestTestHooks.CALLS.clear();
        NestTestHooks.IMPACTS.clear();
        NestTestHooks.grant = true;
        Nest nest = come(h);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(nest.grown(), "still growing")).thenExecute(() -> body.accept(nest));
    }

    private static void over(GameTestHelper h, Nest nest) {
        Nests.get(h.getLevel()).remove(h.getLevel(), nest);
        RaidTestPlayers.leaveAll();
        h.succeed();
    }

    /**
     * It grows over the floor and up the walls, no more of it than its kind says, and jams the door it comes to; every vein
     * is on something, none is in the doorway. With its core dead, that leaves samples, the miasma of its region falls,
     * its veins go, the nearest first, and the door is free.
     */
    @GameTest(template = ARENA, batch = "nest_life", timeoutTicks = 400)
    public static void itGrowsAndDiesWithItsCore(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        grown(h, nest -> {
            BlockPos door = h.absolutePos(DOOR);
            h.assertTrue(nest.size() > 80 && nest.size() <= 220, "it has " + nest.size() + " veins");
            h.assertTrue(nest.size() == veins(h), "it knows of " + nest.size() + " veins, there are " + veins(h));
            int[] on = new int[6];
            for (long v : nest.all()) {
                BlockPos p = BlockPos.of(v);
                BlockState state = level.getBlockState(p);
                h.assertTrue(state.is(Nesting.VEINS.get()), "no vein where it has one, at " + rel(h, p));
                boolean any = false;
                for (Direction d : Direction.values()) {
                    if (!state.getValue(MultifaceBlock.getFaceProperty(d))) continue;
                    any = true;
                    on[d.ordinal()]++;
                    h.assertTrue(level.getBlockState(p.relative(d)).isFaceSturdy(level, p.relative(d), d.getOpposite()), "one hangs on nothing, at " + rel(h, p));
                }
                h.assertTrue(any, "one is on nothing at all");
            }
            h.assertTrue(on[0] > 10 && on[1] + on[2] + on[3] + on[4] + on[5] > 10, on[0] + " of them on the floor, " + (on[1] + on[2] + on[3] + on[4] + on[5]) + " on walls and ceiling");
            h.assertTrue(level.getBlockState(door).getBlock() instanceof DoorBlock, "the door is gone");
            h.assertTrue(DoorJams.get().by(level, door.above()).equals(Optional.of(Nests.VEINS)), "the door is not jammed");
            NestCore core = core(h, nest);
            core.hurt(level.damageSources().genericKill(), Float.MAX_VALUE);
        });
        Nest nest = Nests.get(level).all().getLast();
        int[] had = {0};
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(nest.state() == Nest.State.FADING, "its core is not dead"))
                .thenExecute(() -> {
                    had[0] = nest.size();
                    List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(nest.at()).inflate(4));
                    h.assertTrue(!drops.isEmpty(), "its core left nothing");
                    drops.forEach(ItemEntity::discard);
                    h.assertTrue(NestTestHooks.IMPACTS.size() == 1 && NestTestHooks.IMPACTS.getFirst().miasma() == -7
                            && NestTestHooks.IMPACTS.getFirst().region().equals(RegionPos.of(nest.at())), "its region: " + NestTestHooks.IMPACTS);
                })
                .thenWaitUntil(() -> h.assertTrue(nest.size() < had[0] / 2, "its veins stay"))
                .thenExecute(() -> {
                    double near = Double.MAX_VALUE;
                    for (long v : nest.all()) near = Math.min(near, nest.at().distSqr(BlockPos.of(v)));
                    h.assertTrue(nest.size() > 0 && near > 4, "the nearest are not the first to go: of " + nest.size() + " one is " + Math.sqrt(near) + " off");
                })
                .thenWaitUntil(() -> h.assertTrue(DoorJams.get().by(level, h.absolutePos(DOOR)).isEmpty(), "the door is still jammed"))
                .thenExecute(() -> h.assertTrue(there(h, nest) && nest.size() > 0, "the door is let go only with the last of it"))
                .thenWaitUntil(() -> h.assertTrue(!there(h, nest), "it is not over"))
                .thenExecuteAfter(30, () -> {
                    h.assertTrue(veins(h) == 0, veins(h) + " veins stay");
                    h.assertTrue(core(h, nest) == null, "its core is still there");
                })
                .thenSucceed();
    }

    /** Someone who stands on veins is heard once a second, and what else they do half as far again; both off them, not. */
    @GameTest(template = ARENA, batch = "nest_step", timeoutTicks = 300)
    public static void veinsUnderfootAreHeard(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer[] player = {null};
        Nest[] nest = {null};
        long[] before = {0};
        ResourceLocation sneeze = ApocRaid.id("gametest_sneeze");
        grown(h, n -> {
            nest[0] = n;
            BlockPos on = floorVein(h, n);
            player[0] = RaidTestPlayers.at(h, 0, 0, 0);
            player[0].setGameMode(GameType.SURVIVAL);
            player[0].moveTo(on.getX() + 0.5, on.getY(), on.getZ() + 0.5);
            player[0].setOnGround(true);
            before[0] = heard(n.at(), Nests.STEP, 0);
            NoiseEvent.post(level, player[0].position(), 10, sneeze, player[0]);
            float loud = loudest(sneeze, player[0]);
            h.assertTrue(Math.abs(loud - 15) < 0.01, "10 loud on veins, it is heard as " + loud);
        });
        h.startSequence().thenWaitUntil(() -> h.assertTrue(player[0] != null, "not grown")).thenExecuteAfter(41, () -> {
            long steps = heard(nest[0].at(), Nests.STEP, before[0]);
            h.assertTrue(steps == 2 || steps == 3, "in two seconds it was heard " + steps + " times");
            h.assertTrue(NoiseTestHooks.heard().stream().filter(e -> e.kind().equals(Nests.STEP) && e.source() == player[0]).allMatch(e -> e.loudness() == 10), "it is made louder by itself");
            h.assertTrue(nest[0].alert() >= 8, "it is roused by " + nest[0].alert());
            player[0].moveTo(nest[0].at().getX() + 0.5, nest[0].at().getY() + 2.2, nest[0].at().getZ() + 0.5);
            before[0] = heard(nest[0].at(), Nests.STEP, 0);
        }).thenExecuteAfter(41, () -> {
            h.assertTrue(heard(nest[0].at(), Nests.STEP, before[0]) == 0, "off the veins, it is heard still");
            over(h, nest[0]);
        });
    }

    private static float loudest(ResourceLocation kind, ServerPlayer by) {
        float loud = 0;
        for (NoiseEvent e : NoiseTestHooks.heard()) if (e.kind().equals(kind) && e.source() == by) loud = Math.max(loud, e.loudness());
        return loud;
    }

    /**
     * Veins torn are heard far off, and with nobody seeing its core a wave of its kind's size comes for who tore them; torn
     * again within the cooldown, or with the core in someone's sight, none does. Someone in creative tears them unheard,
     * and so does the building they grow in as it is put back.
     */
    @GameTest(template = ARENA, batch = "nest_tear", timeoutTicks = 300)
    public static void tornVeinsCallAWave(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer[] player = {null};
        Nest[] nest = {null};
        long[] before = {0};
        grown(h, n -> {
            nest[0] = n;
            player[0] = RaidTestPlayers.at(h, 5.5, 0, 5.5);
            player[0].setGameMode(GameType.SURVIVAL);
            look(player[0], 180); // north, away from it
            before[0] = heard(n.at(), Nests.TEAR, 0);
            BlockPos vein = floorVein(h, n);
            h.assertTrue(player[0].gameMode.destroyBlock(vein), "it was not broken");
            h.assertTrue(!n.has(vein) && level.getBlockState(vein).isAir(), "it still has it");
        });
        h.startSequence().thenWaitUntil(() -> h.assertTrue(player[0] != null, "not grown")).thenExecuteAfter(3, () -> {
            h.assertTrue(heard(nest[0].at(), Nests.TEAR, before[0]) == 1, "it was heard " + heard(nest[0].at(), Nests.TEAR, before[0]) + " times");
            var calls = NestTestHooks.calls(nest[0].at(), 4);
            h.assertTrue(calls.size() == 1 && calls.getFirst().size() == 3 && calls.getFirst().target() == player[0], "calls: " + calls.size());
            player[0].gameMode.destroyBlock(floorVein(h, nest[0]));
        }).thenExecuteAfter(3, () -> {
            h.assertTrue(heard(nest[0].at(), Nests.TEAR, before[0]) == 2, "torn again, it was not heard");
            h.assertTrue(NestTestHooks.calls(nest[0].at(), 4).size() == 1, "torn again at once, another wave came");
            RaidConfig.NESTS_WAVE_COOLDOWN.set(1);
        }).thenExecuteAfter(25, () -> {
            faceTo(player[0], nest[0].at().getCenter());
            player[0].gameMode.destroyBlock(floorVein(h, nest[0]));
        }).thenExecuteAfter(3, () -> {
            h.assertTrue(NestTestHooks.calls(nest[0].at(), 4).size() == 1, "with its core in sight, a wave came");
            look(player[0], 180);
            player[0].setGameMode(GameType.CREATIVE);
            player[0].gameMode.destroyBlock(floorVein(h, nest[0]));
        }).thenExecuteAfter(3, () -> {
            h.assertTrue(heard(nest[0].at(), Nests.TEAR, before[0]) == 3 && NestTestHooks.calls(nest[0].at(), 4).size() == 1, "someone in creative was heard");
            BlockPos vein = floorVein(h, nest[0]);
            BuildingQuery.lasting(() -> level.removeBlock(vein, false));
            h.assertFalse(nest[0].has(vein), "with a building put back over it, it still has it");
        }).thenExecuteAfter(3, () -> {
            h.assertTrue(heard(nest[0].at(), Nests.TEAR, before[0]) == 3 && NestTestHooks.calls(nest[0].at(), 4).size() == 1, "a building put back was heard");
            player[0].setGameMode(GameType.SURVIVAL);
            player[0].gameMode.destroyBlock(floorVein(h, nest[0]));
        }).thenExecuteAfter(3, () -> {
            RaidConfig.NESTS_WAVE_COOLDOWN.set(RaidConfig.NESTS_WAVE_COOLDOWN.getDefault());
            h.assertTrue(NestTestHooks.calls(nest[0].at(), 4).size() == 2, "after the cooldown, no wave came");
            over(h, nest[0]);
        });
    }

    private static void look(ServerPlayer player, float yaw) {
        player.setYRot(yaw);
        player.setYHeadRot(yaw);
        player.setXRot(0);
    }

    private static void faceTo(ServerPlayer player, Vec3 at) {
        player.lookAt(EntityAnchorArgument.Anchor.EYES, at);
        player.setYHeadRot(player.getYRot());
    }

    /** A blow frees a jammed door and tears what is about it, heard as torn veins are; its nest does not jam it again. */
    @GameTest(template = ARENA, batch = "nest_door", timeoutTicks = 300)
    public static void aBlowFreesADoor(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer[] player = {null};
        Nest[] nest = {null};
        long[] before = {0};
        BlockPos door = h.absolutePos(DOOR);
        grown(h, n -> {
            nest[0] = n;
            player[0] = RaidTestPlayers.at(h, 6.5, 0, 5.5);
            player[0].setGameMode(GameType.SURVIVAL);
            look(player[0], 180);
            before[0] = heard(n.at(), Nests.TEAR, 0);
            h.assertTrue(n.doors().contains(door.asLong()), "it does not know the door");
            CommonHooks.onLeftClickBlock(player[0], door.above(), Direction.SOUTH, ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK);
            h.assertTrue(DoorJams.get().by(level, door).isEmpty() && n.doors().isEmpty(), "the door is still jammed");
            for (BlockPos p : BlockPos.betweenClosed(door.offset(-1, 0, -1), door.offset(1, 2, 1))) h.assertTrue(!level.getBlockState(p).is(Nesting.VEINS.get()), "veins stay about it");
        });
        h.startSequence().thenWaitUntil(() -> h.assertTrue(player[0] != null, "not grown")).thenExecuteAfter(40, () -> {
            h.assertTrue(heard(nest[0].at(), Nests.TEAR, before[0]) == 1, "it was heard " + heard(nest[0].at(), Nests.TEAR, before[0]) + " times");
            h.assertTrue(NestTestHooks.calls(nest[0].at(), 4).size() == 1, "no wave came");
            h.assertTrue(DoorJams.get().by(level, door).isEmpty(), "it is jammed again");
            over(h, nest[0]);
        });
    }

    /** Fire on its veins burns them off, a part at a time, and nothing is heard and nothing comes. */
    @GameTest(template = ARENA, batch = "nest_fire", timeoutTicks = 300)
    public static void fireBurnsItsVeinsUnheard(GameTestHelper h) {
        Nest[] nest = {null};
        long[] before = {0};
        grown(h, n -> {
            nest[0] = n;
            before[0] = heard(n.at(), Nests.TEAR, 0);
            int in = inFire(n).size();
            h.assertTrue(in > 0, "it has no veins about its core");
            FireEvent.post(h.getLevel(), Vec3.atBottomCenterOf(n.at()), 3, 2, null);
            // Each of them burns off by itself, about one in three: of a few, one burst may take none, or all.
            h.assertTrue(in < 8 || !inFire(n).isEmpty(), "one burst took all " + in + " veins in the fire");
            for (int i = 0; i < 40; i++) FireEvent.post(h.getLevel(), Vec3.atBottomCenterOf(n.at()), 3, 2, null);
            h.assertTrue(inFire(n).isEmpty(), "some in the fire are left: " + inFire(n).stream().map(p -> rel(h, p)).toList());
            h.assertTrue(veins(h) == n.size(), "it knows of " + n.size() + ", there are " + veins(h));
        });
        h.startSequence().thenWaitUntil(() -> h.assertTrue(nest[0] != null, "not grown")).thenExecuteAfter(3, () -> {
            h.assertTrue(heard(nest[0].at(), Nests.TEAR, before[0]) == 0 && NestTestHooks.calls(nest[0].at(), 4).isEmpty(), "it was heard");
            over(h, nest[0]);
        });
    }

    /** Its veins in a fire of 3 blocks about its foot. */
    private static List<BlockPos> inFire(Nest nest) {
        Vec3 foot = Vec3.atBottomCenterOf(nest.at());
        List<BlockPos> in = new ArrayList<>();
        for (long v : nest.all()) {
            Vec3 off = BlockPos.of(v).getCenter().subtract(foot);
            if (off.horizontalDistance() <= 3 && off.y <= 3 && off.y >= -1) in.add(BlockPos.of(v));
        }
        return in;
    }

    /**
     * Its core hurt down past two thirds and one third of its health calls a wave each time, whatever the time since the
     * last and whoever looks; hurt otherwise, only unseen and after the cooldown. A needle draws one living sample from it.
     */
    @GameTest(template = ARENA, batch = "nest_core", timeoutTicks = 300)
    public static void itsCoreCallsAsItIsHurt(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        grown(h, n -> {
            NestCore core = core(h, n);
            ServerPlayer player = RaidTestPlayers.at(h, 8.5, 0, 5.5);
            player.setGameMode(GameType.SURVIVAL);
            faceTo(player, core.getEyePosition());
            h.assertTrue(core.getMaxHealth() == 30 && core.getHealth() == 30, "it has " + core.getHealth() + " of " + core.getMaxHealth());
            Vec3 at = core.position();
            hit(core, player, 5);
            h.assertTrue(NestTestHooks.calls(n.at(), 4).isEmpty(), "hurt a little and seen, it called");
            hit(core, player, 6);
            h.assertTrue(NestTestHooks.calls(n.at(), 4).size() == 1, "past two thirds it did not call");
            hit(core, player, 5);
            h.assertTrue(NestTestHooks.calls(n.at(), 4).size() == 1, "it called again between");
            hit(core, player, 5);
            h.assertTrue(NestTestHooks.calls(n.at(), 4).size() == 2, "past a third it did not call");
            core.hurt(level.damageSources().inWall(), 5);
            core.knockback(2, 1, 0);
            core.push(1, 1, 1);
            h.assertTrue(core.getHealth() == 9 && core.position().equals(at) && core.getDeltaMovement().horizontalDistance() < 1e-6, "it was moved, or crushed: " + core.getHealth());

            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(MedicalLoot.SAMPLING_NEEDLE.get(), 3));
            for (int i = 0; i < 2; i++) player.interactOn(core, InteractionHand.MAIN_HAND);
            h.assertTrue(player.getMainHandItem().getCount() == 2, player.getMainHandItem().getCount() + " needles are left of 3");
            h.assertTrue(player.getInventory().countItem(MedicalLoot.LIVING_SAMPLE.get()) == 1, "it gave " + player.getInventory().countItem(MedicalLoot.LIVING_SAMPLE.get()) + " samples");
            h.assertTrue(n.sampled() && NestTestHooks.calls(n.at(), 4).size() == 3, "the needle did not call");
            over(h, n);
        });
    }

    private static void hit(NestCore core, ServerPlayer by, float amount) {
        core.invulnerableTime = 0;
        core.hurt(core.damageSources().playerAttack(by), amount);
    }

    /**
     * A marker brings its nest once in an epoch, as someone on a sortie comes near: not for others, not while someone sees
     * the place, and not while another side holds the building, that epoch or later in it.
     */
    @GameTest(template = ARENA, batch = "nest_marker")
    public static void aMarkerBringsOneOnceAnEpoch(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        room(h);
        Nests nests = Nests.get(level);
        GameRules.BooleanValue spawning = level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING);
        boolean was = spawning.get();
        ServerPlayer player = RaidTestPlayers.at(h, 8.5, 0, 5.5);
        try {
            spawning.set(true, level.getServer());
            NestMarkerBlockEntity marker = marker(h, "b");
            Sorties.start(player, player.blockPosition());
            look(player, 180);
            nests.look(level, marker);
            h.assertTrue(at(h).isEmpty(), "with someone 4 blocks off, one came");
            player.moveTo(player.getX(), player.getY(), player.getZ() - 40, 180, 0);
            look(player, 180);
            nests.look(level, marker);
            h.assertTrue(at(h).isEmpty(), "while another side holds the building, one came");
            marker = marker(h, "a");
            nests.look(level, marker);
            h.assertTrue(at(h).size() == 1, at(h).size() + " came");
            nests.look(level, marker);
            h.assertTrue(at(h).size() == 1, "looked at again, " + at(h).size() + " are there");
            nests.remove(level, at(h).getFirst());
            nests.look(level, marker);
            h.assertTrue(at(h).isEmpty(), "with that gone, another came in the same epoch");
            CompoundTag saved = marker.saveCustomOnly(level.registryAccess());
            marker.loadCustomOnly(saved, level.registryAccess());
            nests.look(level, marker);
            h.assertTrue(at(h).isEmpty() && marker.kind().equals(SMALL) && marker.when().size() == 1, "loaded again, it has forgotten: " + saved);
        } finally {
            spawning.set(was, level.getServer());
        }
        h.runAfterDelay(5, () -> { // what was left of the last has gone
            try {
                spawning.set(true, level.getServer());
                nests.look(level, h.getBlockEntity(CORE));
                h.assertTrue(at(h).isEmpty(), "with the place clear, another came in the same epoch");
                Regions.refresh(level, RegionPos.of(h.absolutePos(CORE)));
                nests.look(level, h.getBlockEntity(CORE));
                h.assertTrue(at(h).size() == 1, "in the next epoch none came");
                nests.remove(level, at(h).getFirst());
            } finally {
                spawning.set(was, level.getServer());
                h.setBlock(CORE, Blocks.AIR);
                RaidTestPlayers.leave(player);
            }
            h.succeed();
        });
    }

    private static List<Nest> at(GameTestHelper h) {
        return Nests.get(h.getLevel()).all().stream().filter(n -> n.state() == Nest.State.ALIVE && n.at().equals(h.absolutePos(CORE))).toList();
    }

    private static NestMarkerBlockEntity marker(GameTestHelper h, String side) {
        h.setBlock(CORE, Blocks.AIR);
        h.setBlock(CORE, Nesting.MARKER.get());
        NestMarkerBlockEntity marker = h.getBlockEntity(CORE);
        CompoundTag data = new CompoundTag(), when = new CompoundTag();
        when.putString("apoc_raid:gametest/held", side);
        data.putString("nest", SMALL.toString());
        data.put("when", when);
        marker.loadCustomOnly(data, h.getLevel().registryAccess());
        return marker;
    }

    /**
     * Its time over, it goes without a trace and without drops: as its region is made new, once nobody is near; as the
     * structure it is in is taken away. Its core gone some other way, its veins fall away, and it leaves nothing.
     */
    @GameTest(template = ARENA, batch = "nest_ends", timeoutTicks = 600)
    public static void itsTimeEnds(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Nest[] nest = {null};
        ServerPlayer[] player = {null};
        grown(h, n -> {
            nest[0] = n;
            player[0] = RaidTestPlayers.at(h, 8.5, 0, -20);
            Regions.refresh(level, RegionPos.of(n.at()));
        });
        h.startSequence().thenWaitUntil(() -> h.assertTrue(nest[0] != null, "not grown")).thenExecuteAfter(45, () -> {
            h.assertTrue(nest[0].state() == Nest.State.ALIVE, "with someone near, it went");
            RaidTestPlayers.leave(player[0]);
        }).thenWaitUntil(() -> clean(h, nest[0], "its region made new")).thenExecute(() -> {
            nest[0] = come(h);
        }).thenWaitUntil(() -> h.assertTrue(nest[0].grown(), "not grown")).thenExecute(() -> {
            BoundingBox elsewhere = BoundingBox.fromCorners(h.absolutePos(new BlockPos(0, 0, 0)), h.absolutePos(new BlockPos(2, 3, 2)));
            NeoForge.EVENT_BUS.post(new MovingStructureEvent.Leaving(level, new MovingStructures.Standing(SMALL, elsewhere, "a")));
            h.assertTrue(nest[0].state() == Nest.State.ALIVE, "another structure left, and it went");
            BoundingBox box = BoundingBox.fromCorners(h.absolutePos(new BlockPos(3, 0, 3)), h.absolutePos(new BlockPos(13, 4, 13)));
            NeoForge.EVENT_BUS.post(new MovingStructureEvent.Leaving(level, new MovingStructures.Standing(SMALL, box, "a")));
        }).thenWaitUntil(() -> clean(h, nest[0], "its structure gone")).thenExecute(() -> {
            nest[0] = come(h);
        }).thenWaitUntil(() -> h.assertTrue(nest[0].grown(), "not grown")).thenExecute(() -> core(h, nest[0]).discard())
                .thenWaitUntil(() -> clean(h, nest[0], "its core gone")).thenExecute(RaidTestPlayers::leaveAll).thenSucceed();
    }

    private static void clean(GameTestHelper h, Nest nest, String why) {
        h.assertTrue(!there(h, nest), why + ", it is still there: " + nest.state() + ", " + nest.size() + " veins, " + nest.doors().size() + " doors");
        h.assertTrue(veins(h) == 0, why + ", " + veins(h) + " veins stay");
        h.assertTrue(core(h, nest) == null, why + ", its core stays");
        h.assertTrue(DoorJams.get().by(h.getLevel(), h.absolutePos(DOOR)).isEmpty(), why + ", the door is jammed");
        h.assertTrue(h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(nest.at()).inflate(6), EntitySelector.ENTITY_STILL_ALIVE).isEmpty(), why + ", it left something");
    }

    /**
     * Whoever takes away what veins are on, by hand or with an explosion, or builds where they are, has torn them; in
     * creative, or the infected breaking through, nobody has. With nobody behind it, it is heard as nobody's.
     */
    @GameTest(template = ARENA, batch = "nest_torn_by", timeoutTicks = 300)
    public static void whoeverTakesTheirWallTearsThem(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer[] player = {null};
        Nest[] nest = {null};
        grown(h, n -> {
            nest[0] = n;
            player[0] = RaidTestPlayers.at(h, 5.5, 0, 5.5);
            player[0].setGameMode(GameType.SURVIVAL);
        });
        h.startSequence().thenWaitUntil(() -> h.assertTrue(player[0] != null, "not grown")).thenExecute(() -> {
            BlockPos wall = single(h, nest[0]);
            h.assertTrue(player[0].gameMode.destroyBlock(wall.relative(face(level, wall))) && !nest[0].has(wall), "the wall gone, the vein stays");
            NoiseTestHooks.forget();
        }).thenExecuteAfter(2, () -> {
            torn(h, nest[0], "by hand", player[0], 1);
            BlockPos wall = single(h, nest[0]);
            player[0].setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Blocks.DIRT));
            BlockPos on = wall.relative(face(level, wall));
            player[0].gameMode.useItemOn(player[0], level, player[0].getMainHandItem(), InteractionHand.MAIN_HAND, new BlockHitResult(wall.getCenter(), face(level, wall).getOpposite(), on, false));
            h.assertTrue(level.getBlockState(wall).is(Blocks.DIRT) && !nest[0].has(wall), "it was not built over: " + level.getBlockState(wall));
            NoiseTestHooks.forget();
        }).thenExecuteAfter(2, () -> {
            torn(h, nest[0], "built over", player[0], 1);
            level.setBlockAndUpdate(single(h, nest[0]), Blocks.AIR.defaultBlockState());
            NoiseTestHooks.forget();
        }).thenExecuteAfter(2, () -> {
            torn(h, nest[0], "by nobody", null, 1);
            Husk zombie = h.spawn(EntityType.HUSK, new BlockPos(5, 0, 5));
            BlockPos wall = single(h, nest[0]), on = wall.relative(face(level, wall));
            EventHooks.onEntityDestroyBlock(zombie, on, level.getBlockState(on));
            level.destroyBlock(on, false, zombie);
            h.assertTrue(!nest[0].has(wall), "its wall broken by a zombie, the vein stays");
            zombie.discard();
            NoiseTestHooks.forget();
        }).thenExecuteAfter(2, () -> {
            torn(h, nest[0], "by the infected", null, 0);
            player[0].setGameMode(GameType.CREATIVE);
            BlockPos wall = single(h, nest[0]);
            player[0].gameMode.destroyBlock(wall.relative(face(level, wall)));
            NoiseTestHooks.forget();
        }).thenExecuteAfter(2, () -> {
            torn(h, nest[0], "in creative", null, 0);
            player[0].setGameMode(GameType.SURVIVAL);
            Vec3 at = single(h, nest[0]).getCenter(); // the last: little of the room is left
            level.explode(player[0], at.x, at.y, at.z, 2, Level.ExplosionInteraction.BLOCK);
            NoiseTestHooks.forget();
        }).thenExecuteAfter(2, () -> {
            torn(h, nest[0], "blown up", player[0], 1);
            over(h, nest[0]);
        });
    }

    private static void torn(GameTestHelper h, Nest nest, String how, @Nullable Entity by, int times) {
        List<NoiseEvent> heard = NoiseTestHooks.heard().stream().filter(e -> e.kind().equals(Nests.TEAR) && e.pos().closerThan(nest.at().getCenter(), 24)).toList();
        h.assertTrue(heard.size() == times && heard.stream().allMatch(e -> e.source() == by), "torn " + how + ", it was heard of " + heard.stream().map(NoiseEvent::source).toList());
    }

    /** A vein on one side of its block alone, well off the core. */
    private static BlockPos single(GameTestHelper h, Nest nest) {
        for (long v : nest.all()) {
            BlockPos p = BlockPos.of(v);
            if (inside(h, p) && !p.closerThan(nest.at(), 2.5) && MultifaceBlock.availableFaces(h.getLevel().getBlockState(p)).size() == 1) return p;
        }
        throw new GameTestAssertException("no vein on one side alone, of " + nest.size() + ", " + nest.state());
    }

    private static Direction face(ServerLevel level, BlockPos vein) {
        return MultifaceBlock.availableFaces(level.getBlockState(vein)).iterator().next();
    }

    /** The skin over a way through a nest torn, that is heard and answered as for its veins; not one that is no nest's, or torn in creative. */
    @GameTest(template = ARENA, batch = "nest_skin", timeoutTicks = 300)
    public static void aSkinTornIsHeard(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer[] player = {null};
        Nest[] nest = {null};
        BlockPos skin = h.absolutePos(new BlockPos(10, 1, 6)), far = h.absolutePos(CORE).above(12);
        grown(h, n -> {
            nest[0] = n;
            player[0] = RaidTestPlayers.at(h, 5.5, 0, 5.5);
            player[0].setGameMode(GameType.SURVIVAL);
            look(player[0], 180);
            for (BlockPos p : List.of(skin, far)) level.setBlockAndUpdate(p, Nesting.MEMBRANE.get().defaultBlockState());
        });
        h.startSequence().thenWaitUntil(() -> h.assertTrue(player[0] != null, "not grown")).thenExecute(() -> {
            level.destroyBlock(far, false, player[0]);
            NoiseTestHooks.forget();
        }).thenExecuteAfter(2, () -> {
            torn(h, nest[0], "far from any nest", null, 0);
            level.destroyBlock(skin, false, player[0]); // as a bullet does
        }).thenExecuteAfter(2, () -> {
            torn(h, nest[0], "by a bullet", null, 1);
            h.assertTrue(NestTestHooks.calls(nest[0].at(), 4).size() == 1, "nothing was called: " + NestTestHooks.CALLS.size());
            level.setBlockAndUpdate(skin, Nesting.MEMBRANE.get().defaultBlockState());
            NoiseTestHooks.forget();
            player[0].gameMode.destroyBlock(skin);
        }).thenExecuteAfter(2, () -> {
            torn(h, nest[0], "by hand", player[0], 1);
            level.setBlockAndUpdate(skin, Nesting.MEMBRANE.get().defaultBlockState());
            NoiseTestHooks.forget();
            player[0].setGameMode(GameType.CREATIVE);
            player[0].gameMode.destroyBlock(skin);
        }).thenExecuteAfter(2, () -> {
            torn(h, nest[0], "in creative", null, 0);
            over(h, nest[0]);
        });
    }

    /** The glands in its reach go out as its veins go, the nearest first; one out of its reach does not. */
    @GameTest(template = ARENA, batch = "nest_glands", timeoutTicks = 400)
    public static void itsGlandsGoOut(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos near = new BlockPos(9, 3, 9), off = new BlockPos(LOW + 1, 2, LOW + 1), out = CORE.above(12);
        grown(h, n -> {
            for (BlockPos p : List.of(near, off, out)) h.setBlock(p, Nesting.GLAND.get().defaultBlockState().setValue(GlandBlock.FACING, Direction.DOWN));
            core(h, n).hurt(level.damageSources().genericKill(), Float.MAX_VALUE);
        });
        h.startSequence().thenWaitUntil(() -> h.assertTrue(h.getBlockState(near).is(Nesting.GLAND.get()) && !h.getBlockState(near).getValue(GlandBlock.LIT), "the nearest is alight"))
                .thenExecute(() -> h.assertTrue(h.getBlockState(off).getValue(GlandBlock.LIT), "all go out at once"))
                .thenWaitUntil(() -> h.assertTrue(!h.getBlockState(off).getValue(GlandBlock.LIT), "one in its reach is alight"))
                .thenWaitUntil(() -> h.assertTrue(Nests.get(level).all().stream().noneMatch(n -> n.at().equals(h.absolutePos(CORE))), "it is not over"))
                .thenExecute(() -> {
                    h.assertTrue(h.getBlockState(out).getValue(GlandBlock.LIT), "one out of its reach went out");
                    for (BlockPos p : List.of(near, off, out)) h.setBlock(p, Blocks.AIR);
                }).thenSucceed();
    }

    /** Called and refused, as it may be with a full budget, it does not call again before its cooldown is over, and is as roused as before. */
    @GameTest(template = ARENA, batch = "nest_refused", timeoutTicks = 300)
    public static void aWaveRefusedDoesNotEndTheCooldown(GameTestHelper h) {
        Nest[] nest = {null};
        grown(h, n -> {
            nest[0] = n;
            NestCore core = core(h, n);
            ServerPlayer player = RaidTestPlayers.at(h, 5.5, 0, 5.5);
            player.setGameMode(GameType.SURVIVAL);
            look(player, 180);
            hit(core, player, 11);
            h.assertTrue(NestTestHooks.calls(n.at(), 4).size() == 1, "past two thirds it did not call");
            NestTestHooks.grant = false;
            hit(core, player, 10);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(MedicalLoot.SAMPLING_NEEDLE.get()));
            player.interactOn(core, InteractionHand.MAIN_HAND);
            h.assertTrue(NestTestHooks.calls(n.at(), 4).size() == 3 && n.sampled(), "past a third and at the needle it called " + (NestTestHooks.calls(n.at(), 4).size() - 1) + " times");
        });
        h.startSequence().thenWaitUntil(() -> h.assertTrue(nest[0] != null, "not grown")).thenExecuteAfter(45, () -> {
            NestTestHooks.grant = true;
            h.assertTrue(NestTestHooks.calls(nest[0].at(), 4).size() == 3, "it called again " + (NestTestHooks.calls(nest[0].at(), 4).size() - 3) + " times within its cooldown");
            h.assertTrue(nest[0].alert() == 100, "nothing came, and it is calmed to " + nest[0].alert());
            over(h, nest[0]);
        });
    }

    /** What its veins were to go on taken away while they wait for someone to look away, none is put on nothing. */
    @GameTest(template = ARENA, batch = "nest_unheld", timeoutTicks = 300)
    public static void noVeinIsPutOnNothing(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        room(h);
        ServerPlayer player = RaidTestPlayers.at(h, 8.5, 0, 4.5);
        look(player, 180);
        Nest nest = come(h);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(nest.size() > 0, "it does not begin")).thenExecuteAfter(20, () -> {
            h.assertTrue(!nest.grown(), "none of it waits for someone who stands there");
            for (int x = 8; x <= HIGH; x++) for (int y = 0; y < 4; y++) h.setBlock(new BlockPos(x, y, LOW), Blocks.AIR);
            RaidTestPlayers.leave(player);
        }).thenWaitUntil(() -> h.assertTrue(nest.grown(), "still growing")).thenExecute(() -> {
            for (long v : nest.all()) {
                BlockPos p = BlockPos.of(v);
                h.assertTrue(level.getBlockState(p).canSurvive(level, p), "one hangs on nothing, at " + rel(h, p));
            }
            over(h, nest);
        });
    }

    /** A core whose nest there is no more goes. It is of its size before it is told of one, as a client makes it. */
    @GameTest(template = ARENA, batch = "nest_orphan")
    public static void aCoreWithoutANestGoes(GameTestHelper h) {
        NestCore core = h.spawn(Nesting.CORE.get(), CORE);
        float size = NestKind.DEFAULT.size();
        h.assertTrue(core.getBbWidth() == size && core.getBoundingBox().getXsize() == size && core.getEyeHeight() == size / 2, "it is " + core.getBbWidth() + " wide");
        h.succeedWhen(() -> h.assertTrue(core.isRemoved(), "it stays"));
    }
}
