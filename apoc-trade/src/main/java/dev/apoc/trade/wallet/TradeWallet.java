package dev.apoc.trade.wallet;

import com.mojang.logging.LogUtils;
import dev.apoc.lib.service.Wallet;
import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.TradeConfig;
import dev.apoc.trade.revival.RevivalFees;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.slf4j.Logger;

/**
 * apoc-trade's {@link Wallet}: the accounts in {@link Accounts}.
 *
 * <ul>
 *   <li>A player who is online is paid and charged at once; one who is offline through the mailbox, settled when they
 *   next log in.</li>
 *   <li>Spending is tied to a place when the pack says so (config {@code account.usableIn}): a player standing anywhere
 *   else cannot be charged, and their balance reads 0, so a price in money is neither payable nor shown as payable
 *   there. Money still comes in anywhere, and an offline player is not anywhere.</li>
 *   <li>Of what a player who owes something ({@link Accounts#debt}) is paid, a share goes to that first (config
 *   {@code [revival] debtShare}).</li>
 * </ul>
 */
public final class TradeWallet implements Wallet {
    private static final Logger LOG = LogUtils.getLogger();
    /** The reason given to a mailbox entry whose reason no longer parses. */
    public static final ResourceLocation UNKNOWN_REASON = ApocTrade.id("unknown");

    @Override
    public long balance(UUID player) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) return 0;
        ServerPlayer online = server.getPlayerList().getPlayer(player);
        if (online != null && !canSpendHere(online)) return 0;
        return Accounts.get(server).total(player);
    }

    @Override
    public boolean withdraw(UUID player, long amount, ResourceLocation reason) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null || amount < 0) return false;
        ServerPlayer online = server.getPlayerList().getPlayer(player);
        if (online != null && !canSpendHere(online)) return false;
        return change(server, player, -amount, reason);
    }

    @Override
    public boolean deposit(UUID player, long amount, ResourceLocation reason) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null || amount < 0) return false;
        return change(server, player, amount, reason);
    }

    /** Whether {@code player} can spend from their account where they stand now. */
    public static boolean canSpendHere(ServerPlayer player) {
        return TradeConfig.rules().accountUsableIn(player.level().dimension());
    }

    /**
     * Pays {@code delta} into the account (or, negative, out of it) wherever the player is: straight into the balance of
     * a player who is online, into the mailbox of one who is not; less what goes to his debt. Callers that spend for the
     * player check {@link #canSpendHere} first; system charges do not.
     *
     * @return false, and nothing changed, if the account would go below 0 or overflow
     */
    public static boolean change(MinecraftServer server, UUID player, long delta, ResourceLocation reason) {
        Accounts accounts = Accounts.get(server);
        long owed = accounts.debt(player);
        long off = owed == 0 || delta <= 0 ? 0 : Math.min(owed, (long) Math.ceil(delta * RevivalFees.schedule().debtShare()));
        if (!put(server, player, delta - off, reason)) return false;
        if (off == 0) return true;
        accounts.owe(player, -off);
        ServerPlayer online = server.getPlayerList().getPlayer(player);
        if (online != null) {
            online.sendSystemMessage((off == owed ? Component.translatable("apoc_trade.debt.cleared", Mailbox.money(off))
                    : Component.translatable("apoc_trade.debt.paid", Mailbox.money(off), Mailbox.money(owed - off))).withStyle(ChatFormatting.GRAY));
        }
        return true;
    }

    /** As {@link #change}, all of it to the account whatever he owes: an operator's. */
    public static boolean put(MinecraftServer server, UUID player, long delta, ResourceLocation reason) {
        Accounts accounts = Accounts.get(server);
        ServerPlayer online = server.getPlayerList().getPlayer(player);
        boolean done;
        if (online != null) {
            // Anything still waiting (paid in while they were logging in) is theirs to see first.
            Mailbox.settle(online);
            done = accounts.adjust(player, delta);
        } else {
            done = accounts.post(player, delta, reason, System.currentTimeMillis());
        }
        if (done) {
            LOG.debug("{} {} for {} ({}){}", delta >= 0 ? "Paid in" : "Took", Math.abs(delta), player, reason,
                    online == null ? ", to the mailbox" : "");
        }
        return done;
    }
}
