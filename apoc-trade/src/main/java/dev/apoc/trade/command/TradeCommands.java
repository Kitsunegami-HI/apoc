package dev.apoc.trade.command;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.buyback.Arbitrage;
import dev.apoc.trade.wallet.Accounts;
import dev.apoc.trade.wallet.Mailbox;
import dev.apoc.trade.wallet.TradeWallet;
import java.util.Collection;
import java.util.List;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.GameProfileArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * {@code /apoc_trade}, for operators (permission level 2). Each part of apoc-trade adds its own branch.
 *
 * <ul>
 *   <li>{@code balance get <players>}: the balance, and what waits in the mailbox of a player who is offline.</li>
 *   <li>{@code balance add|remove <players> <amount>}: pays in or takes out, as the reason {@code apoc_trade:admin}.
 *   Works for players who are offline (through their mailbox) and wherever the player stands. Taking out more than a
 *   player has takes nothing from them, and what is added goes to no debt of theirs.</li>
 *   <li>{@code debt set <players> <amount>}: what they owe, of revival fees.</li>
 *   <li>{@code recycler ...}, {@code shelf ...}, {@code points ...}: trade points, see {@link PointCommands}.</li>
 *   <li>{@code merchant ...}: merchants, see {@link MerchantCommands}.</li>
 *   <li>{@code commission ...}: which commissions hang on what, and trying them out, see {@link CommissionCommands}.</li>
 *   <li>{@code unlock ...}, {@code notes ...}: what players have unlocked, see {@link UnlockCommands}.</li>
 *   <li>{@code value ...}: what things are worth, see {@link ValueCommands}.</li>
 *   <li>{@code market check}: looks for things that sell for more than they cost, see {@link Arbitrage}.</li>
 * </ul>
 */
@EventBusSubscriber(modid = ApocTrade.MODID)
public final class TradeCommands {
    public static final ResourceLocation ADMIN_REASON = ApocTrade.id("admin");

    private TradeCommands() {}

    @SubscribeEvent
    static void register(RegisterCommandsEvent event) {
        register(event.getDispatcher());
    }

    static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal(ApocTrade.MODID)
                .requires(source -> source.hasPermission(Commands.LEVEL_GAMEMASTERS));
        root.then(Commands.literal("balance")
                .then(Commands.literal("get")
                        .then(Commands.argument("players", GameProfileArgument.gameProfile())
                                .executes(c -> get(c.getSource(), GameProfileArgument.getGameProfiles(c, "players")))))
                .then(Commands.literal("add")
                        .then(Commands.argument("players", GameProfileArgument.gameProfile())
                                .then(Commands.argument("amount", LongArgumentType.longArg(1))
                                        .executes(c -> change(c.getSource(), GameProfileArgument.getGameProfiles(c, "players"),
                                                LongArgumentType.getLong(c, "amount"))))))
                .then(Commands.literal("remove")
                        .then(Commands.argument("players", GameProfileArgument.gameProfile())
                                .then(Commands.argument("amount", LongArgumentType.longArg(1))
                                        .executes(c -> change(c.getSource(), GameProfileArgument.getGameProfiles(c, "players"),
                                                -LongArgumentType.getLong(c, "amount")))))));
        root.then(Commands.literal("debt").then(Commands.literal("set")
                .then(Commands.argument("players", GameProfileArgument.gameProfile())
                        .then(Commands.argument("amount", LongArgumentType.longArg(0))
                                .executes(c -> debt(c.getSource(), GameProfileArgument.getGameProfiles(c, "players"), LongArgumentType.getLong(c, "amount")))))));
        root.then(PointCommands.recycler());
        root.then(PointCommands.shelf());
        root.then(PointCommands.points());
        root.then(MerchantCommands.merchant());
        root.then(CommissionCommands.commission());
        root.then(UnlockCommands.unlock());
        root.then(UnlockCommands.notes());
        root.then(ValueCommands.value());
        root.then(Commands.literal("market").then(Commands.literal("check").executes(c -> check(c.getSource()))));
        dispatcher.register(root);
    }

    private static int check(CommandSourceStack source) {
        List<String> loops = Arbitrage.find(source.getServer(), id -> true);
        for (String loop : loops) source.sendSuccess(() -> Component.literal(loop), false);
        source.sendSuccess(() -> Component.translatable("apoc_trade.command.market.checked", loops.size()), false);
        return loops.size();
    }

    private static int get(CommandSourceStack source, Collection<GameProfile> players) {
        Accounts accounts = Accounts.get(source.getServer());
        for (GameProfile profile : players) {
            long balance = accounts.balance(profile.getId());
            long pending = accounts.pending(profile.getId());
            Component line = pending == 0
                    ? Component.translatable("apoc_trade.command.balance.get", profile.getName(), Mailbox.money(balance))
                    : Component.translatable("apoc_trade.command.balance.get_pending", profile.getName(), Mailbox.money(balance),
                    Mailbox.signed(pending), accounts.mail(profile.getId()).size());
            source.sendSuccess(() -> line, false);
            long debt = accounts.debt(profile.getId());
            if (debt > 0) source.sendSuccess(() -> Component.translatable("apoc_trade.command.debt", profile.getName(), Mailbox.money(debt)), false);
        }
        return players.size();
    }

    private static int debt(CommandSourceStack source, Collection<GameProfile> players, long amount) {
        Accounts accounts = Accounts.get(source.getServer());
        for (GameProfile profile : players) {
            accounts.owe(profile.getId(), amount - accounts.debt(profile.getId()));
            source.sendSuccess(() -> Component.translatable("apoc_trade.command.debt", profile.getName(), Mailbox.money(amount)), true);
        }
        return players.size();
    }

    private static int change(CommandSourceStack source, Collection<GameProfile> players, long delta) {
        int changed = 0;
        for (GameProfile profile : players) {
            if (TradeWallet.put(source.getServer(), profile.getId(), delta, ADMIN_REASON)) {
                changed++;
                long now = Accounts.get(source.getServer()).total(profile.getId());
                source.sendSuccess(() -> Component.translatable("apoc_trade.command.balance.changed", profile.getName(),
                        Mailbox.signed(delta), Mailbox.money(now)), true);
            } else {
                long has = Accounts.get(source.getServer()).total(profile.getId());
                source.sendFailure(Component.translatable(delta < 0 ? "apoc_trade.command.balance.too_little"
                        : "apoc_trade.command.balance.too_much", profile.getName(), Mailbox.money(has)));
            }
        }
        return changed;
    }
}
