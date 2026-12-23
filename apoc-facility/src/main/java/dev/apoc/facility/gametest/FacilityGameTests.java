package dev.apoc.facility.gametest;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityBlocks;
import dev.apoc.facility.FacilityItems;
import dev.apoc.facility.military.MilitaryBlocks;
import dev.apoc.facility.military.SandbagBlock;
import dev.apoc.facility.security.AccessLock;
import dev.apoc.facility.security.KeycardReaderBlock;
import dev.apoc.facility.security.LockMode;
import dev.apoc.facility.security.OpenGates;
import dev.apoc.facility.security.SecurityDoorBlock;
import dev.apoc.facility.security.SecurityGate;
import dev.apoc.facility.security.SecurityLockBlockEntity;
import dev.apoc.facility.wild.BankBlock;
import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.lib.event.SortieEvent;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Run with {@code ./gradlew :apoc-facility:runGameTestServer}. */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class FacilityGameTests {
    private static final ResourceLocation FAC_TEST = ApocFacility.id("bunker_test_01");
    private static final ResourceLocation FAC_OTHER = ApocFacility.id("bunker_other_99");
    private static final ResourceLocation CAT_MIL = ApocFacility.id("military_common");

    @GameTest(template = "gametest/empty")
    public static void loadsWithLib(GameTestHelper h) {
        h.assertTrue(ModList.get().isLoaded(ApocFacility.MODID), "apoc-facility is not loaded");
        h.assertTrue(ModList.get().isLoaded("apoc"), "apoc-lib is missing beside apoc-facility");
        h.succeed();
    }

    @GameTest(template = "gametest/empty")
    public static void indestructibleWallsSurviveExplosion(GameTestHelper h) {
        BlockPos outerPos = new BlockPos(1, 2, 1);
        BlockPos innerPos = new BlockPos(2, 2, 1);
        BlockPos viewPos = new BlockPos(3, 2, 1);
        h.setBlock(outerPos, FacilityBlocks.REINFORCED_BUNKER_CONCRETE.get());
        h.setBlock(innerPos, FacilityBlocks.REINFORCED_ARMOR_LINING.get());
        h.setBlock(viewPos, FacilityBlocks.REINFORCED_VIEWPORT.get());

        BlockState outer = h.getBlockState(outerPos);
        BlockState inner = h.getBlockState(innerPos);
        h.assertTrue(outer.getDestroySpeed(h.getLevel(), h.absolutePos(outerPos)) < 0f, "outer wall must be unbreakable");
        h.assertTrue(inner.getDestroySpeed(h.getLevel(), h.absolutePos(innerPos)) < 0f, "inner wall must be unbreakable");
        h.assertTrue(outer.getPistonPushReaction() == PushReaction.BLOCK, "outer wall must block pistons");

        Vec3 absCenter = h.absoluteVec(new Vec3(2.5, 2.5, 2.5));
        h.getLevel().explode(null, absCenter.x, absCenter.y, absCenter.z, 4.0f, Level.ExplosionInteraction.TNT);

        h.assertBlockPresent(FacilityBlocks.REINFORCED_BUNKER_CONCRETE.get(), outerPos);
        h.assertBlockPresent(FacilityBlocks.REINFORCED_ARMOR_LINING.get(), innerPos);
        h.assertBlockPresent(FacilityBlocks.REINFORCED_VIEWPORT.get(), viewPos);
        h.succeed();
    }

    @GameTest(template = "gametest/empty")
    public static void physicalKeyUnlocksDoorAndConsumesDurability(GameTestHelper h) {
        BlockPos lowerPos = new BlockPos(2, 2, 2);
        placeDoor(h, lowerPos, FacilityBlocks.ARMORY_GRATE_DOOR.get(), Direction.NORTH);
        setLock(h, lowerPos, new AccessLock(Optional.of(FAC_TEST), List.of(), LockMode.KEY_ONLY, 5));

        // Redstone power beside a locked security door must not open it
        h.setBlock(lowerPos.west(), Blocks.REDSTONE_BLOCK);
        h.assertFalse(h.getBlockState(lowerPos).getValue(DoorBlock.OPEN), "redstone must not bypass locked door");

        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        AtomicInteger noises = new AtomicInteger();
        Consumer<NoiseEvent> noiseListener = e -> {
            if (e.kind().equals(ApocFacility.id("security_door_open"))) noises.incrementAndGet();
        };
        NeoForge.EVENT_BUS.addListener(noiseListener);
        try {
            // Wrong keycard rejected
            ItemStack wrongCard = new ItemStack(FacilityItems.BUNKER_RED_KEYCARD.get());
            FacilityItems.setCredential(wrongCard, Optional.of(FAC_TEST), List.of());
            useBlockWithItem(h, player, lowerPos, wrongCard);
            h.assertFalse(h.getBlockState(lowerPos).getValue(DoorBlock.OPEN), "keycard must not open KEY_ONLY door");

            // Wrong key rejected without losing durability
            ItemStack wrongKey = new ItemStack(FacilityItems.ARMORY_KEY.get());
            FacilityItems.setCredential(wrongKey, Optional.of(FAC_OTHER), List.of());
            useBlockWithItem(h, player, lowerPos, wrongKey);
            h.assertFalse(h.getBlockState(lowerPos).getValue(DoorBlock.OPEN), "wrong key must not open door");
            h.assertTrue(wrongKey.getDamageValue() == 0, "wrong key must not lose durability");

            // Matching physical key opens door and consumes 1 durability
            ItemStack rightKey = new ItemStack(FacilityItems.ARMORY_KEY.get());
            FacilityItems.setCredential(rightKey, Optional.of(FAC_TEST), List.of());
            useBlockWithItem(h, player, lowerPos, rightKey);
            h.assertTrue(h.getBlockState(lowerPos).getValue(DoorBlock.OPEN), "matching key should open door");
            h.assertTrue(rightKey.getDamageValue() == 1, "matching key should consume 1 durability");
            h.assertTrue(noises.get() >= 1, "opening security door should emit NoiseEvent");
        } finally {
            NeoForge.EVENT_BUS.unregister(noiseListener);
        }
        h.succeed();
    }

    /** Each colour opens its own rooms and no other's, and the white card, a ticket, none. */
    @GameTest(template = "gametest/empty")
    public static void eachKeycardOpensItsOwnLockOnly(GameTestHelper h) {
        Map<Item, String> rooms = Map.of(
                FacilityItems.MILITARY_GREEN_KEYCARD.get(), "military_common",
                FacilityItems.HOSPITAL_YELLOW_KEYCARD.get(), "military_hospital",
                FacilityItems.BASE_BLUE_KEYCARD.get(), "modern_base",
                FacilityItems.BUNKER_RED_KEYCARD.get(), "bunker_core",
                FacilityItems.CONTAINMENT_PURPLE_KEYCARD.get(), "magitech_containment",
                FacilityItems.UNDERGROUND_BLACK_KEYCARD.get(), "underground_core");
        ItemStack ticket = new ItemStack(FacilityItems.UNDERGROUND_WHITE_KEYCARD.get());
        for (String room : rooms.values()) {
            AccessLock lock = new AccessLock(Optional.empty(), List.of(ApocFacility.id(room)), LockMode.KEYCARD_ONLY, 0);
            rooms.forEach((card, opens) -> h.assertTrue(lock.matchesStack(new ItemStack(card), Optional.empty()) == opens.equals(room),
                    card + (opens.equals(room) ? " does not open " : " opens ") + room));
            h.assertFalse(lock.matchesStack(ticket, Optional.empty()), "the white card opens " + room);
        }
        h.succeed();
    }

    @GameTest(template = "gametest/empty")
    public static void keycardReaderAndEmergencyExitWork(GameTestHelper h) {
        BlockPos doorPos = new BlockPos(3, 2, 2);
        BlockPos readerPos = new BlockPos(2, 3, 2);
        BlockPos exitPos = new BlockPos(4, 3, 2);
        placeDoor(h, doorPos, FacilityBlocks.BLAST_AIRLOCK_DOOR.get(), Direction.NORTH);
        h.setBlock(readerPos, FacilityBlocks.KEYCARD_READER.get().defaultBlockState().setValue(KeycardReaderBlock.FACING, Direction.NORTH));
        h.setBlock(exitPos, FacilityBlocks.EMERGENCY_EXIT_BUTTON.get());
        setLock(h, readerPos, new AccessLock(Optional.of(FAC_TEST), List.of(CAT_MIL), LockMode.KEYCARD_ONLY, 0));

        Player player = h.makeMockPlayer(GameType.SURVIVAL);

        // Direct hand / item click on blast airlock door refused
        ItemStack matchingCard = new ItemStack(FacilityItems.BUNKER_RED_KEYCARD.get());
        FacilityItems.setCredential(matchingCard, Optional.of(FAC_TEST), List.of());
        useBlockWithItem(h, player, doorPos, matchingCard);
        h.assertFalse(h.getBlockState(doorPos).getValue(DoorBlock.OPEN), "blast airlock door requires reader");

        // Physical key on KEYCARD_ONLY reader denied
        ItemStack key = new ItemStack(FacilityItems.STOREROOM_KEY.get());
        FacilityItems.setCredential(key, Optional.of(FAC_TEST), List.of(CAT_MIL));
        useBlockWithItem(h, player, readerPos, key);
        h.assertFalse(h.getBlockState(doorPos).getValue(DoorBlock.OPEN), "key must not unlock KEYCARD_ONLY reader");
        h.assertTrue(h.getBlockState(readerPos).getValue(KeycardReaderBlock.STATUS) == KeycardReaderBlock.Status.DENIED,
                "reader should show DENIED status");

        // Category-matching keycard swiped on reader opens blast airlock without consuming card
        ItemStack catCard = new ItemStack(FacilityItems.MILITARY_GREEN_KEYCARD.get());
        useBlockWithItem(h, player, readerPos, catCard);
        h.assertTrue(h.getBlockState(doorPos).getValue(DoorBlock.OPEN), "matching keycard should open airlock");
        h.assertTrue(h.getBlockState(readerPos).getValue(KeycardReaderBlock.STATUS) == KeycardReaderBlock.Status.UNLOCKED,
                "reader should show UNLOCKED status");
        h.assertFalse(catCard.isEmpty(), "reusable keycard must not be consumed");

        SecurityGate.at(h.getLevel(), h.absolutePos(doorPos)).close();
        h.assertFalse(h.getBlockState(doorPos).getValue(DoorBlock.OPEN), "the door did not close before the exit test");

        useBlockWithItem(h, player, exitPos, ItemStack.EMPTY);
        h.assertTrue(h.getBlockState(doorPos).getValue(DoorBlock.OPEN), "emergency exit button must open adjacent door");
        h.succeed();
    }

    @GameTest(template = "gametest/empty")
    public static void playerActionEventRefusesAccess(GameTestHelper h) {
        BlockPos doorPos = new BlockPos(3, 2, 2);
        BlockPos readerPos = new BlockPos(2, 3, 2);
        placeDoor(h, doorPos, FacilityBlocks.BLAST_AIRLOCK_DOOR.get(), Direction.NORTH);
        h.setBlock(readerPos, FacilityBlocks.KEYCARD_READER.get());
        setLock(h, readerPos, new AccessLock(Optional.of(FAC_TEST), List.of(), LockMode.KEYCARD_ONLY, 0));

        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        ItemStack card = new ItemStack(FacilityItems.BUNKER_RED_KEYCARD.get());
        FacilityItems.setCredential(card, Optional.of(FAC_TEST), List.of());

        Consumer<PlayerActionEvent> blocker = event -> {
            if (event.action().equals(ApocFacility.id("use_keycard_reader"))) {
                event.deny(Component.literal("blocked"));
            }
        };
        NeoForge.EVENT_BUS.addListener(blocker);
        try {
            useBlockWithItem(h, player, readerPos, card);
            h.assertFalse(h.getBlockState(doorPos).getValue(DoorBlock.OPEN), "PlayerActionEvent cancellation must block swipe");
        } finally {
            NeoForge.EVENT_BUS.unregister(blocker);
        }
        h.succeed();
    }

    /** An opened door stays open until the sortie of whoever opened it ends, by extraction or by death, and is locked again. */
    @GameTest(template = "gametest/empty")
    public static void closesWhenItsOpenersSortieEnds(GameTestHelper h) {
        BlockPos doorA = new BlockPos(1, 2, 2), doorB = new BlockPos(3, 2, 2);
        for (BlockPos door : List.of(doorA, doorB)) {
            placeDoor(h, door, FacilityBlocks.VAULT_STEEL_DOOR.get(), Direction.NORTH);
            setLock(h, door, new AccessLock(Optional.of(FAC_TEST), List.of(), LockMode.KEY_ONLY, 0));
        }
        ServerPlayer a = h.makeMockServerPlayerInLevel(), b = h.makeMockServerPlayerInLevel();
        try {
            useBlockWithItem(h, a, doorA, key());
            useBlockWithItem(h, b, doorB, key());
            h.assertTrue(isOpen(h, doorA) && isOpen(h, doorB), "the keys did not open the doors");
            useBlockWithItem(h, b, doorA, ItemStack.EMPTY);
            h.assertTrue(isOpen(h, doorA), "an open door closed by hand");

            NeoForge.EVENT_BUS.post(new SortieEvent.Extract(a, UUID.randomUUID(), ApocFacility.id("test")));
            h.assertFalse(isOpen(h, doorA), "the door stayed open after its opener extracted");
            h.assertTrue(isOpen(h, doorB), "someone else's extraction closed the door");
            useBlockWithItem(h, b, doorA, ItemStack.EMPTY);
            h.assertFalse(isOpen(h, doorA), "the door is not locked again");

            NeoForge.EVENT_BUS.post(new SortieEvent.Fail(b, UUID.randomUUID(), SortieEvent.Reason.DIED));
            h.assertFalse(isOpen(h, doorB), "the door stayed open after its opener died");
        } finally {
            for (ServerPlayer p : List.of(a, b)) p.server.getPlayerList().remove(p);
        }
        h.succeed();
    }

    /** A door far off when its opener's sortie ends closes as it loads; who opened what outlasts a restart. */
    @GameTest(template = "gametest/empty")
    public static void closesAsItLoads(GameTestHelper h) {
        BlockPos doorPos = new BlockPos(2, 2, 2);
        placeDoor(h, doorPos, FacilityBlocks.VAULT_STEEL_DOOR.get(), Direction.NORTH);
        setLock(h, doorPos, new AccessLock(Optional.of(FAC_TEST), List.of(), LockMode.KEY_ONLY, 0));
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        useBlockWithItem(h, player, doorPos, key());
        h.assertTrue(isOpen(h, doorPos), "the key did not open the door");
        GlobalPos at = GlobalPos.of(h.getLevel().dimension(), h.absolutePos(doorPos));
        OpenGates gates = OpenGates.get(h.getLevel().getServer());
        HolderLookup.Provider registries = h.getLevel().registryAccess();
        h.assertTrue(player.getUUID().equals(OpenGates.load(gates.save(new CompoundTag(), registries), registries).opener(at)), "who opened it was not saved");

        gates.closeAsItLoads(at);
        h.getLevel().getBlockEntity(at.pos()).onLoad();
        h.succeedWhen(() -> {
            h.assertFalse(isOpen(h, doorPos), "the door did not close as it loaded");
            h.assertTrue(gates.opener(at) == null, "the closed door is still on the list");
        });
    }

    /**
     * A door stands open no longer than the map stays as it is, whoever opened it and wherever they are: with a new epoch
     * it closes, at once or, not loaded then, as it loads. One in a building goes by the epoch at that one's home.
     */
    @GameTest(template = "gametest/empty", batch = "open_gates_epoch", timeoutTicks = 300)
    public static void closesWithTheNextRefresh(GameTestHelper h) {
        BlockPos building = new BlockPos(1, 2, 2), alone = new BlockPos(3, 2, 2);
        for (BlockPos door : List.of(building, alone)) {
            placeDoor(h, door, FacilityBlocks.VAULT_STEEL_DOOR.get(), Direction.NORTH);
            setLock(h, door, new AccessLock(Optional.of(FAC_TEST), List.of(), LockMode.KEY_ONLY, 0));
        }
        AtomicLong home = new AtomicLong(), elsewhere = new AtomicLong();
        StandInBuilding.at(h.absolutePos(building));
        OpenGates.setRegionsForTests(StandInBuilding.regions(home::get, elsewhere::get));
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        for (BlockPos door : List.of(building, alone)) useBlockWithItem(h, player, door, key());
        ServerLevel level = h.getLevel();
        OpenGates gates = OpenGates.get(level.getServer());
        h.startSequence().thenExecuteAfter(45, () -> {
            h.assertTrue(isOpen(h, building) && isOpen(h, alone), "a door closed with no refresh");
            elsewhere.set(1);
        }).thenExecuteAfter(45, () -> {
            h.assertTrue(isOpen(h, building), "a door of a building closed by the epoch where it is, not at its home");
            h.assertFalse(isOpen(h, alone), "a door stayed open after a refresh");
            h.assertTrue(gates.opener(GlobalPos.of(level.dimension(), h.absolutePos(alone))) == null, "the closed door is still on the list");
        }).thenWaitUntil(() -> h.assertTrue(level.getServer().getTickCount() % 20 == 5, "those loaded are about to be looked at")).thenExecute(() -> {
            // As it loads after a restart.
            OpenGates saved = OpenGates.load(gates.save(new CompoundTag(), level.registryAccess()), level.registryAccess());
            saved.loaded(level, h.absolutePos(building));
            h.assertFalse(level.getBlockTicks().hasScheduledTick(h.absolutePos(building), FacilityBlocks.VAULT_STEEL_DOOR.get()), "one that loads with no refresh is to close");
            home.set(1);
            saved.loaded(level, h.absolutePos(building));
        }).thenExecuteAfter(4, () -> {
            h.assertFalse(isOpen(h, building), "a door did not close as it loaded after a refresh");
            OpenGates.setRegionsForTests(null);
            StandInBuilding.at(null);
        }).thenSucceed();
    }

    /** A key wears only by opening: on an open door, or one it does not fit, it keeps its uses. */
    @GameTest(template = "gametest/empty")
    public static void keyWearsOnlyByOpening(GameTestHelper h) {
        BlockPos doorPos = new BlockPos(2, 2, 2);
        placeDoor(h, doorPos, FacilityBlocks.VAULT_STEEL_DOOR.get(), Direction.NORTH);
        setLock(h, doorPos, new AccessLock(Optional.of(FAC_TEST), List.of(), LockMode.KEY_ONLY, 0));
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        ItemStack key = key();
        for (int i = 0; i < 2; i++) useBlockWithItem(h, player, doorPos, key);
        h.assertTrue(isOpen(h, doorPos), "the door is not open");
        h.assertTrue(key.getDamageValue() == 1, "two uses, one of them on an open door, wore the key by " + key.getDamageValue());
        h.succeed();
    }

    /** Two doors near one another, each with its reader: a card opens the one its reader is beside, and only that. */
    @GameTest(template = "gametest/empty")
    public static void readerOpensItsOwnDoor(GameTestHelper h) {
        BlockPos doorA = new BlockPos(1, 2, 2), doorB = new BlockPos(3, 2, 2), readerA = new BlockPos(0, 3, 2), readerB = new BlockPos(4, 3, 2);
        for (BlockPos door : List.of(doorA, doorB)) placeDoor(h, door, FacilityBlocks.VAULT_STEEL_DOOR.get(), Direction.NORTH);
        for (BlockPos reader : List.of(readerA, readerB)) {
            h.setBlock(reader, FacilityBlocks.KEYCARD_READER.get());
            setLock(h, reader, new AccessLock(Optional.of(FAC_TEST), List.of(), LockMode.KEYCARD_ONLY, 0));
        }
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        ItemStack card = new ItemStack(FacilityItems.BUNKER_RED_KEYCARD.get());
        FacilityItems.setCredential(card, Optional.of(FAC_TEST), List.of());
        useBlockWithItem(h, player, readerA, card);
        h.assertTrue(isOpen(h, doorA), "the reader did not open its door");
        h.assertFalse(isOpen(h, doorB), "the reader opened the next door too");
        useBlockWithItem(h, player, doorB, ItemStack.EMPTY);
        h.assertFalse(isOpen(h, doorB), "a door with a locked reader opened by hand");
        h.succeed();
    }

    /** A door does not go with the block under it. */
    @GameTest(template = "gametest/empty")
    public static void standsWithNothingUnder(GameTestHelper h) {
        BlockPos doorPos = new BlockPos(2, 3, 2);
        h.setBlock(doorPos.below(), Blocks.STONE);
        placeDoor(h, doorPos, FacilityBlocks.ARMORY_GRATE_DOOR.get(), Direction.NORTH);
        h.setBlock(doorPos.below(), Blocks.AIR);
        h.assertBlockPresent(FacilityBlocks.ARMORY_GRATE_DOOR.get(), doorPos);
        h.assertBlockPresent(FacilityBlocks.ARMORY_GRATE_DOOR.get(), doorPos.above());
        h.succeed();
    }

    /** Nothing spawns on a locked room's floor, nor on what stands on it; on a camp's concrete it does. */
    @GameTest(template = "gametest/empty")
    public static void nothingSpawnsInside(GameTestHelper h) {
        BlockPos floor = h.absolutePos(new BlockPos(1, 2, 1));
        for (Block block : List.of(FacilityBlocks.REINFORCED_FLOOR_PLATE.get(), MilitaryBlocks.EQUIPMENT_CRATE.get(), MilitaryBlocks.SERVER_RACK.get())) {
            h.getLevel().setBlockAndUpdate(floor, block.defaultBlockState());
            h.assertFalse(h.getLevel().getBlockState(floor).isValidSpawn(h.getLevel(), floor, EntityType.ZOMBIE), "a zombie could spawn on " + block);
        }
        h.getLevel().setBlockAndUpdate(floor, MilitaryBlocks.WEATHERED_CONCRETE.get().defaultBlockState());
        h.assertTrue(h.getLevel().getBlockState(floor).isValidSpawn(h.getLevel(), floor, EntityType.ZOMBIE), "nothing can spawn on plain concrete");
        h.succeed();
    }

    /** A key used on any panel of a row of shutters, with the lock on only one of them, opens all of the row. */
    @GameTest(template = "gametest/empty")
    public static void shutterRowOpensTogether(GameTestHelper h) {
        BlockPos left = new BlockPos(1, 4, 2), right = left.east();
        for (BlockPos top : List.of(left, right)) {
            h.setBlock(top, FacilityBlocks.SECURITY_SHUTTER_TOP.get());
            for (int i = 1; i <= 2; i++) h.setBlock(top.below(i), FacilityBlocks.SECURITY_SHUTTER.get());
        }
        setLock(h, left, new AccessLock(Optional.of(FAC_TEST), List.of(), LockMode.KEY_ONLY, 5));
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        useBlockWithItem(h, player, right.below(2), ItemStack.EMPTY);
        h.assertFalse(isOpen(h, right), "a locked shutter opened with no key");
        useBlockWithItem(h, player, right.below(2), key());
        for (BlockPos top : List.of(left, right)) {
            for (int i = 0; i <= 2; i++) h.assertTrue(isOpen(h, top.below(i)), "part of the row stayed shut: " + top.below(i));
        }
        h.succeed();
    }

    /** Mobs go round whatever stands in their way: no block they would bump into counts as open floor to them. */
    @GameTest(template = "gametest/empty")
    public static void mobsGoRound(GameTestHelper h) {
        // Flat on a wall, with room to walk past.
        Set<Block> flat = Set.of(FacilityBlocks.KEYCARD_READER.get(), FacilityBlocks.EMERGENCY_EXIT_BUTTON.get());
        for (Block block : BuiltInRegistries.BLOCK) {
            if (!BuiltInRegistries.BLOCK.getKey(block).getNamespace().equals(ApocFacility.MODID) || flat.contains(block)) continue;
            if (block instanceof BankBlock) continue;                       // they walk up it: WildBlockGameTests
            BlockState state = block.defaultBlockState();
            if (state.getCollisionShape(h.getLevel(), BlockPos.ZERO).isEmpty()) continue;
            h.assertFalse(state.isPathfindable(PathComputationType.LAND), "mobs would walk into " + block);
        }
        h.succeed();
    }

    /** Everything the mod has is in a creative mode tab: one of its own, or the operators'. */
    @GameTest(template = "gametest/empty")
    public static void allIsInATab(GameTestHelper h) {
        CreativeModeTab.ItemDisplayParameters all = new CreativeModeTab.ItemDisplayParameters(h.getLevel().enabledFeatures(), true, h.getLevel().registryAccess());
        Set<Item> inTabs = new HashSet<>();
        BuiltInRegistries.CREATIVE_MODE_TAB.entrySet().forEach(e -> {
            if (!e.getKey().location().getNamespace().equals(ApocFacility.MODID) && e.getKey() != CreativeModeTabs.OP_BLOCKS) return;
            e.getValue().buildContents(all);
            e.getValue().getDisplayItems().forEach(stack -> inTabs.add(stack.getItem()));
        });
        for (Item item : BuiltInRegistries.ITEM) {
            if (BuiltInRegistries.ITEM.getKey(item).getNamespace().equals(ApocFacility.MODID)) h.assertTrue(inTabs.contains(item), item + " is in no tab");
        }
        h.succeed();
    }

    /** One sandbag goes down as one, which is what it drops. */
    @GameTest(template = "gametest/empty")
    public static void oneSandbagAtATime(GameTestHelper h) {
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        ItemStack bags = new ItemStack(MilitaryBlocks.SANDBAG.get());
        BlockPos floor = h.absolutePos(new BlockPos(1, 2, 1));
        h.getLevel().setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        player.setItemInHand(InteractionHand.MAIN_HAND, bags);
        bags.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(floor).add(0, 0.5, 0), Direction.UP, floor, false)));
        BlockState placed = h.getLevel().getBlockState(floor.above());
        h.assertTrue(placed.is(MilitaryBlocks.SANDBAG.get()) && placed.getValue(SandbagBlock.LAYERS) == 1, "one sandbag went down as " + placed);
        h.succeed();
    }

    private static ItemStack key() {
        ItemStack key = new ItemStack(FacilityItems.STOREROOM_KEY.get());
        FacilityItems.setCredential(key, Optional.of(FAC_TEST), List.of());
        return key;
    }

    private static boolean isOpen(GameTestHelper h, BlockPos pos) {
        return h.getBlockState(pos).getValue(BlockStateProperties.OPEN);
    }

    private static void placeDoor(GameTestHelper h, BlockPos lowerPos, SecurityDoorBlock door, Direction facing) {
        BlockState lower = door.defaultBlockState()
                .setValue(DoorBlock.FACING, facing)
                .setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER);
        BlockState upper = door.defaultBlockState()
                .setValue(DoorBlock.FACING, facing)
                .setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER);
        h.setBlock(lowerPos, lower);
        h.setBlock(lowerPos.above(), upper);
    }

    private static void setLock(GameTestHelper h, BlockPos relPos, AccessLock lock) {
        BlockPos abs = h.absolutePos(relPos);
        SecurityLockBlockEntity be = (SecurityLockBlockEntity) h.getLevel().getBlockEntity(abs);
        if (be == null) throw new IllegalStateException("Missing SecurityLockBlockEntity at " + relPos);
        be.setLock(lock);
    }

    private static void useBlockWithItem(GameTestHelper h, Player player, BlockPos relPos, ItemStack stack) {
        BlockPos abs = h.absolutePos(relPos);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(abs), Direction.NORTH, abs, false);
        BlockState state = h.getLevel().getBlockState(abs);
        var res = state.useItemOn(stack, h.getLevel(), player, InteractionHand.MAIN_HAND, hit);
        if (!res.consumesAction()) {
            state.useWithoutItem(h.getLevel(), player, hit);
        }
    }
}
