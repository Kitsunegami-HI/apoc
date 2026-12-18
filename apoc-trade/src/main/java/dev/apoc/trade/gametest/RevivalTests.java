package dev.apoc.trade.gametest;

import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.RevivalFee;
import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.TradeConfig;
import dev.apoc.trade.revival.RevivalFees;
import dev.apoc.trade.trust.Trust;
import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The revival fee (lib 1.26.0 {@code RevivalFee}; design doc: trade, the revival fee; companions, 倒下、待救和复活): a set sum
 * by how far the infirmary's faction trusts the payer, one for each level, the last for every level past the list; none
 * for an empty list. By default the church's clinic sets it, 3000, 2400, 1800 and 1200.
 */
@GameTestHolder(ApocTrade.MODID)
@PrefixGameTestTemplate(false)
public final class RevivalTests {
    private static final String EMPTY = "gametest/empty";
    /** 500 and 2000 for levels 2 and 3 (a promotion for 3); the faction the test's schedule goes by. */
    private static final ResourceLocation FARM = ApocTrade.id("gametest/farm");

    private RevivalTests() {}

    /** apoc-trade provides the fee, by the config's defaults: the clinic, from 3000 down by 600 a level. */
    @GameTest(template = EMPTY)
    public static void theFeeIsTrades(GameTestHelper h) {
        h.assertTrue(ApocServices.present(RevivalFee.KEY) && RevivalFee.get() == RevivalFees.INSTANCE, "apoc-trade does not provide the revival fee");
        h.assertTrue(RevivalFees.schedule().faction().equals(RevivalFees.CLINIC) && TradeConfig.revivalFaction().equals(RevivalFees.CLINIC),
                "the clinic does not set it: " + RevivalFees.schedule());
        h.assertTrue(TradeConfig.revivalFees().equals(List.of(3000L, 2400L, 1800L, 1200L)), "the fees are " + TradeConfig.revivalFees());
        ServerPlayer player = TestPlayers.join(h);
        try {
            h.assertTrue(RevivalFee.get().fee(player) == 3000, "a newcomer to the clinic pays " + RevivalFee.get().fee(player));
        } finally {
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /** Each level of trust its own fee, the last for the levels past the list; an empty list is no fee. */
    @GameTest(template = EMPTY)
    public static void moreTrustedPayLess(GameTestHelper h) {
        ServerPlayer player = TestPlayers.join(h);
        try {
            RevivalFees.override(new RevivalFees.Schedule(FARM, List.of(900L, 400L)));
            h.assertTrue(RevivalFee.get().fee(player) == 900, "at level 1 the fee is " + RevivalFee.get().fee(player));
            Trust.get(player.server).add(player.getUUID(), FARM, 500);
            h.assertTrue(Trust.level(player, FARM) == 2 && RevivalFee.get().fee(player) == 400, "at level 2 the fee is " + RevivalFee.get().fee(player));
            RevivalFees.override(new RevivalFees.Schedule(FARM, List.of(900L)));
            h.assertTrue(RevivalFee.get().fee(player) == 900, "past the list, the last fee stands: " + RevivalFee.get().fee(player));
            RevivalFees.override(new RevivalFees.Schedule(FARM, List.of()));
            h.assertTrue(RevivalFee.get().fee(player) == 0, "an empty list is a fee of " + RevivalFee.get().fee(player));
            h.assertTrue(RevivalFees.at(List.of(5L, 3L, 1L), 3) == 1 && RevivalFees.at(List.of(5L, 3L, 1L), 9) == 1 && RevivalFees.at(List.of(5L), 0) == 5,
                    "the schedule is read wrong");
        } finally {
            RevivalFees.override(null);
            TestPlayers.leave(player);
        }
        h.succeed();
    }
}
