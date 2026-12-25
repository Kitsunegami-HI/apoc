package dev.apoc.fx.gametest;

import com.google.gson.JsonParser;
import dev.apoc.fx.ApocFx;
import dev.apoc.fx.shader.ShaderBlocks;
import it.unimi.dsi.fastutil.objects.Object2IntLinkedOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** As which block a shader pack takes another: vanilla's stand in for ours here. */
@GameTestHolder(ApocFx.MODID)
@PrefixGameTestTemplate(false)
public final class ShaderBlockGameTests {
    private static final String EMPTY = "gametest/empty";
    private static final BlockState LOWER = Blocks.TALL_GRASS.defaultBlockState(), UPPER = LOWER.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.UPPER);

    @GameTest(template = EMPTY)
    public static void aStateIsToldByTheFirstLineThatFitsAndKeepsWhatBothHave(GameTestHelper h) {
        ShaderBlocks blocks = read(h, """
                {"minecraft:peony[half=upper]": "minecraft:fern", "minecraft:peony": "minecraft:tall_grass", "minecraft:lilac": "minecraft:tall_grass[half=lower]",
                 "minecraft:oak_leaves": "minecraft:birch_leaves"}""");
        BlockState peony = Blocks.PEONY.defaultBlockState(), lilac = Blocks.LILAC.defaultBlockState();
        h.assertTrue(blocks.as(peony.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.UPPER)) == Blocks.FERN.defaultBlockState(), "the first line does not decide");
        h.assertTrue(blocks.as(peony) == LOWER, "a line about some states took them all");
        h.assertTrue(blocks.as(lilac.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.UPPER)) == LOWER, "the half a line names is not kept to");
        BlockState wet = Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.WATERLOGGED, true).setValue(LeavesBlock.DISTANCE, 3);
        h.assertTrue(blocks.as(wet) == Blocks.BIRCH_LEAVES.defaultBlockState().setValue(LeavesBlock.WATERLOGGED, true).setValue(LeavesBlock.DISTANCE, 3), "leaves under water are told as dry ones");
        h.assertTrue(blocks.as(Blocks.STONE.defaultBlockState()) == null, "a block nobody named was told as another");
        h.succeed();
    }

    /** What the pack does not know it cannot tell of ours either, and what it says of a block itself stays. */
    @GameTest(template = EMPTY)
    public static void oursGetTheNumbersOfThoseTheyAreTakenAs(GameTestHelper h) {
        ShaderBlocks blocks = read(h, """
                {"minecraft:peony": "minecraft:tall_grass", "minecraft:lilac": "minecraft:tall_grass", "minecraft:dead_bush": "minecraft:short_grass"}""");
        BlockState peony = Blocks.PEONY.defaultBlockState(), lilac = Blocks.LILAC.defaultBlockState();
        Object2IntMap<BlockState> numbers = new Object2IntLinkedOpenHashMap<>();
        numbers.defaultReturnValue(-1);
        numbers.put(LOWER, 3);
        numbers.put(UPPER, 4);
        numbers.put(lilac, 9);
        h.assertTrue(blocks.number(numbers) == 3, "not three states got a number, but others: " + numbers);
        h.assertTrue(numbers.getInt(peony) == 3 && numbers.getInt(peony.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.UPPER)) == 4, "the halves have the wrong numbers");
        h.assertTrue(numbers.getInt(lilac) == 9, "the pack's own number was overruled");
        h.assertTrue(!numbers.containsKey(Blocks.DEAD_BUSH.defaultBlockState()), "a number came from nowhere");
        h.succeed();
    }

    @GameTest(template = EMPTY)
    public static void aBadLineIsLeftOutAndTheOthersStay(GameTestHelper h) {
        ShaderBlocks blocks = new ShaderBlocks();
        List<String> wrong = blocks.add(JsonParser.parseString("""
                {"minecraft:no_such_block": "minecraft:fern", "minecraft:peony[age=3]": "minecraft:fern", "minecraft:poppy": 3, "minecraft:lilac": "minecraft:fern"}""").getAsJsonObject());
        h.assertTrue(wrong.size() == 3, "wrong are not the three bad lines: " + wrong);
        h.assertTrue(blocks.as(Blocks.LILAC.defaultBlockState()) == Blocks.FERN.defaultBlockState(), "the good line went with them");
        h.succeed();
    }

    private static ShaderBlocks read(GameTestHelper h, String json) {
        ShaderBlocks blocks = new ShaderBlocks();
        List<String> wrong = blocks.add(JsonParser.parseString(json).getAsJsonObject());
        h.assertTrue(wrong.isEmpty(), "good lines refused: " + wrong);
        return blocks;
    }
}
