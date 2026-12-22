package dev.apoc.trade.gametest;

import dev.apoc.lib.data.Cost;
import dev.apoc.lib.data.Costs;
import dev.apoc.lib.data.Reward;
import dev.apoc.lib.service.Wallet;
import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.TradeConfig;
import dev.apoc.trade.wallet.BalanceShown;
import dev.apoc.trade.wallet.Accounts;
import dev.apoc.trade.wallet.TradeWallet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The account: apoc-trade's {@link Wallet}. Every test uses players of its own, so they share the one world's accounts
 * without meeting. Tests that put a config in place restore it before they return (they run on the server thread, one
 * at a time).
 */
@GameTestHolder(ApocTrade.MODID)
@PrefixGameTestTemplate(false)
public final class WalletTests {
    private static final String EMPTY = "gametest/empty";
    private static final ResourceLocation REASON = ApocTrade.id("gametest");

    /** apoc-trade provides the lib's wallet, so prices in money are payable. */
    @GameTest(template = EMPTY)
    public static void walletIsProvided(GameTestHelper h) {
        h.assertTrue(Wallet.present(), "apoc-trade should provide the wallet");
        h.assertTrue(Wallet.get() instanceof TradeWallet, "the wallet is " + Wallet.get().getClass().getName());
        h.succeed();
    }

    /** An online player is paid and charged at once, never below 0. */
    @GameTest(template = EMPTY)
    public static void paysAndChargesOnline(GameTestHelper h) {
        ServerPlayer player = TestPlayers.join(h);
        UUID id = player.getUUID();
        Wallet wallet = Wallet.get();
        try {
            h.assertTrue(wallet.balance(id) == 0, "a new account should be empty");
            h.assertTrue(wallet.deposit(id, 100, REASON), "deposit refused");
            h.assertTrue(wallet.withdraw(id, 30, REASON), "withdrawing 30 of 100 refused");
            h.assertTrue(wallet.balance(id) == 70, "expected 70, have " + wallet.balance(id));
            h.assertFalse(wallet.withdraw(id, 71, REASON), "withdrew more than the balance");
            h.assertFalse(wallet.withdraw(id, -5, REASON), "a negative withdrawal is a deposit in disguise");
            h.assertFalse(wallet.deposit(id, -5, REASON), "a negative deposit is a withdrawal in disguise");
            h.assertTrue(wallet.balance(id) == 70, "refused changes changed the balance: " + wallet.balance(id));
            h.assertTrue(Accounts.get(player.server).mail(id).isEmpty(), "an online player's changes should not wait in the mailbox");
            h.assertFalse(wallet.deposit(id, Long.MAX_VALUE, REASON), "a deposit past the largest balance should be refused");
            h.assertTrue(wallet.balance(id) == 70, "an overflowing deposit changed the balance: " + wallet.balance(id));
        } finally {
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /** The balance is kept by UUID, not on the player: death takes nothing. */
    @GameTest(template = EMPTY)
    public static void deathTakesNothing(GameTestHelper h) {
        ServerPlayer player = TestPlayers.join(h);
        try {
            Wallet.get().deposit(player.getUUID(), 50, REASON);
            player.kill();
            h.assertTrue(player.isDeadOrDying(), "the player should have died");
            h.assertTrue(Wallet.get().balance(player.getUUID()) == 50, "death changed the balance: " + Wallet.get().balance(player.getUUID()));
        } finally {
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /** What is paid into or out of an offline account waits in the mailbox and is settled when the player logs in. */
    @GameTest(template = EMPTY)
    public static void offlineChangesWaitForLogin(GameTestHelper h) {
        UUID id = UUID.randomUUID();
        Wallet wallet = Wallet.get();
        Accounts accounts = Accounts.get(h.getLevel().getServer());
        h.assertTrue(wallet.deposit(id, 100, REASON), "a deposit to an offline player was refused");
        h.assertTrue(wallet.withdraw(id, 30, REASON), "a withdrawal covered by the mailbox was refused");
        h.assertFalse(wallet.withdraw(id, 71, REASON), "withdrew more than balance and mailbox hold");
        h.assertTrue(accounts.balance(id) == 0, "nothing should be settled while offline, have " + accounts.balance(id));
        h.assertTrue(accounts.mail(id).size() == 2, "expected 2 entries in the mailbox, have " + accounts.mail(id).size());
        h.assertTrue(wallet.balance(id) == 70, "an offline balance counts the mailbox: expected 70, have " + wallet.balance(id));

        ServerPlayer player = TestPlayers.join(h, id);
        try {
            h.assertTrue(accounts.mail(id).isEmpty(), "logging in should empty the mailbox");
            h.assertTrue(accounts.balance(id) == 70, "logging in should settle 70, have " + accounts.balance(id));
        } finally {
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /** Where the pack confines the account, a player elsewhere cannot spend and reads 0, but is still paid. */
    @GameTest(template = EMPTY)
    public static void spendingOnlyWhereConfigured(GameTestHelper h) {
        ServerPlayer player = TestPlayers.join(h);
        UUID id = player.getUUID();
        Wallet wallet = Wallet.get();
        Cost price = new Costs.Money(10);
        try {
            wallet.deposit(id, 100, REASON);
            TradeConfig.override(TradeConfig.Rules.DEFAULT.withAccountDimensions(Set.of(Level.NETHER)));
            h.assertTrue(wallet.balance(id) == 0, "away from the account's dimensions the balance should read 0");
            h.assertFalse(price.canPay(player), "a money price should not be payable here");
            h.assertFalse(wallet.withdraw(id, 10, REASON), "withdrew away from the account's dimensions");
            h.assertTrue(wallet.deposit(id, 5, REASON), "money should still come in anywhere");

            TradeConfig.override(TradeConfig.Rules.DEFAULT.withAccountDimensions(Set.of(Level.NETHER, h.getLevel().dimension())));
            h.assertTrue(wallet.balance(id) == 105, "in a listed dimension the balance should read 105, have " + wallet.balance(id));
            h.assertTrue(price.canPay(player) && price.pay(player), "a money price should be payable here");
            h.assertTrue(wallet.balance(id) == 95, "expected 95 after paying 10, have " + wallet.balance(id));
        } finally {
            TradeConfig.override(null);
            TestPlayers.leave(player);
        }

        // An offline player is not anywhere: the mailbox takes the change whatever the config says.
        UUID away = UUID.randomUUID();
        wallet.deposit(away, 20, REASON);
        TradeConfig.override(TradeConfig.Rules.DEFAULT.withAccountDimensions(Set.of(Level.NETHER)));
        try {
            h.assertTrue(wallet.withdraw(away, 20, REASON), "an offline player's account should not be tied to a place");
        } finally {
            TradeConfig.override(null);
        }
        h.succeed();
    }

    /**
     * The integrated screen's account panel (lib 1.25.0 status panels) is told the whole account and whether it can be
     * spent where the player stands: elsewhere than the pack allows, the money is still shown (not the 0 other mods read),
     * as not to be spent here.
     */
    @GameTest(template = EMPTY)
    public static void thePanelSeesTheAccountAndWhereItSpends(GameTestHelper h) {
        ServerPlayer player = TestPlayers.join(h);
        try {
            Wallet.get().deposit(player.getUUID(), 120, REASON);
            h.assertTrue(BalanceShown.of(player).equals(new BalanceShown(120, true, 0)), "anywhere, the panel is told " + BalanceShown.of(player));
            TradeConfig.override(TradeConfig.Rules.DEFAULT.withAccountDimensions(Set.of(Level.NETHER)));
            h.assertTrue(BalanceShown.of(player).equals(new BalanceShown(120, false, 0)), "away from the account's places, the panel is told " + BalanceShown.of(player));
            TradeConfig.override(TradeConfig.Rules.DEFAULT.withAccountDimensions(Set.of(Level.NETHER, h.getLevel().dimension())));
            h.assertTrue(BalanceShown.of(player).usableHere(), "in a listed dimension, the panel is told it cannot be spent");
        } finally {
            TradeConfig.override(null);
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /** With apoc-trade installed an apoc:fallback price is paid in money, from the account. */
    @GameTest(template = EMPTY)
    public static void moneyPricePaysFromAccount(GameTestHelper h) {
        Cost price = TestPlayers.parse(h, Cost.CODEC, """
                {"type": "apoc:fallback",
                 "primary": {"type": "apoc:money", "amount": 40},
                 "fallback": {"type": "apoc:items", "ingredient": {"item": "minecraft:diamond"}, "count": 3}}""");
        ServerPlayer player = TestPlayers.join(h);
        try {
            player.getInventory().add(new ItemStack(Items.DIAMOND, 3));
            h.assertTrue(((Costs.Fallback) price).chosen() instanceof Costs.Money, "with a wallet the money price should be chosen");
            h.assertFalse(price.canPay(player), "an empty account should not cover 40");
            Wallet.get().deposit(player.getUUID(), 50, REASON);
            h.assertTrue(price.canPay(player) && price.pay(player), "50 should cover 40");
            h.assertTrue(Wallet.get().balance(player.getUUID()) == 10, "expected 10 left, have " + Wallet.get().balance(player.getUUID()));
            h.assertTrue(player.getInventory().countItem(Items.DIAMOND) == 3, "the item price should not have been taken");
        } finally {
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /** apoc_trade:money pays into the account, through the mailbox for a player who is offline. */
    @GameTest(template = EMPTY)
    public static void moneyRewardPaysIn(GameTestHelper h) {
        Reward reward = TestPlayers.parse(h, Reward.CODEC, """
                {"type": "apoc:all", "rewards": [
                  {"type": "apoc_trade:money", "amount": 25},
                  {"type": "apoc_trade:money", "amount": 5, "reason": "apoc_trade:gametest"}]}""");
        ServerPlayer player = TestPlayers.join(h);
        try {
            reward.grant(player);
            h.assertTrue(Wallet.get().balance(player.getUUID()) == 30, "expected 30, have " + Wallet.get().balance(player.getUUID()));
        } finally {
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /** /apoc_trade balance add and remove; taking more than a player has takes nothing. */
    @GameTest(template = EMPTY)
    public static void adminCommands(GameTestHelper h) {
        ServerPlayer player = TestPlayers.join(h);
        UUID id = player.getUUID();
        try {
            TestPlayers.run(h, "apoc_trade balance add " + TestPlayers.select(player) + " 120");
            h.assertTrue(Wallet.get().balance(id) == 120, "add: expected 120, have " + Wallet.get().balance(id));
            TestPlayers.run(h, "apoc_trade balance remove " + TestPlayers.select(player) + " 20");
            h.assertTrue(Wallet.get().balance(id) == 100, "remove: expected 100, have " + Wallet.get().balance(id));
            TestPlayers.run(h, "apoc_trade balance remove " + TestPlayers.select(player) + " 101");
            h.assertTrue(Wallet.get().balance(id) == 100, "removing more than the balance changed it: " + Wallet.get().balance(id));
            TestPlayers.run(h, "apoc_trade balance get " + TestPlayers.select(player));

            // Operators reach the account wherever the player stands.
            TradeConfig.override(TradeConfig.Rules.DEFAULT.withAccountDimensions(Set.of(Level.NETHER)));
            try {
                TestPlayers.run(h, "apoc_trade balance remove " + TestPlayers.select(player) + " 40");
            } finally {
                TradeConfig.override(null);
            }
            h.assertTrue(Wallet.get().balance(id) == 60, "an operator's change should not be tied to a place: have " + Wallet.get().balance(id));
        } finally {
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /** Balances and the mailbox survive a save and a load. */
    @GameTest(template = EMPTY)
    public static void accountsSurviveSave(GameTestHelper h) {
        Accounts accounts = Accounts.get(h.getLevel().getServer());
        UUID settled = UUID.randomUUID();
        UUID waiting = UUID.randomUUID();
        accounts.adjust(settled, 77);
        accounts.post(waiting, 40, REASON, 1234L);
        accounts.post(waiting, -15, REASON, 1235L);
        CompoundTag saved = accounts.save(new CompoundTag(), h.getLevel().registryAccess());
        Accounts loaded = Accounts.load(saved, h.getLevel().registryAccess());
        h.assertTrue(loaded.balance(settled) == 77, "a balance was lost: " + loaded.balance(settled));
        h.assertTrue(loaded.mail(waiting).equals(accounts.mail(waiting)), "the mailbox changed: " + loaded.mail(waiting));
        h.assertTrue(loaded.total(waiting) == 25, "expected 25 waiting, have " + loaded.total(waiting));
        h.succeed();
    }
}
