package dev.apoc.fx.gametest;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apoc.fx.ApocFx;
import dev.apoc.fx.Atmosphere;
import dev.apoc.fx.AtmosphereOptions;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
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
}
