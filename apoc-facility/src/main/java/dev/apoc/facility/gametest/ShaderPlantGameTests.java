package dev.apoc.facility.gametest;

import com.google.gson.JsonParser;
import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.kit.PlantBlock;
import dev.apoc.facility.land.LandBlocks;
import dev.apoc.facility.manor.ManorBlocks;
import dev.apoc.facility.sea.SeaBlocks;
import dev.apoc.facility.stop.StopBlocks;
import dev.apoc.facility.town.TownBlocks;
import dev.apoc.facility.wild.WildBlocks;
import dev.apoc.fx.shader.ShaderBlocks;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Our plants in the wind of a shader pack, and our lights whose colour it does not know. */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class ShaderPlantGameTests {
    /** What lies flat on the ground no wind moves, nor ice. */
    private static final Set<Block> STILL = Set.of(TownBlocks.MOSS_CARPET_PATCH.get(), TownBlocks.LEAF_LITTER.get(), LandBlocks.ASH_COVER.get(), LandBlocks.TWIGS.get(), WildBlocks.ICICLES.get(), WildBlocks.LOOSE_HAY.get(), StopBlocks.FALLEN_PETALS.get());

    /** To a shader pack the fuel is one of the blue lights it knows: else its light would be a torch's there. */
    @GameTest(template = "gametest/empty")
    public static void theFuelIsBlueToAShaderPack(GameTestHelper h) throws IOException {
        ShaderBlocks blocks = new ShaderBlocks();
        try (var in = new InputStreamReader(ApocFacility.class.getResourceAsStream("/assets/apoc_facility/apoc_fx/shader_blocks/lights.json"), StandardCharsets.UTF_8)) {
            List<String> wrong = blocks.add(JsonParser.parseReader(in).getAsJsonObject());
            h.assertTrue(wrong.isEmpty(), "lines of no use: " + wrong);
        }
        h.assertTrue(blocks.as(SeaBlocks.FUEL_LATTICE.get().defaultBlockState()) == Blocks.SOUL_LANTERN.defaultBlockState(), "it is told as " + blocks.as(SeaBlocks.FUEL_LATTICE.get().defaultBlockState()));
        h.succeed();
    }

    @GameTest(template = "gametest/empty")
    public static void everyPlantSwaysAsOneOfVanillas(GameTestHelper h) throws IOException {
        ShaderBlocks blocks = new ShaderBlocks();
        try (var in = new InputStreamReader(ApocFacility.class.getResourceAsStream("/assets/apoc_facility/apoc_fx/shader_blocks/plants.json"), StandardCharsets.UTF_8)) {
            List<String> wrong = blocks.add(JsonParser.parseReader(in).getAsJsonObject());
            h.assertTrue(wrong.isEmpty(), "lines of no use: " + wrong);
        }
        List<Block> left = new ArrayList<>(), moved = new ArrayList<>();
        for (Block block : BuiltInRegistries.BLOCK) {
            if (!BuiltInRegistries.BLOCK.getKey(block).getNamespace().equals(ApocFacility.MODID)) continue;
            boolean sways = block instanceof PlantBlock || block instanceof DoublePlantBlock || block instanceof LeavesBlock || block instanceof VineBlock || block == TownBlocks.SILVER_GRASS.get()
                    || block == ManorBlocks.MANOR_CURTAIN.get() || block == ManorBlocks.MANOR_SCROLL.get();
            boolean all = block.getStateDefinition().getPossibleStates().stream().allMatch(s -> blocks.as(s) != null);
            if (sways && !all && !STILL.contains(block)) left.add(block);
            if (all && (!sways || STILL.contains(block))) moved.add(block);
        }
        h.assertTrue(left.isEmpty(), "stand still under a shader pack, being in no line of shader_blocks/plants.json: " + left);
        h.assertTrue(moved.isEmpty(), "sway though they should stand still: " + moved);
        h.assertTrue(blocks.as(ManorBlocks.MANOR_ROSE.get().defaultBlockState()) == Blocks.SHORT_GRASS.defaultBlockState(), "the rose is not rooted");
        for (Block hanging : List.of(ManorBlocks.MANOR_CURTAIN.get(), ManorBlocks.MANOR_SCROLL.get()))
            h.assertTrue(blocks.as(hanging.defaultBlockState()) == Blocks.OAK_LEAVES.defaultBlockState(), hanging + " does not sway as one");
        var reeds = LandBlocks.DEAD_REEDS.get().defaultBlockState();
        for (DoubleBlockHalf half : DoubleBlockHalf.values())
            h.assertTrue(blocks.as(reeds.setValue(DoublePlantBlock.HALF, half)) == Blocks.TALL_GRASS.defaultBlockState().setValue(DoublePlantBlock.HALF, half), "the " + half + " half of the reeds is told as another");
        h.succeed();
    }
}
