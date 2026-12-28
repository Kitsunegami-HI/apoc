package dev.apoc.facility.kit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.apoc.facility.ApocFacility;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.TreeSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.AirBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import org.junit.jupiter.api.Test;

/**
 * {@code tools/structures/water.json}, by which the ships' scripts know what water does to a block: {@code holds} it in its
 * cell, {@code washes} away, or {@code stops} it. Written by this very test where the environment has {@code APOC_WRITE_WATER=1};
 * after that only what the file says is looked at: a new block is wanting there until somebody builds a ship with it.
 */
class WaterTableTest {
    private static final Path FILE = Path.of(System.getProperty("apoc.resources")).resolve("../../../../tools/structures/water.json").normalize();
    private static final List<String> SORTS = List.of("holds", "washes", "stops");

    /** As {@code FlowingFluid.canHoldFluid} has it. A door never lets water in, not even an open one of vanilla's make. */
    private static Optional<String> sort(Block block) {
        if (block instanceof AirBlock || block instanceof LiquidBlock) return Optional.empty();
        if (block.defaultBlockState().hasProperty(BlockStateProperties.WATERLOGGED)) return Optional.of("holds");
        return Optional.of(block.getStateDefinition().getPossibleStates().stream().allMatch(state -> stops(block, state)) ? "stops" : "washes");
    }

    private static boolean stops(Block block, BlockState state) {
        if (block instanceof LiquidBlockContainer container) return !container.canPlaceLiquid(null, EmptyBlockGetter.INSTANCE, BlockPos.ZERO, state, Fluids.WATER);
        return block instanceof DoorBlock || state.blocksMotion();
    }

    @Test
    void saysWhatWaterDoes() throws IOException {
        if ("1".equals(System.getenv("APOC_WRITE_WATER"))) write();
        JsonObject file = JsonParser.parseString(Files.readString(FILE)).getAsJsonObject();
        for (String mod : file.keySet()) {
            JsonObject sorts = file.getAsJsonObject(mod);
            assertFalse(sorts.isEmpty(), mod);
            for (String sort : sorts.keySet()) {
                for (JsonElement name : sorts.getAsJsonArray(sort)) {
                    ResourceLocation id = ResourceLocation.fromNamespaceAndPath(mod, name.getAsString());
                    assertEquals(Optional.of(sort), BuiltInRegistries.BLOCK.getOptional(id).flatMap(WaterTableTest::sort), id + ": what water.json says it does with water is not so");
                }
            }
        }
    }

    /** Of vanilla's blocks, of which there will be no more, those that stop water are left out. */
    private static void write() throws IOException {
        JsonObject file = new JsonObject();
        for (String mod : List.of("minecraft", ApocFacility.MODID)) {
            JsonObject sorts = new JsonObject();
            for (String sort : SORTS) {
                if (mod.equals("minecraft") && sort.equals("stops")) continue;
                TreeSet<String> names = new TreeSet<>();
                for (Block block : BuiltInRegistries.BLOCK) {
                    ResourceLocation id = BuiltInRegistries.BLOCK.getKey(block);
                    if (id.getNamespace().equals(mod) && sort(block).filter(sort::equals).isPresent()) names.add(id.getPath());
                }
                JsonArray array = new JsonArray();
                names.forEach(array::add);
                sorts.add(sort, array);
            }
            file.add(mod, sorts);
        }
        Files.writeString(FILE, new GsonBuilder().setPrettyPrinting().create().toJson(file) + "\n");
    }
}
