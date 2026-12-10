package dev.apoc.facility.gametest;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.military.MilitaryBlocks;
import dev.apoc.facility.military.PowerState;
import dev.apoc.facility.worldgen.RuinProcessor;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Buildings made ruins of as they are generated ({@link RuinProcessor}). */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class RuinGameTests {
    private static final String AREA = "gametest/empty_48", BATCH = "structures";
    private static final BlockPos ORIGIN = new BlockPos(0, 1, 0);

    private RuinGameTests() {}

    @GameTest(template = AREA, batch = BATCH)
    public static void theWatchOutpostRuined(GameTestHelper h) {
        for (String variant : List.of("woodland", "desert")) ruin(h, "watch_outpost/" + variant, new BlockPos(13, 2, 9), 12);
        h.succeed();
    }

    @GameTest(template = AREA, batch = BATCH)
    public static void theRoadOutpostRuined(GameTestHelper h) {
        for (String variant : List.of("woodland", "desert")) ruin(h, "road_outpost/" + variant, new BlockPos(18, 2, 12), 20);
        h.succeed();
    }

    @GameTest(template = AREA, batch = BATCH)
    public static void theSmallCampRuined(GameTestHelper h) {
        for (String variant : List.of("woodland", "desert")) ruin(h, "small_camp/" + variant, new BlockPos(20, 2, 17), 20);
        h.succeed();
    }

    @GameTest(template = AREA, batch = BATCH)
    public static void theStrongpointRuined(GameTestHelper h) {
        for (String variant : List.of("woodland", "desert")) ruin(h, "strongpoint/" + variant, new BlockPos(35, 2, 28), 60);
        h.succeed();
    }

    /**
     * Ruins it four times, each otherwise: what is in its locked room, and what cannot be broken, is as it was, and so
     * are its containers; outside no lamp burns; no door hangs by half; and at least {@code least} blocks are changed.
     */
    private static void ruin(GameTestHelper h, String id, BlockPos inVault, int least) {
        for (int up = 0; up < 4; up++) {
            BlockPos origin = ORIGIN.above(up);
            Map<BlockPos, BlockState> whole = place(h, id, origin, new StructurePlaceSettings(), null);
            Map<BlockPos, BlockState> ruined = place(h, id, origin, new StructurePlaceSettings().addProcessor(new RuinProcessor(3)), null);
            Set<BlockPos> vault = vault(h, whole, inVault);
            int changed = 0;
            for (BlockPos p : whole.keySet()) {
                BlockState was = whole.get(p), is = ruined.get(p);
                boolean kept = vault.contains(p) || was.getDestroySpeed(h.getLevel(), BlockPos.ZERO) < 0 || was.is(MilitaryBlocks.RATION_BOX.get())
                        || was.is(MilitaryBlocks.FIRST_AID_KIT.get()) || was.is(MilitaryBlocks.AMMO_CRATE.get()) || was.is(MilitaryBlocks.EQUIPMENT_CRATE.get());
                if (kept) h.assertTrue(is == was, id + " " + p.toShortString() + " was " + was + " and is " + is);
                else if (is != was) changed++;
                if (!vault.contains(p) && is.hasProperty(PowerState.STATE)) h.assertTrue(is.getValue(PowerState.STATE) != PowerState.ON, id + ": on at " + p + ": " + is);
                if (is.getBlock() instanceof DoorBlock && is.getDestroySpeed(h.getLevel(), BlockPos.ZERO) >= 0) {
                    boolean lower = is.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER;
                    BlockState other = ruined.get(lower ? p.above() : p.below());
                    h.assertTrue(other != null && other.is(is.getBlock()), id + ": half a door at " + p);
                }
            }
            h.assertTrue(changed >= least, id + ": only " + changed + " blocks are changed");
        }
        // Its door still opens, and nothing else gets in.
        place(h, id, ORIGIN, new StructurePlaceSettings().addProcessor(new RuinProcessor(4)), null);
        StructureTestHelper.assertLockedRoomSealed(h, ORIGIN, size(h, id), inVault);
    }

    /** A building is placed a chunk at a time: each time the whole of it must come out the same, whichever way it is turned. */
    @GameTest(template = AREA, batch = BATCH)
    public static void aRuinIsTheSameInEveryChunk(GameTestHelper h) {
        for (Rotation turn : Rotation.values()) {
            BlockPos origin = new BlockPos(24, 1, 24);
            StructurePlaceSettings settings = new StructurePlaceSettings().setRotation(turn).addProcessor(new RuinProcessor(3));
            Map<BlockPos, BlockState> atOnce = place(h, "road_outpost/woodland", origin, settings, null);
            BlockPos a = h.absolutePos(BlockPos.ZERO);
            Map<BlockPos, BlockState> parts = place(h, "road_outpost/woodland", origin, settings.copy(), a.getX() + 24);
            h.assertTrue(parts.equals(atOnce), "turned " + turn + ", placed in two it is not the same");
        }
        h.succeed();
    }

    private static Vec3i size(GameTestHelper h, String id) {
        return template(h, id).getSize();
    }

    private static StructureTemplate template(GameTestHelper h, String id) {
        return h.getLevel().getStructureManager().get(ApocFacility.id(id)).orElseThrow();
    }

    /** Clears the area, places it, in two halves if told where to cut, and tells what is there, by the place from {@code origin}. */
    private static Map<BlockPos, BlockState> place(GameTestHelper h, String id, BlockPos origin, StructurePlaceSettings settings, Integer cut) {
        ServerLevel level = h.getLevel();
        BlockPos low = h.absolutePos(new BlockPos(0, 1, 0)), high = h.absolutePos(new BlockPos(47, 24, 47));
        for (BlockPos p : BlockPos.betweenClosed(low, high)) level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        settings.setKnownShape(true);
        BlockPos at = h.absolutePos(origin);
        StructureTemplate template = template(h, id);
        if (cut == null) {
            template.placeInWorld(level, at, at, settings, RandomSource.create(1), Block.UPDATE_CLIENTS);
        } else {
            BoundingBox west = new BoundingBox(low.getX() - 64, low.getY() - 64, low.getZ() - 64, cut, high.getY() + 64, high.getZ() + 64);
            BoundingBox east = new BoundingBox(cut + 1, low.getY() - 64, low.getZ() - 64, high.getX() + 64, high.getY() + 64, high.getZ() + 64);
            template.placeInWorld(level, at, at, settings.setBoundingBox(west), RandomSource.create(2), Block.UPDATE_CLIENTS);
            template.placeInWorld(level, at, at, settings.setBoundingBox(east), RandomSource.create(3), Block.UPDATE_CLIENTS);
        }
        Map<BlockPos, BlockState> there = new HashMap<>();
        for (BlockPos p : BlockPos.betweenClosed(low, high)) there.put(p.subtract(at), level.getBlockState(p));
        return there;
    }

    /** The locked room round {@code inside}: what is within unbreakable blocks with it. */
    private static Set<BlockPos> vault(GameTestHelper h, Map<BlockPos, BlockState> building, BlockPos inside) {
        Set<BlockPos> room = new HashSet<>(Set.of(inside));
        ArrayDeque<BlockPos> todo = new ArrayDeque<>(room);
        while (!todo.isEmpty()) {
            BlockPos p = todo.remove();
            for (Direction to : Direction.values()) {
                BlockPos next = p.relative(to);
                BlockState state = building.get(next);
                h.assertTrue(state != null, "the locked room is not closed");
                if (state.getDestroySpeed(h.getLevel(), BlockPos.ZERO) >= 0 && room.add(next)) todo.add(next);
            }
        }
        return room;
    }
}
