package dev.apoc.trade.gametest;

import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.RevivalFee;
import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.TradeConfig;
import dev.apoc.trade.revival.RevivalFees;
import dev.apoc.trade.trust.Trust;
import dev.apoc.trade.wallet.Accounts;
import dev.apoc.trade.wallet.BalanceShown;
import dev.apoc.trade.wallet.TradeWallet;
import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The revival fee (lib 1.27.0 {@code RevivalFee}; design doc: trade, the revival fee; companions, 倒下、待救和复活): a set sum
 * by how far the infirmary's faction trusts the payer, one for each level, the last for every level past the list; none
 * for an empty list. By default the church's clinic sets it, 3000, 2400, 1800 and 1200. Players who die for good pay it
 * too where the config says so ({@code Revivals}).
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

    private static void dies(ServerPlayer player, boolean calledOff) {
        LivingDeathEvent event = new LivingDeathEvent(player, player.damageSources().genericKill());
        event.setCanceled(calledOff);
        NeoForge.EVENT_BUS.post(event);
    }

    /**
     * His first death is free, then he pays, and owes what he has not got; a death called off (he is only down) and one in
     * creative cost nothing. Half of what he is paid from then on goes to the debt, online or not, until it is gone; an
     * operator's money does not; a trade undone puts the debt back.
     */
    @GameTest(template = EMPTY, batch = "trade_revival_players")
    public static void playersPayForThemselves(GameTestHelper h) {
        ServerPlayer player = TestPlayers.join(h);
        Accounts accounts = Accounts.get(player.server);
        var id = player.getUUID();
        ResourceLocation reason = ApocTrade.id("gametest");
        try {
            h.assertFalse(RevivalFees.schedule().players(), "players pay by default");
            TradeWallet.change(player.server, id, 1000, reason);
            dies(player, false);
            RevivalFees.override(new RevivalFees.Schedule(FARM, List.of(700L), true, 1, 0.5));
            dies(player, true);
            player.setGameMode(GameType.CREATIVE);
            dies(player, false);
            player.setGameMode(GameType.SURVIVAL);
            dies(player, false);
            h.assertTrue(accounts.balance(id) == 1000 && accounts.debt(id) == 0, "the free one cost " + (1000 - accounts.balance(id)));
            dies(player, false);
            h.assertTrue(accounts.balance(id) == 300 && accounts.debt(id) == 0, "the second left " + accounts.balance(id));
            dies(player, false);
            h.assertTrue(accounts.balance(id) == 0 && accounts.debt(id) == 400 && BalanceShown.of(player).debt() == 400 && accounts.net(id) == -400,
                    "the third left " + accounts.balance(id) + ", owing " + accounts.debt(id));
            TradeWallet.change(player.server, id, 101, reason);
            h.assertTrue(accounts.balance(id) == 50 && accounts.debt(id) == 349, "of 101: " + accounts.balance(id) + ", owing " + accounts.debt(id));
            TradeWallet.put(player.server, id, 100, reason);
            h.assertTrue(accounts.balance(id) == 150 && accounts.debt(id) == 349, "an operator's money went to the debt");
            Accounts.Snapshot before = accounts.snapshot(id);
            TradeWallet.change(player.server, id, 100, reason);
            accounts.restore(before);
            h.assertTrue(accounts.balance(id) == 150 && accounts.debt(id) == 349, "undone, he owes " + accounts.debt(id));
            Accounts read = Accounts.load(accounts.save(new net.minecraft.nbt.CompoundTag(), h.getLevel().registryAccess()), h.getLevel().registryAccess());
            h.assertTrue(read.debt(id) == 349 && read.revived(id) == 4, "a restart forgets the debt or the deaths");
        } finally {
            RevivalFees.override(null);
            TestPlayers.leave(player);
        }
        try {
            RevivalFees.override(new RevivalFees.Schedule(FARM, List.of(700L), true, 1, 0.5));
            TradeWallet.change(player.server, id, 1000, reason);
            h.assertTrue(accounts.debt(id) == 0 && accounts.pending(id) == 651, "offline, of 1000 he gets " + accounts.pending(id) + ", owing " + accounts.debt(id));
        } finally {
            RevivalFees.override(null);
        }
        h.succeed();
    }
}
