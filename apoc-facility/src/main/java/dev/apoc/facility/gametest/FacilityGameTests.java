package dev.apoc.facility.gametest;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityBlocks;
import dev.apoc.facility.FacilityItems;
import dev.apoc.facility.security.AccessLock;
import dev.apoc.facility.security.KeycardReaderBlock;
import dev.apoc.facility.security.LockMode;
import dev.apoc.facility.security.SecurityDoorBlock;
import dev.apoc.facility.security.SecurityLockBlockEntity;
import dev.apoc.facility.security.SecurityShutterBlock;
import dev.apoc.facility.security.SecurityShutterTopBlock;
import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.lib.event.SurgeEvent;
import dev.apoc.lib.region.SurgePhase;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.material.PushReaction;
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
        setLock(h, lowerPos, new AccessLock(Optional.of(FAC_TEST), List.of(), LockMode.KEY_ONLY, 5, true));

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

    @GameTest(template = "gametest/empty")
    public static void keycardReaderAndEmergencyExitWork(GameTestHelper h) {
        BlockPos doorPos = new BlockPos(3, 2, 2);
        BlockPos readerPos = new BlockPos(2, 3, 2);
        BlockPos exitPos = new BlockPos(4, 3, 2);
        placeDoor(h, doorPos, FacilityBlocks.BLAST_AIRLOCK_DOOR.get(), Direction.NORTH);
        h.setBlock(readerPos, FacilityBlocks.KEYCARD_READER.get().defaultBlockState().setValue(KeycardReaderBlock.FACING, Direction.NORTH));
        h.setBlock(exitPos, FacilityBlocks.EMERGENCY_EXIT_BUTTON.get());
        setLock(h, readerPos, new AccessLock(Optional.of(FAC_TEST), List.of(CAT_MIL), LockMode.KEYCARD_ONLY, 0, true));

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

        // Close door manually via system and test unconditional emergency exit button
        BlockPos absDoor = h.absolutePos(doorPos);
        ((SecurityDoorBlock) FacilityBlocks.BLAST_AIRLOCK_DOOR.get()).closeFromSystem(h.getLevel(), absDoor, h.getBlockState(doorPos));
        h.assertFalse(h.getBlockState(doorPos).getValue(DoorBlock.OPEN), "door should be closed before exit test");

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
        setLock(h, readerPos, new AccessLock(Optional.of(FAC_TEST), List.of(), LockMode.KEYCARD_ONLY, 0, true));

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

    @GameTest(template = "gametest/empty")
    public static void surgeAftermathRelocksOpenDoor(GameTestHelper h) {
        BlockPos doorPos = new BlockPos(2, 2, 2);
        placeDoor(h, doorPos, FacilityBlocks.VAULT_STEEL_DOOR.get(), Direction.NORTH);
        setLock(h, doorPos, new AccessLock(Optional.of(FAC_TEST), List.of(), LockMode.KEY_ONLY, 0, true));

        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        ItemStack key = new ItemStack(FacilityItems.STOREROOM_KEY.get());
        FacilityItems.setCredential(key, Optional.of(FAC_TEST), List.of());
        useBlockWithItem(h, player, doorPos, key);
        h.assertTrue(h.getBlockState(doorPos).getValue(DoorBlock.OPEN), "door should open before surge test");

        NeoForge.EVENT_BUS.post(new SurgeEvent.PhaseChanged(h.getLevel().getServer(), SurgePhase.EBB, SurgePhase.AFTERMATH, 1));
        h.assertFalse(h.getBlockState(doorPos).getValue(DoorBlock.OPEN), "surge AFTERMATH must auto-close and relock door");
        h.succeed();
    }

    @GameTest(template = "gametest/empty")
    public static void securityShutterOpensSlats(GameTestHelper h) {
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        BlockPos topPos = new BlockPos(4, 4, 3);
        BlockPos slat1 = new BlockPos(4, 3, 3);
        BlockPos slat2 = new BlockPos(4, 2, 3);
        h.setBlock(topPos, FacilityBlocks.SECURITY_SHUTTER_TOP.get());
        h.setBlock(slat1, FacilityBlocks.SECURITY_SHUTTER.get());
        h.setBlock(slat2, FacilityBlocks.SECURITY_SHUTTER.get());
        setLock(h, topPos, new AccessLock(Optional.of(FAC_TEST), List.of(), LockMode.KEY_ONLY, 5, true));
        ItemStack shutterKey = new ItemStack(FacilityItems.STOREROOM_KEY.get());
        FacilityItems.setCredential(shutterKey, Optional.of(FAC_TEST), List.of());
        useBlockWithItem(h, player, topPos, shutterKey);
        h.assertTrue(h.getBlockState(topPos).getValue(SecurityShutterTopBlock.OPEN), "shutter top should open");
        h.assertTrue(h.getBlockState(slat1).getValue(SecurityShutterBlock.OPEN), "shutter slat 1 should open");
        h.assertTrue(h.getBlockState(slat2).getValue(SecurityShutterBlock.OPEN), "shutter slat 2 should open");
        h.succeed();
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
