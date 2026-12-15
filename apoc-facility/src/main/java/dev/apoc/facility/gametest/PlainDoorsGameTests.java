package dev.apoc.facility.gametest;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityItems;
import dev.apoc.facility.security.EmergencyExitButtonBlock;
import dev.apoc.facility.security.SecurityDoorBlock;
import dev.apoc.facility.site.Site;
import dev.apoc.facility.site.SiteKeys;
import dev.apoc.facility.site.Sites;
import dev.apoc.facility.worldgen.PlainDoorsProcessor;
import dev.apoc.facility.worldgen.RuinProcessor;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Key rooms that are rooms like any other in some buildings ({@link PlainDoorsProcessor}). */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class PlainDoorsGameTests {
    private static final String AREA = "gametest/empty_48", BATCH = "structures";
    private static final List<String> KINDS = List.of("watch_outpost", "road_outpost", "small_camp", "strongpoint");
    /** {@link KeycardGameTests#build} puts each of its buildings in a place of its own; from here on they are this class's. */
    private static final int FIRST = 20;

    private PlainDoorsGameTests() {}

    private static PlainDoorsProcessor processor(double chance, String variant) {
        return new PlainDoorsProcessor(chance, (DoorBlock) (variant.equals("desert") ? Blocks.ACACIA_DOOR : Blocks.SPRUCE_DOOR));
    }

    /** The door that wants a key is a plain one, hung like it and shut, the button beside it is gone, and the rest is as it was. */
    @GameTest(template = AREA, batch = BATCH)
    public static void itsDoorIsPlain(GameTestHelper h) {
        for (String kind : KINDS) {
            for (String variant : List.of("woodland", "desert")) {
                String id = kind + "/" + variant;
                BlockPos origin = new BlockPos(0, 1, 0);
                Map<BlockPos, BlockState> whole = RuinGameTests.place(h, id, origin, new StructurePlaceSettings(), null);
                Map<BlockPos, BlockState> plain = RuinGameTests.place(h, id, origin, new StructurePlaceSettings().addProcessor(processor(1, variant)), null);
                int halves = 0, buttons = 0;
                for (BlockPos p : whole.keySet()) {
                    BlockState was = whole.get(p), is = plain.get(p);
                    if (was.getBlock() instanceof SecurityDoorBlock) {
                        halves++;
                        h.assertTrue(is.getBlock() instanceof DoorBlock door && door.type().canOpenByHand(), id + ": no hand opens " + is);
                        h.assertTrue(is.getDestroySpeed(h.getLevel(), p) >= 0, id + ": it cannot be broken: " + is);
                        h.assertTrue(is.getValues().equals(was.getValues()) && !is.getValue(DoorBlock.OPEN), id + ": it was " + was + " and is " + is);
                    } else if (was.getBlock() instanceof EmergencyExitButtonBlock) {
                        buttons++;
                        h.assertTrue(is.isAir(), id + ": the button is " + is);
                    } else {
                        h.assertTrue(is == was, id + ": " + p.toShortString() + " was " + was + " and is " + is);
                    }
                }
                h.assertTrue(halves == 2 && buttons == 1, id + " has " + halves + " halves of doors and " + buttons + " buttons");
            }
        }
        h.succeed();
    }

    /** About as many buildings as the chance says, and never at none or at all. */
    @GameTest(template = "gametest/empty", batch = BATCH)
    public static void asManyAsTheChanceSays(GameTestHelper h) {
        PlainDoorsProcessor some = processor(0.35, "woodland"), none = processor(0, "woodland"), all = processor(1, "woodland");
        int taken = 0;
        for (int x = 0; x < 32; x++) {
            for (int z = 0; z < 32; z++) {
                BlockPos at = new BlockPos(16 * x - 250, 64 + (x + z) % 7, 16 * z - 250);
                if (some.takes(at)) taken++;
                h.assertTrue(some.takes(at) == processor(0.35, "desert").takes(at), "the same place is taken otherwise the next time");
                h.assertTrue(!none.takes(at) && all.takes(at), "a chance of 0 takes one, or of 1 does not");
            }
        }
        h.assertTrue(taken > 280 && taken < 440, taken + " of 1024 are taken");
        h.succeed();
    }

    /** A building is placed a chunk at a time: each time its doors must come out the same, and so must the ruin of it, whichever way it is turned. */
    @GameTest(template = AREA, batch = BATCH)
    public static void itIsTheSameInEveryChunk(GameTestHelper h) {
        BlockPos a = h.absolutePos(BlockPos.ZERO);
        for (Rotation turn : Rotation.values()) {
            for (boolean taken : new boolean[] {true, false}) {
                BlockPos origin = new BlockPos(24, 1, 24);
                for (int up = 0; processor(0.5, "woodland").takes(h.absolutePos(origin)) != taken; up++) {
                    h.assertTrue(up < 10, "ten places are all taken, or none");
                    origin = origin.above();
                }
                StructurePlaceSettings settings = new StructurePlaceSettings().setRotation(turn).addProcessor(processor(0.5, "woodland")).addProcessor(new RuinProcessor(3));
                Map<BlockPos, BlockState> atOnce = RuinGameTests.place(h, "road_outpost/woodland", origin, settings, null);
                Map<BlockPos, BlockState> parts = RuinGameTests.place(h, "road_outpost/woodland", origin, settings.copy(), a.getX() + 24);
                h.assertTrue(parts.equals(atOnce), "turned " + turn + ", placed in two it is not the same");
                h.assertTrue(atOnce.values().stream().noneMatch(s -> s.getBlock() instanceof SecurityDoorBlock) == taken, "turned " + turn + ", its door is not as it should be");
            }
        }
        h.succeed();
    }

    /**
     * Outposts as the world generates them, until there is one of either sort: in the one the room is locked, and its
     * containers hold no keys; in the other nothing is, and as the building has no other locked room there is no key to
     * hold. Given another, its containers hold the key to that, those in the room with the plain door too.
     */
    @GameTest(template = "gametest/empty", batch = BATCH, timeoutTicks = 400)
    public static void aPlainRoomIsLikeAnyOther(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Map<Boolean, BoundingBox> sorts = new HashMap<>();
        for (int nth = FIRST; sorts.size() < 2; nth++) {
            h.assertTrue(nth < FIRST + 30, "thirty outposts are all of one sort: " + sorts.keySet());
            BoundingBox box = KeycardGameTests.build(h, nth, "strongpoint", "strongpoint/woodland", null);
            sorts.put(BlockPos.betweenClosedStream(box).anyMatch(p -> level.getBlockState(p).getBlock() instanceof SecurityDoorBlock), box);
        }

        List<BlockPos> locked = containers(level, sorts.get(true));
        Site site = Sites.at(level, locked.getFirst()).orElseThrow();
        ResourceLocation armory = ApocFacility.id("military_armory"), storage = ApocFacility.id("military_storage");
        List<BlockPos> inRoom = locked.stream().filter(at -> !SiteKeys.locksRound(level, site, at).isEmpty()).toList();
        h.assertTrue(!inRoom.isEmpty() && inRoom.size() < locked.size(), inRoom.size() + " of " + locked.size() + " containers are locked up");
        for (BlockPos at : locked) {
            List<ResourceLocation> keys = SiteKeys.roomsFor(level, site, at);
            h.assertTrue(keys.equals(inRoom.contains(at) ? List.of() : List.of(armory)), "with its door locked, at " + at + " are the keys to " + keys);
        }

        List<BlockPos> open = containers(level, sorts.get(false));
        Site plain = Sites.at(level, open.getFirst()).orElseThrow();
        h.assertTrue(open.size() == locked.size(), open.size() + " containers, not " + locked.size());
        for (BlockPos at : open) {
            h.assertTrue(SiteKeys.locksRound(level, plain, at).isEmpty(), "with its door plain, " + at + " is locked up");
            h.assertTrue(SiteKeys.roomsFor(level, plain, at).isEmpty(), "with no room locked, at " + at + " are keys");
        }
        h.assertTrue(SiteGameTests.keysRolled(level, open.getFirst()).isEmpty(), "with no room locked, a key lies there");

        BlockPos door = new BlockPos(plain.box().minX(), plain.box().maxY(), plain.box().minZ());
        SiteGameTests.hangKeyDoor(level, door, storage);
        try {
            for (BlockPos at : open) {
                h.assertTrue(SiteKeys.roomsFor(level, plain, at).equals(List.of(storage)), "with another room locked, at " + at + " are the keys to " + SiteKeys.roomsFor(level, plain, at));
                List<ItemStack> keys = SiteGameTests.keysRolled(level, at);
                h.assertTrue(!keys.isEmpty() && keys.stream().allMatch(key -> key.is(FacilityItems.STOREROOM_KEY.get())), "with another room locked, at " + at + " lie " + keys);
            }
        } finally {
            // The test world is kept from one run to the next: left there, the door would make this outpost a locked one next time.
            level.setBlock(door, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
        h.succeed();
    }

    private static List<BlockPos> containers(ServerLevel level, BoundingBox box) {
        List<BlockPos> containers = new ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
            if (KeycardGameTests.isContainer(level.getBlockState(p))) containers.add(p.immutable());
        }
        return containers;
    }
}
