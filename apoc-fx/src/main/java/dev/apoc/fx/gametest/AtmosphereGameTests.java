package dev.apoc.fx.gametest;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apoc.fx.ApocFx;
import dev.apoc.fx.Atmosphere;
import dev.apoc.fx.AtmosphereOptions;
import dev.apoc.fx.atmosphere.Indoors;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The atmosphere's server side: what it sends to whom, and its command. */
@GameTestHolder(ApocFx.MODID)
@PrefixGameTestTemplate(false)
public final class AtmosphereGameTests {
    private static final String EMPTY = "gametest/empty";
    private static final ResourceLocation SOURCE = ApocFx.id("test"), PROFILE = ApocFx.id("gametest/ash_storm");

    /** A client without apoc-fx (a vanilla client, a mock player) is sent nothing, and the call says so. */
    @SuppressWarnings("removal")
    @GameTest(template = EMPTY)
    public static void clientsWithoutFxAreSkipped(GameTestHelper h) {
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        AtmosphereOptions options = AtmosphereOptions.NONE.withWindDirection(90).withWindSpeed(8).withHazeToward(100, -40);
        h.assertFalse(Atmosphere.set(player, SOURCE, PROFILE, 1, 20), "set reached a client without apoc-fx");
        h.assertFalse(Atmosphere.set(player, SOURCE, PROFILE, 1, 20, 5, options), "set with options reached a client without apoc-fx");
        h.assertFalse(Atmosphere.strength(player, SOURCE, 0.5f, 20), "strength reached a client without apoc-fx");
        h.assertFalse(Atmosphere.strength(player, SOURCE, 0.5f, 20, options), "strength with options reached a client without apoc-fx");
        h.assertFalse(Atmosphere.clear(player, SOURCE, 20), "clear reached a client without apoc-fx");
        h.assertFalse(Atmosphere.clearAll(player, 20), "clearAll reached a client without apoc-fx");
        h.succeed();
    }

    /** The command needs permission level 2, and reports how many players it reached. */
    @SuppressWarnings("removal")
    @GameTest(template = EMPTY)
    public static void commandNeedsPermissionAndReports(GameTestHelper h) {
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        var dispatcher = h.getLevel().getServer().getCommands().getDispatcher();
        CommandSourceStack op = player.createCommandSourceStack().withPermission(2).withSuppressedOutput();
        CommandSourceStack plain = player.createCommandSourceStack().withPermission(0).withSuppressedOutput();
        try {
            int reached = dispatcher.execute("apoc_fx atmosphere set @s apoc_fx:test apoc_fx:gametest/ash_storm 0.8 40 3", op);
            h.assertTrue(reached == 0, "a mock player has no apoc-fx, yet the command reached " + reached);
            dispatcher.execute("apoc_fx atmosphere strength @s apoc_fx:test 0.2 20", op);
            dispatcher.execute("apoc_fx atmosphere clear @s apoc_fx:test 10", op);
            dispatcher.execute("apoc_fx atmosphere clear @s", op);
        } catch (CommandSyntaxException e) {
            h.fail("the command failed: " + e.getMessage());
            return;
        }
        boolean refused = false;
        try {
            dispatcher.execute("apoc_fx atmosphere clear @s", plain);
        } catch (CommandSyntaxException e) {
            refused = true;
        }
        h.assertTrue(refused, "the command ran without permission");
        h.succeed();
    }

    /** Under trees the haze is as thick as in the open, dark as it is there; with a roof as well, over the trees or under them, it thins. */
    @GameTest(template = EMPTY, skyAccess = true)
    public static void hazeThinsUnderARoofAndNotUnderTrees(GameTestHelper h) {
        BlockPos eye = new BlockPos(1, 1, 1), low = eye.above(), high = eye.above(2);
        BlockState leaves = Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true), log = Blocks.OAK_LOG.defaultBlockState();
        BlockState planks = Blocks.OAK_PLANKS.defaultBlockState(), web = Blocks.COBWEB.defaultBlockState();
        for (BlockPos p : BlockPos.betweenClosed(0, 1, 0, 2, 3, 2)) if (!p.equals(eye)) h.setBlock(p, leaves);
        var sequence = h.startSequence();
        // What is overhead, the lower block first. A web is no tree and lets the rain through, as a bare branch does.
        for (BlockState[] over : new BlockState[][] {{leaves, leaves}, {leaves, log}, {web, leaves}, {leaves, planks}, {planks, leaves}}) {
            boolean roof = over[0] == planks || over[1] == planks;
            sequence.thenExecute(() -> {
                h.setBlock(low, over[0]);
                h.setBlock(high, over[1]);
            }).thenWaitUntil(() -> {
                float indoors = Indoors.byLight(h.getLevel(), h.absolutePos(eye));
                h.assertTrue(indoors > 0, "it is as light under " + over[0] + " and " + over[1] + " as in the open");
                h.assertValueEqual(Indoors.forHaze(h.getLevel(), h.absolutePos(eye)), roof ? indoors : 0, "indoors to the haze under " + over[0] + " and " + over[1]);
            });
        }
        sequence.thenSucceed();
    }
}
