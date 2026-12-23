package dev.apoc.facility.gametest;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.military.BulkheadDoorBlock;
import dev.apoc.facility.military.HeavyBunkerDoorBlock;
import dev.apoc.facility.military.TentWallBlock;
import dev.apoc.facility.security.AccessLock;
import dev.apoc.facility.security.EmergencyExitButtonBlock;
import dev.apoc.facility.security.KeycardReaderBlock;
import dev.apoc.facility.security.SecurityDoorBlock;
import dev.apoc.facility.security.SecurityLockBlockEntity;
import dev.apoc.facility.security.SecurityShutterBlock;
import dev.apoc.facility.security.SecurityShutterTopBlock;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Shared structure placement, flood-fill containment, walkability, mob breach pathing, and worldgen checks. */
public final class StructureTestHelper {
    private static final TagKey<Block> APOC_BREAKABLE =
            TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath("apoc", "breakable"));

    private StructureTestHelper() {}

    public static Vec3i placeStructure(
            GameTestHelper h, ResourceLocation templateId, BlockPos relOrigin, Block nativeGroundFill) {
        ServerLevel level = h.getLevel();
        StructureTemplate tpl = level.getStructureManager().get(templateId)
                .orElseThrow(() -> new AssertionError("Missing structure template: " + templateId));
        Vec3i size = tpl.getSize();
        h.assertTrue(size.getX() <= 48 && size.getY() <= 48 && size.getZ() <= 48,
                templateId + " exceeds 48x48x48 limit: " + size);

        BlockPos absOrigin = h.absolutePos(relOrigin);
        // Simulate natural terrain under sparse structure_void edges before placing template blocks
        for (int z = 0; z < size.getZ(); z++) {
            for (int x = 0; x < size.getX(); x++) {
                level.setBlock(absOrigin.offset(x, 0, z), nativeGroundFill.defaultBlockState(), Block.UPDATE_CLIENTS);
                for (int y = 1; y < size.getY(); y++) {
                    level.setBlock(absOrigin.offset(x, y, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
        }

        // As the world generation places them: what the template says, no neighbour asked.
        boolean placed = tpl.placeInWorld(level, absOrigin, absOrigin, new StructurePlaceSettings().setKnownShape(true), level.random, Block.UPDATE_CLIENTS);
        h.assertTrue(placed, "Failed to place template " + templateId);
        return size;
    }

    /** The structure is there, and in the set the military ones share: one grid, so that no two lie on each other (#182). */
    public static void assertWorldgenRegistered(GameTestHelper h, ResourceLocation structureId) {
        assertWorldgenRegistered(h, structureId, ApocFacility.id("military"));
    }

    /** Verifies that {@code structureId} is registered and included in {@code structureSetId}. */
    public static void assertWorldgenRegistered(
            GameTestHelper h, ResourceLocation structureId, ResourceLocation structureSetId) {
        HolderLookup.Provider registries = h.getLevel().registryAccess();
        var structure = ResourceKey.create(Registries.STRUCTURE, structureId);
        h.assertTrue(registries.lookupOrThrow(Registries.STRUCTURE).get(structure).isPresent(),
                "Missing worldgen structure registry entry: " + structureId);
        var set = registries.lookupOrThrow(Registries.STRUCTURE_SET)
                .get(ResourceKey.create(Registries.STRUCTURE_SET, structureSetId));
        h.assertTrue(set.isPresent() && set.get().value().structures().stream().anyMatch(e -> e.structure().is(structure)),
                structureId + " is not in the structure set " + structureSetId);
    }

    /** Flood-fills from {@code localSeed}, stopping ONLY at indestructible blocks, asserting the exterior is never touched. */
    public static void assertLockedRoomSealed(
            GameTestHelper h, BlockPos relOrigin, Vec3i size, BlockPos localSeed) {
        ServerLevel level = h.getLevel();
        BlockPos absOrigin = h.absolutePos(relOrigin);
        BlockPos start = absOrigin.offset(localSeed);
        h.assertTrue(level.getBlockState(start).getDestroySpeed(level, start) >= 0f,
                "Locked room seed sits inside indestructible block at " + localSeed);

        Set<BlockPos> visited = new HashSet<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        visited.add(start);
        queue.add(start);

        while (!queue.isEmpty()) {
            BlockPos cur = queue.poll();
            int lx = cur.getX() - absOrigin.getX();
            int ly = cur.getY() - absOrigin.getY();
            int lz = cur.getZ() - absOrigin.getZ();
            h.assertTrue(lx > 0 && lx < size.getX() - 1 && ly > 0 && ly < size.getY() - 1 && lz > 0 && lz < size.getZ() - 1,
                    "Locked room flood escaped bounds at local pos " + lx + "," + ly + "," + lz);

            for (Direction dir : Direction.values()) {
                BlockPos nxt = cur.relative(dir);
                if (visited.contains(nxt)) continue;
                BlockState st = level.getBlockState(nxt);
                if (st.getDestroySpeed(level, nxt) < 0f) {
                    Block blk = st.getBlock();
                    if (!(blk instanceof SecurityDoorBlock
                            || blk instanceof SecurityShutterBlock
                            || blk instanceof SecurityShutterTopBlock
                            || blk instanceof EmergencyExitButtonBlock)) {
                        BlockPos outer = nxt.relative(dir);
                        h.assertTrue(level.getBlockState(outer).getDestroySpeed(level, outer) < 0f,
                                "Single-layer indestructible wall inside locked room at local "
                                        + (nxt.getX() - absOrigin.getX()) + ","
                                        + (nxt.getY() - absOrigin.getY()) + ","
                                        + (nxt.getZ() - absOrigin.getZ()));
                    }
                    continue;
                }
                visited.add(nxt);
                queue.add(nxt);
            }
        }
    }

    /** 2-block-tall player walkability BFS from {@code localStart} reaching all unlocked target positions. */
    public static void assertReachable(
            GameTestHelper h, BlockPos relOrigin, Vec3i size, BlockPos localStart, List<BlockPos> localTargets) {
        ServerLevel level = h.getLevel();
        BlockPos absOrigin = h.absolutePos(relOrigin);
        h.assertTrue(canStandAt(level, absOrigin, size, localStart), "Start pos not standable: " + localStart);

        Set<BlockPos> visited = new HashSet<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        visited.add(localStart);
        queue.add(localStart);

        while (!queue.isEmpty()) {
            BlockPos cur = queue.poll();
            for (Direction dir : Direction.Plane.HORIZONTAL) {
                for (int dy : new int[]{0, 1, -1}) {
                    BlockPos nxt = cur.relative(dir).offset(0, dy, 0);
                    if (visited.contains(nxt) || !canStandAt(level, absOrigin, size, nxt)) continue;
                    if (dy == 1 && !isPassable(level, absOrigin.offset(cur.above(2)))) continue;
                    if (dy == -1 && !isPassable(level, absOrigin.offset(nxt.above(1)))) continue;
                    visited.add(nxt);
                    queue.add(nxt);
                }
            }
        }

        for (BlockPos target : localTargets) {
            h.assertTrue(visited.contains(target), "Target not walkable from entrance: " + target);
        }
    }

    /** Verifies generator front + at least one perpendicular side have clear 1x2 walkable floor tiles. */
    public static void assertGeneratorClearance(
            GameTestHelper h, BlockPos relOrigin, BlockPos localGenPos, Direction front) {
        ServerLevel level = h.getLevel();
        BlockPos absGen = h.absolutePos(relOrigin.offset(localGenPos));
        h.assertTrue(hasStandClearance(level, absGen.relative(front)),
                "Generator front side lacks 1x2 walkable clearance: " + front);
        Direction left = front.getCounterClockWise();
        Direction right = front.getClockWise();
        h.assertTrue(hasStandClearance(level, absGen.relative(left)) || hasStandClearance(level, absGen.relative(right)),
                "Generator needs at least one clear lateral side beside " + localGenPos);
    }

    /**
     * Replaces all mob-breakable barriers ({@code apoc:breakable} + wooden doors/planks/glass) with air, spawns a
     * Zombie outside the gate, and asserts its vanilla pathfinder finds a complete path directly beside the generator.
     */
    public static void assertZombieReachesGenerator(
            GameTestHelper h, BlockPos relOrigin, Vec3i size, BlockPos localOutsideStart, BlockPos localGenPos, Direction front) {
        ServerLevel level = h.getLevel();
        BlockPos absOrigin = h.absolutePos(relOrigin);
        for (int y = 1; y < size.getY(); y++) {
            for (int z = 0; z < size.getZ(); z++) {
                for (int x = 0; x < size.getX(); x++) {
                    BlockPos abs = absOrigin.offset(x, y, z);
                    if (isMobBreakable(level.getBlockState(abs))) {
                        level.setBlock(abs, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                }
            }
        }

        Zombie zombie = EntityType.ZOMBIE.create(level);
        h.assertTrue(zombie != null, "Failed to create Zombie entity for pathfinding check");
        BlockPos absStart = absOrigin.offset(localOutsideStart);
        BlockPos absFront = absOrigin.offset(localGenPos).relative(front);
        zombie.moveTo(Vec3.atBottomCenterOf(absStart), 0f, 0f);
        zombie.setOnGround(true);
        zombie.getNavigation().setCanFloat(true);
        try {
            Path path = zombie.getNavigation().createPath(absFront, 0);
            h.assertTrue(path != null && path.canReach(),
                    "Zombie outside gate " + localOutsideStart + " could not reach generator front " + localGenPos.relative(front)
                            + " (path=" + (path == null ? "null" : "dist=" + path.getDistToTarget()) + ")");
        } finally {
            zombie.discard();
        }
    }

    private static boolean isMobBreakable(BlockState state) {
        return state.is(APOC_BREAKABLE)
                || state.is(BlockTags.WOODEN_DOORS)
                || state.is(BlockTags.WOODEN_TRAPDOORS)
                || state.is(BlockTags.WOODEN_FENCES)
                || state.is(BlockTags.FENCE_GATES)
                || state.is(BlockTags.PLANKS)
                || state.is(Blocks.GLASS)
                || state.is(Blocks.GLASS_PANE);
    }

    private static boolean hasStandClearance(ServerLevel level, BlockPos feet) {
        BlockPos below = feet.below();
        return !level.getBlockState(below).getCollisionShape(level, below).isEmpty()
                && isPassable(level, feet)
                && isPassable(level, feet.above());
    }

    private static boolean canStandAt(ServerLevel level, BlockPos absOrigin, Vec3i size, BlockPos local) {
        if (local.getX() < 0 || local.getX() >= size.getX()
                || local.getY() <= 0 || local.getY() + 1 >= size.getY()
                || local.getZ() < 0 || local.getZ() >= size.getZ()) {
            return false;
        }
        return hasStandClearance(level, absOrigin.offset(local));
    }

    private static boolean isPassable(ServerLevel level, BlockPos abs) {
        BlockState state = level.getBlockState(abs);
        if (state.getBlock() instanceof TentWallBlock && state.getValue(TentWallBlock.OPEN)) {
            return true;
        }
        if (state.getBlock() instanceof HeavyBunkerDoorBlock) {
            return true;
        }
        // Part of one does not open.
        if (state.getBlock() instanceof BulkheadDoorBlock door && door.isWhole(level, abs, state)) {
            return true;
        }
        if (state.getBlock() instanceof DoorBlock door
                && !(door instanceof SecurityDoorBlock)
                && door.type().canOpenByHand()) {
            return true;
        }
        return state.getCollisionShape(level, abs).isEmpty();
    }

    public static void assertLockedDoorAndExitWork(
            GameTestHelper h, BlockPos relOrigin, BlockPos localDoor, BlockPos localExit,
            Item validCredential, Item wrongCredential, boolean useReader, BlockPos localReader) {
        BlockPos doorRel = relOrigin.offset(localDoor);
        BlockPos exitRel = relOrigin.offset(localExit);
        BlockPos interactRel = useReader ? relOrigin.offset(localReader) : doorRel;

        BlockState doorState = h.getBlockState(doorRel);
        h.assertTrue(doorState.getBlock() instanceof SecurityDoorBlock, "Missing security door at " + localDoor);
        h.assertFalse(doorState.getValue(DoorBlock.OPEN), "Template door must be stored closed at " + localDoor);

        if (h.getLevel().getBlockEntity(h.absolutePos(interactRel)) instanceof SecurityLockBlockEntity lockBe) {
            AccessLock lock = lockBe.lock();
            h.assertTrue(lock.isLocked(), "Template lock block must carry a configured lock at " + interactRel);
            h.assertTrue(lock.facilityId().isEmpty(), "Template lock should use category, not fixed facilityId");
        } else {
            throw new AssertionError("Missing SecurityLockBlockEntity at " + interactRel);
        }

        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        useBlock(h, player, interactRel, new ItemStack(wrongCredential));
        h.assertFalse(h.getBlockState(doorRel).getValue(DoorBlock.OPEN), "Wrong credential must not unlock door");

        useBlock(h, player, interactRel, new ItemStack(validCredential));
        h.assertTrue(h.getBlockState(doorRel).getValue(DoorBlock.OPEN), "Valid credential failed to unlock door");
        if (useReader) {
            h.assertTrue(h.getBlockState(interactRel).getValue(KeycardReaderBlock.STATUS) == KeycardReaderBlock.Status.UNLOCKED,
                    "Reader did not switch to UNLOCKED");
        }

        BlockPos absDoor = h.absolutePos(doorRel);
        BlockPos absUpper = absDoor.above();
        h.getLevel().setBlock(absDoor, h.getLevel().getBlockState(absDoor).setValue(BlockStateProperties.OPEN, false), Block.UPDATE_ALL);
        h.getLevel().setBlock(absUpper, h.getLevel().getBlockState(absUpper).setValue(BlockStateProperties.OPEN, false), Block.UPDATE_ALL);

        useBlock(h, player, exitRel, ItemStack.EMPTY);
        h.assertTrue(h.getBlockState(doorRel).getValue(DoorBlock.OPEN), "Emergency exit button did not open nearest gate");
    }

    private static void useBlock(GameTestHelper h, Player player, BlockPos relPos, ItemStack stack) {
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
