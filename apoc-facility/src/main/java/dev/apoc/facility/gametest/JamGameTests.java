package dev.apoc.facility.gametest;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityBlocks;
import dev.apoc.facility.FacilityItems;
import dev.apoc.facility.jam.Jams;
import dev.apoc.facility.military.BulkheadDoorBlock;
import dev.apoc.facility.military.MilitaryBlocks;
import dev.apoc.facility.security.AccessLock;
import dev.apoc.facility.security.KeycardReaderBlock;
import dev.apoc.facility.security.LockMode;
import dev.apoc.facility.security.SecurityGate;
import dev.apoc.facility.security.SecurityLockBlockEntity;
import dev.apoc.lib.event.SortieEvent;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.VanillaGameEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Jammed doors ({@link Jams}): none moves, by hand, key, card, redstone or a mob, until what jams it lets go. */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class JamGameTests {
    private static final String AREA = "gametest/empty_48";
    private static final ResourceLocation VEINS = ApocFacility.id("test_veins"), WEDGE = ApocFacility.id("test_wedge");

    private JamGameTests() {}

    /** Every kind of door, jammed by its last block, shut and open: a hand does nothing to it, nor does its own code; freed, it moves. */
    @GameTest(template = AREA)
    public static void noKindOfDoorMoves(GameTestHelper h) {
        with(h, player -> {
            // Each kind's blocks, the one it goes by first.
            Map<String, List<BlockPos>> kinds = new LinkedHashMap<>();
            BlockPos at = new BlockPos(2, 2, 6);
            door(h, at, Blocks.OAK_DOOR);
            kinds.put("a wooden door", List.of(at, at.above()));
            at = at.east(3);
            h.setBlock(at, Blocks.OAK_TRAPDOOR);
            kinds.put("a trapdoor", List.of(at));
            at = at.east(3);
            h.setBlock(at, Blocks.OAK_FENCE_GATE);
            kinds.put("a fence gate", List.of(at));
            at = at.east(3);
            door(h, at, FacilityBlocks.ARMORY_GRATE_DOOR.get());
            kinds.put("a security door with no lock", List.of(at, at.above()));
            at = at.east(3);
            h.setBlock(at.above(2), FacilityBlocks.SECURITY_SHUTTER_TOP.get());
            for (int i = 0; i < 2; i++) h.setBlock(at.above(i), FacilityBlocks.SECURITY_SHUTTER.get());
            kinds.put("a shutter", List.of(at.above(2), at.above(), at));
            at = at.east(3);
            BulkheadDoorBlock bulkhead = MilitaryBlocks.HEAVY_BULKHEAD_DOOR.get();
            for (int c = 0; c < 3; c++) {
                for (int r = 0; r < 3; r++) {
                    h.setBlock(at.offset(c, r, 0), bulkhead.defaultBlockState().setValue(BulkheadDoorBlock.FACING, Direction.NORTH)
                            .setValue(BulkheadDoorBlock.ROW, BulkheadDoorBlock.Row.values()[r])
                            .setValue(BulkheadDoorBlock.ThreeByThree.COL, BulkheadDoorBlock.Col.values()[c]));
                }
            }
            kinds.put("a bulkhead", List.of(at, at.above(), at.offset(2, 2, 0)));

            ServerLevel level = h.getLevel();
            kinds.forEach((kind, blocks) -> {
                BlockPos first = blocks.getFirst(), last = blocks.getLast();
                h.assertTrue(Jams.INSTANCE.door(level, h.absolutePos(last)).filter(h.absolutePos(first)::equals).isPresent(), kind + " goes by another block");
                for (boolean open : new boolean[] {false, true}) {
                    h.assertTrue(Jams.INSTANCE.jam(level, h.absolutePos(last), VEINS, 0), kind + " is no door");
                    quiet(h, kind, () -> {
                        for (BlockPos p : blocks) use(h, player, p, ItemStack.EMPTY);
                        BlockState door = h.getBlockState(first);
                        if (door.getBlock() instanceof DoorBlock d) d.setOpen(null, level, door, h.absolutePos(first), !open);
                    });
                    BlockState state = h.getBlockState(first);
                    level.setBlock(h.absolutePos(first), state.setValue(BlockStateProperties.OPEN, !open), Block.UPDATE_ALL);
                    for (BlockPos p : blocks) h.assertTrue(open(h, p) == open, kind + ", jammed " + (open ? "open" : "shut") + ", moved");
                    h.assertTrue(Jams.INSTANCE.free(level, h.absolutePos(last), VEINS), kind + " was not let go of");
                    use(h, player, last, ItemStack.EMPTY);
                    for (BlockPos p : blocks) h.assertTrue(open(h, p) != open, kind + " stayed " + (open ? "open" : "shut") + " once freed");
                }
            });
            h.assertFalse(Jams.INSTANCE.jam(level, h.absolutePos(new BlockPos(2, 1, 12)), VEINS, 0), "the air was jammed");
        });
        h.succeed();
    }

    /** With redstone put to it while jammed it stays shut, and opens as it is freed; the same with the redstone taken away. */
    @GameTest(template = AREA)
    public static void freedItDoesAsRedstoneHasIt(GameTestHelper h) {
        BlockPos door = new BlockPos(3, 2, 3), trap = new BlockPos(7, 2, 3), gate = new BlockPos(11, 2, 3);
        door(h, door, Blocks.IRON_DOOR);
        h.setBlock(trap, Blocks.IRON_TRAPDOOR);
        h.setBlock(gate, Blocks.OAK_FENCE_GATE);
        for (BlockPos p : List.of(door, trap, gate)) {
            for (boolean powered : new boolean[] {true, false}) {
                jam(h, p, VEINS, 0);
                quiet(h, "redstone", () -> h.setBlock(p.south(), powered ? Blocks.REDSTONE_BLOCK : Blocks.AIR));
                h.assertTrue(open(h, p) != powered, "redstone moved the jammed " + h.getBlockState(p).getBlock());
                free(h, p, VEINS);
                h.assertTrue(open(h, p) == powered, "freed, the redstone " + (powered ? "by" : "gone from") + " the " + h.getBlockState(p).getBlock() + " did nothing");
            }
        }
        h.assertTrue(!open(h, door.above()), "the door's upper half stayed open");
        h.succeed();
    }

    /** A key does not wear on a jammed door, nor does a card open it; what else is in the hand still works on it. */
    @GameTest(template = AREA)
    public static void aKeyKeepsItsUse(GameTestHelper h) {
        with(h, player -> {
            BlockPos keyed = new BlockPos(3, 2, 3), carded = new BlockPos(9, 2, 3), reader = new BlockPos(8, 3, 3), button = new BlockPos(10, 3, 3);
            door(h, keyed, FacilityBlocks.VAULT_STEEL_DOOR.get());
            lock(h, keyed, LockMode.KEY_ONLY);
            ItemStack key = new ItemStack(FacilityItems.STOREROOM_KEY.get());
            FacilityItems.setCredential(key, Optional.of(VEINS), List.of());
            jam(h, keyed, VEINS, 0);
            use(h, player, keyed, key);
            h.assertTrue(!open(h, keyed) && key.getDamageValue() == 0, "a key opened a jammed door, or wore on it: " + key.getDamageValue());

            door(h, carded, FacilityBlocks.BLAST_AIRLOCK_DOOR.get());
            h.setBlock(reader, FacilityBlocks.KEYCARD_READER.get());
            h.setBlock(button, FacilityBlocks.EMERGENCY_EXIT_BUTTON.get());
            lock(h, reader, LockMode.KEYCARD_ONLY);
            ItemStack card = new ItemStack(FacilityItems.BUNKER_RED_KEYCARD.get());
            FacilityItems.setCredential(card, Optional.of(VEINS), List.of());
            jam(h, carded, VEINS, 0);
            use(h, player, reader, card);
            h.assertTrue(!open(h, carded) && h.getBlockState(reader).getValue(KeycardReaderBlock.STATUS) == KeycardReaderBlock.Status.DENIED,
                    "the reader took a card for a jammed door");
            use(h, player, button, ItemStack.EMPTY);
            h.assertFalse(open(h, carded), "the button opened a jammed door");

            ItemStack stone = new ItemStack(Items.STONE);
            BlockPos plain = new BlockPos(15, 2, 3);
            door(h, plain, Blocks.OAK_DOOR);
            jam(h, plain, VEINS, 0);
            use(h, player, plain, stone);
            h.assertBlockPresent(Blocks.STONE, plain.north());

            free(h, plain, VEINS);
            free(h, keyed, VEINS);
            free(h, carded, VEINS);
            use(h, player, keyed, key);
            use(h, player, reader, card);
            h.assertTrue(open(h, keyed) && key.getDamageValue() == 1 && open(h, carded), "freed, the key and the card did not open their doors");
        });
        h.succeed();
    }

    /** Both leaves of a double door are held by either; a gate that was to close while jammed does so once freed. */
    @GameTest(template = AREA)
    public static void aGateClosesOnceItCan(GameTestHelper h) {
        // Facing north with its hinge on the left, a leaf has the other to its east.
        BlockPos left = new BlockPos(3, 2, 3), other = left.east();
        door(h, left, FacilityBlocks.VAULT_STEEL_DOOR.get());
        door(h, other, FacilityBlocks.VAULT_STEEL_DOOR.get());
        for (BlockPos p : List.of(other, other.above())) h.setBlock(p, h.getBlockState(p).setValue(DoorBlock.HINGE, DoorHingeSide.RIGHT));
        lock(h, left, LockMode.KEY_ONLY);
        ServerPlayer player = player(h);
        jam(h, other, VEINS, 0);
        SecurityGate gate = SecurityGate.at(h.getLevel(), h.absolutePos(left));
        gate.open(0, player);
        ItemStack key = new ItemStack(FacilityItems.STOREROOM_KEY.get());
        FacilityItems.setCredential(key, Optional.of(VEINS), List.of());
        use(h, player, left, key);
        h.assertTrue(!open(h, left) && !open(h, other), "one leaf opened with the other jammed");
        h.assertTrue(key.getDamageValue() == 0, "a key wore on one leaf with the other jammed");
        free(h, other, VEINS);
        gate.open(0, player);
        h.assertTrue(open(h, left) && open(h, other), "the freed door did not open");
        jam(h, other, VEINS, 0);
        NeoForge.EVENT_BUS.post(new SortieEvent.Extract(player, UUID.randomUUID(), VEINS));
        player.server.getPlayerList().remove(player);
        h.runAfterDelay(5, () -> {
            h.assertTrue(open(h, left) && open(h, other), "a jammed door closed as its opener left");
            free(h, other, VEINS);
            h.succeedWhen(() -> h.assertTrue(!open(h, left) && !open(h, other), "the freed door did not close after its opener"));
        });
    }

    /** Each cause holds it on its own, one for a time only; the door broken, its cause lets go all the same, asked to or not. */
    @GameTest(template = AREA)
    public static void itHoldsUntilTheLastLetsGo(GameTestHelper h) {
        BlockPos door = new BlockPos(3, 2, 3), broken = new BlockPos(9, 2, 3), gone = new BlockPos(13, 2, 3);
        door(h, door, Blocks.OAK_DOOR);
        door(h, broken, Blocks.OAK_DOOR);
        jam(h, door, VEINS, 0);
        jam(h, door.above(), WEDGE, 20);
        jam(h, broken, VEINS, 0);
        h.setBlock(broken, Blocks.AIR);
        h.setBlock(broken.above(), Blocks.AIR);
        h.assertBlockPresent(Blocks.AIR, broken);
        h.assertTrue(Jams.INSTANCE.free(h.getLevel(), h.absolutePos(broken), VEINS), "what jammed a door that is gone did not let go");
        door(h, broken, Blocks.OAK_DOOR);
        h.assertTrue(Jams.INSTANCE.by(h.getLevel(), h.absolutePos(broken)).isEmpty(), "a new door is jammed");
        door(h, gone, Blocks.OAK_DOOR);
        jam(h, gone, VEINS, 0);
        for (BlockPos p : List.of(gone, gone.above())) h.setBlock(p, Blocks.AIR);
        h.runAfterDelay(12, () -> {
            door(h, gone, Blocks.OAK_DOOR);
            h.assertTrue(Jams.INSTANCE.by(h.getLevel(), h.absolutePos(gone)).isEmpty(), "the next door there is jammed by what jammed the one before");
        });
        h.runAfterDelay(5, () -> {
            free(h, door, VEINS);
            h.assertTrue(Jams.INSTANCE.by(h.getLevel(), h.absolutePos(door)).filter(WEDGE::equals).isPresent(), "the second cause let go with the first");
            h.assertFalse(Jams.INSTANCE.free(h.getLevel(), h.absolutePos(door), VEINS), "a cause let go twice");
        });
        h.runAfterDelay(15, () -> h.assertTrue(Jams.INSTANCE.by(h.getLevel(), h.absolutePos(door)).isPresent(), "it let go before its time"));
        h.runAfterDelay(35, () -> {
            h.assertTrue(Jams.INSTANCE.by(h.getLevel(), h.absolutePos(door)).isEmpty(), "its time over, it holds the door still");
            h.succeed();
        });
    }

    /** A piston does not push a jammed trapdoor or gate out of its jam, and a gust of wind neither moves nor sounds it. */
    @GameTest(template = AREA)
    public static void neitherPistonNorWindMovesIt(GameTestHelper h) {
        BlockPos trap = new BlockPos(4, 2, 4), gate = new BlockPos(8, 2, 4);
        h.setBlock(trap, Blocks.OAK_TRAPDOOR);
        h.setBlock(gate, Blocks.OAK_FENCE_GATE);
        ServerLevel level = h.getLevel();
        for (BlockPos p : List.of(trap, gate)) {
            BlockPos at = h.absolutePos(p);
            Vec3 by = Vec3.atCenterOf(at.above());
            jam(h, p, VEINS, 0);
            h.assertFalse(PistonBaseBlock.isPushable(h.getBlockState(p), level, at, Direction.EAST, true, Direction.EAST), "a piston pushes a jammed " + h.getBlockState(p).getBlock());
            quiet(h, "the wind", () -> level.explode(null, by.x, by.y, by.z, 1.2f, false, Level.ExplosionInteraction.TRIGGER));
            h.assertFalse(open(h, p), "the wind opened a jammed " + h.getBlockState(p).getBlock());
            free(h, p, VEINS);
            h.assertTrue(PistonBaseBlock.isPushable(h.getBlockState(p), level, at, Direction.EAST, true, Direction.EAST), "freed, it is not pushed");
            level.explode(null, by.x, by.y, by.z, 1.2f, false, Level.ExplosionInteraction.TRIGGER);
            h.assertTrue(open(h, p), "freed, the wind does not open the " + h.getBlockState(p).getBlock());
        }
        h.succeed();
    }

    /** Freed, or its time up, while its chunk is not loaded, a door does as redstone has it once that is. */
    @GameTest(template = AREA, timeoutTicks = 2400)
    public static void freedOutOfSightItCatchesUp(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos freed = h.absolutePos(new BlockPos(0, 40, 0)).offset(16 * 40, 0, 16 * 40), timed = freed.offset(4, 0, 0);
        ChunkPos chunk = new ChunkPos(freed);
        level.setChunkForced(chunk.x, chunk.z, true);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(near(level, freed), "its chunks do not load")).thenExecute(() -> {
            for (BlockPos p : List.of(freed, timed)) {
                level.setBlockAndUpdate(p, Blocks.AIR.defaultBlockState());
                level.setBlockAndUpdate(p.north(), Blocks.AIR.defaultBlockState());
                level.setBlockAndUpdate(p, Blocks.IRON_TRAPDOOR.defaultBlockState());
                h.assertTrue(Jams.INSTANCE.jam(level, p, VEINS, p == timed ? 40 : 0), "no door to jam");
                level.setBlockAndUpdate(p.north(), Blocks.REDSTONE_BLOCK.defaultBlockState());
                h.assertFalse(level.getBlockState(p).getValue(BlockStateProperties.OPEN), "redstone opened a jammed one");
            }
            level.setChunkForced(chunk.x, chunk.z, false);
        }).thenWaitUntil(() -> h.assertFalse(near(level, freed), "its chunks stay loaded")).thenExecuteAfter(45, () -> {
            h.assertTrue(Jams.INSTANCE.free(level, freed, VEINS), "it was not let go of");
            level.setChunkForced(chunk.x, chunk.z, true);
        }).thenWaitUntil(() -> h.assertTrue(near(level, freed), "its chunks do not load again")).thenExecuteAfter(25, () -> {
            for (BlockPos p : List.of(freed, timed)) {
                h.assertTrue(level.getBlockState(p).getValue(BlockStateProperties.OPEN), (p == freed ? "freed" : "its time up") + " out of sight, it is shut with redstone by it");
                level.setBlockAndUpdate(p, Blocks.AIR.defaultBlockState());
                level.setBlockAndUpdate(p.north(), Blocks.AIR.defaultBlockState());
            }
            level.setChunkForced(chunk.x, chunk.z, false);
        }).thenSucceed();
    }

    /** Whether the chunks about {@code pos} are loaded; does not load them. */
    private static boolean near(ServerLevel level, BlockPos pos) {
        return level.hasChunksAt(pos.offset(-4, 0, -4), pos.offset(8, 0, 8));
    }

    /** One who opens doors finds no way through a jammed one, and one who breaks them does. */
    @GameTest(template = AREA)
    public static void mobsKnowItIsJammed(GameTestHelper h) {
        // A room with one door in its north wall.
        for (int x = 0; x < 7; x++) {
            for (int z = 0; z < 7; z++) {
                h.setBlock(new BlockPos(4 + x, 1, 4 + z), Blocks.STONE);
                h.setBlock(new BlockPos(4 + x, 1, -3 + z), Blocks.STONE);
                boolean wall = x == 0 || x == 6 || z == 0 || z == 6;
                for (int y = 2; y < 5; y++) h.setBlock(new BlockPos(4 + x, y, 4 + z), wall ? Blocks.STONE : Blocks.AIR);
            }
        }
        BlockPos door = new BlockPos(7, 2, 4), inside = new BlockPos(7, 2, 7), outside = new BlockPos(7, 2, 1);
        door(h, door, Blocks.OAK_DOOR);
        Mob villager = h.spawnWithNoFreeWill(EntityType.VILLAGER, inside), zombie = h.spawnWithNoFreeWill(EntityType.ZOMBIE, inside.east());
        for (Mob mob : List.of(villager, zombie)) ((GroundPathNavigation) mob.getNavigation()).setCanOpenDoors(true);
        h.runAfterDelay(5, () -> {
            h.assertTrue(reaches(h, villager, outside) && reaches(h, zombie, outside), "the door is no way out to begin with");
            jam(h, door, VEINS, 0);
            h.assertFalse(reaches(h, villager, outside), "a villager would go through a jammed door");
            h.assertTrue(reaches(h, zombie, outside), "one who breaks doors is turned away by a jammed one");
            free(h, door, VEINS);
            h.assertTrue(reaches(h, villager, outside), "a villager does not know the door is free");
            villager.discard();
            zombie.discard();
            h.succeed();
        });
    }

    private static boolean reaches(GameTestHelper h, Mob mob, BlockPos to) {
        Path path = mob.getNavigation().createPath(h.absolutePos(to), 0);
        return path != null && path.canReach();
    }

    /** No door is heard to open or shut while {@code by} does what it does. */
    private static void quiet(GameTestHelper h, String by, Runnable does) {
        List<String> heard = new ArrayList<>();
        Consumer<VanillaGameEvent> listener = e -> {
            if ((e.getVanillaEvent().is(GameEvent.BLOCK_OPEN.key()) || e.getVanillaEvent().is(GameEvent.BLOCK_CLOSE.key()))
                    && h.getBounds().contains(e.getEventPosition())) heard.add(e.getVanillaEvent() + " at " + e.getEventPosition());
        };
        NeoForge.EVENT_BUS.addListener(VanillaGameEvent.class, listener);
        try {
            does.run();
        } finally {
            NeoForge.EVENT_BUS.unregister(listener);
        }
        h.assertTrue(heard.isEmpty(), by + " made a jammed door heard: " + heard);
    }

    private static void jam(GameTestHelper h, BlockPos pos, ResourceLocation cause, int ticks) {
        h.assertTrue(Jams.INSTANCE.jam(h.getLevel(), h.absolutePos(pos), cause, ticks), "no door to jam at " + pos);
    }

    private static void free(GameTestHelper h, BlockPos pos, ResourceLocation cause) {
        h.assertTrue(Jams.INSTANCE.free(h.getLevel(), h.absolutePos(pos), cause), cause + " did not hold the door at " + pos);
    }

    private static boolean open(GameTestHelper h, BlockPos pos) {
        return h.getBlockState(pos).getValue(BlockStateProperties.OPEN);
    }

    /** A shut door facing north. */
    private static void door(GameTestHelper h, BlockPos lower, Block door) {
        h.setBlock(lower.below(), Blocks.STONE);
        h.setBlock(lower, door.defaultBlockState().setValue(DoorBlock.FACING, Direction.NORTH));
        h.setBlock(lower.above(), door.defaultBlockState().setValue(DoorBlock.FACING, Direction.NORTH).setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
    }

    /** Locks what is at {@code pos} for a key or card made out to {@link #VEINS}. */
    private static void lock(GameTestHelper h, BlockPos pos, LockMode mode) {
        ((SecurityLockBlockEntity) h.getLevel().getBlockEntity(h.absolutePos(pos))).setLock(new AccessLock(Optional.of(VEINS), List.of(), mode, 0));
    }

    private static ServerPlayer player(GameTestHelper h) {
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        return player;
    }

    private static void with(GameTestHelper h, Consumer<ServerPlayer> test) {
        ServerPlayer player = player(h);
        try {
            test.accept(player);
        } finally {
            player.server.getPlayerList().remove(player);
        }
    }

    /** Uses the block at {@code pos} on its north side, as the server has a player do it. */
    private static void use(GameTestHelper h, ServerPlayer player, BlockPos pos, ItemStack stack) {
        BlockPos abs = h.absolutePos(pos);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        player.moveTo(Vec3.atBottomCenterOf(abs.north(2)));
        player.gameMode.useItemOn(player, h.getLevel(), stack, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(abs).add(0, 0, -0.5), Direction.NORTH, abs, false));
    }
}
