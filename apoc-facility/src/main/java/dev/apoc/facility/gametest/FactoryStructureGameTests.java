package dev.apoc.facility.gametest;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityItems;
import dev.apoc.facility.security.SecurityDoorBlock;
import dev.apoc.facility.worldgen.LevelGroundStructure;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorList;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The small factories: {@code town_workshop} (T1) and {@code relay_substation} (T2). That they are registered, how many
 * containers and markers they have, that the locked room is sealed and its door works, and that one gets everywhere on foot
 * or by what there is to climb.
 */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class FactoryStructureGameTests {
    private static final String EMPTY = "gametest/empty", AREA = "gametest/empty_48", BATCH = "factory";
    private static final int FAST_FLAGS = Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
    private static final List<String> FACTORY_STRUCTURES = List.of(
            "town_workshop", "relay_substation");

    private FactoryStructureGameTests() {}

    /** They are in {@code apoc_facility:military}, and have neither a desert nor a ruined version. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void factoryStructuresRegisteredWithoutDesertOrRuins(GameTestHelper h) {
        RegistryAccess registries = h.getLevel().registryAccess();
        var structures = registries.registryOrThrow(Registries.STRUCTURE);
        var pools = registries.registryOrThrow(Registries.TEMPLATE_POOL);
        var ops = RegistryOps.create(JsonOps.INSTANCE, registries);

        for (String name : FACTORY_STRUCTURES) {
            StructureTestHelper.assertWorldgenRegistered(h, ApocFacility.id(name), ApocFacility.id("military"));
            Structure s = structures.get(ApocFacility.id(name));
            h.assertTrue(s instanceof LevelGroundStructure, name + " is not a LevelGroundStructure");
            h.assertFalse(structures.containsKey(ApocFacility.id(name + "_desert")),
                    name + " must not have a desert variant");
            h.assertTrue(pools.keySet().stream().noneMatch(id ->
                    id.getNamespace().equals(ApocFacility.MODID) && id.getPath().startsWith(name + "/ruined")),
                    name + " must not register ruined template pools");

            JsonObject encoded = LevelGroundStructure.CODEC.codec().encodeStart(ops, (LevelGroundStructure) s)
                    .getOrThrow().getAsJsonObject();
            h.assertFalse(encoded.has("pool_aliases"), name + " must not define pool_aliases");
        }
        assertSpawnMarkers(h, "town_workshop", 2);
        assertSpawnMarkers(h, "relay_substation", 3);
        h.succeed();
    }

    @GameTest(template = AREA, batch = BATCH, timeoutTicks = 200)
    public static void townWorkshopValidates(GameTestHelper h) {
        BlockPos relOrigin = new BlockPos(1, 1, 1);
        Vec3i size = StructureTestHelper.placeStructure(h, ApocFacility.id("town_workshop/main"), relOrigin, Blocks.GRASS_BLOCK);
        ServerLevel level = h.getLevel();
        BlockPos absOrigin = h.absolutePos(relOrigin);

        int[] counts = scanBlocks(level, absOrigin, size);
        h.assertTrue(counts[0] == 12, "town_workshop expected 12 containers, got " + counts[0]);
        h.assertTrue(counts[1] == 0, "town_workshop expected 0 security doors, got " + counts[1]);
        h.assertTrue(counts[2] == 0, "town_workshop had leftover jigsaw blocks: " + counts[2]);

        openHandDoors(level, absOrigin, size);
        StructureTestHelper.assertReachable(h, relOrigin, size, new BlockPos(18, 1, 26), List.of(
                new BlockPos(18, 1, 17),
                new BlockPos(12, 1, 17),
                new BlockPos(10, 1, 10),
                new BlockPos(28, 1, 14),
                new BlockPos(29, 1, 11),
                new BlockPos(20, 1, 4),
                new BlockPos(18, 6, 9),
                new BlockPos(26, 6, 10)));
        h.succeed();
    }

    @GameTest(template = AREA, batch = BATCH, timeoutTicks = 200)
    public static void relaySubstationValidates(GameTestHelper h) {
        BlockPos relOrigin = new BlockPos(1, 1, 1);
        Vec3i size = StructureTestHelper.placeStructure(h, ApocFacility.id("relay_substation/main"), relOrigin, Blocks.GRASS_BLOCK);
        ServerLevel level = h.getLevel();
        BlockPos absOrigin = h.absolutePos(relOrigin);

        int[] counts = scanBlocks(level, absOrigin, size);
        h.assertTrue(counts[0] == 20, "relay_substation expected 20 containers, got " + counts[0]);
        h.assertTrue(counts[1] == 1, "relay_substation expected 1 security door, got " + counts[1]);
        h.assertTrue(counts[2] == 0, "relay_substation had leftover jigsaw blocks: " + counts[2]);

        // The template begins two layers under the ground.
        StructureTestHelper.assertLockedRoomSealed(h, relOrigin, size, new BlockPos(31, 3, 13));
        StructureTestHelper.assertLockedDoorAndExitWork(
                h, relOrigin, new BlockPos(31, 3, 16), new BlockPos(30, 4, 14),
                FacilityItems.STOREROOM_KEY.get(), FacilityItems.ARMORY_KEY.get(), false, null);

        openHandDoors(level, absOrigin, size);
        StructureTestHelper.assertReachable(h, relOrigin, size, new BlockPos(22, 3, 35), List.of(
                new BlockPos(22, 3, 28),
                new BlockPos(13, 3, 18),
                new BlockPos(41, 3, 27),
                new BlockPos(31, 3, 17),
                new BlockPos(30, 3, 22),
                new BlockPos(36, 3, 12),
                new BlockPos(34, 8, 13),
                new BlockPos(33, 8, 20),
                new BlockPos(36, 8, 21)));
        assertClimbs(h, relOrigin, new BlockPos(40, 3, 12), Direction.WEST, new BlockPos(38, 8, 12));      // the ivy, in at the broken pane of the control room
        assertClimbs(h, relOrigin, new BlockPos(40, 3, 22), Direction.WEST, new BlockPos(38, 13, 22));     // the ladder to the roof
        h.succeed();
    }

    /** A player who stands at {@code from} and only keeps walking that way gets to {@code to}, or higher over it. */
    private static void assertClimbs(GameTestHelper h, BlockPos relOrigin, BlockPos from, Direction way, BlockPos to) {
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        Vec3 start = Vec3.atBottomCenterOf(h.absolutePos(relOrigin.offset(from)));
        BlockPos goal = h.absolutePos(relOrigin.offset(to));
        player.moveTo(start.x, start.y, start.z, way.toYRot(), 0);
        for (int tick = 0; tick < 200; tick++) {
            BlockPos at = player.blockPosition();
            if (at.getX() == goal.getX() && at.getZ() == goal.getZ() && at.getY() >= goal.getY()) return;
            player.travel(new Vec3(0, 0, .98));
        }
        h.fail("one does not climb from " + from + " to " + to + ", but stays at " + player.position().subtract(Vec3.atLowerCornerOf(h.absolutePos(relOrigin))), from);
    }

    /** Returns {@code [containers, securityDoors, jigsawBlocks]}. */
    private static int[] scanBlocks(ServerLevel level, BlockPos absOrigin, Vec3i size) {
        int containers = 0, secDoors = 0, jigsaws = 0;
        for (BlockPos p : BlockPos.betweenClosed(absOrigin, absOrigin.offset(size.getX() - 1, size.getY() - 1, size.getZ() - 1))) {
            BlockState st = level.getBlockState(p);
            if (KeycardGameTests.isContainer(st)) containers++;
            if (st.getBlock() instanceof SecurityDoorBlock
                    && st.getValue(DoorBlock.HALF) == net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER) {
                secDoors++;
            }
            if (st.is(Blocks.JIGSAW)) jigsaws++;
        }
        return new int[]{containers, secDoors, jigsaws};
    }

    /** Counts raid's spawn markers in the processor list of a building of one template. */
    private static void assertSpawnMarkers(GameTestHelper h, String name, int expected) {
        StructureProcessorList list = h.getLevel().registryAccess().registryOrThrow(Registries.PROCESSOR_LIST).get(ApocFacility.id(name));
        h.assertTrue(list != null, "no processor list " + name);
        int markers = 0;
        for (StructureProcessor processor : list.list()) {
            JsonObject json = StructureProcessorType.SINGLE_CODEC.encodeStart(JsonOps.INSTANCE, processor).getOrThrow().getAsJsonObject();
            if (!json.get("processor_type").getAsString().equals("apoc_facility:other_mods")) continue;
            for (JsonElement block : json.getAsJsonArray("blocks")) {
                String placed = block.getAsJsonObject().getAsJsonObject("state").get("Name").getAsString();
                h.assertTrue(placed.equals("apoc_raid:spawn_marker"), name + " puts in " + placed);
                markers++;
            }
        }
        h.assertTrue(markers == expected, name + " expected " + expected + " spawn markers, got " + markers);
    }

    private static void openHandDoors(ServerLevel level, BlockPos absOrigin, Vec3i size) {
        BlockState air = Blocks.AIR.defaultBlockState();
        for (BlockPos p : BlockPos.betweenClosed(absOrigin, absOrigin.offset(size.getX() - 1, size.getY() - 1, size.getZ() - 1))) {
            BlockState st = level.getBlockState(p);
            if (st.getBlock() instanceof DoorBlock door
                    && !(st.getBlock() instanceof SecurityDoorBlock)
                    && door.type().canOpenByHand()) {
                level.setBlock(p, air, FAST_FLAGS);
            }
        }
    }
}
